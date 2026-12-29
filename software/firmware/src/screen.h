#pragma once
#include <cstdint>
namespace ekran {
void start();
bool wolny();                              // mozna podac kolejny obraz
bool pokaz(const uint8_t* fb, bool pelne, bool czysto = false);  // 480x800, 1 = czarny; rysuje w tle; czysto: dokladne czyszczenie; false: ekran zajety, sprobuj ponownie
void uspij();                              // czeka na koniec i usypia panel
}
