#include "map.h"
#include <algorithm>
namespace bm {
static constexpr double NZ = 8192;
void tileXY(double lat, double lon, double& x, double& y) { x = (lon + 180) / 360 * NZ; double s = lat * PI_ / 180; y = (1 - log(tan(s) + 1 / cos(s)) / PI_) / 2 * NZ; }
void tileLL(double x, double y, double& lat, double& lon) { lon = x / NZ * 360 - 180; lat = atan(sinh(PI_ * (1 - 2 * y / NZ))) * 180 / PI_; }
bool Tile::load(const std::string& p) {
  std::string b; if (!exists(p) || !readAll(p, b, 1500000)) return false;
  const uint8_t *q = (const uint8_t*)b.data(), *e = q + b.size();
  auto need = [&](size_t n) { return (size_t)(e - q) >= n; };
  if (!need(18) || memcmp(q, "BMT1", 4)) return false;
  q += 12; uint16_t nn; uint32_t nf; memcpy(&nn, q, 2); memcpy(&nf, q + 2, 4); q += 6;
  for (int i = 0; i < nn; i++) { if (!need(1) || !need(1 + *q)) return false; names.emplace_back((const char*)q + 1, *q); q += 1 + *q; }
  auto var = [&](int32_t& v) { uint32_t r = 0; int s = 0; while (q < e && s < 32) { uint8_t c = *q++; r |= (uint32_t)(c & 127) << s; if (!(c & 128)) { v = (int32_t)(r >> 1) ^ -(int32_t)(r & 1); return true; } s += 7; } return false; };
  xy.reserve(b.size());
  for (uint32_t i = 0; i < nf; i++) {
    if (!need(5)) return false;
    uint8_t ty = *q; Feat F; memcpy(&F.name, q + 1, 2); memcpy(&F.n, q + 3, 2); q += 5; F.off = xy.size(); int x = 0, y = 0; F.x0 = F.y0 = 32767; F.x1 = F.y1 = -32768;
    for (int k = 0; k < F.n; k++) {
      int32_t dx, dy; if (!var(dx) || !var(dy)) return false;
      x = clampv(x + dx, -32000, 32000); y = clampv(y + dy, -32000, 32000); xy.push_back(x); xy.push_back(y);
      F.x0 = std::min<int>(F.x0, x); F.x1 = std::max<int>(F.x1, x); F.y0 = std::min<int>(F.y0, y); F.y1 = std::max<int>(F.y1, y);
    }
    if (ty < FTYPES && F.n) f[ty].push_back(F);
  }
  xy.shrink_to_fit(); return ok = true;
}
Tile* Map::get(int x, int y) {
  tick_++;
  for (auto& t : t_) if (t->x == x && t->y == y) { t->used = tick_; return t.get(); }
  if (t_.size() >= 26) { auto o = std::min_element(t_.begin(), t_.end(), [](auto& a, auto& b) { return a->used < b->used; }); t_.erase(o); }
  std::unique_ptr<Tile> t(new Tile); char b[48]; snprintf(b, sizeof b, "/maps/%d/%d.bmt", x, y); t->load(root_ + b);
  if (!t->ok) *t = Tile();
  t->x = x; t->y = y; t->used = tick_; t_.push_back(std::move(t)); return t_.back().get();
}
void Map::visible(const View& v, int y0, int y1) {
  vis_.clear(); empty = true; double tx, ty; tileXY(v.lat, v.lon, tx, ty);
  float mt = 40075016.7 * cos(v.lat * PI_ / 180) / NZ, co = cosf(-v.rot), si = sinf(-v.rot); double a = 1e9, b = 1e9, c = -1e9, d = -1e9;
  for (int i = 0; i < 4; i++) { float X = ((i & 1 ? 480 : 0) - v.cx) * v.mpp / mt, Y = ((i & 2 ? y1 : y0) - v.cy) * v.mpp / mt; double x = tx + X * co - Y * si, y = ty + X * si + Y * co; a = std::min(a, x); c = std::max(c, x); b = std::min(b, y); d = std::max(d, y); }
  for (int y = (int)floor(b); y <= (int)floor(d); y++) for (int x = (int)floor(a); x <= (int)floor(c); x++) if (vis_.size() < 26) { auto t = get(x, y); if (t->ok) { vis_.push_back(t); empty = false; } }
}
struct TP { float a, b, dx, dy; float X(float x, float y) const { return a * x - b * y + dx; } float Y(float x, float y) const { return b * x + a * y + dy; } };
static TP tp(const View& v, const Tile& t) {
  double tx, ty; tileXY(v.lat, v.lon, tx, ty); float k = 40075016.7 * cos(v.lat * PI_ / 180) / NZ / 4096 / v.mpp, a = k * cosf(v.rot), b = k * sinf(v.rot), ox = (t.x - tx) * 4096, oy = (t.y - ty) * 4096;
  return {a, b, v.cx + a * ox - b * oy, v.cy + b * ox + a * oy};
}
void Map::draw(Canvas& c, const View& v, int y0, int y1, bool calm, const std::vector<Pt>& way) {
  visible(v, y0, y1); c.clip(0, y0, 480, y1); std::vector<TP> P; for (auto t : vis_) P.push_back(tp(v, *t));
  auto each = [&](int ty, auto fn) {
    for (size_t i = 0; i < vis_.size(); i++) for (auto& f : vis_[i]->f[ty]) {
      auto& p = P[i]; float mx = (f.x0 + f.x1) / 2.f, my = (f.y0 + f.y1) / 2.f, r = hypotf(f.x1 - f.x0, f.y1 - f.y0) / 2 * hypotf(p.a, p.b) + 12, X = p.X(mx, my), Y = p.Y(mx, my);
      if (X < -r || X > 480 + r || Y < y0 - r || Y > y1 + r) continue;
      buf_.resize(f.n); const int16_t* q = &vis_[i]->xy[f.off]; for (int k = 0; k < f.n; k++) buf_[k] = {p.X(q[2 * k], q[2 * k + 1]), p.Y(q[2 * k], q[2 * k + 1])};
      fn();
    }
  };
  auto st = [&](int ty, float w, Pat p, float da = 0, float ga = 0) { each(ty, [&] { c.polyline(buf_.data(), buf_.size(), w, p, da, ga); }); };
  float z = v.mpp, k = z < 2 ? 1.4f : z < 4 ? 1 : .75f;
  each(LAKE, [&] {  // male stawy wygladalyby jak paprochy
    float a = 1e9, b = 1e9, C = -1e9, d = -1e9; for (auto& p : buf_) { a = std::min(a, p.x); C = std::max(C, p.x); b = std::min(b, p.y); d = std::max(d, p.y); }
    if (std::max(C - a, d - b) > 24) c.poly(buf_.data(), buf_.size(), WATER);
  });
  st(RIVER, 5 * k, WATER);
  // Jedna kreska na droge, im wazniejsza, tym grubsza. Podwojne obrysy i kropki lasu mylily sie z trasa.
  if (z < 5 && (!calm || way.empty())) st(PATH, 1.6f, BLACK, 5, 6);
  else if (z < 5) each(PATH, [&] {  // tylko przy trasie: widac, ktora z kolei sciezka skrecic
    float acc = 0; for (size_t i = 1; i < buf_.size(); i++) {
      float dx = buf_[i].x - buf_[i - 1].x, dy = buf_[i].y - buf_[i - 1].y, L = hypotf(dx, dy); if (L < .1f) continue;
      for (; acc < L; acc += 11) {
        float x = buf_[i - 1].x + dx * acc / L, y = buf_[i - 1].y + dy * acc / L, e = std::min(6.f, L - acc); if (x < 0 || x > 480 || y < y0 || y > y1) continue;
        for (auto& w : way) if (fabsf(w.x - x) < 55 && fabsf(w.y - y) < 55) { c.line(x, y, x + dx * e / L, y + dy * e / L, 2, BLACK, false); break; }
      }
      acc -= L;
    }
  });
  if (!calm && z < 7) st(RAIL, 2, BLACK, 12, 5);
  if (z < (calm ? 5 : 10)) st(MINOR, z < 2 ? 2.4f : 1.4f, BLACK);
  st(SECOND, 3 * k, BLACK); st(MAJOR, 4.6f * k, BLACK);
  if (!calm && z < 7) for (int ty : {(int)SHOP, (int)WATERPT, (int)BIKE}) each(ty, [&] {
    float x = buf_[0].x, y = buf_[0].y; c.disc(x, y, 14, WHITE); c.disc(x, y, 12); auto P = [&](float a, float b) { return Pt{x + a, y + b}; };
    if (ty == WATERPT) { c.disc(x, y + 2.5f, 5, WHITE); Pt t[3] = {P(0, -8), P(4.6f, .5f), P(-4.6f, .5f)}; c.poly(t, 3, WHITE); }
    else if (ty == SHOP) { c.rect((int)x - 6, (int)y - 2, 12, 8, WHITE); c.line(x - 3, y - 2, x - 3, y - 6, 2, WHITE); c.line(x + 3, y - 2, x + 3, y - 6, 2, WHITE); c.line(x - 3, y - 6, x + 3, y - 6, 2, WHITE); }
    else { c.line(x - 5, y + 5, x + 3, y - 3, 3, WHITE); c.disc(x + 3.5f, y - 3.5f, 4.5f, WHITE); c.disc(x + 5.5f, y - 5.5f, 2.2f); }
  });
  c.unclip();
}
void Map::labels(Canvas& c, const View& v, int y0, int y1, const std::vector<int>& busy, bool calm) {
  std::vector<int> u = busy; std::vector<std::string> seen; c.clip(0, y0, 480, y1);
  auto lab = [&](const std::string& s, float x, float y, int z) {
    int w = c.width(s, z) / 2 + 5, r[4] = {(int)x - w, (int)y - z, (int)x + w, (int)y + 6};
    if (r[0] < 2 || r[2] > 478 || r[1] < y0 || r[3] > y1) return false;
    for (size_t i = 0; i + 3 < u.size(); i += 4) if (u[i] < r[2] && u[i + 2] > r[0] && u[i + 1] < r[3] && u[i + 3] > r[1]) return false;
    u.insert(u.end(), r, r + 4); c.halo(s, x, y, z); return true;
  };
  float z = v.mpp;
  for (int ty : {(int)PLACE1, (int)PLACE2}) if (ty == PLACE1 || (z < 4 && !calm)) for (auto t : vis_) { auto p = tp(v, *t); for (auto& f : t->f[ty]) if (f.name < t->names.size()) { auto q = &t->xy[f.off]; lab(t->names[f.name], p.X(q[0], q[1]), p.Y(q[0], q[1]), ty == PLACE1 ? 28 : 24); } }
  for (int ty = MAJOR; ty <= (calm ? (z < 4 ? (int)SECOND : -1) : z < 2 ? (int)MINOR : z < 7 ? (int)SECOND : -1); ty++) for (auto t : vis_) {
    auto p = tp(v, *t);
    for (auto& f : t->f[ty]) {
      if (calm && seen.size() >= 3) break;
      if (f.name >= t->names.size() || f.n < 2) continue;
      auto q = &t->xy[f.off + f.n / 2 * 2]; float x = p.X(q[0], q[1]), y = p.Y(q[0], q[1]);
      if (x < 60 || x > 420 || y < y0 + 30 || y > y1 - 20) continue;
      std::string n = t->names[f.name]; if (n.compare(0, 6, "Aleja ") == 0) n = "al. " + n.substr(6);
      if (std::find(seen.begin(), seen.end(), n) != seen.end()) continue;
      if (lab(n, x, y + 7, calm ? 24 : 20)) seen.push_back(n);
    }
  }
  c.unclip();
}
std::vector<Map::Poi> Map::near(double lat, double lon, size_t each) {
  std::vector<Poi> o; double tx, ty; tileXY(lat, lon, tx, ty);
  for (int k : {(int)WATERPT, (int)SHOP, (int)BIKE}) {
    std::vector<Poi> v;
    for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) { auto t = get((int)tx + dx, (int)ty + dy); if (!t->ok) continue; for (auto& f : t->f[k]) { auto q = &t->xy[f.off]; Poi p{k, f.name < t->names.size() ? t->names[f.name] : "", 0, 0, 0}; tileLL(t->x + q[0] / 4096., t->y + q[1] / 4096., p.lat, p.lon); p.dist = distM(lat, lon, p.lat, p.lon); v.push_back(p); } }
    std::sort(v.begin(), v.end(), [](auto& a, auto& b) { return a.dist < b.dist; }); if (v.size() > each) v.resize(each); o.insert(o.end(), v.begin(), v.end());
  }
  return o;
}
std::string Map::street(double lat, double lon, float hd, bool useHd) {
  double tx, ty; tileXY(lat, lon, tx, ty); auto t = get((int)tx, (int)ty); if (!t->ok) return "";
  float mu = 40075016.7 * cos(lat * PI_ / 180) / NZ / 4096, px = (tx - (int)tx) * 4096, py = (ty - (int)ty) * 4096, R = 18 / mu, best = 18; const Tile::Feat* b = nullptr;
  for (int k = MAJOR; k <= PATH; k++) for (auto& f : t->f[k]) {
    if (px < f.x0 - R || px > f.x1 + R || py < f.y0 - R || py > f.y1 + R) continue;
    auto q = &t->xy[f.off];
    for (int i = 0; i + 1 < f.n; i++) {
      float x0 = q[2 * i] - px, y0 = q[2 * i + 1] - py, dx = q[2 * i + 2] - q[2 * i], dy = q[2 * i + 3] - q[2 * i + 1], L = dx * dx + dy * dy, w = L > 0 ? clampv(-(x0 * dx + y0 * dy) / L, 0.f, 1.f) : 0, x = x0 + w * dx, y = y0 + w * dy, r = sqrtf(x * x + y * y) * mu;
      if (useHd) r += 12 * fabsf(sinf(atan2f(dx, -dy) - hd));
      if (r < best) { best = r; b = &f; }
    }
  }
  return b && b->name < t->names.size() ? t->names[b->name] : "";
}
}
