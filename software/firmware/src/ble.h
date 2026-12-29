#pragma once
#include "app.h"
namespace ble {
void start(bm::App& app);
void petla();                                  // z glownej petli: zdarzenia i dane trafiaja do rdzenia tylko stad
bool wyslij(const uint8_t* d, size_t n);
void szukaj(bool on);
void czujniki(const std::string& hr, const std::string& cad);
void zapomnij();
void stop();
int tetno();       // 0 = brak
int kadencja();    // -1 = brak
}
