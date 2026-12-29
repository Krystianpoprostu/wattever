#include "ride.h"
namespace bm {
void Altimeter::step(const Sample& s, float dist, bool moving) {
  dAsc = dDesc = 0;
  float a;
  if (s.press > 300) {
    float b = 44330.f * (1 - powf(s.press / 1013.25f, 0.190295f));
    if (std::isnan(base_) || fabsf(b - base_) > 60) { base_ = b; ref_ = NAN; n_ = vn_ = 0; }
    base_ += (b - base_) * .35f; baro_ = true;
    if (s.fix && s.hdop < 4) {  // szybkie zgranie na poczatku, potem stala czasowa ok. 15 min
      if (w_ < 900) w_++;
      off_ += (s.altGps - base_ - off_) / w_;
    }
    a = base_; alt = base_ + off_; valid = w_ > 0;
  } else {
    if (!s.fix) return;
    gps_ = std::isnan(gps_) ? s.altGps : gps_ + (s.altGps - gps_) * .12f; a = alt = gps_; valid = true;
  }
  float hy = baro_ ? 1.5f : 6;
  if (std::isnan(ref_)) ref_ = a;
  if (moving) { if (a - ref_ > hy) { dAsc = a - ref_; ref_ = a; } else if (ref_ - a > hy) { dDesc = ref_ - a; ref_ = a; } }
  else if (fabsf(a - ref_) < 3) ref_ = a;  // na postoju barometr plynie z pogoda
  if (moving) {
    if (!n_ || dist - h_[n_ - 1].d >= 2) { if (n_ == 64) { memmove(h_, h_ + 1, sizeof(P) * 63); n_--; } h_[n_++] = {dist, a}; }
    if (vn_ == 61) { memmove(v_, v_ + 1, sizeof(float) * 60); vn_--; } v_[vn_++] = a;
    vam = vn_ > 15 ? (v_[vn_ - 1] - v_[0]) * 3600 / (vn_ - 1) : 0;
    // nachylenie: regresja liniowa z ostatnich ok. 70 m
    float sx = 0, sy = 0, sxx = 0, sxy = 0; int k = 0;
    for (int i = n_ - 1; i >= 0 && (dist - h_[i].d < 70); i--, k++) { float x = h_[i].d - dist, y = h_[i].a - a; sx += x; sy += y; sxx += x * x; sxy += x * y; }
    float q = k * sxx - sx * sx;
    if (k >= 4 && q > 1 && dist - h_[n_ - k].d > 20) grade += (clampv((k * sxy - sx * sy) / q * 100, -40.f, 40.f) - grade) * .5f;
  } else { vam = 0; }
}
void Ride::start(uint32_t utc) {
  st.reset(); st.started = st.running = 1; st.startUtc = st.lastUtc = utc; st.cur.start = utc; st.tot.start = utc;
  if (has_) { st.la0 = la_; st.lo0 = lo_; st.tot.la0 = st.cur.la0 = (int32_t)(la_ * 1e7); st.tot.lo0 = st.cur.lo0 = (int32_t)(lo_ * 1e7); }
  autoPaused = false; slow_ = 0; al.hold();
}
void Ride::pause() { st.running = 0; power = 0; }
void Ride::resume() { st.running = 1; autoPaused = false; slow_ = 0; al.hold(); }
bool Ride::lap() {
  if (!st.started || st.nlaps >= MAX_LAPS || st.cur.elapsed < 1) return false;
  st.laps[st.nlaps++] = st.cur; st.cur = Lap(); st.cur.start = st.lastUtc;
  if (has_) { st.cur.la0 = (int32_t)(la_ * 1e7); st.cur.lo0 = (int32_t)(lo_ * 1e7); }
  return true;
}
void Ride::step(const Sample& in) {
  s = in; lapDone = pauseEdge = false;
  float prev = speed, d = 0, dt = 1;
  if (s.utc) { if (st.started && st.lastUtc && s.utc > st.lastUtc && s.utc - st.lastUtc < 30) dt = s.utc - st.lastUtc; else if (st.started && s.utc <= st.lastUtc) dt = 0; }
  if (s.fix) {
    speed = s.speed < .4f ? 0 : s.speed;
    if (has_ && gap_ > 2) { float g = distM(la_, lo_, s.lat, s.lon); if (g < 3000 && g > 20 && g / (gap_ + 1) < 25) d = g; else d = speed * dt; }
    else d = speed * dt;
    if (!has_ || distM(hla_, hlo_, s.lat, s.lon) > 6) {
      // kurs z GPS przy jezdzie, z przemieszczenia przy wolnym toczeniu
      heading = speed > 1.5f ? s.course * RAD : has_ ? bearing(hla_, hlo_, s.lat, s.lon) : heading;
      hla_ = s.lat; hlo_ = s.lon;
    } else if (speed > 1.5f) heading = s.course * RAD;
    la_ = s.lat; lo_ = s.lon; has_ = true; gap_ = 0;
  } else { gap_++; if (gap_ > 3) speed = 0; else d = 0; }
  if (st.started) {
    if (s.utc) { if (s.utc > st.lastUtc) st.lastUtc = s.utc; if (!st.startUtc) st.startUtc = st.tot.start = st.cur.start = s.utc; } else if (st.lastUtc) st.lastUtc++;
    st.tot.elapsed += dt; st.cur.elapsed += dt;
    if (st.la0 == 0 && has_) { st.la0 = la_; st.lo0 = lo_; }
    if (has_ && st.cur.la0 == 0x7fffffff) { st.cur.la0 = (int32_t)(la_ * 1e7); st.cur.lo0 = (int32_t)(lo_ * 1e7); }
    if (has_ && st.tot.la0 == 0x7fffffff) { st.tot.la0 = st.cur.la0; st.tot.lo0 = st.cur.lo0; }
  }
  bool was = autoPaused;
  if (st.running && useAutopause) { if (speed < .8f && (s.fix || gap_ > 120)) { if (slow_ < 9) slow_++; } else if (!s.fix) {} else slow_ = 0; autoPaused = speed > 1.f ? false : slow_ >= 3 ? true : autoPaused; } else autoPaused = false;
  pauseEdge = st.running && was != autoPaused;
  bool mv = st.running && !autoPaused;
  al.step(s, st.tot.dist + d, mv && speed > .8f);
  if (!mv) { power = 0; return; }
  Lap* L[2] = {&st.tot, &st.cur};
  float v = speed, acc = dt > 0 && gap_ == 0 ? clampv((v - prev) / dt, -2.f, 2.f) : 0;
  float g = clampv(al.grade, -25.f, 25.f) / 100, p = 0;
  if (v > .5f) p = (totalKg * 9.81f * (g / sqrtf(1 + g * g) + .006f) * v + .5f * 1.2f * .38f * v * v * v + totalKg * acc * v) / .96f;
  power += (clampv(p, 0.f, 1500.f) - power) * .25f;
  for (auto l : L) {
    l->dist += d; l->moving += dt; l->asc += al.dAsc; l->desc += al.dDesc; l->kj += power * dt / 1000; if (s.fix && s.hdop < 5) l->mx = fmaxf(l->mx, speed);
    if (s.hr > 0) { l->hrs += s.hr; l->hrn++; if (s.hr > l->hrMax) l->hrMax = s.hr; }
    if (s.cad > 0) { l->cads += s.cad; l->cadn++; if (s.cad > l->cadMax) l->cadMax = s.cad; }
  }
  if (s.hr > 0) st.zone[zoneOf(s.hr) - 1] += (uint32_t)dt;
  if (lapKm > 0 && st.cur.dist >= lapKm * 1000.f) lapDone = lap();
}
}
