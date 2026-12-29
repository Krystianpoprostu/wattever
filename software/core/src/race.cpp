#include "race.h"
namespace bm {
// BMG1: f32 dlugosc trasy, u32 liczba, f32 czasy
void Race::begin(const std::string& p, float len) {
  off(); if (len < 1000) return;
  path_ = p; len_ = len; bad_ = false; rec_.assign(need() + 1, 0);
  std::string b; float l; uint32_t n; if (!exists(p) || !readAll(p, b, 400000) || b.size() < 12 || memcmp(b.data(), "BMG1", 4)) return;
  memcpy(&l, &b[4], 4); memcpy(&n, &b[8], 4);
  if (n != rec_.size() || fabsf(l - len) > 20 || b.size() != 12 + 4 * (size_t)n) return;  // trasa sie zmienila
  best_.resize(n); memcpy(best_.data(), &b[12], 4 * n);
}
void Race::step(float pos, bool on, float mov) {
  if (bad_ || !on) return;
  int k = (int)(pos / STEP), top = (int)rec_.size() - 1;
  if (last_ < 0) { if (pos >= MARK * STEP) { bad_ = true; return; } last_ = k; }
  else if (k - last_ > 10) { bad_ = true; return; }  // skrot
  while (last_ < k && last_ < top) { last_++; float x = last_ * STEP, d = pos - pp_, t = d > 0 ? pm_ + (mov - pm_) * clampv((x - pp_) / d, 0.f, 1.f) : mov; rec_[last_] = last_ > MARK ? t - rec_[MARK] : t; }
  pp_ = pos; pm_ = mov;
  if (live()) { float q = clampv(pos / STEP, (float)MARK, (float)top); int i = (int)q; float a = i == MARK ? 0 : best_[i], b = i < top ? best_[i + 1] : a; delta_ = mov - rec_[MARK] - (a + (b - a) * (q - i)); if (last_ >= top) delta_ = rec_[top] - best_[top]; }
}
bool Race::finish(float& gain) {
  gain = 0; int top = (int)rec_.size() - 1; if (bad_ || last_ < top) return false;
  bad_ = true; if (!best_.empty()) { gain = best_[top] - rec_[top]; if (gain <= 0) return false; }
  std::string b = "BMG1"; uint32_t n = rec_.size(); b.append((char*)&len_, 4); b.append((char*)&n, 4); b.append((char*)rec_.data(), 4 * n); return writeAtomic(path_, b.data(), b.size());
}
}
