#pragma once
#include "ride.h"
namespace gps {
void start();
void czytaj();                       // wolac czesto
bool nowa();                         // przyszla kompletna sekunda danych
void wypelnij(bm::Sample& s);        // pozycja, predkosc, czas
void podpowiedz(uint32_t utc, double lat, double lon);
void uspij();
}
