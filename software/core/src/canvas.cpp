#include "canvas.h"
#include <algorithm>
#include <cmath>
#include <cstring>
namespace bm {
static float clampv_(float v) { return v < -10 ? -10 : v > 500 ? 500 : v; }
static bool patAt(Pat p, int x, int y) {
  switch (p) {
    case WHITE: return false;
    case BLACK: return true;
    case HALF: return !((x + y) & 1);
    case QUARTER: return !(x & 1) && !(y & 1) && !((x ^ y) & 2);
    case WATER: return !((x - y) & 3);
    case FOREST: { int a = x % 10, b = y % 10; return ((a == 1 || a == 2) && b == 2) || ((a == 6 || a == 7) && b == 7); }
  }
  return false;
}
void Canvas::clear() { std::fill(fb.begin(), fb.end(), 0); unclip(); }
void Canvas::clip(int a, int b, int c, int d) { cx0 = std::max(0, a); cy0 = std::max(0, b); cx1 = std::min(W, c); cy1 = std::min(H, d); }
void Canvas::px(int x, int y, Pat p) {
  if (x < cx0 || x >= cx1 || y < cy0 || y >= cy1) return;
  uint8_t& b = fb[y * STRIDE + (x >> 3)]; uint8_t m = 128 >> (x & 7);
  if (patAt(p, x, y)) b |= m; else b &= ~m;
}
void Canvas::span(int x0, int x1, int y, Pat p) {
  if (y < cy0 || y >= cy1) return;
  x0 = std::max(x0, cx0); x1 = std::min(x1, cx1);
  if (x0 >= x1) return;
  uint8_t* r = &fb[y * STRIDE];
  if (p > BLACK) { for (int x = x0; x < x1; x++) { uint8_t m = 128 >> (x & 7); if (patAt(p, x, y)) r[x >> 3] |= m; else r[x >> 3] &= ~m; } return; }
  int a = x0 >> 3, b = (x1 - 1) >> 3; uint8_t m0 = 255 >> (x0 & 7), m1 = 255 << (7 - ((x1 - 1) & 7));
  if (a == b) m0 &= m1;
  if (p) r[a] |= m0; else r[a] &= ~m0;
  if (a == b) return;
  if (b > a + 1) memset(r + a + 1, p ? 255 : 0, b - a - 1);
  if (p) r[b] |= m1; else r[b] &= ~m1;
}
void Canvas::rect(int x, int y, int w, int h, Pat p) { for (int i = std::max(y, cy0); i < std::min(y + h, cy1); i++) span(x, x + w, i, p); }
void Canvas::frame(int x, int y, int w, int h, int t, Pat p) { rect(x, y, w, t, p); rect(x, y + h - t, w, t, p); rect(x, y, t, h, p); rect(x + w - t, y, t, h, p); }
void Canvas::disc(float x, float y, float r, Pat p) {
  for (int i = (int)ceilf(y - r); i <= y + r; i++) { float d = sqrtf(std::max(0.f, r * r - (i - y) * (i - y))); span((int)lroundf(x - d), (int)lroundf(x + d) + 1, i, p); }
}
void Canvas::ring(float x, float y, float r, float t, Pat p) {
  for (int i = (int)ceilf(y - r); i <= y + r; i++) {
    float e = i - y, d = sqrtf(std::max(0.f, r * r - e * e)), q = r - t, k = q * q - e * e;
    if (k <= 0) span((int)lroundf(x - d), (int)lroundf(x + d) + 1, i, p);
    else { k = sqrtf(k); span((int)lroundf(x - d), (int)lroundf(x - k), i, p); span((int)lroundf(x + k), (int)lroundf(x + d), i, p); }
  }
}
// GCC 8.4 dla ESP32-S3 wywraca sie na tej funkcji przy -O2
#ifdef __XTENSA__
__attribute__((optimize("O1")))
#endif
void Canvas::poly(const Pt* p, int n, Pat c) {
  if (n < 3) return;
  float lo = 1e9, hi = -1e9, l = 1e9, r = -1e9;
  for (int i = 0; i < n; i++) { lo = std::min(lo, p[i].y); hi = std::max(hi, p[i].y); l = std::min(l, p[i].x); r = std::max(r, p[i].x); }
  if (r < cx0 || l >= cx1) return;
  int a = std::max(cy0, (int)ceilf(lo - .5f)), b = std::min(cy1 - 1, (int)floorf(hi));
  for (int y = a; y <= b; y++) {
    float yy = y + .5f; xs_.clear();
    for (int i = 0, j = n - 1; i < n; j = i++)
      if ((p[i].y > yy) != (p[j].y > yy)) xs_.push_back(p[i].x + (yy - p[i].y) * (p[j].x - p[i].x) / (p[j].y - p[i].y));
    std::sort(xs_.begin(), xs_.end());
    for (size_t i = 0; i + 1 < xs_.size(); i += 2) {
      float x0 = clampv_(xs_[i]), x1 = clampv_(xs_[i + 1]);
      span((int)lroundf(x0), (int)lroundf(x1), y, c);
    }
  }
}
void Canvas::line(float x0, float y0, float x1, float y1, float w, Pat p, bool round) {
  float h = w / 2 + 1;
  if (std::max(x0, x1) < cx0 - h || std::min(x0, x1) > cx1 + h || std::max(y0, y1) < cy0 - h || std::min(y0, y1) > cy1 + h) return;
  float dx = x1 - x0, dy = y1 - y0, L = sqrtf(dx * dx + dy * dy);
  if (L > 2000) {  // przytnij dlugie odcinki (Liang-Barsky), zeby petla ponizej byla krotka
    float t0 = 0, t1 = 1, P[4] = {-dx, dx, -dy, dy}, Q[4] = {x0 - (cx0 - h), cx1 + h - x0, y0 - (cy0 - h), cy1 + h - y0};
    for (int i = 0; i < 4; i++) { if (P[i] == 0) { if (Q[i] < 0) return; } else { float r = Q[i] / P[i]; if (P[i] < 0) t0 = std::max(t0, r); else t1 = std::min(t1, r); } }
    if (t0 >= t1) return;
    float ax = x0, ay = y0; x0 = ax + dx * t0; y0 = ay + dy * t0; x1 = ax + dx * t1; y1 = ay + dy * t1; dx = x1 - x0; dy = y1 - y0; L = sqrtf(dx * dx + dy * dy);
  }
  if (w <= 2.2f) {
    int n = (int)std::max(fabsf(dx), fabsf(dy)) + 1, two = w > 1.3f; bool steep = fabsf(dy) > fabsf(dx);
    for (int i = 0; i <= n; i++) { int x = (int)lroundf(x0 + dx * i / n), y = (int)lroundf(y0 + dy * i / n); px(x, y, p); if (two) steep ? px(x + 1, y, p) : px(x, y + 1, p); }
    return;
  }
  if (L > .01f) {
    float nx = -dy / L * w / 2, ny = dx / L * w / 2;
    Pt q[4] = {{x0 + nx, y0 + ny}, {x1 + nx, y1 + ny}, {x1 - nx, y1 - ny}, {x0 - nx, y0 - ny}};
    poly(q, 4, p);
  }
  if (round) { disc(x0, y0, w / 2 - .5f, p); disc(x1, y1, w / 2 - .5f, p); }
}
void Canvas::polyline(const Pt* p, int n, float w, Pat c, float dash, float gap) {
  if (dash <= 0) { for (int i = 1; i < n; i++) line(p[i - 1].x, p[i - 1].y, p[i].x, p[i].y, w, c); return; }
  float pos = 0;
  for (int i = 1; i < n; i++) {
    float dx = p[i].x - p[i - 1].x, dy = p[i].y - p[i - 1].y, L = sqrtf(dx * dx + dy * dy);
    if (L < .01f) continue;
    if (std::max(p[i].x, p[i - 1].x) < cx0 || std::min(p[i].x, p[i - 1].x) > cx1 || std::max(p[i].y, p[i - 1].y) < cy0 || std::min(p[i].y, p[i - 1].y) > cy1) { pos = fmodf(pos + L, dash + gap); continue; }
    float t = 0;
    while (t < L) {
      float left = pos < dash ? dash - pos : dash + gap - pos, e = std::min(L, t + left);
      if (pos < dash) line(p[i - 1].x + dx * t / L, p[i - 1].y + dy * t / L, p[i - 1].x + dx * e / L, p[i - 1].y + dy * e / L, w, c, false);
      pos += e - t; if (pos >= dash + gap - .001f) pos = 0;
      t = e + .0001f;
    }
  }
}
// ---- tekst ----
static uint16_t next(const char*& s) {
  uint8_t c = *s++;
  if (c < 0x80) return c;
  if ((c & 0xE0) == 0xC0 && *s) return (c & 31) << 6 | (*s++ & 63);
  if ((c & 0xF0) == 0xE0 && s[0] && s[1]) { uint16_t r = (c & 15) << 12 | (s[0] & 63) << 6 | (s[1] & 63); s += 2; return r; }
  while ((*s & 0xC0) == 0x80) s++;
  return '?';
}
static const Font& font(int size, bool bold) {
  const Font* best = &FONTS[0];
  for (int i = 0; i < NFONTS; i++) if (FONTS[i].size == size) { best = &FONTS[i]; if (FONTS[i].bold == (bold ? 1 : 0)) break; }
  return *best;
}
static const Glyph* find(const Font& f, uint16_t c) {
  int a = 0, b = f.n - 1;
  while (a <= b) { int m = (a + b) / 2; if (f.g[m].ch == c) return &f.g[m]; if (f.g[m].ch < c) a = m + 1; else b = m - 1; }
  return c == '?' ? nullptr : find(f, '?');
}
int Canvas::width(const std::string& s, int size, bool bold) const {
  const Font& f = font(size, bold); int w = 0; const char* p = s.c_str();
  while (*p) if (auto g = find(f, next(p))) w += g->adv;
  return w;
}
static const int SIZES[] = {190, 150, 120, 92, 72, 58, 46, 36, 28, 24, 20};
int Canvas::text(const std::string& s, int x, int y, int size, Al al, bool bold, Pat c, int maxw) {
  int w = width(s, size, bold);
  if (maxw) for (int z : SIZES) { if (z >= size) continue; if (w <= maxw) break; size = z; w = width(s, size, bold); }
  if (al == CENTER) x -= w / 2; else if (al == RIGHT) x -= w;
  const Font& f = font(size, bold); const char* p = s.c_str();
  while (*p) {
    auto g = find(f, next(p)); if (!g) continue;
    const uint8_t* d = f.d + g->off; int st = (g->w + 7) / 8;
    for (int i = 0; i < g->h; i++) for (int k = 0; k < g->w; k++) if (d[i * st + (k >> 3)] & (128 >> (k & 7))) px(x + g->l + k, y + g->t + i, c);
    x += g->adv;
  }
  return w;
}
void Canvas::halo(const std::string& s, int cx, int y, int size) {
  static const int8_t o[][2] = {{-3, 0}, {3, 0}, {0, -3}, {0, 3}, {-2, -2}, {2, -2}, {-2, 2}, {2, 2}, {-1, 0}, {1, 0}};
  for (auto& q : o) text(s, cx + q[0], y + q[1], size, CENTER, true, WHITE);
  text(s, cx, y, size, CENTER);
}
std::string Canvas::cut(const std::string& s, int size, int w, bool bold) const {
  if (width(s, size, bold) <= w) return s;
  std::string t = s;
  while (!t.empty() && width(t + "…", size, bold) > w) { while (!t.empty() && (t.back() & 0xC0) == 0x80) t.pop_back(); if (!t.empty()) t.pop_back(); }
  while (!t.empty() && t.back() == ' ') t.pop_back();
  return t + "…";
}
void Canvas::rotGlyph(char ch, float cx, float cy, int size, float ang) {
  const Font& f = font(size, true); auto g = find(f, ch); if (!g) return;
  const uint8_t* d = f.d + g->off; int st = (g->w + 7) / 8; float co = cosf(ang), si = sinf(ang), R = (g->w + g->h) * .75f;
  for (int y = (int)-R; y <= R; y++) for (int x = (int)-R; x <= R; x++) {
    int u = (int)lroundf(x * co + y * si + g->w / 2.f), v = (int)lroundf(-x * si + y * co + g->h / 2.f);
    if (u >= 0 && v >= 0 && u < g->w && v < g->h && d[v * st + (u >> 3)] & (128 >> (u & 7))) px((int)cx + x, (int)cy + y, BLACK);
  }
}
}
