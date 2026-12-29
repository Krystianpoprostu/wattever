#pragma once
#include "util.h"
namespace bm {
/** Wyscig z wlasnym najlepszym przejazdem: czas jazdy co 50 m trasy. Czas liczy sie od 200. metra, zeby start z miejsca nie przeszkadzal. */
class Race {
  friend struct Pokaz;
 public:
  void begin(const std::string& path, float len);
  void off() { *this = Race(); }
  void step(float pos, bool onRoute, float moving);
  bool live() const { return !best_.empty() && !bad_ && last_ > MARK; }
  float delta() const { return delta_; }  // s, dodatnie = wolniej niz rekord
  bool finish(float& gain);  // true = nowy rekord; gain = o ile szybciej, 0 = pierwszy przejazd
 private:
  static constexpr int MARK = 4; static constexpr float STEP = 50;
  std::string path_; std::vector<float> best_, rec_; float len_ = 0, delta_ = 0, pp_ = 0, pm_ = 0; int last_ = -1; bool bad_ = true;
  int need() const { return (int)((len_ - 40) / STEP); }
};
}
