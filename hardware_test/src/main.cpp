// Bike monitor v3 - TEST SPRZETU (nie jest to docelowy program licznika)
// XIAO ESP32-S3 Plus + sterownik Seeed ePaper V2 + goly panel Waveshare 3,97" (31738)
#include <Arduino.h>
#include <SPI.h>
#include <SD.h>
#include <Wire.h>
#include <GxEPD2_BW.h>
#include <Fonts/FreeMonoBold18pt7b.h>
#include <TinyGPSPlus.h>
#include <Adafruit_BMP280.h>

// ekran: piny narzucone przez plytke sterownika (D0..D3, D8, D10)
constexpr int EPD_RST = 1, EPD_CS = 2, EPD_BUSY = 3, EPD_DC = 4;
constexpr int SCK_ = 7, MISO_ = 8, MOSI_ = 9;
constexpr int SD_CS = 41;               // D14
constexpr int SDA_ = 5, SCL_ = 6;       // D4, D5
constexpr int GPS_RX = 44;              // D7: do niego idzie TX modulu GPS
constexpr int GPS_TX = 43;              // D6: do niego idzie RX modulu GPS
constexpr int BAT_ADC = 10;             // D16: dzielnik 100k/100k od plusa akumulatora
constexpr int BTN[3] = {13, 12, 11};    // D17, D18, D19: lewy, srodkowy, prawy (do GND)

GxEPD2_BW<GxEPD2_397_GDEM0397T81, GxEPD2_397_GDEM0397T81::HEIGHT> ekran(
    GxEPD2_397_GDEM0397T81(EPD_CS, EPD_DC, EPD_RST, EPD_BUSY));
TinyGPSPlus gps;
Adafruit_BMP280 bmp;
bool jestBmp = false, jestSd = false;
uint32_t klik[3] = {0, 0, 0}, ostatni = 0, ile = 0, zmianaBaud = 0, czas = 0;
bool poprz[3] = {true, true, true};
const uint32_t BAUD[] = {115200, 38400, 9600};
int nrBaud = 0;

void rysuj() {
  char b[9][40];
  snprintf(b[0], 40, "GPS sat: %d", (int)gps.satellites.value());
  if (gps.location.isValid())
    snprintf(b[1], 40, "%.4f %.4f", gps.location.lat(), gps.location.lng());
  else
    snprintf(b[1], 40, "brak pozycji");
  snprintf(b[2], 40, "%lu bd, %lu zdan", (unsigned long)BAUD[nrBaud], (unsigned long)gps.passedChecksum());
  snprintf(b[3], 40, "%.1f km/h", gps.speed.isValid() ? gps.speed.kmph() : 0.0);
  if (jestBmp) snprintf(b[4], 40, "%.1fhPa %.1fC", bmp.readPressure() / 100, bmp.readTemperature());
  else snprintf(b[4], 40, "BMP280: BRAK");
  snprintf(b[5], 40, "SD: %s", jestSd ? "OK" : "BRAK");
  snprintf(b[6], 40, "Bateria %.2f V", analogReadMilliVolts(BAT_ADC) * 2 / 1000.0);
  snprintf(b[7], 40, "Przyc. %lu %lu %lu", (unsigned long)klik[0], (unsigned long)klik[1], (unsigned long)klik[2]);
  snprintf(b[8], 40, "Rysowanie %lu ms", (unsigned long)czas);
  // co 10 odswiezen pelne, zeby usunac cienie
  if (ile++ % 10 == 0) ekran.setFullWindow();
  else ekran.setPartialWindow(0, 0, ekran.width(), ekran.height());
  uint32_t t = millis();
  ekran.firstPage();
  do {
    ekran.fillScreen(GxEPD_WHITE);
    ekran.setCursor(10, 50);
    ekran.print("TEST SPRZETU v3");
    for (int i = 0; i < 9; i++) { ekran.setCursor(10, 130 + i * 65); ekran.print(b[i]); }
  } while (ekran.nextPage());
  czas = millis() - t;
  for (auto &w : b) Serial.println(w);
  Serial.println("---");
}

void setup() {
  Serial.begin(115200);
  for (int p : BTN) pinMode(p, INPUT_PULLUP);
  pinMode(SD_CS, OUTPUT);
  digitalWrite(SD_CS, HIGH);
  SPI.begin(SCK_, MISO_, MOSI_);
  jestSd = SD.begin(SD_CS, SPI, 10000000);
  Wire.begin(SDA_, SCL_);
  delay(50);
  jestBmp = bmp.begin(0x76) || bmp.begin(0x77);
  Serial1.setRxBufferSize(2048);
  Serial1.begin(BAUD[0], SERIAL_8N1, GPS_RX, GPS_TX);
  ekran.init(115200, true, 10, false);
  ekran.setRotation(3);          // tasma na dole; gdyby obraz byl do gory nogami: 1
  ekran.setFont(&FreeMonoBold18pt7b);
  ekran.setTextColor(GxEPD_BLACK);
}

void loop() {
  while (Serial1.available()) gps.encode(Serial1.read());
  // brak poprawnych zdan przez 8 s: sprobuj innej predkosci portu
  if (gps.passedChecksum() == 0 && millis() - zmianaBaud > 8000) {
    if (zmianaBaud) { nrBaud = (nrBaud + 1) % 3; Serial1.updateBaudRate(BAUD[nrBaud]); }
    zmianaBaud = millis();
  }
  bool zmiana = false;
  for (int i = 0; i < 3; i++) {
    bool s = digitalRead(BTN[i]);
    if (!s && poprz[i]) { klik[i]++; zmiana = true; delay(20); }
    poprz[i] = s;
  }
  if (zmiana || ostatni == 0 || millis() - ostatni > 5000) { rysuj(); ostatni = millis(); }
}
