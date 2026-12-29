#pragma once
#include <cstdint>
namespace ekran {
void start();
bool wolny();                              // mozna podac kolejny obraz
void pokaz(const uint8_t* fb, bool pelne);  // 480x800, 1 = czarny; rysuje w tle
void uspij();                              // czeka na koniec i usypia panel
}
