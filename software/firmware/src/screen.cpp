#include "screen.h"
#include "pins.h"
#include <Arduino.h>
#include <GxEPD2_BW.h>
#include <SPI.h>
namespace ekran {
static GxEPD2_397_GDEM0397T81 epd(EPD_CS, EPD_DC, EPD_RST, EPD_BUSY);
static uint8_t* buf; static volatile bool full_, busy_; static SemaphoreHandle_t go_; static int part_ = 0;
static constexpr int LIMIT = 180;  // tyle szybkich odswiezen, potem jedno pelne (usuwa cienie)
static void task(void*) {
  epd.init(0, true, 10, false);
  for (;;) {
    xSemaphoreTake(go_, portMAX_DELAY);
    if (full_ || part_ >= LIMIT) { epd.writeImageForFullRefresh(buf, 0, 0, 800, 480); epd.refresh(false); epd.writeImageAgain(buf, 0, 0, 800, 480); part_ = 0; }
    else { epd.writeImage(buf, 0, 0, 800, 480); epd.refresh(true); epd.writeImageAgain(buf, 0, 0, 800, 480); part_++; }
    busy_ = false;
  }
}
void start() {
  buf = (uint8_t*)heap_caps_malloc(48000, MALLOC_CAP_8BIT | MALLOC_CAP_SPIRAM); go_ = xSemaphoreCreateBinary();
  epd.setBusyCallback([](const void*) { vTaskDelay(pdMS_TO_TICKS(5)); });
  xTaskCreatePinnedToCore(task, "ekran", 6144, nullptr, 2, nullptr, 0);
}
bool wolny() { return !busy_; }
void pokaz(const uint8_t* fb, bool pelne) {
  if (busy_ || !buf) return;
  memset(buf, 0xFF, 48000);  // panel: 1 = bialy, 800x480, obrocony o 90 stopni
  for (int y = 0; y < 800; y++) {
    int nx = OBROT_180 ? y : 799 - y; uint8_t m = ~(128 >> (nx & 7)); nx >>= 3; const uint8_t* r = fb + y * 60;
    for (int i = 0; i < 60; i++) { uint8_t b = r[i]; if (!b) continue; for (int k = 0; k < 8; k++) if (b & (128 >> k)) { int x = i * 8 + k; buf[(OBROT_180 ? 479 - x : x) * 100 + nx] &= m; } }
  }
  full_ = pelne; busy_ = true; xSemaphoreGive(go_);
}
void uspij() { for (int i = 0; busy_ && i < 1200; i++) delay(10); epd.hibernate(); }
}
