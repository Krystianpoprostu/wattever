#include "fit.h"
#include <unistd.h>
namespace bm {
static constexpr uint32_t EPOCH = 631065600;  // 1989-12-31
static uint16_t crc16(uint16_t c, uint8_t b) {
  static const uint16_t T[16] = {0, 0xCC01, 0xD801, 0x1400, 0xF001, 0x3C00, 0x2800, 0xE401, 0xA001, 0x6C00, 0x7800, 0xB401, 0x5000, 0x9C01, 0x8801, 0x4400};
  uint16_t t = T[c & 15]; c = (c >> 4) & 0xFFF; c = c ^ t ^ T[b & 15]; t = T[c & 15]; c = (c >> 4) & 0xFFF; return c ^ t ^ T[b >> 4];
}
static int32_t semi(double d) { return (int32_t)llround(d * (2147483648.0 / 180)); }
static int32_t semi7(int32_t d) { return d == 0x7fffffff ? d : semi(d * 1e-7); }
static uint32_t ft(uint32_t utc) { return utc > EPOCH ? utc - EPOCH : 0; }
enum { E = 0, S8 = 1, U8 = 2, U16 = 0x84, S16 = 0x83, U32 = 0x86, S32 = 0x85, U32Z = 0x8C };
struct Def { uint8_t local; uint16_t global; std::vector<uint8_t> f; };
static const Def DEFS[] = {
    {0, 0, {0, 1, E, 1, 2, U16, 2, 2, U16, 3, 4, U32Z, 4, 4, U32}},
    {1, 21, {253, 4, U32, 0, 1, E, 1, 1, E}},
    {2, 20, {253, 4, U32, 0, 4, S32, 1, 4, S32, 78, 4, U32, 5, 4, U32, 73, 4, U32, 3, 1, U8, 4, 1, U8, 13, 1, S8, 9, 2, S16}},
    {3, 19, {253, 4, U32, 2, 4, U32, 3, 4, S32, 4, 4, S32, 5, 4, S32, 6, 4, S32, 7, 4, U32, 8, 4, U32, 9, 4, U32, 11, 2, U16, 13, 2, U16, 14, 2, U16, 21, 2, U16, 22, 2, U16, 254, 2, U16, 0, 1, E, 1, 1, E, 15, 1, U8, 16, 1, U8, 17, 1, U8, 18, 1, U8, 24, 1, E, 25, 1, E}},
    {4, 18, {253, 4, U32, 2, 4, U32, 3, 4, S32, 4, 4, S32, 7, 4, U32, 8, 4, U32, 9, 4, U32, 11, 2, U16, 14, 2, U16, 15, 2, U16, 22, 2, U16, 23, 2, U16, 254, 2, U16, 25, 2, U16, 26, 2, U16, 0, 1, E, 1, 1, E, 5, 1, E, 6, 1, E, 16, 1, U8, 17, 1, U8, 18, 1, U8, 19, 1, U8, 28, 1, E}},
    {5, 34, {253, 4, U32, 0, 4, U32, 5, 4, U32, 1, 2, U16, 2, 1, E, 3, 1, E, 4, 1, E}}};
static int recSize(int local) { int n = 1; for (size_t i = 1; i < DEFS[local].f.size(); i += 3) n += DEFS[local].f[i]; return n; }
void FitWriter::w(const void* p, size_t n) { if (!f_ || err_) return; if (fwrite(p, 1, n, f_) != n) err_ = true; n_ += n; }
bool FitWriter::begin(const std::string& path, uint32_t utc, uint32_t serial) {
  if (f_) fclose(f_);
  path_ = path; err_ = false; n_ = 0; f_ = fopen(path.c_str(), "wb+"); if (!f_) return false;
  uint8_t h[14] = {14, 0x20, 0x54, 0x08, 0, 0, 0, 0, '.', 'F', 'I', 'T', 0, 0}; w(h, 14);
  for (auto& d : DEFS) { u8(0x40 | d.local); u8(0); u8(0); u16(d.global); u8(d.f.size() / 3); w(d.f.data(), d.f.size()); }
  u8(0); u8(4); u16(255); u16(1); u32(serial ? serial : 1); u32(ft(utc));
  sync(); return !err_;
}
bool FitWriter::resume(const std::string& path, uint32_t bytes) {
  if (f_) { fclose(f_); f_ = nullptr; }
  path_ = path; err_ = false; n_ = 0; std::string t = path + ".tmp";
  {
    FileH a(path, "rb"); FileH b(t, "wb"); if (!a || !b) return false;
    uint8_t buf[1024]; uint32_t left = bytes;
    while (left) { size_t k = fread(buf, 1, left < sizeof buf ? left : sizeof buf, a); if (!k || fwrite(buf, 1, k, b) != k) return false; left -= k; }
  }
  remove(path.c_str()); if (rename(t.c_str(), path.c_str())) return false;
  f_ = fopen(path.c_str(), "rb+"); if (!f_) return false;
  fseek(f_, 0, SEEK_END); n_ = bytes; return true;
}
uint32_t FitWriter::sync() { if (!f_) return 0; if (fflush(f_)) err_ = true; fsync(fileno(f_)); return n_; }
void FitWriter::event(uint32_t utc, bool start) { u8(1); u32(ft(utc)); u8(0); u8(start ? 0 : 4); }
void FitWriter::record(const Ride& r) {
  if (!r.st.lastUtc) return;
  auto& s = r.s; bool p = s.fix;
  u8(2); u32(ft(r.st.lastUtc)); u32(p ? semi(s.lat) : 0x7fffffff); u32(p ? semi(s.lon) : 0x7fffffff);
  u32(r.al.valid ? (uint32_t)((r.al.alt + 500) * 5 + .5f) : 0xffffffff); u32((uint32_t)(r.st.tot.dist * 100)); u32(p ? (uint32_t)(r.speed * 1000) : 0xffffffff);
  u8(s.hr > 0 && s.hr < 255 ? s.hr : 255); u8(s.cad >= 0 && s.cad < 255 ? s.cad : 255); u8(std::isnan(s.temp) ? 127 : (uint8_t)(int8_t)lroundf(s.temp)); u16((uint16_t)(int16_t)lroundf(r.al.grade * 100));
}
static uint16_t c16(float v) { return v < 0 ? 0 : v > 65534 ? 65534 : (uint16_t)lroundf(v); }
static uint8_t av(uint32_t s, uint32_t n) { return n ? s / n : 255; }
void FitWriter::lap(const Lap& l, uint32_t end, int idx, int trig, double la, double lo) {
  u8(3); u32(ft(end)); u32(ft(l.start)); u32(semi7(l.la0)); u32(semi7(l.lo0)); u32(la || lo ? semi(la) : 0x7fffffff); u32(la || lo ? semi(lo) : 0x7fffffff);
  u32(l.elapsed * 1000); u32(l.moving * 1000); u32(l.dist * 100); u16(c16(l.kj * 1.05f)); u16(c16(l.moving > 0 ? l.dist / l.moving * 1000 : 0)); u16(c16(l.mx * 1000)); u16(c16(l.asc)); u16(c16(l.desc)); u16(idx);
  u8(9); u8(1); u8(av(l.hrs, l.hrn)); u8(l.hrn ? l.hrMax : 255); u8(av(l.cads, l.cadn)); u8(l.cadn ? l.cadMax : 255); u8(trig); u8(2);
}
bool FitWriter::finish(const RideState& st, uint32_t off) {
  if (!f_) return false;
  auto& l = st.tot; uint32_t t = ft(st.lastUtc);
  u8(4); u32(t); u32(ft(l.start)); u32(semi7(l.la0)); u32(semi7(l.lo0)); u32(l.elapsed * 1000); u32(l.moving * 1000); u32(l.dist * 100); u16(c16(l.kj * 1.05f)); u16(c16(l.moving > 0 ? l.dist / l.moving * 1000 : 0)); u16(c16(l.mx * 1000)); u16(c16(l.asc)); u16(c16(l.desc)); u16(0); u16(0); u16(st.nlaps);
  u8(8); u8(1); u8(2); u8(0); u8(av(l.hrs, l.hrn)); u8(l.hrn ? l.hrMax : 255); u8(av(l.cads, l.cadn)); u8(l.cadn ? l.cadMax : 255); u8(0);
  u8(5); u32(t); u32(l.moving * 1000); u32(t + off); u16(1); u8(0); u8(26); u8(1);
  uint8_t h[14] = {14, 0x20, 0x54, 0x08, 0, 0, 0, 0, '.', 'F', 'I', 'T', 0, 0}; uint32_t body = n_ - 14; memcpy(h + 4, &body, 4);
  uint16_t c = 0; for (int i = 0; i < 12; i++) c = crc16(c, h[i]); memcpy(h + 12, &c, 2);
  if (fflush(f_)) err_ = true;
  fseek(f_, 0, SEEK_SET); if (fwrite(h, 1, 14, f_) != 14) err_ = true; fflush(f_);
  fseek(f_, 0, SEEK_SET); c = 0; uint8_t b[1024]; size_t k, got = 0;
  while ((k = fread(b, 1, sizeof b, f_)) > 0) { for (size_t i = 0; i < k; i++) c = crc16(c, b[i]); got += k; }
  if (got != n_) err_ = true;
  fseek(f_, 0, SEEK_END); if (fwrite(&c, 1, 2, f_) != 2) err_ = true;
  if (fflush(f_)) err_ = true; fsync(fileno(f_)); fclose(f_); f_ = nullptr; return !err_;
}
void FitWriter::points(const std::string& path, uint32_t bytes, const std::function<void(double, double)>& cb) {
  FileH f(path, "rb"); if (!f) return;
  uint32_t pos = 14; for (auto& d : DEFS) pos += 6 + d.f.size();
  fseek(f, pos, SEEK_SET); uint8_t b[128];
  while (pos < bytes) {
    int l = fgetc(f); if (l < 0 || l > 5) return; int n = recSize(l) - 1; if (fread(b, 1, n, f) != (size_t)n) return; pos += n + 1;
    if (l == 2) { int32_t la, lo; memcpy(&la, b + 4, 4); memcpy(&lo, b + 8, 4); if (la != 0x7fffffff) cb(la * (180 / 2147483648.0), lo * (180 / 2147483648.0)); }
  }
}
}
