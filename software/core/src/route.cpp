#include "route.h"
#include <algorithm>
namespace bm {
// BMR1: magic, u32 punkty, u16 wskazowki, u8 dl. nazwy, nazwa, f32 dlugosc; punkty i32 lat, i32 lon (1e-7), i16 wysokosc*5 (0x7fff = brak); wskazowki u32 punkt, i8 kat/2, u8 dl., nazwa
template <class T> static bool rd(FILE* f, T& v) { return fread(&v, sizeof v, 1, f) == 1; }
static bool str(FILE* f, std::string& s) { uint8_t n; if (!rd(f, n)) return false; s.resize(n); return !n || fread(&s[0], 1, n, f) == n; }
static bool head(FILE* f, uint32_t& n, uint16_t& c, std::string& nm, float& len) { char m[4]; return fread(m, 1, 4, f) == 4 && !memcmp(m, "BMR1", 4) && rd(f, n) && rd(f, c) && str(f, nm) && rd(f, len) && n >= 2 && n <= 60000 && c <= 4000; }
bool Route::info(const std::string& p, std::string& name, float& len) { FileH f(p, "rb"); uint32_t n; uint16_t c; return f && head(f, n, c, name, len); }
bool Route::load(const std::string& p) {
  clear(); FileH f(p, "rb"); uint32_t n; uint16_t nc; float L;
  if (!f || !head(f, n, nc, name, L)) return false;
  std::vector<float> e; la.reserve(n); lo.reserve(n); d.reserve(n); e.reserve(n); hasEle = true;
  for (uint32_t i = 0; i < n; i++) {
    int32_t a, b; int16_t h; if (!rd(f, a) || !rd(f, b) || !rd(f, h)) { clear(); return false; }
    if (h == 0x7fff) hasEle = false;
    d.push_back(i ? d.back() + distM(la.back() * 1e-7, lo.back() * 1e-7, a * 1e-7, b * 1e-7) : 0); la.push_back(a); lo.push_back(b); e.push_back(h / 5.f);
  }
  for (int i = 0; i < nc; i++) { uint32_t k; int8_t t; std::string s; if (!rd(f, k) || !rd(f, t) || !str(f, s) || k >= n) { clear(); return false; } cues.push_back({d[k], t, s}); }
  if (!hasEle) return true;
  int m = (int)(len() / 20) + 2; std::vector<float> raw(m); size_t j = 0;
  for (int i = 0; i < m; i++) { float x = std::min(i * 20.f, len()); while (j + 2 < d.size() && d[j + 1] < x) j++; float q = d[j + 1] - d[j]; raw[i] = e[j] + (e[j + 1] - e[j]) * (q > 0 ? clampv((x - d[j]) / q, 0.f, 1.f) : 0); }
  el_.resize(m); for (int i = 0; i < m; i++) { float s = 0; int c = 0; for (int k = std::max(0, i - 4); k <= std::min(m - 1, i + 4); k++) s += raw[k], c++; el_[i] = s / c; }
  asc_.resize(m); float lo_ = el_[0], hi = el_[0], a = 0;
  for (int i = 0; i < m; i++) { float v = el_[i]; if (v > hi) { if (v - lo_ > 2) { a += v - std::max(hi, lo_); hi = v; } } else if (hi - v > 2) lo_ = hi = v; asc_[i] = a; }
  climbs_(); return true;
}
void Route::back(const std::vector<int32_t>& t) {
  clear(); if (t.size() < 4) return;
  for (size_t i = t.size(); i >= 2; i -= 2) { int32_t a = t[i - 2], b = t[i - 1]; float q = d.empty() ? 0 : distM(la.back() * 1e-7, lo.back() * 1e-7, a * 1e-7, b * 1e-7); if (!d.empty() && q < 1) continue; d.push_back(d.empty() ? 0 : d.back() + q); la.push_back(a); lo.push_back(b); }
  if (d.size() < 2) { clear(); return; }
  auto brg = [&](float x, float y) { double a, b, c, e; at(x, a, b); at(y, c, e); return bearing(a, b, c, e); };
  for (size_t i = 1; i + 1 < d.size(); i++) {  // skrety tylko z ksztaltu sladu
    float x = d[i]; if (x < 40 || len() - x < 40) continue;
    int turn = (int)lroundf(wrapPi(brg(x + 8, x + 34) - brg(x - 34, x - 8)) * DEG); if (abs(turn) < 50) continue;
    if (!cues.empty() && x - cues.back().d < 60) { if (abs(turn) / 2 > abs(cues.back().turn)) cues.back() = {x, (int8_t)(turn / 2), ""}; } else cues.push_back({x, (int8_t)(turn / 2), ""});
  }
  on = everOn = true; off = 0;
}
void Route::plan(const std::vector<int32_t>& a, const std::vector<int32_t>& b) { clear(); la = a; lo = b; for (size_t i = 0; i < la.size(); i++) d.push_back(i ? d.back() + distM(la[i - 1] * 1e-7, lo[i - 1] * 1e-7, la[i] * 1e-7, lo[i] * 1e-7) : 0); }
float Route::ele(float x) const { if (el_.empty()) return 0; float q = clampv(x / 20, 0.f, (float)el_.size() - 1.001f); int i = (int)q; return el_[i] + (el_[i + 1] - el_[i]) * (q - i); }
float Route::ascLeft(float x) const { if (asc_.empty()) return 0; return asc_.back() - asc_[clampv((int)(x / 20), 0, (int)asc_.size() - 1)]; }
void Route::climbs_() {
  float s = -1, top = 0;
  for (float x = 0; x <= len(); x += 20) {
    float e = ele(x);
    if (s < 0) { if (ele(x + 200) - e > 5) s = top = x; continue; }
    if (e > ele(top)) top = x;
    if (ele(top) - e > 8 || x - top > 500 || x + 20 > len()) { float g = ele(top) - ele(s); if (g >= 22) climbs.push_back({s, top, g, g / (top - s) * 100}); x = std::max(top, s); s = -1; if (x + 20 > len()) break; }
  }
}
void Route::at(float x, double& a, double& b) const {
  size_t i = std::upper_bound(d.begin(), d.end(), x) - d.begin(); i = clampv(i, (size_t)1, d.size() - 1);
  float q = d[i] - d[i - 1], u = q > 0 ? clampv((x - d[i - 1]) / q, 0.f, 1.f) : 0;
  a = (la[i - 1] + (double)(la[i] - la[i - 1]) * u) * 1e-7; b = (lo[i - 1] + (double)(lo[i] - lo[i - 1]) * u) * 1e-7;
}
float Route::nearest(double a, double b, float hd, bool useHd, size_t i0, size_t i1, size_t& seg, float& dist) const {
  float kx = mLon(a), best = 1e9, bd = 1e9;
  for (size_t i = i0; i < i1 && i + 1 < d.size(); i++) {
    float x0 = (lo[i] * 1e-7 - b) * kx, y0 = (la[i] * 1e-7 - a) * M_LAT, x1 = (lo[i + 1] * 1e-7 - b) * kx, y1 = (la[i + 1] * 1e-7 - a) * M_LAT;
    float dx = x1 - x0, dy = y1 - y0, L = dx * dx + dy * dy, u = L > 0 ? clampv(-(x0 * dx + y0 * dy) / L, 0.f, 1.f) : 0, x = x0 + u * dx, y = y0 + u * dy, r = sqrtf(x * x + y * y);
    float cost = r + (useHd ? 25 * (1 - cosf(wrapPi(atan2f(dx, dy) - hd))) / 2 : 0);  // odcinek w przeciwna strone jest gorszy
    if (cost < best) { best = cost; bd = r; seg = i; dist = d[i] + sqrtf(L) * u; }
  }
  return bd;
}
void Route::follow(double a, double b, float hd, float speed) {
  if (!ok()) return;
  size_t s = seg_; float x = pos, r = 1e9; bool uh = speed > 1.5f;
  if (everOn) {  // okno: 60 m w tyl, 400 m w przod
    size_t i0 = std::lower_bound(d.begin(), d.end(), pos - 60) - d.begin(), i1 = std::upper_bound(d.begin(), d.end(), pos + 400) - d.begin(); if (i0) i0--;
    r = nearest(a, b, hd, uh, i0, i1 + 1, s, x);
  }
  if (r > 45) {
    lost_++;
    if (!everOn || lost_ >= 5) { size_t s2 = 0; float x2 = 0, r2 = nearest(a, b, hd, uh, 0, d.size(), s2, x2); lost_ = 1; if (r2 < 35 || !everOn) { r = r2; s = s2; x = x2; } else if (r2 < r) r = r2; }
  } else lost_ = 0;
  off = r; on = r < (on ? 45 : 35);
  if (on) { pos = x; seg_ = s; everOn = true; lost_ = 0; }
}
const Cue* Route::next() const { for (auto& c : cues) if (c.d > pos + 3) return &c; return nullptr; }
}
