#pragma once
#include "util.h"
namespace bm {
struct Cue { float d; int8_t turn; std::string name; };  // turn: kat/2 w stopniach, + w prawo
struct Climb { float a, b, gain, pct; };
class Route {
 public:
  std::string name; std::vector<int32_t> la, lo; std::vector<float> d; std::vector<Cue> cues; std::vector<Climb> climbs;
  bool load(const std::string& path);
  static bool info(const std::string& path, std::string& name, float& len);
  void back(const std::vector<int32_t>& trk);  // powrot po wlasnym sladzie (lat, lon na przemian)
  void plan(const std::vector<int32_t>& la, const std::vector<int32_t>& lo);  // sama linia, np. objazd
  void clear() { *this = Route(); }
  bool ok() const { return d.size() > 1; }
  float len() const { return ok() ? d.back() : 0; }
  // sledzenie
  float pos = 0, off = 1e9; bool on = false, everOn = false;
  void follow(double la, double lo, float heading, float speed);
  const Cue* next() const;
  float ele(float dist) const, ascLeft(float dist) const;  // z profilu co 20 m
  bool hasEle = false;
  void at(float dist, double& la, double& lo) const;
 private:
  std::vector<float> el_, asc_; size_t seg_ = 0; int lost_ = 0;
  float nearest(double la, double lo, float hd, bool useHd, size_t a, size_t b, size_t& seg, float& dist) const;
  void climbs_();
};
}
