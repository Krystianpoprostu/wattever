#pragma once
#include "route.h"
#include <memory>
namespace bm {
/** Szuka drogi po mapie z karty: do punktu albo z powrotem na trase. Liczy malymi porcjami (step), zeby licznik w tym czasie dzialal normalnie. */
class Nav {
 public:
  explicit Nav(std::string root) : root_(std::move(root)) {}
  void begin(double lat, double lon, float heading, bool moving);
  void toPoint(double lat, double lon, const std::string& name);
  /** left = gdzie na trasie z niej zjechano, ridden = ile metrow przejechano od tego czasu */
  void toRoute(const Route& r, float left, float ridden, const std::string& name);
  int step(int nodes);  // 0 = licz dalej, 1 = gotowe (out), -1 = nie ma drogi
  Route out; float joinAt = 0; int settled = 0; float cost = 0;  // joinAt: miejsce powrotu na trase
  size_t tiles() const { return t_.size(); } size_t bytes() const { return mem_; }
 private:
  struct Edge { uint16_t a, b, name, n; uint8_t cost, fl; float len; uint32_t off; };
  struct T { int x = 0, y = 0; bool ok = false; std::vector<int16_t> xy, mid; std::vector<Edge> e; std::vector<uint32_t> head, adj, prev, via; std::vector<float> g; std::vector<uint8_t> done; std::vector<std::pair<uint32_t, uint16_t>> edge; };  // edge: wezly na brzegu
  struct Snap { int t = -1; uint32_t e = 0; float u = 0, d = 1e9, x = 0, y = 0; int seg = 0; bool rev = false; };
  struct Seg { float x0, y0, x1, y1, d; }; struct Box { float x0, y0, x1, y1; };
  static constexpr uint32_t NONE = 0xffffffff, START = 0xfffffffe, LINK = 0xfffffffd; static constexpr size_t MAXT = 24, MAXMEM = 2500000;  // pamieci licznika starcza na 8 MB razem z mapa i ekranem
  size_t mem_ = 0;
  std::string root_, name_; std::vector<std::unique_ptr<T>> t_; std::vector<std::pair<float, uint32_t>> q_; double ox_ = 0, oy_ = 0; float mu_ = 1, hd_ = 0, tx_ = 0, ty_ = 0; bool mv_ = false, point_ = false, seeded_ = false, bad_ = false;
  Snap s_, e_; float left_ = 0, ridden_ = 0, best_ = 1e30f; uint32_t bestN_ = NONE; float bestX_ = 0; std::vector<Seg> seg_; std::vector<Box> box_; const Route* r_ = nullptr;
  int tile(int x, int y); bool load(T& t); void px(const T& t, int x, int y, float& a, float& b) const { a = (float)((t.x * 4096.0 + x - ox_) * mu_); b = (float)((t.y * 4096.0 + y - oy_) * mu_); }
  void line(const T& t, const Edge& e, std::vector<float>& o) const;
  Snap snap(float x, float y, float R, bool useHd); void relax(uint32_t n, float g, uint32_t prev, uint32_t via); void seed(); void goal(uint32_t n, float g); int finish(); std::string street(const T& t, int i) const;
  bool same_ = false;
};
}
