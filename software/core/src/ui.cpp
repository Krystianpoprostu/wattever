// Wyglad 1:1 z zatwierdzonej makiety
#include "app.h"
#include <algorithm>
#include <cstddef>
namespace bm {
const App::Field App::FIELDS[] = {{"speed", "Prędkość", "Speed", "km/h"}, {"avg", "Średnia", "Average", "km/h"}, {"max", "Maksymalna", "Maximum", "km/h"}, {"dist", "Dystans", "Distance", "km"}, {"moving", "Czas jazdy", "Ride time", ""}, {"elapsed", "Czas całkowity", "Total time", ""}, {"clock", "Godzina", "Clock", ""}, {"alt", "Wysokość", "Altitude", "m"}, {"asc", "Podjazdy", "Ascent", "m"}, {"desc", "Zjazdy", "Descent", "m"}, {"grade", "Nachylenie", "Grade", "%"}, {"vam", "Wznoszenie", "Climb rate", "m/h"}, {"power", "Szacowana moc", "Est. power", "W"}, {"kcal", "Kalorie", "Calories", "kcal"}, {"hr", "Tętno", "Heart rate", "bpm"}, {"hravg", "Średnie tętno", "Average HR", "bpm"}, {"cad", "Kadencja", "Cadence", "obr/min"}, {"temp", "Temperatura", "Temperature", "°C"}, {"batt", "Bateria", "Battery", "%"}, {"odo", "Przebieg", "Odometer", "km"}, {"sats", "Satelity", "Satellites", ""}, {"head", "Kierunek", "Heading", "°"}, {"remain", "Do celu", "To finish", "km"}, {"eta", "Przyjazd", "Arrival", ""}, {"ascleft", "Pozostały podjazd", "Climb left", "m"}, {"lapd", "Okrążenie", "Lap distance", "km"}, {"lapt", "Czas okrążenia", "Lap time", ""}, {"lapv", "Średnia okr.", "Lap average", "km/h"}, {"sun", "Do zachodu", "To sunset", ""}, {"home", "Do startu", "To start", "km"}, {"press", "Ciśnienie", "Pressure", "hPa"}, {"race", "Do rekordu", "Vs best", ""}, {"zone", "Strefa tętna", "HR zone", ""}, {nullptr, nullptr, nullptr, nullptr}};
const App::Field* App::field(const std::string& id) { for (auto f = FIELDS; f->id; f++) if (id == f->id) return f; return nullptr; }
static std::string num(float v, int dec) { char b[24]; if (fabsf(v) < (dec == 2 ? .005f : dec == 1 ? .05f : .5f)) v = 0; snprintf(b, sizeof b, "%.*f", dec, v); if (!EN) for (char* p = b; *p; p++) if (*p == '.') *p = ','; return b; }
static std::string kmS(float m) { return num(m / 1000, m < 9995 ? 2 : 1); }
static std::string hms(float t) { int s = t < 0 ? 0 : (int)t; char b[24]; if (s >= 3600) snprintf(b, sizeof b, "%d:%02d:%02d", s / 3600, s % 3600 / 60, s % 60); else snprintf(b, sizeof b, "%d:%02d", s / 60, s % 60); return b; }
static std::string hm(uint32_t t) { if (!t) return "--:--"; char b[24]; snprintf(b, sizeof b, "%d:%02d", (int)(t % 86400 / 3600), (int)(t % 3600 / 60)); return b; }
static std::string nearS(float m) { return m < 995 ? num(roundf(m / 10) * 10, 0) + " m" : num(m / 1000, 1) + " km"; }
std::string App::value(const std::string& id) {
  auto& t = ride.st.tot; auto& c = ride.st.cur; const std::string no = "--"; bool rt = route.ok() && route.everOn; float rem = rt ? std::max(0.f, route.len() - route.pos) : 0;
  if (id == "speed") return s_.fix ? num(ride.speed * 3.6f, 1) : no;
  if (id == "avg") return num(ride.avg() * 3.6f, 1);
  if (id == "max") return num(t.mx * 3.6f, 1);
  if (id == "dist") return kmS(t.dist);
  if (id == "moving") return hms(t.moving);
  if (id == "elapsed") return hms(t.elapsed);
  if (id == "clock") return hm(local(s_.utc));
  if (id == "alt") return ride.al.valid ? num(ride.al.alt, 0) : no;
  if (id == "asc") return num(t.asc, 0);
  if (id == "desc") return num(t.desc, 0);
  if (id == "grade") return num(ride.speed > .5f ? ride.al.grade : 0, 1);
  if (id == "vam") return num(std::max(0.f, ride.al.vam), 0);
  if (id == "power") return num(roundf(ride.power / 5) * 5, 0);
  if (id == "kcal") return num(ride.kcal(), 0);
  if (id == "hr") return s_.hr > 0 ? std::to_string(s_.hr) : no;
  if (id == "hravg") return t.hrn ? std::to_string(t.hrs / t.hrn) : no;
  if (id == "cad") return s_.cad >= 0 ? std::to_string(s_.cad) : no;
  if (id == "temp") return std::isnan(s_.temp) ? no : num(s_.temp, 0);
  if (id == "batt") return s_.batt < 0 ? no : std::to_string(s_.batt);
  if (id == "odo") return num(odo_ + (mode == Mode::END || !ride.st.started ? 0 : t.dist / 1000), 0);
  if (id == "sats") return std::to_string(s_.sats);
  if (id == "head") return s_.fix ? num(fmodf(ride.heading * DEG + 360, 360), 0) : no;
  if (id == "remain") return rt ? kmS(rem) : route.ok() ? kmS(route.len()) : no;
  if (id == "eta") return rt && s_.utc ? hm(local(s_.utc) + (uint32_t)(rem / std::max(3.f, t.dist > 1000 ? ride.avg() : 5.f))) : no;
  if (id == "ascleft") return route.ok() && route.hasEle ? num(route.ascLeft(route.pos), 0) : no;
  if (id == "lapd") return kmS(c.dist);
  if (id == "lapt") return hms(c.moving);
  if (id == "lapv") return num(c.moving > 0 ? c.dist / c.moving * 3.6f : 0, 1);
  if (id == "sun") { if (!s_.utc || !ride.hasPos()) return no; uint32_t z = sunset(s_.utc, ride.lat(), ride.lon()); if (z <= s_.utc) return no; int m = (z - s_.utc) / 60; char b[24]; snprintf(b, sizeof b, "%d:%02d", m / 60, m % 60); return b; }
  if (id == "home") return ride.st.started && ride.hasPos() && ride.st.la0 != 0 ? kmS(distM(ride.lat(), ride.lon(), ride.st.la0, ride.st.lo0)) : no;
  if (id == "race") return race.live() ? raceText() : no;
  if (id == "zone") return s_.hr > 0 ? "Z" + std::to_string(ride.zoneOf(s_.hr)) : no;
  if (id == "press") return s_.press > 0 ? num(s_.press, 0) : no;
  return no;
}
void App::cell(const std::string& id, int x, int y, int w, int h, bool big, const std::string* val) {
  auto f = field(id); if (!f) return;
  int ls = big ? 28 : h < 84 || w < 200 ? 20 : 24; bool u = f->unit[0];
  cv.text(cv.cut(EN ? f->en : f->name, ls, w - 20 - (u ? (w < 200 ? 44 : 60) : 0), false), x + 12, y + ls, ls, LEFT, false);
  if (id == "hr" && s_.hr > 0) cv.text("Z" + std::to_string(ride.zoneOf(s_.hr)), x + w - 12, y + ls, ls, RIGHT);
  else if (u) cv.text(EN && !strcmp(f->unit, "obr/min") ? "rpm" : f->unit, x + w - 12, y + ls, ls, RIGHT, false);
  static const int Z[] = {190, 150, 120, 92, 72, 58, 46, 36, 28, 24, 20}; int s = 20;
  for (int z : Z) if (z * .74f <= h - ls - 18) { s = z; break; }
  std::string v = val ? *val : value(id); for (int z : Z) if (z < s && cv.width(v, s) > w - 22) s = z;
  cv.text(v, x + w / 2, (int)(y + ls + 6 + (h - ls - 6) / 2.f + s * .29f), s, CENTER);
}
void App::grid(std::vector<std::string> r, int y, int h, bool hero) {
  if (r.empty()) return;
  int n = r.size();
  if (hero && n != 2) { int H = n == 1 ? h : n < 4 ? h / 2 : n < 8 ? h * 36 / 100 : h * 27 / 100; cell(r[0], 0, y, 480, H, true); r.erase(r.begin()); y += H; h -= H; if (r.empty()) return; }
  int rows = (r.size() + 1) / 2;
  for (size_t k = 0; k < r.size(); k++) { int a = y + (int)(k / 2) * h / rows, b = y + (int)(k / 2 + 1) * h / rows; bool wide = k == r.size() - 1 && r.size() % 2; if (k % 2 == 0) cv.rect(0, a, 480, 2); else cv.rect(239, a, 2, b - a); cell(r[k], k % 2 * 240, a, wide ? 480 : 240, b - a); }
}
void App::bar() {
  cv.text(hm(local(s_.utc)), 12, 28, 28); int x = 468;
  if (s_.batt >= 0) { cv.frame(x - 39, 9, 36, 20); cv.rect(x - 3, 15, 4, 8); cv.rect(x - 35, 13, 28 * s_.batt / 100, 12); x -= 48; x -= cv.text(std::to_string(s_.batt) + "%", x, 27, 24, RIGHT, false) + 12; }
  int bars = !s_.fix ? 0 : s_.hdop < 1.2f ? 4 : s_.hdop < 2 ? 3 : s_.hdop < 4 ? 2 : 1;
  for (int i = 0; i < 4; i++) i < bars ? cv.rect(x - 26 + i * 7, 24 - i * 5, 5, 5 + i * 5) : cv.rect(x - 26 + i * 7, 27, 5, 2);
  x -= 38; if (phone_) { cv.frame(x - 15, 7, 15, 23); cv.rect(x - 10, 24, 5, 2); }
  const char* st = !ride.st.started ? tr("GOTOWY", "READY") : !ride.st.running ? tr("PAUZA", "PAUSED") : ride.autoPaused ? "STOP" : nullptr;
  if (st) { cv.rect(100, 4, 110, 31); cv.text(st, 155, 28, 24, CENTER, true, WHITE); } else { cv.disc(112, 20, 8); cv.text("REC", 126, 28, 24, LEFT, false); }
  cv.rect(0, 38, 480, 2);
}
void App::arrow(float x, float y, float s, float deg) {
  if (fabsf(deg) > 115) {  // ostry skret: trzon z boku, zeby grot sie z nim nie zlal
    float k = s / 60, z = deg < 0 ? -1 : 1, d = fabsf(deg) > 150 ? 180 : fabsf(deg), r = d * RAD; auto P = [&](float a, float b) { return Pt{x + a * k * z, y + b * k}; };
    float bx = d == 180 ? 14 : -15, ex = d == 180 ? 14 : bx + sinf(r) * 38, ey = d == 180 ? 8 : -22 - cosf(r) * 38; Pt a = P(-15, 30), b = P(-15, -22), h = P(bx, -22), e = P(ex, ey);
    cv.line(a.x, a.y, b.x, b.y, 11 * k); cv.line(b.x, b.y, h.x, h.y, 11 * k); cv.line(h.x, h.y, e.x, e.y, 11 * k);
    auto Q = [&](float u, float v) { return P(ex + u * cosf(r) - v * sinf(r), ey + u * sinf(r) + v * cosf(r)); }; Pt t[3] = {Q(-15, 2), Q(15, 2), Q(0, -19)}; cv.poly(t, 3); return;
  }
  float k = s / 60, r = deg * RAD, ex = sinf(r) * 24, ey = -cosf(r) * 24; auto P = [&](float a, float b) { return Pt{x + a * k, y + b * k}; };
  Pt a = P(0, 30), b = P(0, 0), c = P(ex, ey); cv.line(a.x, a.y, b.x, b.y, 11 * k); cv.line(b.x, b.y, c.x, c.y, 11 * k);
  auto Q = [&](float u, float v) { return P(ex + u * cosf(r) - v * sinf(r), ey + u * sinf(r) + v * cosf(r)); }; Pt t[3] = {Q(-15, 2), Q(15, 2), Q(0, -19)}; cv.poly(t, 3);
}
bool App::banner() const { return tgt_.on || route.ok() || !s_.fix; }
std::string App::cueText(const Cue& c) const { int t = c.turn * 2; return !c.name.empty() ? c.name : std::string(abs(t) < 50 ? tr("lekko ", "slight ") : abs(t) > 150 ? tr("ostro ", "sharp ") : "") + (t < 0 ? tr("w lewo", "left") : tr("w prawo", "right")); }
void App::turn(int y) {
  auto inv = [&](const std::string& s) { cv.rect(0, y, 480, 84); cv.text(s, 240, y + 55, 46, CENTER, true, WHITE, 460); };
  if (!s_.fix) return inv(tr("Szukam GPS…", "Searching GPS…"));
  auto row = [&](const Route& r) {
    auto c = r.next(); if (!c) { arrow(42, y + 42, 54, 0); cv.text(tr("Do celu ", "To finish ") + nearS(std::max(0.f, r.len() - r.pos)), 98, y + 56, 46); }
    else { arrow(42, y + 42, 54, c->turn * 2); int w = cv.text(nearS(c->d - r.pos), 98, y + 56, 46); cv.text(cv.cut(cueText(*c), 28, 358 - w, false), 114 + w, y + 54, 28, LEFT, false); }
    cv.rect(0, y + 82, 480, 2);
  };
  if (via_.ok() && via_.on) {
    if (ride.speed > 1.5f && via_.len() - via_.pos > 40) { double a, b, c, d; via_.at(via_.pos, a, b); via_.at(via_.pos + 20, c, d); if (cosf(bearing(a, b, c, d) - ride.heading) < -.6f) return inv(tr("Zawróć", "Turn around")); }
    return row(via_);
  }
  if (tgt_.on) {  // droga jeszcze nieznana: w linii prostej
    arrow(42, y + 42, 54, wrapPi(bearing(ride.lat(), ride.lon(), tgt_.la, tgt_.lo) - ride.heading) * DEG); int w = cv.text(nearS(distM(ride.lat(), ride.lon(), tgt_.la, tgt_.lo)), 98, y + 56, 46);
    cv.text(cv.cut(tgt_.name, 28, 358 - w, false), 114 + w, y + 54, 28, LEFT, false); cv.rect(0, y + 82, 480, 2); return;
  }
  if (!route.everOn && route.off > 1e8f) return inv(tr("Wczytuję trasę…", "Loading route…"));
  if (!route.everOn) return inv(tr("Do trasy ", "To route ") + nearS(route.off));
  if (!route.on) return inv(tr("Poza trasą ", "Off route ") + nearS(route.off));
  row(route);
}
void App::pMap(int y, int h) {
  static const float ZM[] = {1.5f, 3, 6, 12}; static const int SC[] = {100, 250, 500, 1000}; float z = ZM[zoom];
  if (!ride.hasPos()) { cv.text(tr("Mapa pojawi się,", "The map will show"), 240, y + h / 2 - 20, 36, CENTER); cv.text(tr("gdy GPS złapie pozycję", "once GPS has a fix"), 240, y + h / 2 + 24, 36, CENTER); return; }
  bool calm = still_ < 5; if (fabsf(wrapPi(ride.heading - rot_)) > .16f) rot_ = ride.heading;  // mapa nie drga przy drobnych zmianach kierunku
  View v{ride.lat(), ride.lon(), z, cfg.north ? 0 : -rot_, 240, y + (int)(h * (cfg.north ? .5f : .66f))}; Proj P(v);
  std::vector<Pt> near;  // punkty drogi na ekranie, co 25 px
  if (auto w = via_.ok() ? &via_ : route.ok() ? &route : nullptr) for (float d = w->everOn ? w->pos : 0, e = std::min(w->len(), d + 900 * z); d <= e; d += 25 * z) { double a, o; w->at(d, a, o); Pt p = P(a, o); if (p.x > -55 && p.x < 535 && p.y > y - 55 && p.y < y + h + 55) near.push_back(p); }
  map_.draw(cv, v, y, y + h, calm, near); cv.clip(0, y, 480, y + h); std::vector<Pt> b;
  auto trail = [&](float w, Pat p) { cv.polyline(b.data(), b.size(), w, p); };
  auto add = [&](Pt p) { if (b.empty() || hypotf(p.x - b.back().x, p.y - b.back().y) > 2) b.push_back(p); };
  // slad
  for (size_t i = 0; i + 1 < trk_.size(); i += 2) add(P(trk_[i] * 1e-7, trk_[i + 1] * 1e-7));
  if (!trk_.empty()) b.push_back({(float)v.cx, (float)v.cy});
  trail(10, WHITE); trail(6, HALF);
  if (route.ok()) {
    b.clear(); float from = route.everOn ? route.pos : 0; double a, o; route.at(from, a, o); add(P(a, o));
    std::vector<size_t> ix; for (size_t i = std::upper_bound(route.d.begin(), route.d.end(), from) - route.d.begin(); i < route.d.size(); i++) add(P(route.la[i] * 1e-7, route.lo[i] * 1e-7));
    trail(24, WHITE); trail(14, BLACK);
    float acc = 30; for (size_t i = 1; i < b.size(); i++) {  // znaczniki kierunku co 90 px
      float dx = b[i].x - b[i - 1].x, dy = b[i].y - b[i - 1].y, L = hypotf(dx, dy); if (L < .1f) continue;
      if (std::max(b[i].x, b[i - 1].x) < 0 || std::min(b[i].x, b[i - 1].x) > 480 || std::max(b[i].y, b[i - 1].y) < y || std::min(b[i].y, b[i - 1].y) > y + h) { acc = 30; continue; }
      while (acc < L) { float x = b[i - 1].x + dx * acc / L, q = b[i - 1].y + dy * acc / L, ux = dx / L, uy = dy / L; cv.line(x - 3 * ux + 3.6f * uy, q - 3 * uy - 3.6f * ux, x + 2 * ux, q + 2 * uy, 2, WHITE); cv.line(x - 3 * ux - 3.6f * uy, q - 3 * uy + 3.6f * ux, x + 2 * ux, q + 2 * uy, 2, WHITE); acc += 90; } acc -= L;
    }
  }
  if (via_.ok()) {  // objazd kreskami, zeby nie mylil sie z trasa
    b.clear(); double a, o; via_.at(via_.pos, a, o); add(P(a, o)); for (size_t i = std::upper_bound(via_.d.begin(), via_.d.end(), via_.pos) - via_.d.begin(); i < via_.d.size(); i++) add(P(via_.la[i] * 1e-7, via_.lo[i] * 1e-7));
    trail(22, WHITE); cv.polyline(b.data(), b.size(), 12, BLACK, 20, 11);
  }
  if (tgt_.on) { Pt p[2] = {{(float)v.cx, (float)v.cy}, P(tgt_.la, tgt_.lo)}; if (!via_.ok()) { cv.polyline(p, 2, 7, WHITE); cv.polyline(p, 2, 4, BLACK, 12, 9); } cv.ring(p[1].x, p[1].y, 18, 4); }
  std::vector<int> busy{190, v.cy - 40, 290, v.cy + 40, 0, y + h - 44, 150, y + h, 410, y, 480, y + 70}; for (auto& p : near) for (int k : {(int)p.x - 12, (int)p.y - 12, (int)p.x + 12, (int)p.y + 12}) busy.push_back(k);  // nazwy nie wchodza na droge
  map_.labels(cv, v, y, y + h, busy, calm); cv.clip(0, y, 480, y + h);
  float r = ride.heading + v.rot, co = cosf(r), si = sinf(r); auto A = [&](float a, float b, float k) { return Pt{v.cx + (a * co - b * si) * k, v.cy + (a * si + b * co) * k}; };
  for (int k = 0; k < 2; k++) { float m = k ? 1 : 1.3f; Pt t[4] = {A(0, -27, m), A(20, 21, m), A(0, 11, k ? 1 : 1.6f), A(-20, 21, m)}; cv.poly(t, 4, k ? BLACK : WHITE); }
  if (!calm) {
  cv.disc(446, y + 36, 27); cv.disc(446, y + 36, 25, WHITE); { float c = cosf(v.rot), s = sinf(v.rot); auto N = [&](float a, float b) { return Pt{446 + a * c - b * s, y + 36 + a * s + b * c}; }; Pt t[3] = {N(0, -23), N(8, 0), N(-8, 0)}; cv.poly(t, 3); Pt n = N(0, 11); cv.rotGlyph('N', n.x, n.y, 20, v.rot); }
  int w = SC[zoom] / z; cv.rect(8, y + h - 40, w + 16, 34, WHITE); cv.rect(16, y + h - 13, w, 4); cv.rect(16, y + h - 20, 3, 10); cv.rect(13 + w, y + h - 20, 3, 10); cv.text(SC[zoom] < 1000 ? std::to_string(SC[zoom]) + " m" : "1 km", 20, y + h - 22, 20);
  }
  if (map_.empty) { cv.rect(60, y + 12, 330, 40, WHITE); cv.text(tr("Brak mapy tej okolicy", "No map for this area"), 225, y + 41, 28, CENTER); }
  cv.unclip();
}
void App::profile(float a, float b, int y, int h, float done) {
  if (b <= a) return;
  float v[480], lo = 1e9, hi = -1e9; for (int i = 0; i < 480; i++) { v[i] = route.ele(a + (b - a) * i / 479); lo = std::min(lo, v[i]); hi = std::max(hi, v[i]); }
  hi = std::max(hi, lo + 20); int px = done < a ? -1 : (int)((std::min(done, b) - a) / (b - a) * 479); auto Y = [&](int i) { return y + h - 6 - (v[i] - lo) / (hi - lo) * (h - 14); };
  for (int i = 0; i < 480; i++) { int t = (int)Y(i); for (int q = t; q < y + h; q++) cv.px(i, q, i <= px ? BLACK : QUARTER); }
  for (int i = 1; i < 480; i++) cv.line(i - 1, Y(i - 1), i, Y(i), 3, BLACK, false);
  if (done >= a && done <= b) { cv.disc(px, Y(px), 11); cv.disc(px, Y(px), 6, WHITE); }
}
void App::pClimb() {
  if (!route.ok() || !route.hasEle) { cv.text(tr("Profil wysokości", "Elevation profile"), 240, 300, 46, CENTER); cv.text(route.ok() ? tr("Ta trasa nie ma danych o wysokości.", "This route has no elevation data.") : tr("Wczytaj trasę, żeby zobaczyć podjazdy.", "Load a route to see its climbs."), 240, 350, 28, CENTER, false); grid({"alt", "grade", "asc", "vam"}, 480, 320, false); return; }
  float p = route.pos; cv.text(tr("Cała trasa", "Whole route"), 12, 70, 28); cv.text(tr("podjazdy do celu: ", "left to climb: ") + num(route.ascLeft(p), 0) + " m", 468, 70, 24, RIGHT, false); profile(0, route.len(), 82, 130, p); cv.rect(0, 212, 480, 2);
  size_t i = 0; while (i < route.climbs.size() && route.climbs[i].b <= p) i++;
  if (i == route.climbs.size()) { cv.text(route.climbs.empty() ? tr("Bez podjazdów", "No climbs") : tr("Koniec podjazdów", "No more climbs"), 240, 350, 58, CENTER); cv.text(tr("Teraz już tylko w dół albo po płaskim.", "Downhill or flat from here."), 240, 396, 28, CENTER, false); grid({"speed", "alt", "remain", "eta"}, 480, 320, false); return; }
  auto& c = route.climbs[i]; bool on = p >= c.a; cv.text(tr("Podjazd ", "Climb ") + std::to_string(i + 1) + tr(" z ", " of ") + std::to_string(route.climbs.size()), 12, 254, 36); cv.text(on ? tr("śr. ", "avg ") + num(c.pct, 1) + "%" : tr("za ", "in ") + nearS(c.a - p), 468, 254, 36, RIGHT);
  profile(c.a, c.b, 270, 190, p); cv.rect(0, 460, 480, 2); float L = (c.b - c.a) / 5;
  for (int k = 0; k < 5; k++) { float g = (route.ele(c.a + (k + 1) * L) - route.ele(c.a + k * L)) / L * 100; bool cur = p >= c.a + k * L && p < c.a + (k + 1) * L; if (cur) cv.rect(k * 96, 462, 96, 42); cv.text(num(g, 0) + "%", k * 96 + 48, 494, 28, CENTER, true, cur ? WHITE : BLACK); if (k) cv.rect(k * 96, 462, 2, 42); }
  cv.rect(0, 504, 480, 2); float f = std::max(p, c.a), left = std::max(0.f, c.b - f), up = std::max(0.f, route.ele(c.b) - route.ele(f));
  auto q = [&](const char* t, const char* u, const std::string& s, int x) { cv.text(t, x + 12, 534, 24, LEFT, false); cv.text(u, x + 228, 534, 24, RIGHT, false); cv.text(s, x + 120, 618, 92, CENTER, true, BLACK, 216); };
  q(tr("Do szczytu", "To the top"), left < 1000 ? "m" : "km", left < 1000 ? num(roundf(left / 10) * 10, 0) : num(left / 1000, 1), 0); q(tr("W górę", "To climb"), "m", num(up, 0), 240);
  cv.rect(239, 506, 2, 294); cv.rect(0, 654, 480, 2); cell("grade", 0, 654, 240, 144); cell("vam", 240, 654, 240, 144);
}
void App::pCompass() {
  float h = ride.heading, cx = 240, cy = 240, r = 172; cv.ring(cx, cy, r + 1, 3);
  for (int a = 0; a < 360; a += 15) { float t = a * RAD - h, s = sinf(t), c = -cosf(t), l = a % 45 ? 12 : 20; cv.line(cx + s * (r - 1), cy + c * (r - 1), cx + s * (r - l), cy + c * (r - l), a % 45 ? 3 : 5, BLACK, false); if (a % 90 == 0) cv.rotGlyph("NESW"[a / 90], cx + s * (r - 42), cy + c * (r - 42), 46, t); }
  if (ride.st.started && ride.st.la0 != 0 && ride.hasPos()) {
    float b = bearing(ride.lat(), ride.lon(), ride.st.la0, ride.st.lo0) - h, c = cosf(b), s = sinf(b); auto R = [&](float x, float y) { return Pt{cx + x * c - y * s, cy + x * s + y * c}; };
    Pt t[7] = {R(0, -104), R(26, -52), R(9, -58), R(9, 0), R(-9, 0), R(-9, -58), R(-26, -52)}; cv.poly(t, 7, HALF); for (int i = 0; i < 7; i++) cv.line(t[i].x, t[i].y, t[(i + 1) % 7].x, t[(i + 1) % 7].y, 3);
  }
  Pt m[3] = {{cx, cy - r - 20}, {cx + 13, cy - r + 6}, {cx - 13, cy - r + 6}}; cv.poly(m, 3); cv.disc(cx, cy, 51); cv.disc(cx, cy, 48, WHITE); cv.text(value("head") + (s_.fix ? "°" : ""), 240, 256, 46, CENTER);
  cv.text(tr("Szara strzałka wskazuje start", "Grey arrow points to the start"), 240, 446, 24, CENTER, false); cv.rect(0, 460, 480, 2);
  if (s_.fix) { char b[64]; snprintf(b, sizeof b, "%.5f %c   %.5f %c", fabs(s_.lat), s_.lat < 0 ? 'S' : 'N', fabs(s_.lon), s_.lon < 0 ? 'W' : 'E'); cv.text(b, 240, 502, 36, CENTER, true, BLACK, 460); cv.text(tr("dokładność ok. ", "accuracy about ") + num(std::max(2.f, s_.hdop * 2.5f), 0) + " m", 240, 530, 24, CENTER, false); }
  else { cv.text(tr("brak pozycji", "no position"), 240, 502, 36, CENTER); cv.text(tr("szukam satelitów", "searching for satellites"), 240, 530, 24, CENTER, false); }
  grid({"home", "sats", "alt", "sun"}, 542, 258, false);
}
void App::pLaps() {
  cv.text(tr("Okrążenia", "Laps"), 12, 78, 36); cv.text(cfg.lapKm ? tr("auto co ", "auto every ") + std::to_string(cfg.lapKm) + " km" : tr("ręcznie", "manual"), 468, 78, 24, RIGHT, false);
  static const int X[] = {36, 150, 290, 390, 468}; const char* H[] = {tr("Nr", "No."), "km", tr("Czas", "Time"), "km/h", "m"}; cv.rect(0, 92, 480, 2); for (int i = 0; i < 5; i++) cv.text(H[i], X[i], 122, 24, i ? RIGHT : CENTER, false); cv.rect(0, 132, 480, 2);
  auto sp = [](const Lap& l) { return l.moving > 0 ? l.dist / l.moving : 0; }; auto& st = ride.st; float best = 0; for (int i = 0; i < st.nlaps; i++) best = std::max(best, sp(st.laps[i]));
  for (int i = 0; i < 10 && i <= st.nlaps; i++) {
    int n = st.nlaps - i; const Lap& l = i ? st.laps[n] : st.cur; int y = 132 + i * 62; if (!i) cv.rect(0, y, 480, 62); Pat c = i ? BLACK : WHITE;
    std::string v[] = {std::to_string(n + 1), num(l.dist / 1000, 2), hms(l.moving), num(sp(l) * 3.6f, 1), num(l.asc, 0)}; for (int k = 0; k < 5; k++) cv.text(v[k], X[k], y + 43, 36, k ? RIGHT : CENTER, true, c);
    if (i) { cv.rect(0, y + 61, 480, 1); if (sp(l) == best && st.nlaps > 1) cv.frame(300, y + 8, 94, 46); }
  }
  cv.text(tr("Ramka: najszybsze okrążenie", "Framed: fastest lap"), 240, 786, 20, CENTER, false);
}
void App::soft(const char* a, const char* b, const char* c) { cv.rect(0, 752, 480, 48, WHITE); cv.rect(0, 752, 480, 2); const char* t[] = {a, b, c}; for (int i = 0; i < 3; i++) { cv.text(t[i], 80 + i * 160, 785, 28, CENTER); if (i) cv.rect(i * 160, 752, 2, 48); } }
void App::rMenu() {
  cv.rect(0, 40, 480, 64); cv.text(sub_ == "start" ? tr("Dokąd jedziesz?", "Where to?") : sub_ == "trasa" ? tr("Wybierz trasę", "Choose a route") : sub_ == "czujniki" ? tr("Czujniki", "Sensors") : sub_ == "telefon" ? tr("Telefon", "Phone") : sub_ == "punkty" ? tr("Woda i sklepy", "Water and shops") : sub_ == "powrot" ? retro ? tr("Zakończyć powrót?", "Stop returning?") : tr("Wrócić do startu?", "Back to the start?") : "Menu", 16, 86, 46, LEFT, true, WHITE);
  auto m = menu(); int n = m.size(); sel_ = clampv(sel_, 0, n - 1); int top = clampv(sel_ - 3, 0, std::max(0, n - 7));
  for (int i = top; i < n && i < top + 7; i++) { int k = i - top, y = 104 + k * 84; bool o = i == sel_; if (o) cv.rect(0, y + (k ? 0 : 4), 480, k ? 84 : 80); Pat c = o ? WHITE : BLACK; bool b = !m[i].b.empty(); cv.text(cv.cut(m[i].a, 36, 456), 16, y + (b ? 42 : 54), 36, LEFT, true, c); if (b) cv.text(cv.cut(m[i].b, 24, 450, false), 16, y + 71, 24, LEFT, false, c); if (!o) cv.rect(0, y + 83, 480, 1); }
  if (n > 7) { int h = 588 * 7 / n; cv.rect(474, 104 + 588 * top / n, 6, h); }
  soft(tr("w górę", "up"), sub_ == "start" && sel_ < n - 1 ? tr("jedź", "ride") : tr("wybierz", "select"), tr("w dół", "down"));
}
void App::rPause() {
  cv.rect(0, 360, 480, 440, WHITE); cv.rect(0, 360, 480, 70); cv.text(askEnd_ ? tr("Zakończyć jazdę?", "Finish the ride?") : tr("Pauza", "Paused"), 240, 413, 58, CENTER, true, WHITE, 460);
  const char* f[] = {"dist", "moving", "avg", "asc"}; for (int i = 0; i < 4; i++) cell(f[i], i % 2 * 240, 436 + i / 2 * 150, 240, 146);
  cv.rect(239, 430, 2, 322); cv.rect(0, 582, 480, 2); askEnd_ ? soft(tr("nie", "no"), tr("wznów", "resume"), tr("tak", "yes")) : soft(tr("zakończ", "finish"), tr("wznów", "resume"), "menu");
}
void App::shape(const std::vector<int32_t>& trk_, int x, int y, int w, int h) {
  if (trk_.size() < 4) return;
  int32_t a = trk_[0], b = trk_[1], c = a, d = b; for (size_t i = 0; i < trk_.size(); i += 2) { a = std::min(a, trk_[i]); c = std::max(c, trk_[i]); b = std::min(b, trk_[i + 1]); d = std::max(d, trk_[i + 1]); }
  float k = mLon(a * 1e-7) / M_LAT, W = std::max(1.f, (d - b) * k), H = std::max(1.f, (float)(c - a)), s = std::min(w / W, h / H); std::vector<Pt> p;
  for (size_t i = 0; i < trk_.size(); i += 2) { Pt q{x + w / 2 + ((trk_[i + 1] - b) * k - W / 2) * s, y + h / 2 - ((trk_[i] - a) - H / 2) * s}; if (p.empty() || hypotf(q.x - p.back().x, q.y - p.back().y) > 1.5f) p.push_back(q); }
  cv.polyline(p.data(), p.size(), 6);
}
void App::rEnd() { cv.rect(0, 40, 480, 70); cv.text(tr("Jazda zapisana", "Ride saved"), 240, 92, 46, CENTER, true, WHITE); 
  uint32_t zs = 0, zm = 1; for (auto z : ride.st.zone) { zs += z; zm = std::max(zm, z); }
  if (zs > 60) { shape(trk_, 30, 124, 420, 104); for (int i = 0; i < 5; i++) { int h = std::max(2, (int)(46 * ride.st.zone[i] / zm)), x = i * 96; cv.rect(x + 10, 308 - h, 76, h, i < 2 ? QUARTER : i < 3 ? HALF : BLACK); cv.text("Z" + std::to_string(i + 1), x + 48, 302 - h, 20, CENTER); cv.text(std::to_string((ride.st.zone[i] + 30) / 60) + " min", x + 48, 332, 20, CENTER, false); } }
  else shape(trk_, 30, 130, 420, 190);
  cv.rect(0, 340, 480, 2); grid({"dist", "moving", "avg", "asc", "max", "kcal"}, 340, 340, false); cv.rect(0, 680, 480, 2); cv.text(endMsg_, 240, 726, 28, CENTER, true, BLACK, 460); soft(tr("nowa jazda", "new ride"), "menu", tr("uśpij", "sleep")); }
void App::rSleep() {
  bool ac = ride.st.started; std::unique_ptr<Last> l(new Last); std::string b;
  if (ac) sum(*l); else if (sd_ && readAll(root_ + "/last.bin", b, sizeof(Last)) && b.size() == sizeof(Last)) memcpy(l.get(), b.data(), sizeof(Last)); else l->magic = 0;
  bool full = l->magic == 0x3154534C && l->crc == crc32(l.get(), offsetof(Last, crc)) && l->n >= 0 && l->n <= 300;
  std::string foot = tr("Przebieg ", "Odometer ") + value("odo") + " km" + (s_.batt >= 0 ? tr("   Bateria ", "   Battery ") + std::to_string(s_.batt) + "%" : "");
  if (!full && lastDist_ <= 0) { cv.text(tr("Dobranoc", "Good night"), 240, 380, 92, CENTER); cv.text(foot, 240, 440, 28, CENTER, false); }
  else {
    cv.rect(0, 0, 480, 64); cv.text(ac ? tr("Jazda wstrzymana", "Ride paused") : tr("Ostatnia jazda", "Last ride"), 16, 46, 46, LEFT, true, WHITE, 300);
    float d = full ? l->dist : lastDist_, m = full ? l->moving : lastMov_;
    if (full && l->at) {
      static const char *PL[] = {"sty", "lut", "mar", "kwi", "maj", "cze", "lip", "sie", "wrz", "paź", "lis", "gru"}, *GB[] = {"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};
      Civil c = civil(l->at); cv.text(std::to_string(c.d) + " " + (EN ? GB : PL)[c.mo - 1] + ", " + hm(l->at), 464, 43, 28, RIGHT, false, WHITE);
    }
    if (full) shape(std::vector<int32_t>(l->p, l->p + 2 * l->n), 30, 84, 420, 216);
    std::string v = kmS(d); int w = cv.width(v, 150); cv.text(v, 240 - 24, 430, 150, CENTER); cv.text("km", 240 - 24 + w / 2 + 10, 430, 36, LEFT, false);
    std::string s[] = {hms(m), num(m > 0 ? d / m * 3.6f : 0, 1), num(l->asc, 0), num(l->mx * 3.6f, 1), l->hr ? std::to_string(l->hr) : "--", num(l->kcal, 0)}; const char* id[] = {"moving", "avg", "asc", "max", "hravg", "kcal"};
    for (int i = 0; i < (full ? 6 : 2); i++) { int x = i % 2 * 240, y = 456 + i / 2 * 84; if (!(i % 2)) cv.rect(0, y, 480, 2); else cv.rect(239, y, 2, 84); cell(id[i], x, y, 240, 84, false, &s[i]); }
    cv.rect(0, full ? 708 : 540, 480, 2); cv.text(foot, 240, 744, 28, CENTER, false, BLACK, 460);
  }
  cv.text(tr("Naciśnij dowolny przycisk", "Press any button"), 240, 784, 28, CENTER);
}
void App::render() {
  dirty = false; cv.clear();
  if (mode == Mode::SLEEP) { rSleep(); return; }
  bar();
  if (mode == Mode::UPDATE) { cv.text(tr("Aktualizacja", "Updating"), 240, 330, 72, CENTER, true, BLACK, 440); cv.text(tr("Nie wyłączaj licznika.", "Keep the computer on."), 240, 400, 36, CENTER, false); cv.text(tr("Zaraz uruchomi się ponownie.", "It will restart by itself."), 240, 446, 36, CENTER, false); }
  else if (mode == Mode::MENU) rMenu(); else if (mode == Mode::END) rEnd();
  else {
    bool t = banner(); int y = t ? 124 : 40;
    if (page == 0) { if (t) turn(40); grid(cfg.p0, y, 764 - y, true); cv.rect(0, 764, 480, 2); std::string st = street_.empty() ? tr("droga bez nazwy", "unnamed road") : street_;
      if (race.live()) { std::string r = raceText() + tr(" do rekordu", " vs best"); int w = cv.width(r, 28) + 24; cv.rect(480 - w, 766, w, 34); cv.text(r, 468, 793, 28, RIGHT, true, WHITE); cv.text(cv.cut(st, 28, 456 - w, false), 12, 792, 28, LEFT, false); }
      else cv.text(cv.cut(st, 28, 456, false), 240, 792, 28, CENTER, false); }
    if (page == 1) { if (t) turn(40); pMap(y, 690 - y); cv.rect(0, 690, 480, 2); int n = cfg.p1.size(), w = 480 / n; for (int i = 0; i < n; i++) { cell(cfg.p1[i], i * w, 692, w, 106); if (i) cv.rect(i * w - 1, 692, 2, 108); } }
    if (page == 2) pClimb();
    if (page == 3) grid(cfg.p3, 40, 760, false);
    if (page == 4) pCompass();
    if (page == 5) pLaps();
    if (mode == Mode::PAUSE) rPause();
  }
  if (pass_) { cv.rect(20, 230, 440, 300); cv.rect(24, 234, 432, 292, WHITE); cv.text(tr("Kod parowania", "Pairing code"), 240, 300, 46, CENTER); char b[16]; snprintf(b, sizeof b, "%06u", (unsigned)pass_); cv.text(b, 240, 420, 120, CENTER, true, BLACK, 420); cv.text(tr("Wpisz go w telefonie", "Enter it on your phone"), 240, 490, 28, CENTER, false); }
  else if (toastT_ > 0) { cv.rect(30, 600, 420, 76); cv.rect(34, 604, 412, 68, WHITE); cv.text(cv.cut(toast_, 36, 400), 240, 651, 36, CENTER); }
}
}
