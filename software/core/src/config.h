#pragma once
#include "util.h"
namespace bm {
struct Config {
  std::vector<std::string> p0{"speed", "dist", "moving", "avg", "asc", "hr", "cad"}, p1{"speed", "hr", "remain"},
      p3{"clock", "elapsed", "max", "alt", "desc", "vam", "power", "kcal", "grade", "temp", "batt", "odo"};
  int lapKm = 5, sleepMin = 10, tzMin = 60;
  int first = 2, zoom = 1, refresh = 1;   // ekran po starcie (0 jazda, 1 mapa, 2 mapa gdy jest trasa), skala mapy, co ile sekund rysowac
  bool turnMap = false, climbAuto = true;  // mapa przed skretem, ekran podjazdu sam
  int drink = 0, eat = 0, hrMax = 190;  // przypomnienia co ile minut jazdy
  std::vector<std::string> pages{"climb", "data", "compass", "laps"};  // ekrany poza jazda i mapa
  bool shows(int page) const;
  bool north = false, autopause = true, tzAuto = true;
  float kg = 78, bikeKg = 11;
  std::string hrAddr, cadAddr, route;
  bool load(const std::string& path);
  bool save(const std::string& path) const;
  void parse(const std::string& txt);
  std::string dump() const;
};
}
