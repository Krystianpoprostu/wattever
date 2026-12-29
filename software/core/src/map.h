#pragma once
#include "canvas.h"
#include "util.h"
#include <memory>
namespace bm {
// BMT1: magic, u32 x, u32 y, u16 nazwy, u32 obiekty; nazwy [u8, utf8]; obiekty u8 typ, u16 nazwa, u16 punkty, zygzak-varint delty (0..4096 na kafelek z13)
enum FType : uint8_t { MAJOR, SECOND, MINOR, PATH, RAIL, STREAM, RIVER, WOOD, LAKE, PLACE1, PLACE2, WATERPT, SHOP, BIKE, FTYPES };
struct Tile {
  int x = 0, y = 0; bool ok = false; uint32_t used = 0;
  struct Feat { uint16_t name, n; uint32_t off; int16_t x0, y0, x1, y1; };
  std::vector<std::string> names; std::vector<int16_t> xy; std::vector<Feat> f[FTYPES];
  bool load(const std::string& path);
};
struct View { double lat, lon; float mpp, rot; int cx, cy; };  // rot: obrot mapy w rad
void tileLL(double x, double y, double& lat, double& lon);
void tileXY(double lat, double lon, double& x, double& y);
class Map {
 public:
  explicit Map(std::string root) : root_(std::move(root)) {}
  void draw(Canvas& c, const View& v, int y0, int y1, bool calm, const std::vector<Pt>& way);  // calm: w ruchu, tylko to, co widac jednym spojrzeniem; way: droga na ekranie, przy niej zostaja sciezki
  void labels(Canvas& c, const View& v, int y0, int y1, const std::vector<int>& busy, bool calm);
  std::string street(double lat, double lon, float heading, bool useHd);
  struct Poi { int type; std::string name; double lat, lon; float dist; };
  std::vector<Poi> near(double lat, double lon, size_t each);  // najblizsze punkty kazdego rodzaju, z ok. 3 km
  void drop() { t_.clear(); }
  bool empty = false;  // brak kafelkow w ostatnim widoku
 private:
  std::string root_; std::vector<std::unique_ptr<Tile>> t_; uint32_t tick_ = 0;
  Tile* get(int x, int y);
  std::vector<Tile*> vis_;
  std::vector<Pt> buf_;
  void visible(const View& v, int y0, int y1);
};
struct Proj {  // stopnie -> ekran
  double la, lo; float kx, ky, c, s; int cx, cy;
  explicit Proj(const View& v) : la(v.lat), lo(v.lon), kx(mLon(v.lat) / v.mpp), ky(-M_LAT / v.mpp), c(cosf(v.rot)), s(sinf(v.rot)), cx(v.cx), cy(v.cy) {}
  Pt operator()(double a, double b) const { float x = (b - lo) * kx, y = (a - la) * ky; return {cx + x * c - y * s, cy + x * s + y * c}; }
};
}
