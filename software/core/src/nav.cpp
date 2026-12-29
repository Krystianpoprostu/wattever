#include "nav.h"
#include "map.h"
#include <algorithm>
namespace bm {
// GRF1 na koncu kafelka: u32 wezly, [zygzak dx, dy]; u32 krawedzie, [zygzak a, b, u16 nazwa, u8 koszt*16, u8 kierunki (1 przod, 2 tyl), punkty posrednie]; stopka: u32 poczatek sekcji, "GRF1"
static constexpr float HMIN = .8f, TURN_BACK = 150, REACH = 9000;
bool Nav::load(T& t) {
  char b[48]; snprintf(b, sizeof b, "/maps/%d/%d.bmt", t.x, t.y); FileH f(root_ + b, "rb"); if (!f) return false;
  char m[4]; uint32_t at; if (fseek(f, -8, SEEK_END)) return false;
  long end = ftell(f); if (fread(&at, 4, 1, f) != 1 || fread(m, 1, 4, f) != 4 || memcmp(m, "GRF1", 4) || (long)at >= end || end - (long)at > 1500000) return false;
  std::vector<uint8_t> d(end - at); if (fseek(f, at, SEEK_SET) || fread(d.data(), 1, d.size(), f) != d.size() || d.size() < 12 || memcmp(d.data(), "GRF1", 4)) return false;
  const uint8_t *q = d.data() + 4, *e = d.data() + d.size(); bool ok = true;
  auto zig = [&]() -> int32_t { uint32_t r = 0; int s = 0; while (q < e && s < 32) { uint8_t c = *q++; r |= (uint32_t)(c & 127) << s; if (!(c & 128)) return (int32_t)(r >> 1) ^ -(int32_t)(r & 1); s += 7; } ok = false; return 0; };
  auto u32 = [&]() -> uint32_t { uint32_t v = 0; if (e - q < 4) { ok = false; return 0; } memcpy(&v, q, 4); q += 4; return v; };
  uint32_t n = u32(); if (!ok || n > 65000 || n * 2 > d.size()) return false;
  t.xy.reserve(n * 2); int x = 0, y = 0; for (uint32_t i = 0; i < n && ok; i++) { x += zig(); y += zig(); if (x < 0 || y < 0 || x > 4096 || y > 4096) return false; t.xy.push_back(x); t.xy.push_back(y); if (!(x & 4095) || !(y & 4095)) t.edge.push_back({(uint32_t)x << 16 | y, (uint16_t)i}); }
  uint32_t k = u32(); if (!ok || k * 6 > d.size()) return false;
  t.e.reserve(k); t.head.assign(n + 2, 0); int pa = 0; std::vector<float> l;
  for (uint32_t i = 0; i < k; i++) {
    int a = pa + zig(), c = a + zig(); pa = a; if (!ok || a < 0 || c < 0 || a >= (int)n || c >= (int)n || e - q < 5) return false;
    Edge E; E.a = a; E.b = c; memcpy(&E.name, q, 2); E.cost = std::max<uint8_t>(q[2], 1); E.fl = q[3]; q += 4; int c2 = zig(); if (!ok || c2 < 0 || c2 > 60000) return false;
    E.n = c2; E.off = t.mid.size(); x = t.xy[2 * a]; y = t.xy[2 * a + 1];
    for (int j = 0; j < c2; j++) { x += zig(); y += zig(); t.mid.push_back(clampv(x, -32000, 32000)); t.mid.push_back(clampv(y, -32000, 32000)); }
    if (!ok) return false;
    line(t, E, l); E.len = 0; for (size_t j = 2; j < l.size(); j += 2) E.len += hypotf(l[j] - l[j - 2], l[j + 1] - l[j - 1]);
    t.e.push_back(E); t.head[a + 2]++; if (a != c) t.head[c + 2]++;
  }
  for (uint32_t i = 2; i < n + 2; i++) t.head[i] += t.head[i - 1];
  t.mid.shrink_to_fit(); t.edge.shrink_to_fit(); t.adj.resize(t.head[n + 1]); for (uint32_t i = 0; i < k; i++) { auto& E = t.e[i]; t.adj[t.head[E.a + 1]++] = i; if (E.a != E.b) t.adj[t.head[E.b + 1]++] = i; }
  t.g.assign(n, 1e30f); t.prev.assign(n, NONE); t.via.assign(n, 0); t.done.assign(n, 0); std::sort(t.edge.begin(), t.edge.end()); return true;
}
int Nav::tile(int x, int y) {
  for (size_t i = 0; i < t_.size(); i++) if (t_[i]->x == x && t_[i]->y == y) return t_[i]->ok ? (int)i : -1;
  if (t_.size() >= MAXT || mem_ > MAXMEM) return -1;
  std::unique_ptr<T> t(new T); t->x = x; t->y = y; if (!load(*t)) { *t = T(); t->x = x; t->y = y; } else { t->ok = true; mem_ += t->xy.capacity() * 2 + t->mid.capacity() * 2 + t->e.capacity() * sizeof(Edge) + (t->head.capacity() + t->adj.capacity() + t->prev.capacity() + t->via.capacity() + t->g.capacity()) * 4 + t->done.capacity() + t->edge.capacity() * 8; }
  t_.push_back(std::move(t)); return t_.back()->ok ? (int)t_.size() - 1 : -1;
}
void Nav::line(const T& t, const Edge& e, std::vector<float>& o) const {
  o.resize(2 * (e.n + 2)); px(t, t.xy[2 * e.a], t.xy[2 * e.a + 1], o[0], o[1]); for (int i = 0; i < e.n; i++) px(t, t.mid[e.off + 2 * i], t.mid[e.off + 2 * i + 1], o[2 * i + 2], o[2 * i + 3]);
  px(t, t.xy[2 * e.b], t.xy[2 * e.b + 1], o[2 * e.n + 2], o[2 * e.n + 3]);
}
void Nav::begin(double la, double lo, float hd, bool mv) { double x, y; tileXY(la, lo, x, y); ox_ = x * 4096; oy_ = y * 4096; mu_ = 40075016.7 * cos(la * PI_ / 180) / 8192 / 4096; hd_ = hd; mv_ = mv; }
void Nav::toPoint(double la, double lo, const std::string& n) { double x, y; tileXY(la, lo, x, y); tx_ = (float)((x * 4096 - ox_) * mu_); ty_ = (float)((y * 4096 - oy_) * mu_); name_ = n; point_ = true; bad_ = hypotf(tx_, ty_) > REACH; }
void Nav::toRoute(const Route& r, float left, float ridden, const std::string& n) {
  name_ = n; left_ = left; ridden_ = ridden; Box b{1e9, 1e9, -1e9, -1e9}; float near = 1e9;
  for (size_t i = 0; i + 1 < r.d.size(); i++) {
    if (r.d[i + 1] < left - 1000 || r.d[i] > left + 5000) continue;
    auto P = [&](size_t k, float& X, float& Y) { double x, y; tileXY(r.la[k] * 1e-7, r.lo[k] * 1e-7, x, y); X = (float)((x * 4096 - ox_) * mu_); Y = (float)((y * 4096 - oy_) * mu_); };
    Seg s; P(i, s.x0, s.y0); P(i + 1, s.x1, s.y1); s.d = r.d[i]; seg_.push_back(s); near = std::min(near, hypotf(s.x0, s.y0));
    b.x0 = std::min({b.x0, s.x0, s.x1}); b.y0 = std::min({b.y0, s.y0, s.y1}); b.x1 = std::max({b.x1, s.x0, s.x1}); b.y1 = std::max({b.y1, s.y0, s.y1});
    if (seg_.size() % 16 == 0) { box_.push_back(b); b = {1e9, 1e9, -1e9, -1e9}; }
  }
  if (seg_.size() % 16) box_.push_back(b);
  bad_ = seg_.empty() || near > REACH;
}
Nav::Snap Nav::snap(float X, float Y, float R, bool useHd) {
  Snap o; float best = 1e9; double gx = ox_ + X / mu_, gy = oy_ + Y / mu_; float r = R / mu_; std::vector<float> l;
  for (int ty = (int)floor((gy - r) / 4096); ty <= (int)floor((gy + r) / 4096); ty++) for (int tx = (int)floor((gx - r) / 4096); tx <= (int)floor((gx + r) / 4096); tx++) {
    int ti = tile(tx, ty); if (ti < 0) continue;
    auto& t = *t_[ti]; for (uint32_t i = 0; i < t.e.size(); i++) {
      auto& e = t.e[i]; float ax, ay; px(t, t.xy[2 * e.a], t.xy[2 * e.a + 1], ax, ay); if (hypotf(ax - X, ay - Y) > e.len + R) continue;
      line(t, e, l); float run = 0;
      for (int k = 0; k + 3 < (int)l.size(); k += 2) {
        float dx = l[k + 2] - l[k], dy = l[k + 3] - l[k + 1], L = dx * dx + dy * dy, u = L > 0 ? clampv(((X - l[k]) * dx + (Y - l[k + 1]) * dy) / L, 0.f, 1.f) : 0, x = l[k] + u * dx, y = l[k + 1] + u * dy, d = hypotf(x - X, y - Y);
        if (d < R) { float c = d, a = wrapPi(atan2f(dx, -dy) - hd_); if (useHd) c += 15 * fabsf(sinf(a)); if (c < best) { best = c; o.t = ti; o.e = i; o.u = run + u * sqrtf(L); o.d = d; o.x = x; o.y = y; o.seg = k / 2; o.rev = cosf(a) < 0; } }
        run += sqrtf(L);
      }
    }
  }
  return o;
}
void Nav::relax(uint32_t n, float g, uint32_t prev, uint32_t via) {
  auto& t = *t_[n >> 16]; int i = n & 65535; if (t.done[i] || g >= t.g[i]) return;
  t.g[i] = g; t.prev[i] = prev; t.via[i] = via; float h = 0; if (point_) { float x, y; px(t, t.xy[2 * i], t.xy[2 * i + 1], x, y); h = hypotf(x - tx_, y - ty_) * HMIN; }
  q_.push_back({-(g + h), n}); std::push_heap(q_.begin(), q_.end());
}
void Nav::seed() {
  seeded_ = true; s_ = snap(0, 0, 60, mv_); if (s_.t < 0) { bad_ = true; return; }
  if (point_) { e_ = snap(tx_, ty_, 250, false); if (e_.t < 0) { bad_ = true; return; } }
  auto& e = t_[s_.t]->e[s_.e]; float k = e.cost / 16.f; uint32_t T = (uint32_t)s_.t << 16;
  if (point_ && e_.t == s_.t && e_.e == s_.e && (e.fl & (e_.u >= s_.u ? 1 : 2))) { same_ = true; best_ = fabsf(e_.u - s_.u) * k + (mv_ && (e_.u < s_.u) != s_.rev ? TURN_BACK : 0); }
  if (e.fl & 1) relax(T | e.b, (e.len - s_.u) * k + (mv_ && s_.rev ? TURN_BACK : 0), START, 1);
  if (e.fl & 2) relax(T | e.a, s_.u * k + (mv_ && !s_.rev ? TURN_BACK : 0), START, 0);
}
/** Czy w tym wezle konczy sie szukanie i ile to jest warte. Liczy sie dolozona droga; omijanie kawalka trasy tez kosztuje, zeby nie scinac petli. */
void Nav::goal(uint32_t n, float g) {
  auto& t = *t_[n >> 16]; int i = n & 65535;
  if (point_) {
    if ((int)(n >> 16) != e_.t) return;
    auto& e = t.e[e_.e]; float k = e.cost / 16.f; if (e.a == i && (e.fl & 1) && g + e_.u * k < best_) { best_ = g + e_.u * k; bestN_ = n; bestX_ = 0; same_ = false; }
    if (e.b == i && (e.fl & 2) && g + (e.len - e_.u) * k < best_) { best_ = g + (e.len - e_.u) * k; bestN_ = n; bestX_ = 1; same_ = false; }
    return;
  }
  float x, y; px(t, t.xy[2 * i], t.xy[2 * i + 1], x, y); constexpr float R = 18;
  for (size_t b = 0; b < box_.size(); b++) {
    if (x < box_[b].x0 - R || x > box_[b].x1 + R || y < box_[b].y0 - R || y > box_[b].y1 + R) continue;
    for (size_t j = b * 16; j < std::min(seg_.size(), b * 16 + 16); j++) {
      auto& s = seg_[j]; float dx = s.x1 - s.x0, dy = s.y1 - s.y0, L = dx * dx + dy * dy, u = L > 0 ? clampv(((x - s.x0) * dx + (y - s.y0) * dy) / L, 0.f, 1.f) : 0; if (hypotf(s.x0 + u * dx - x, s.y0 + u * dy - y) > R) continue;
      float at = s.d + sqrtf(L) * u, cut = at - left_ - ridden_ - g, c = (cut < 0 ? -cut : cut * .3f) + g * .15f; if (c < best_) { best_ = c; bestN_ = n; bestX_ = at; }
    }
  }
}
int Nav::step(int nodes) {
  if (!seeded_ && !bad_) { seed(); return bad_ ? -1 : 0; }
  if (bad_) return -1;
  while (nodes-- > 0) {
    if (q_.empty()) return bestN_ != NONE || same_ ? finish() : -1;
    std::pop_heap(q_.begin(), q_.end()); auto [f, n] = q_.back(); q_.pop_back(); auto& t = *t_[n >> 16]; int i = n & 65535; if (t.done[i]) continue;
    float g = t.g[i]; if (point_ ? -f >= best_ : g * .15f >= best_ || g > REACH * 1.5f) return bestN_ != NONE || same_ ? finish() : -1;
    t.done[i] = 1; settled++; goal(n, g);
    for (uint32_t k = i ? t.head[i] : 0; k < t.head[i + 1]; k++) { auto& e = t.e[t.adj[k]]; float c = g + e.len * e.cost / 16; if (e.a == i && (e.fl & 1)) relax((n & 0xffff0000) | e.b, c, n, t.adj[k]); if (e.b == i && (e.fl & 2)) relax((n & 0xffff0000) | e.a, c, n, t.adj[k]); }
    int x = t.xy[2 * i], y = t.xy[2 * i + 1]; if ((x & 4095) && (y & 4095)) continue;
    for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {  // ten sam punkt w sasiednim kafelku
      if ((!dx && !dy) || (dx < 0 && x) || (dx > 0 && x != 4096) || (dy < 0 && y) || (dy > 0 && y != 4096)) continue;
      size_t had = t_.size(); int o = tile(t.x + dx, t.y + dy); if (t_.size() > had) nodes = 0;  // czytanie karty trwa, wiec na ta porcje dosc
      if (o < 0) continue;
      auto& w = *t_[o]; std::pair<uint32_t, uint16_t> key{(uint32_t)(x - dx * 4096) << 16 | (y - dy * 4096), 0}; auto it = std::lower_bound(w.edge.begin(), w.edge.end(), key); if (it != w.edge.end() && it->first == key.first) relax((uint32_t)o << 16 | it->second, g, n, LINK);
    }
  }
  return 0;
}
std::string Nav::street(const T& t, int i) const {  // nazwy sa w poczatku tego samego pliku
  if (i == 0xffff) return "";
  char b[48]; snprintf(b, sizeof b, "/maps/%d/%d.bmt", t.x, t.y); FileH f(root_ + b, "rb"); uint16_t n; if (!f || fseek(f, 12, SEEK_SET) || fread(&n, 2, 1, f) != 1 || i >= n || fseek(f, 18, SEEK_SET)) return "";
  uint8_t l; char s[256]; for (int k = 0; k <= i; k++) if (fread(&l, 1, 1, f) != 1 || fread(s, 1, l, f) != l) return "";
  return std::string(s, l);
}
int Nav::finish() {
  struct Leg { int t; uint32_t e; bool fwd; }; std::vector<Leg> legs; std::vector<float> P, l; struct Mark { size_t at; bool cross; int t; int name; }; std::vector<Mark> marks; cost = best_;
  auto add = [&](float x, float y) { if (P.size() < 2 || hypotf(x - P[P.size() - 2], y - P.back()) > .8f) { P.push_back(x); P.push_back(y); } };
  // kawalek krawedzi od miejsca u do konca (albo od poczatku do u)
  auto part = [&](const Snap& s, int from, int to) { line(*t_[s.t], t_[s.t]->e[s.e], l); if (from <= to) for (int k = from; k <= to; k++) add(l[2 * k], l[2 * k + 1]); else for (int k = from; k >= to; k--) add(l[2 * k], l[2 * k + 1]); };
  add(s_.x, s_.y); auto& se = t_[s_.t]->e[s_.e]; marks.push_back({0, false, s_.t, se.name});
  if (same_) { if (e_.seg > s_.seg) part(s_, s_.seg + 1, e_.seg); else if (e_.seg < s_.seg) part(s_, s_.seg, e_.seg + 1); add(e_.x, e_.y); }
  else {
    uint32_t n = bestN_; while (true) { auto& t = *t_[n >> 16]; int i = n & 65535; if (t.prev[i] == START) { if (t.via[i]) part(s_, s_.seg + 1, se.n + 1); else part(s_, s_.seg, 0); break; } if (t.via[i] != LINK) legs.push_back({(int)(n >> 16), t.via[i], t.e[t.via[i]].b == i && (t.prev[i] & 65535) == t.e[t.via[i]].a}); n = t.prev[i]; if (legs.size() > 60000) return -1; }
    std::reverse(legs.begin(), legs.end());
    auto deg = [&](const T& t, int i) { return (int)(t.head[i + 1] - (i ? t.head[i] : 0)); };
    for (auto& g : legs) { auto& t = *t_[g.t]; auto& e = t.e[g.e]; marks.push_back({P.size() / 2 - 1, deg(t, g.fwd ? e.a : e.b) >= 3, g.t, e.name}); line(t, e, l); int m = e.n + 1; if (g.fwd) for (int k = 0; k <= m; k++) add(l[2 * k], l[2 * k + 1]); else for (int k = m; k >= 0; k--) add(l[2 * k], l[2 * k + 1]); }
    if (point_) { auto& t = *t_[e_.t]; auto& e = t.e[e_.e]; marks.push_back({P.size() / 2 - 1, deg(t, bestN_ & 65535) >= 3, e_.t, e.name}); if (bestX_ == 0) part(e_, 0, e_.seg); else part(e_, e.n + 1, e_.seg + 1); add(e_.x, e_.y); }
  }
  if (P.size() < 4) { P.push_back(P[0] + 1); P.push_back(P[1]); }
  std::vector<int32_t> la, lo; for (size_t i = 0; i < P.size(); i += 2) { double a, b; tileLL((ox_ + P[i] / mu_) / 4096, (oy_ + P[i + 1] / mu_) / 4096, a, b); la.push_back((int32_t)lround(a * 1e7)); lo.push_back((int32_t)lround(b * 1e7)); }
  out.plan(la, lo); auto brg = [&](float a, float b) { double p, q, r, s; out.at(a, p, q); out.at(b, r, s); return bearing(p, q, r, s); }; joinAt = bestX_;
  struct C { float d; int turn; size_t m; }; std::vector<C> cs;
  for (size_t m = 1; m < marks.size(); m++) {
    if (!marks[m].cross) continue;
    float x = out.d[std::min(marks[m].at, out.d.size() - 1)]; if (x < 12 || out.len() - x < 12) continue;
    int turn = (int)lroundf(wrapPi(brg(x + 4, x + 22) - brg(x - 22, x - 4)) * DEG); if (abs(turn) < 32) continue;
    if (!cs.empty() && x - cs.back().d < 45) { if (abs(turn) > abs(cs.back().turn)) cs.back() = {x, turn, m}; } else cs.push_back({x, turn, m});
  }
  for (auto& c : cs) { size_t m = c.m; while (m + 1 < marks.size() && out.d[std::min(marks[m + 1].at, out.d.size() - 1)] < c.d + 33) m++; out.cues.push_back({c.d, (int8_t)clampv(c.turn / 2, -90, 90), street(*t_[marks[m].t], marks[m].name)}); }
  int last = 0; if (!point_) for (auto& s : seg_) { float L = hypotf(s.x1 - s.x0, s.y1 - s.y0); if (joinAt + 12 <= s.d + L && L > 0) { last = (int)lroundf(wrapPi(atan2f(s.x1 - s.x0, -(s.y1 - s.y0)) - brg(std::max(0.f, out.len() - 22), out.len())) * DEG); break; } }
  if (!out.cues.empty() && out.len() - out.cues.back().d < 25) out.cues.pop_back();
  out.cues.push_back({out.len(), (int8_t)clampv(last / 2, -90, 90), name_}); return 1;
}
}
