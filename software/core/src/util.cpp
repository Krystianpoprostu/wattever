#include "util.h"
#include <sys/stat.h>
#include <unistd.h>
namespace bm {
bool EN = false;
uint32_t crc32(const void* d, size_t n, uint32_t crc) {
  static uint32_t t[256];
  if (!t[1]) for (uint32_t i = 0; i < 256; i++) { uint32_t c = i; for (int k = 0; k < 8; k++) c = c & 1 ? 0xEDB88320u ^ (c >> 1) : c >> 1; t[i] = c; }
  crc = ~crc;
  auto p = (const uint8_t*)d;
  while (n--) crc = t[(crc ^ *p++) & 255] ^ (crc >> 8);
  return ~crc;
}
static int64_t days(int y, int m, int d) {
  y -= m <= 2; int era = y / 400; unsigned yoe = y - era * 400, doy = (153 * (m + (m > 2 ? -3 : 9)) + 2) / 5 + d - 1;
  return era * 146097LL + yoe * 365 + yoe / 4 - yoe / 100 + doy - 719468;
}
uint32_t fromCivil(int y, int mo, int d, int h, int mi, int s) { return (uint32_t)(days(y, mo, d) * 86400 + h * 3600 + mi * 60 + s); }
Civil civil(uint32_t t) {
  int64_t z = t / 86400 + 719468; int era = z / 146097; unsigned doe = z - era * 146097;
  unsigned yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365, doy = doe - (365 * yoe + yoe / 4 - yoe / 100), mp = (5 * doy + 2) / 153;
  Civil c; c.d = doy - (153 * mp + 2) / 5 + 1; c.mo = mp < 10 ? mp + 3 : mp - 9; c.y = (int)yoe + era * 400 + (c.mo <= 2);
  uint32_t s = t % 86400; c.h = s / 3600; c.mi = s % 3600 / 60; c.s = s % 60; return c;
}
int euOffsetMin(uint32_t t) {
  auto lastSun = [](int y, int m) { int64_t d = days(y, m, 31); return (uint32_t)((d - (d + 4) % 7) * 86400 + 3600); };
  int y = civil(t).y;
  return t >= lastSun(y, 3) && t < lastSun(y, 10) ? 120 : 60;
}
uint32_t sunset(uint32_t utc, double lat, double lon, bool rise) {
  // algorytm NOAA w uproszczeniu, dokladnosc ok. 2 min
  double noon = floor((utc + lon * 240) / 86400.0) * 86400 + 43200 - lon * 240;
  double n = noon / 86400.0 - 10957.5, r = PI_ / 180;
  double M = fmod(357.5291 + 0.98560028 * n, 360) * r, C = 1.9148 * sin(M) + 0.02 * sin(2 * M);
  double L = fmod(M / r + C + 282.9372, 360) * r, dec = asin(sin(L) * sin(23.4397 * r));
  double eq = 0.0053 * sin(M) - 0.0069 * sin(2 * L);
  double c = (sin(-0.833 * r) - sin(lat * r) * sin(dec)) / (cos(lat * r) * cos(dec));
  if (c < -1 || c > 1) return 0;
  return (uint32_t)(noon + eq * 86400 + (rise ? -1 : 1) * acos(c) / (2 * PI_) * 86400);
}
bool writeAtomic(const std::string& path, const void* d, size_t n) {
  std::string t = path + ".tmp";
  { FileH f(t, "wb"); if (!f || fwrite(d, 1, n, f) != n || fflush(f)) return false; fsync(fileno(f)); }
  remove(path.c_str());  // FAT nie nadpisuje przy rename
  return rename(t.c_str(), path.c_str()) == 0;
}
bool readAll(const std::string& path, std::string& out, size_t max) {
  out.clear();
  std::string p = path;
  if (!exists(p)) p += ".tmp";  // zanik zasilania miedzy remove a rename
  FileH f(p, "rb"); if (!f) return false;
  char b[512]; size_t n;
  while ((n = fread(b, 1, sizeof b, f)) > 0) { out.append(b, n); if (out.size() > max) return false; }
  return true;
}
void ensureDir(const std::string& p) { mkdir(p.c_str(), 0777); }
bool exists(const std::string& p) { struct stat s; return stat(p.c_str(), &s) == 0; }
}
