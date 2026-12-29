#include "config.h"
#include <cstdlib>
namespace bm {
static std::vector<std::string> split(const std::string& s, size_t mx) {
  std::vector<std::string> o; std::string c;
  for (char ch : s + ",") { if (ch == ',') { if (!c.empty() && o.size() < mx) o.push_back(c); c.clear(); } else if (ch > ' ') c += ch; }
  return o;
}
static std::string join(const std::vector<std::string>& v) { std::string o; for (auto& s : v) o += (o.empty() ? "" : ",") + s; return o; }
void Config::parse(const std::string& t) {
  size_t i = 0;
  while (i < t.size()) {
    size_t e = t.find('\n', i); if (e == std::string::npos) e = t.size();
    std::string l = t.substr(i, e - i); i = e + 1;
    if (!l.empty() && l.back() == '\r') l.pop_back();
    size_t q = l.find('='); if (q == std::string::npos || l[0] == '#') continue;
    std::string k = l.substr(0, q), v = l.substr(q + 1); int n = atoi(v.c_str()); float f = (float)atof(v.c_str());
    auto pg = [&](std::vector<std::string>& d, size_t mx) { auto x = split(v, mx); if (!x.empty()) d = x; };
    if (k == "p0") pg(p0, 9); else if (k == "p1") pg(p1, 3); else if (k == "p3") pg(p3, 14);
    else if (k == "pages") pages = split(v, 4); else if (k == "first") first = clampv(n, 0, 2); else if (k == "zoom") zoom = clampv(n, 0, 3);
    else if (k == "refresh") refresh = clampv(n, 1, 10); else if (k == "turnmap") turnMap = n;
    else if (k == "climbauto") climbAuto = n;
    else if (k == "drink") drink = clampv(n, 0, 180); else if (k == "eat") eat = clampv(n, 0, 180); else if (k == "hrmax") hrMax = clampv(n, 120, 230);
    else if (k == "lap") lapKm = clampv(n, 0, 100); else if (k == "sleep") sleepMin = clampv(n, 1, 240);
    else if (k == "north") north = n; else if (k == "autopause") autopause = n; else if (k == "tzauto") tzAuto = n;
    else if (k == "lang") { if (v == "en" || v == "pl") EN = v == "en"; }
    else if (k == "tz") tzMin = clampv(n, -720, 840);
    else if (k == "kg") { if (f >= 30 && f <= 200) kg = f; } else if (k == "bike") { if (f >= 4 && f <= 60) bikeKg = f; }
    else if (k == "hr") hrAddr = v; else if (k == "cadence") cadAddr = v; else if (k == "route") route = v;
  }
}
bool Config::shows(int p) const {
  static const char* N[] = {"climb", "data", "compass", "laps"}; if (p < 2) return true;
  for (auto& x : pages) if (x == N[p - 2]) return true;
  return false;
}
std::string Config::dump() const {
  char b[480];
  snprintf(b, sizeof b, "lap=%d\nsleep=%d\nnorth=%d\nautopause=%d\ntzauto=%d\ntz=%d\nkg=%.1f\nbike=%.1f\nfirst=%d\nzoom=%d\nrefresh=%d\nturnmap=%d\nclimbauto=%d\ndrink=%d\neat=%d\nhrmax=%d\n", lapKm, sleepMin, north, autopause, tzAuto, tzMin, kg, bikeKg, first, zoom, refresh, turnMap, climbAuto, drink, eat, hrMax);
  return "# Licznik rowerowy: ustawienia\n" + std::string(b) + "lang=" + (EN ? "en" : "pl") + "\npages=" + join(pages) + "\np0=" + join(p0) + "\np1=" + join(p1) + "\np3=" + join(p3) + "\nhr=" + hrAddr + "\ncadence=" + cadAddr + "\nroute=" + route + "\n";
}
bool Config::load(const std::string& p) { std::string t; if (!readAll(p, t, 16384)) return false; parse(t); return true; }
bool Config::save(const std::string& p) const { auto s = dump(); return writeAtomic(p, s.data(), s.size()); }
}
