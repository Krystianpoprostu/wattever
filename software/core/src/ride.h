#pragma once
#include "util.h"
#include <new>
namespace bm {
struct Sample {  // dane wejsciowe, raz na sekunde
  bool fix = false;
  double lat = 0, lon = 0;
  float speed = 0, course = 0, altGps = 0, hdop = 99;  // m/s, stopnie, m
  int sats = 0;
  uint32_t utc = 0;           // 0 = nieznany
  float press = 0, temp = NAN;  // hPa (0 = brak barometru), C
  int hr = 0, cad = -1;       // 0 / -1 = brak czujnika
  int batt = -1;
};
struct Lap { float dist = 0, moving = 0, elapsed = 0, asc = 0, desc = 0, mx = 0, kj = 0; uint32_t start = 0, hrs = 0, hrn = 0, cads = 0, cadn = 0; int hrMax = 0, cadMax = 0; int32_t la0 = 0x7fffffff, lo0 = 0x7fffffff; };
constexpr int MAX_LAPS = 200;
constexpr uint32_t STA_MAGIC = 0x424D5234;
struct RideState {  // POD: zapisywany w calosci jako punkt kontrolny
  uint32_t magic = STA_MAGIC, size = sizeof(RideState), started = 0, running = 0, startUtc = 0, lastUtc = 0;
  Lap tot, cur, laps[MAX_LAPS];
  int nlaps = 0;
  double la0 = 0, lo0 = 0;  // start
  uint32_t fitBytes = 0, records = 0, zone[5] = {0, 0, 0, 0, 0};  // sekundy w strefach tetna
  void reset() { new (this) RideState(); }  // ok. 15 KB: bez kopii na stosie
};
class Altimeter {  // barometr dostrajany powoli do GPS; przewyzszenia licza sie tylko z barometru
 public:
  float alt = 0, grade = 0, vam = 0; bool valid = false;
  float dAsc = 0, dDesc = 0;  // przyrost w ostatnim kroku
  void step(const Sample& s, float dist, bool moving);
  void hold() { ref_ = NAN; }
 private:
  float base_ = NAN, off_ = 0, w_ = 0, ref_ = NAN, gps_ = NAN; bool baro_ = false;
  struct P { float d, a; } h_[64]; int n_ = 0; float v_[61]; int vn_ = 0;
};
class Ride {
 public:
  RideState st; Altimeter al; Sample s;
  float speed = 0, power = 0, heading = 0;  // m/s, W, rad
  bool autoPaused = false;
  int hrMax = 190; int zoneOf(int hr) const { int p = hr * 100 / hrMax; return hr <= 0 ? 0 : p < 60 ? 1 : p < 70 ? 2 : p < 80 ? 3 : p < 90 ? 4 : 5; }
  float totalKg = 89; bool useAutopause = true; int lapKm = 0;
  bool lapDone = false, pauseEdge = false;  // zdarzenia ostatniego kroku
  void start(uint32_t utc); void resume(); void pause();
  void step(const Sample& in);
  bool lap();
  float avg() const { return st.tot.moving > 0 ? st.tot.dist / st.tot.moving : 0; }
  float kcal() const { return st.tot.kj * 1.05f; }  // sprawnosc miesni ok. 23%
  double lat() const { return la_; } double lon() const { return lo_; }
  bool hasPos() const { return has_; }
 private:
  double la_ = 0, lo_ = 0; bool has_ = false; int slow_ = 0, gap_ = 0; float pv_ = 0; float hd_ = 0; double hla_ = 0, hlo_ = 0;
};
}
