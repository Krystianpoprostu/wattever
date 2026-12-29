#include "screen.h"
#include "pins.h"
#include <Arduino.h>
#include <GxEPD2_BW.h>
#include <SPI.h>
#include <atomic>
namespace ekran {
static GxEPD2_397_GDEM0397T81 epd(EPD_CS, EPD_DC, EPD_RST, EPD_BUSY);
static uint8_t *buf, *byl; static std::atomic<bool> busy_{false}; static volatile bool full_, czysto_; static SemaphoreHandle_t go_; static int part_ = 0;
static constexpr int LIMIT = 180;    // tyle szybkich odswiezen, potem jedno pelne (usuwa cienie)
static constexpr int CIENIE = 60;    // po tylu szybkich odswiezeniach czysci ekran, gdy obraz przestal sie zmieniac
static constexpr int SPOKOJ = 4000;  // ms bez zmian, po ktorych panel traci zasilanie: obraz zostaje, a czern nie blaknie
static bool zajmij() { bool f = false; return busy_.compare_exchange_strong(f, true); }
// dokladnie: dluzsze (ok. 4 s) czyszczenie dobrane do prawdziwej temperatury; skrocone zostawia slady poprzedniego obrazu
static void pelne(bool dokladnie) {
  epd.selectFastFullUpdate(!dokladnie); epd.writeImageForFullRefresh(buf, 0, 0, 800, 480); epd.refresh(false); epd.writeImageAgain(buf, 0, 0, 800, 480); part_ = 0;
}
static void task(void*) {
  bool wlaczony = false, pierwszy = true; epd.init(0, true, 10, false); epd.selectFastFullUpdate(false);
  for (;;) {
    if (xSemaphoreTake(go_, wlaczony ? pdMS_TO_TICKS(SPOKOJ) : portMAX_DELAY) != pdTRUE) {
      if (!zajmij()) continue;  // wlasnie przyszedl nowy obraz
      if (part_ >= CIENIE) pelne(true);
      epd.powerOff(); wlaczony = false; busy_ = false; continue;
    }
    if (full_ || pierwszy || part_ >= LIMIT) { pelne(czysto_ || pierwszy); pierwszy = false; }
    else { epd.writeImage(buf, 0, 0, 800, 480); epd.refresh(true); epd.writeImageAgain(buf, 0, 0, 800, 480); part_++; }
    wlaczony = true; busy_ = false;
  }
}
void start() {
  buf = (uint8_t*)heap_caps_malloc(48000, MALLOC_CAP_8BIT | MALLOC_CAP_SPIRAM); byl = (uint8_t*)heap_caps_malloc(48000, MALLOC_CAP_8BIT | MALLOC_CAP_SPIRAM); if (byl) memset(byl, 0x55, 48000); go_ = xSemaphoreCreateBinary();
  epd.setBusyCallback([](const void*) { vTaskDelay(pdMS_TO_TICKS(5)); });
  xTaskCreatePinnedToCore(task, "ekran", 6144, nullptr, 2, nullptr, 0);
}
bool wolny() { return !busy_; }
bool pokaz(const uint8_t* fb, bool pelne, bool czysto) {
  if (!buf || !byl) return true;
  if (!zajmij()) return false;
  memset(buf, 0xFF, 48000);  // panel: 1 = bialy, 800x480, obrocony o 90 stopni
  for (int y = 0; y < 800; y++) {
    int nx = OBROT_180 ? y : 799 - y; uint8_t m = ~(128 >> (nx & 7)); nx >>= 3; const uint8_t* r = fb + y * 60;
    for (int i = 0; i < 60; i++) { uint8_t b = r[i]; if (!b) continue; for (int k = 0; k < 8; k++) if (b & (128 >> k)) { int x = i * 8 + k; buf[(OBROT_180 ? 479 - x : x) * 100 + nx] &= m; } }
  }
  if (!pelne && !memcmp(buf, byl, 48000)) { busy_ = false; return true; }  // nic sie nie zmienilo: nie ruszaj ekranu
  memcpy(byl, buf, 48000); full_ = pelne; czysto_ = czysto; xSemaphoreGive(go_); return true;
}
void uspij() { for (int i = 0; !zajmij() && i < 1200; i++) delay(10); epd.hibernate(); }
}
