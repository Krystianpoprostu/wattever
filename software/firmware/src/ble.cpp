#include "ble.h"
#include <Arduino.h>
#include <NimBLEDevice.h>
#include <freertos/message_buffer.h>
#include <mutex>
namespace ble {
static const char *SVC = "8f1d0001-6c1b-4a52-9d6e-52b1c0a7e510", *RX = "8f1d0002-6c1b-4a52-9d6e-52b1c0a7e510", *TX = "8f1d0003-6c1b-4a52-9d6e-52b1c0a7e510";
static bm::App* app; static NimBLECharacteristic* tx; static NimBLEServer* srv; static MessageBufferHandle_t mb;
static volatile uint16_t conn = 0xffff; static volatile int mtu = 23; static volatile bool authed = false, scan = false; static volatile uint32_t pass = 0; static volatile bool passEv = false, linkEv = false; static uint32_t advAt = 0; static volatile uint32_t parAt = 0;
// ---------- telefon ----------
struct SrvCb : NimBLEServerCallbacks {
  void onConnect(NimBLEServer*, NimBLEConnInfo& i) override { conn = i.getConnHandle(); mtu = 23; authed = false; parAt = 0; }
  void onDisconnect(NimBLEServer*, NimBLEConnInfo& i, int) override { if (i.getConnHandle() != conn) return; conn = 0xffff; authed = false; pass = 0; passEv = linkEv = true; }
  void onMTUChange(uint16_t m, NimBLEConnInfo&) override { mtu = m; linkEv = true; }
  uint32_t onPassKeyDisplay() override { uint32_t p = esp_random() % 1000000; pass = p; passEv = true; return p; }
  void onAuthenticationComplete(NimBLEConnInfo& i) override { pass = 0; passEv = true; if (!i.isEncrypted() || !i.isAuthenticated()) { NimBLEDevice::getServer()->disconnect(i.getConnHandle()); return; } authed = true; linkEv = true; parAt = millis() | 1; }
} srvCb;
struct RxCb : NimBLECharacteristicCallbacks {
  void onWrite(NimBLECharacteristic* c, NimBLEConnInfo& i) override { if (!i.isAuthenticated()) return; auto v = c->getValue(); if (v.size()) xMessageBufferSend(mb, v.data(), v.size(), 0); }  // pelna kolejka: rdzen poprosi o cofniecie
} rxCb;
bool wyslij(const uint8_t* d, size_t n) { return conn != 0xffff && authed && tx->notify(d, n, conn); }
// ---------- czujniki ----------
struct Slot { std::string want; NimBLEClient* c = nullptr; bool hr; volatile bool on = false; volatile uint32_t at = 0; volatile int val = 0; };
static Slot slot[2]; static std::mutex mx; static std::vector<bm::Sensor> seen; static uint16_t cr = 0, ct = 0; static bool crOk = false; static uint32_t crAt = 0;
// adres czujnika zapisany jako "adres|typ|nazwa"; zegarki zmieniaja adres, wtedy decyduje nazwa
static std::string part(const std::string& s, int k) { size_t a = 0; while (k-- && a != std::string::npos) { a = s.find('|', a); if (a != std::string::npos) a++; } if (a == std::string::npos) return ""; size_t b = s.find('|', a); return s.substr(a, b == std::string::npos ? b : b - a); }
static bool match(const std::string& w, const NimBLEAdvertisedDevice* d) { return !w.empty() && (part(w, 0) == d->getAddress().toString() || (!part(w, 2).empty() && part(w, 2) == d->getName())); }
static void onHr(NimBLERemoteCharacteristic*, uint8_t* d, size_t n, bool) { if (n < 2) return; int v = d[0] & 1 && n > 2 ? d[1] | d[2] << 8 : d[1]; slot[0].val = v > 25 && v < 250 ? v : 0; slot[0].at = millis(); }
static void onCad(NimBLERemoteCharacteristic*, uint8_t* d, size_t n, bool) {
  size_t o = 1 + (n && d[0] & 1 ? 6 : 0); if (!n || !(d[0] & 2) || n < o + 4) return;
  uint16_t r = d[o] | d[o + 1] << 8, t = d[o + 2] | d[o + 3] << 8, dt = t - ct, dr = r - cr; uint32_t now = millis();
  if (crOk && dt && dr && dr < 20) { int v = (int)(dr * 61440.f / dt + .5f); if (v < 220) slot[1].val = v; crAt = now; } else if (now - crAt > 2500) slot[1].val = 0;
  cr = r; ct = t; crOk = true; slot[1].at = now;
}
struct CliCb : NimBLEClientCallbacks { void onDisconnect(NimBLEClient* c, int) override { for (auto& s : slot) if (s.c == c) s.on = false; if (slot[1].c == c) crOk = false; } } cliCb;
static NimBLEAddress* target[2]; static std::mutex tm_;
struct ScanCb : NimBLEScanCallbacks {
  void onResult(const NimBLEAdvertisedDevice* d) override {
    bool h = d->isAdvertisingService(NimBLEUUID((uint16_t)0x180D)), c = d->isAdvertisingService(NimBLEUUID((uint16_t)0x1816)); std::string w[2]; { std::lock_guard<std::mutex> l(mx); w[0] = slot[0].want; w[1] = slot[1].want; }
    for (int i = 0; i < 2; i++) if (!slot[i].on && match(w[i], d)) { std::lock_guard<std::mutex> l(tm_); if (!target[i]) target[i] = new NimBLEAddress(d->getAddress()); }
    if (scan && (h || c)) { std::lock_guard<std::mutex> l(mx); std::string n = d->getName(); for (char& ch : n) if (ch == '|' || (uint8_t)ch < 32) ch = ' '; seen.push_back({d->getAddress().toString() + "|" + std::to_string(d->getAddress().getType()) + "|" + n, n, h, c, d->getRSSI()}); }
  }
} scanCb;
static bool connectSlot(int i, const NimBLEAddress& a) {
  auto& s = slot[i]; if (!s.c) { s.c = NimBLEDevice::createClient(); if (!s.c) return false; s.c->setClientCallbacks(&cliCb, false); s.c->setConnectTimeout(6000); }
  if (!s.c->connect(a)) return false;
  auto v = s.c->getService(NimBLEUUID((uint16_t)(i ? 0x1816 : 0x180D))); auto c = v ? v->getCharacteristic(NimBLEUUID((uint16_t)(i ? 0x2A5B : 0x2A37))) : nullptr;
  if (!c || !c->subscribe(true, i ? onCad : onHr)) { s.c->disconnect(); return false; }
  s.at = millis(); s.on = true; return true;
}
static volatile bool quit = false, quitOk = false;
static void sensors(void*) {
  auto sc = NimBLEDevice::getScan(); sc->setScanCallbacks(&scanCb, true); sc->setMaxResults(0); uint32_t next = 0;
  while (!quit) {
    vTaskDelay(pdMS_TO_TICKS(200)); std::string w[2]; { std::lock_guard<std::mutex> l(mx); w[0] = slot[0].want; w[1] = slot[1].want; } bool need = false;
    for (int i = 0; i < 2; i++) { if (w[i].empty() && slot[i].on) slot[i].c->disconnect(); if (!w[i].empty() && !slot[i].on) need = true; }
    if (scan && !sc->isScanning()) { sc->setActiveScan(true); sc->setInterval(100); sc->setWindow(60); sc->start(0, false, true); }
    else if (!scan && need && !sc->isScanning() && millis() > next) { sc->setActiveScan(true); sc->setInterval(160); sc->setWindow(48); sc->start(4000, false, true); next = millis() + 20000; }
    for (int i = 0; i < 2; i++) { NimBLEAddress* a; { std::lock_guard<std::mutex> l(tm_); a = target[i]; target[i] = nullptr; } if (!a) continue; if (!slot[i].on && !w[i].empty()) { sc->stop(); connectSlot(i, *a); if (scan) next = 0; } delete a; }
  }
  sc->stop(); for (auto& s : slot) if (s.on) s.c->disconnect(); quitOk = true; vTaskDelete(nullptr);
}
int tetno() { return slot[0].on && millis() - slot[0].at < 6000 ? slot[0].val : 0; }
int kadencja() { return slot[1].on && millis() - slot[1].at < 6000 ? slot[1].val : -1; }
void czujniki(const std::string& h, const std::string& c) {
  std::lock_guard<std::mutex> l(mx); const std::string* n[2] = {&h, &c};
  for (int i = 0; i < 2; i++) if (slot[i].want != *n[i]) { if (slot[i].on) slot[i].c->disconnect(); slot[i].want = *n[i]; }
}
void szukaj(bool on) { if (!on && scan) { scan = false; NimBLEDevice::getScan()->stop(); } scan = on; }
void zapomnij() { if (conn != 0xffff) srv->disconnect(conn); NimBLEDevice::deleteAllBonds(); }
// ---------- calosc ----------
void start(bm::App& a) {
  app = &a; constexpr size_t N = 32768; static StaticMessageBuffer_t st; mb = xMessageBufferCreateStatic(N, (uint8_t*)heap_caps_malloc(N + 1, MALLOC_CAP_8BIT | MALLOC_CAP_SPIRAM), &st);
  NimBLEDevice::init("Wattever"); NimBLEDevice::setMTU(517); NimBLEDevice::setPower(6);
  NimBLEDevice::setSecurityAuth(true, true, true); NimBLEDevice::setSecurityIOCap(BLE_HS_IO_DISPLAY_ONLY);
  srv = NimBLEDevice::createServer(); srv->setCallbacks(&srvCb, false); srv->advertiseOnDisconnect(false); auto s = srv->createService(SVC);
  auto rx = s->createCharacteristic(RX, NIMBLE_PROPERTY::WRITE | NIMBLE_PROPERTY::WRITE_NR | NIMBLE_PROPERTY::WRITE_ENC | NIMBLE_PROPERTY::WRITE_AUTHEN, 512); rx->setCallbacks(&rxCb);
  tx = s->createCharacteristic(TX, NIMBLE_PROPERTY::NOTIFY | NIMBLE_PROPERTY::READ | NIMBLE_PROPERTY::READ_ENC | NIMBLE_PROPERTY::READ_AUTHEN, 512);
  s->start(); auto ad = NimBLEDevice::getAdvertising(); ad->addServiceUUID(SVC); ad->setName("Wattever"); ad->enableScanResponse(true); ad->setMinInterval(320); ad->setMaxInterval(480); ad->start();
  slot[0].hr = true; slot[1].hr = false; xTaskCreatePinnedToCore(sensors, "czujniki", 6144, nullptr, 1, nullptr, 0);
}
void petla() {
  if (passEv) { passEv = false; app->passkey(pass); }
  if (linkEv) { linkEv = false; bool up = conn != 0xffff && authed; if (!up) xMessageBufferReset(mb); app->phone(up, mtu - 3); }
  // Parametry lacza dopiero po zaszyfrowaniu. Wyslane od razu po polaczeniu zderzaja sie z szyfrowaniem zapamietanego telefonu: modul Bluetooth przestaje odpowiadac i zrywa polaczenie.
  if (parAt && conn != 0xffff && authed && millis() - parAt > 1500) { parAt = 0; srv->updateConnParams(conn, 12, 24, 0, 400); srv->setDataLen(conn, 251); }
  static uint8_t b[600]; size_t n; for (int i = 0; i < 40 && (n = xMessageBufferReceive(mb, b, sizeof b, 0)) > 0; i++) app->receive(b, n);
  app->hrOn = slot[0].on; app->cadOn = slot[1].on;
  { std::lock_guard<std::mutex> l(mx); for (auto& s : seen) app->found(s); seen.clear(); }
  if (conn == 0xffff && millis() - advAt > 2000) { advAt = millis(); auto ad = NimBLEDevice::getAdvertising(); if (!ad->isAdvertising()) ad->start(); }
}
void stop() { quit = true; for (int i = 0; !quitOk && i < 100; i++) delay(50); if (conn != 0xffff) srv->disconnect(conn); delay(100); NimBLEDevice::deinit(false); }
}
