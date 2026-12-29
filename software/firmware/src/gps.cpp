#include "gps.h"
#include "pins.h"
#include <Arduino.h>
#include <TinyGPSPlus.h>
#include <sys/time.h>
namespace gps {
static TinyGPSPlus g; static const uint32_t BAUD[] = {115200, 38400, 9600}; static int nb = 0; static uint32_t tryAt = 0, lastFix = 0, lastSent = 0; static bool ready = false, conf = false;
static void ubx(uint8_t cls, uint8_t id, const uint8_t* p, uint16_t n) {
  uint8_t h[6] = {0xB5, 0x62, cls, id, (uint8_t)n, (uint8_t)(n >> 8)}, a = 0, b = 0;
  for (int i = 2; i < 6; i++) { a += h[i]; b += a; } for (int i = 0; i < n; i++) { a += p[i]; b += a; }
  Serial1.write(h, 6); Serial1.write(p, n); Serial1.write(a); Serial1.write(b);
}
static void val(uint32_t key, uint16_t v, int bytes) { uint8_t p[10] = {0, 1, 0, 0}; memcpy(p + 4, &key, 4); memcpy(p + 8, &v, 2); ubx(6, 0x8A, p, 8 + bytes); }  // CFG-VALSET, tylko RAM
static void configure() {
  val(0x30210001, 1000, 2);  // jeden pomiar na sekunde
  for (uint32_t k : {0x209100c5u, 0x209100cau, 0x209100c0u, 0x209100b1u}) val(k, 0, 1);  // bez GSV, GLL, GSA, VTG
  conf = true;
}
void start() {
  gpio_hold_dis((gpio_num_t)GPS_TX);
  Serial1.setRxBufferSize(8192); Serial1.begin(BAUD[0], SERIAL_8N1, GPS_RX, GPS_TX);
  for (int i = 0; i < 8; i++) Serial1.write(0xFF);  // budzi z trybu backup
  tryAt = millis();
}
void czytaj() {
  while (Serial1.available()) {
    g.encode(Serial1.read());
    if (g.speed.isUpdated() && g.time.isUpdated() && g.altitude.isUpdated()) { g.speed.kmph(); g.time.value(); g.altitude.meters(); ready = true; }
  }
  if (g.passedChecksum() == 0 && millis() - tryAt > 5000) { nb = (nb + 1) % 3; Serial1.updateBaudRate(BAUD[nb]); tryAt = millis(); }
  if (!conf && g.passedChecksum() > 3) configure();
}
bool nowa() { bool r = ready; ready = false; return r; }
static uint32_t epoch() { return g.date.isValid() && g.time.isValid() && g.date.year() >= 2025 && g.time.age() < 1500 ? bm::fromCivil(g.date.year(), g.date.month(), g.date.day(), g.time.hour(), g.time.minute(), g.time.second()) : 0; }
void wypelnij(bm::Sample& s) {
  s.fix = g.location.isValid() && g.location.age() < 1800 && g.satellites.value() >= 4 && g.hdop.hdop() < 8;
  s.sats = g.satellites.isValid() && g.satellites.age() < 5000 ? g.satellites.value() : 0; s.hdop = s.fix ? g.hdop.hdop() : 99;
  if (s.fix) { s.lat = g.location.lat(); s.lon = g.location.lng(); s.speed = g.speed.mps(); s.course = g.course.deg(); s.altGps = g.altitude.meters(); lastFix = millis(); }
  uint32_t e = s.fix ? epoch() : 0, now = time(nullptr);
  if (e) { if (abs((int32_t)(e - now)) > 1) { timeval t{(time_t)e, 0}; settimeofday(&t, nullptr); } s.utc = e; } else s.utc = now > 1750000000 ? now : 0;
}
void podpowiedz(uint32_t t, double la, double lo) {  // UBX-MGA-INI: przyspiesza pierwsza pozycje
  if (lastSent && millis() - lastSent < 60000) return; lastSent = millis();
  auto c = bm::civil(t); uint8_t p[24] = {0x10, 0, 0, 0x80, (uint8_t)c.y, (uint8_t)(c.y >> 8), (uint8_t)c.mo, (uint8_t)c.d, (uint8_t)c.h, (uint8_t)c.mi, (uint8_t)c.s}; p[16] = 3; ubx(0x13, 0x40, p, 24);
  if (!isnan(la)) { uint8_t q[20] = {1}; int32_t v[4] = {(int32_t)(la * 1e7), (int32_t)(lo * 1e7), 20000, 500000}; memcpy(q + 4, v, 16); ubx(0x13, 0x40, q, 20); }
}
void uspij() {  // UBX-RXM-PMREQ: backup do czasu ruchu na linii RX
  uint8_t p[16] = {0}; p[8] = 6; p[12] = 8; ubx(2, 0x41, p, 16); Serial1.flush(); delay(50); Serial1.end();
  pinMode(GPS_TX, OUTPUT); digitalWrite(GPS_TX, HIGH); gpio_hold_en((gpio_num_t)GPS_TX);
}
}
