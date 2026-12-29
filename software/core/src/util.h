#pragma once
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <string>
#include <vector>
namespace bm {
extern bool EN;  // jezyk: false = polski, true = angielski
inline const char* tr(const char* pl, const char* en) { return EN ? en : pl; }
constexpr double PI_ = 3.14159265358979323846;
constexpr float RAD = PI_ / 180, DEG = 180 / PI_;
constexpr double M_LAT = 111194.9;  // metry na stopien
inline float mLon(double lat) { return (float)(M_LAT * cos(lat * PI_ / 180)); }
inline float distM(double la1, double lo1, double la2, double lo2) {
  float y = (la2 - la1) * M_LAT, x = (lo2 - lo1) * mLon((la1 + la2) / 2);
  return sqrtf(x * x + y * y);
}
// azymut w radianach, 0 = polnoc, rosnie zgodnie z zegarem
inline float bearing(double la1, double lo1, double la2, double lo2) {
  return atan2f((lo2 - lo1) * mLon(la1), (la2 - la1) * M_LAT);
}
inline float wrapPi(float a) { while (a > PI_) a -= 2 * PI_; while (a < -PI_) a += 2 * PI_; return a; }
template <class T> T clampv(T v, T a, T b) { return v < a ? a : v > b ? b : v; }
uint32_t crc32(const void* d, size_t n, uint32_t crc = 0);
struct Civil { int y, mo, d, h, mi, s; };
Civil civil(uint32_t t);
uint32_t fromCivil(int y, int mo, int d, int h, int mi, int s);
int euOffsetMin(uint32_t utc);  // czas srodkowoeuropejski: 60 albo 120 minut
uint32_t sunset(uint32_t utc, double lat, double lon, bool rise = false);  // zachod (albo wschod) dnia lokalnego, 0 = brak
struct FileH {  // zamyka sie sam
  FILE* f;
  FileH(const std::string& p, const char* m) : f(fopen(p.c_str(), m)) {}
  ~FileH() { if (f) fclose(f); }
  FileH(const FileH&) = delete;
  operator FILE*() const { return f; }
};
bool writeAtomic(const std::string& path, const void* d, size_t n);
bool readAll(const std::string& path, std::string& out, size_t max = 1 << 20);
void ensureDir(const std::string& p);
bool exists(const std::string& p);
}
