#pragma once
// Zgodne z "docs/Assembly guide.pdf" i hardware_test/
constexpr int EPD_RST = 1, EPD_CS = 2, EPD_BUSY = 3, EPD_DC = 4;
constexpr int PIN_SCK = 7, PIN_MISO = 8, PIN_MOSI = 9, SD_CS = 41;
constexpr int PIN_SDA = 5, PIN_SCL = 6, GPS_RX = 44, GPS_TX = 43, BAT_ADC = 10;
constexpr int BTN[3] = {13, 12, 11};  // lewy, srodkowy, prawy
constexpr bool OBROT_180 = true;      // tasma ekranu wychodzi na dole, od strony przyciskow
