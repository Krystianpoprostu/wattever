#pragma once
#include <cstdint>
#include <string>
#include <vector>
namespace bm {
struct Glyph { uint16_t ch; uint32_t off; uint8_t w, h; int16_t l, t; uint8_t adv; };
struct Font { uint8_t size, bold; uint16_t n; const Glyph* g; const uint8_t* d; };
extern const Font FONTS[];
extern const int NFONTS;
enum Pat : uint8_t { WHITE, BLACK, FOREST, WATER, HALF, QUARTER };
enum Al { LEFT, CENTER, RIGHT };
struct Pt { float x, y; };
class Canvas {  // 480x800, 1 bit na piksel, 1 = czarny
 public:
  static constexpr int W = 480, H = 800, STRIDE = 60;
  std::vector<uint8_t> fb;
  Canvas() : fb(STRIDE * H) {}
  void clear();
  void clip(int x0, int y0, int x1, int y1);
  void unclip() { clip(0, 0, W, H); }
  bool get(int x, int y) const { return fb[y * STRIDE + (x >> 3)] >> (7 - (x & 7)) & 1; }
  void px(int x, int y, Pat p);
  void span(int x0, int x1, int y, Pat p);  // [x0, x1)
  void rect(int x, int y, int w, int h, Pat p = BLACK);
  void frame(int x, int y, int w, int h, int t = 2, Pat p = BLACK);
  void disc(float x, float y, float r, Pat p = BLACK);
  void ring(float x, float y, float r, float t, Pat p = BLACK);
  void poly(const Pt* p, int n, Pat c = BLACK);
  void line(float x0, float y0, float x1, float y1, float w, Pat p = BLACK, bool round = true);
  void polyline(const Pt* p, int n, float w, Pat c = BLACK, float dash = 0, float gap = 0);
  int width(const std::string& s, int size, bool bold = true) const;
  // zwraca szerokosc; y to linia bazowa; maxw > 0 zmniejsza czcionke az do skutku
  int text(const std::string& s, int x, int y, int size, Al al = LEFT, bool bold = true, Pat c = BLACK, int maxw = 0);
  void halo(const std::string& s, int cx, int y, int size);
  std::string cut(const std::string& s, int size, int w, bool bold = true) const;
  void rotGlyph(char c, float cx, float cy, int size, float ang);
 private:
  int cx0 = 0, cy0 = 0, cx1 = W, cy1 = H;
  std::vector<float> xs_;
};
}
