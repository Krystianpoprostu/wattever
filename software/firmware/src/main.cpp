// Licznik rowerowy. Sprzet tutaj, cala logika i wyglad w ../core (te same co w symulatorze).
#include "app.h"
#include "ble.h"
#include "screen.h"
#include "gps.h"
#include "pins.h"
#include <Adafruit_BMP280.h>
#include <Arduino.h>
#include <SD.h>
#include <SPI.h>
#include <Update.h>
#include <Wire.h>
#include <driver/rtc_io.h>
#include <esp_ota_ops.h>
#include <esp_sleep.h>
#include <memory>
SET_LOOP_TASK_STACK_SIZE(32 * 1024);
bool verifyRollbackLater() { return true; }  // nowy program potwierdza sie sam po 20 s dzialania (loop), inaczej bootloader wraca do starego
struct Sprzet : bm::Hal {
  bm::App* a = nullptr;
  bool send(const uint8_t* d, size_t n) override { return ble::wyslij(d, n); }
  void setClock(uint32_t t) override { timeval v{(time_t)t, 0}; settimeofday(&v, nullptr); }
  void gpsAssist(uint32_t t, double la, double lo) override { gps::podpowiedz(t, la, lo); }
  void scan(bool on) override { ble::szukaj(on); }
  void sensorsChanged() override { ble::czujniki(a->cfg.hrAddr, a->cfg.cadAddr); }
  void forgetPhones() override { ble::zapomnij(); }
  bool update(const std::string& p) override {
    File f = SD.open(p.substr(0).c_str() + (p.rfind("/sd/", 0) == 0 ? 3 : 0)); if (!f) return false;
    size_t n = f.size(); if (!Update.begin(n)) { f.close(); return false; }
    bool ok = Update.writeStream(f) == n && Update.end(true); f.close(); if (!ok) { Update.abort(); return false; }
    ble::stop(); SD.end(); delay(200); ESP.restart(); return true;
  }
  uint32_t serial() override { return (uint32_t)ESP.getEfuseMac() | 1; }
} hal;
static std::unique_ptr<bm::App> app; static Adafruit_BMP280 bmp; static bool jestBmp = false; static QueueHandle_t klawisze;
// osobne zadanie: przycisk dziala takze wtedy, gdy petla rysuje mape
static void przyciski(void*) {
  uint32_t od[3] = {0, 0, 0}; bool dlugi[3] = {false, false, false}, blok[3]; for (int i = 0; i < 3; i++) blok[i] = !digitalRead(BTN[i]);  // przycisk, ktory obudzil licznik, nie liczy sie
  for (;; vTaskDelay(pdMS_TO_TICKS(10))) for (int i = 0; i < 3; i++) {
    bool w = !digitalRead(BTN[i]); uint32_t t = millis();
    if (blok[i]) { if (!w) blok[i] = false; continue; }
    if (w && !od[i]) { od[i] = t ? t : 1; dlugi[i] = false; }
    if (w && od[i] && !dlugi[i] && t - od[i] > 550) { dlugi[i] = true; uint8_t k = i | 8; xQueueSend(klawisze, &k, 0); }
    if (!w && od[i]) { if (!dlugi[i] && t - od[i] > 25) { uint8_t k = i; xQueueSend(klawisze, &k, 0); } od[i] = 0; }
  }
}
static int bateria() {
  static float v = 0; uint32_t s = 0; for (int i = 0; i < 16; i++) s += analogReadMilliVolts(BAT_ADC); float x = s / 8000.f; v = v == 0 ? x : v + (x - v) * .05f;
  static const float T[][2] = {{3.30f, 0}, {3.55f, 5}, {3.65f, 12}, {3.72f, 25}, {3.79f, 45}, {3.87f, 60}, {3.96f, 75}, {4.06f, 88}, {4.17f, 100}};
  if (v < 2.5f) return -1;  // dzielnik niepodlaczony
  if (v <= T[0][0]) return 0; for (int i = 1; i < 9; i++) if (v < T[i][0]) return (int)(T[i - 1][1] + (T[i][1] - T[i - 1][1]) * (v - T[i - 1][0]) / (T[i][0] - T[i - 1][0])); return 100;
}
static void spij() {
  ble::stop(); while (!ekran::wolny()) delay(10);
  app->render(); while (!ekran::pokaz(app->cv.fb.data(), true, true)) delay(10); ekran::uspij(); gps::uspij(); SD.end(); if (jestBmp) bmp.setSampling(Adafruit_BMP280::MODE_SLEEP);
  uint64_t m = 0; for (int p : BTN) { while (!digitalRead(p)) delay(10); rtc_gpio_pullup_en((gpio_num_t)p); rtc_gpio_pulldown_dis((gpio_num_t)p); m |= 1ULL << p; }
  for (int p : {EPD_RST, EPD_CS, SD_CS}) { digitalWrite(p, HIGH); gpio_hold_en((gpio_num_t)p); } gpio_deep_sleep_hold_en();
  esp_sleep_pd_config(ESP_PD_DOMAIN_RTC_PERIPH, ESP_PD_OPTION_ON); esp_sleep_enable_ext1_wakeup(m, ESP_EXT1_WAKEUP_ANY_LOW); esp_deep_sleep_start();
}
void setup() {
  gpio_deep_sleep_hold_dis(); for (int p : {EPD_RST, EPD_CS, SD_CS}) { gpio_hold_dis((gpio_num_t)p); pinMode(p, OUTPUT); digitalWrite(p, HIGH); }
  for (int p : BTN) { rtc_gpio_deinit((gpio_num_t)p); pinMode(p, INPUT_PULLUP); }
  Serial.begin(115200); setCpuFrequencyMhz(160); klawisze = xQueueCreate(8, 1); xTaskCreatePinnedToCore(przyciski, "przyciski", 2048, nullptr, 3, nullptr, 1);
  gps::start(); SPI.begin(PIN_SCK, PIN_MISO, PIN_MOSI);
  bool sd = false; for (int i = 0; i < 3 && !sd; i++) sd = SD.begin(SD_CS, SPI, i ? 4000000 : 20000000, "/sd", 8);
  Wire.begin(PIN_SDA, PIN_SCL); jestBmp = bmp.begin(0x76) || bmp.begin(0x77);
  if (jestBmp) bmp.setSampling(Adafruit_BMP280::MODE_NORMAL, Adafruit_BMP280::SAMPLING_X2, Adafruit_BMP280::SAMPLING_X16, Adafruit_BMP280::FILTER_X4, Adafruit_BMP280::STANDBY_MS_125);
  app.reset(new bm::App("/sd", hal)); hal.a = app.get(); app->begin(sd); ekran::start(); ble::start(*app); hal.sensorsChanged();
}
void loop() {
  static uint32_t sek = 0; gps::czytaj(); ble::petla(); app->pump();
  uint8_t k; while (xQueueReceive(klawisze, &k, 0)) app->key(k & 3, k & 8);
  uint32_t t = millis();
  if ((gps::nowa() && t - sek > 700) || t - sek > 1300) {  // rytm nadaje GPS, a bez niego zegar
    sek = t; bm::Sample s; gps::wypelnij(s); s.batt = bateria(); s.hr = ble::tetno(); s.cad = ble::kadencja(); if (jestBmp) { s.press = bmp.readPressure() / 100; s.temp = bmp.readTemperature(); }
    app->tick(s);
  }
  static bool potw = false; if (!potw && t > 20000) { potw = true; esp_ota_mark_app_valid_cancel_rollback(); }
  if (app->sleepNow) { esp_ota_mark_app_valid_cancel_rollback(); spij(); }
  if (app->mode == bm::Mode::UPDATE && !app->dirty && !app->transferring() && ekran::wolny()) { delay(300); app->runUpdate(); }
  if (app->dirty && ekran::wolny()) { bool f = app->full; app->full = false; app->render(); if (!ekran::pokaz(app->cv.fb.data(), f)) { app->dirty = true; app->full |= f; } }
  delay(app->work() || app->transferring() ? 1 : 5);
}
