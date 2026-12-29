#include "app.h"
#include <algorithm>
#include <cstddef>
#include <dirent.h>
namespace bm {
// Telefon szuka tego napisu w pliku programu, zeby poznac jego wersje.
static const char FW_MARK[] = "WATTEVER-FW:1.5.4"; const char* const VERSION = FW_MARK + 12;
App::App(std::string root, Hal& h) : root_(root), hal_(h), map_(root) {}
void App::begin(bool sd) {
  sd_ = sd; if (!sd) { say(tr("Brak karty SD", "No SD card"), 1000000); return; }
  { std::string v; if (readAll(root_ + "/update.txt", v, 40)) { say(v == VERSION ? std::string(tr("Zaktualizowano do ", "Updated to ")) + VERSION : tr("Aktualizacja cofnięta", "Update rolled back"), 10); remove((root_ + "/update.txt").c_str()); } remove((root_ + "/firmware.bin").c_str()); }
  for (auto d : {"/rides", "/routes", "/maps", "/ghosts"}) ensureDir(root_ + d);
  if (!cfg.load(root_ + "/config.txt")) cfg.save(root_ + "/config.txt");
  std::string t; if (readAll(root_ + "/odo.txt", t, 200)) sscanf(t.c_str(), "%lf %f %f", &odo_, &lastDist_, &lastMov_);
  ride.totalKg = cfg.kg + cfg.bikeKg; ride.useAutopause = cfg.autopause; ride.lapKm = cfg.lapKm; ride.hrMax = cfg.hrMax; zoom = cfg.zoom;
  if (!cfg.route.empty()) { std::string r = cfg.route; if (!route.load(root_ + "/routes/" + r)) cfg.route.clear(); }
  recover();
}
// ---------- jazda ----------
struct StaFile { RideState st; uint32_t crc; };
void App::checkpoint() {
  if (!ride.st.started || !sd_) return;
  ride.st.fitBytes = fit_.sync();
  std::unique_ptr<StaFile> f(new StaFile); f->st = ride.st; f->crc = crc32(&f->st, sizeof f->st);
  char n[24]; snprintf(n, sizeof n, "/active%d.sta", sta_ ^= 1);
  FileH h(root_ + n, "wb"); bool ok = h && fwrite(f.get(), sizeof *f, 1, h) == 1 && !fflush(h);
  if (!ok || !fit_.ok()) say(tr("Błąd zapisu na kartę!", "SD card write error!"), 10);
}
void App::recover() {
  std::string fp = root_ + "/active.fit"; if (!exists(fp) && !exists(fp + ".tmp")) return;
  if (!exists(fp)) rename((fp + ".tmp").c_str(), fp.c_str());
  std::unique_ptr<StaFile> b, c(new StaFile);
  for (int i = 0; i < 2; i++) {
    char n[24]; snprintf(n, sizeof n, "/active%d.sta", i); FileH h(root_ + n, "rb");
    if (!h || fread(c.get(), sizeof *c, 1, h) != 1 || c->st.magic != STA_MAGIC || c->st.size != sizeof(RideState) || crc32(&c->st, sizeof c->st) != c->crc) continue;
    if (!b || c->st.records > b->st.records || (c->st.records == b->st.records && c->st.fitBytes >= b->st.fitBytes)) { b.swap(c); sta_ = i; if (!c) c.reset(new StaFile); }
  }
  if (b && b->st.started && fit_.resume(fp, b->st.fitBytes)) {
    ride.st = b->st; FitWriter::points(fp, b->st.fitBytes, [&](double a, double o) { addTrk(a, o); });
    if (ride.st.running) fit_.event(ride.st.lastUtc, false);
    if (cfg.drink) drank_ = ride.st.tot.moving / 60 / cfg.drink;
    if (cfg.eat) ate_ = ride.st.tot.moving / 60 / cfg.eat;
    ride.pause(); mode = Mode::PAUSE; say(tr("Odzyskano jazdę", "Ride recovered"));
  } else { char n[40]; for (int i = 1; i < 1000; i++) { snprintf(n, sizeof n, "/uszkodzona_%d.fit", i); if (!exists(root_ + n)) { rename(fp.c_str(), (root_ + n).c_str()); break; } } }
}
/** Kazda jazda zaczyna sie od pytania o trase. Ostatnio wybrana jest pierwsza, wiec drugie wcisniecie rusza. */
void App::askStart() {
  if (!sd_) { say(tr("Brak karty SD", "No SD card")); return; }
  listRoutes(); mode = Mode::MENU; sub_ = "start"; sel_ = 0; full = true;
}
void App::go(const std::string& f) {
  loadRoute(f); if (!f.empty() && !route.ok()) { listRoutes(); sel_ = 0; return; }
  tgt_.on = false;
  sub_.clear(); mode = Mode::RIDE; full = true; zoom = cfg.zoom; back_ = -1; turnK_ = climbK_ = -1; page = cfg.first == 2 ? route.ok() : cfg.first;
  if (s_.utc) startRide(); else wait_ = true;
}
/** Mapa przed skretem i ekran podjazdu pojawiaja sie same, potem wraca poprzedni ekran. Wcisniecie strzalki wylacza to do nastepnego skretu lub podjazdu. */
void App::autoView() {
  auto w0 = way(); auto c = cfg.turnMap && w0 ? w0->next() : nullptr; if (c && c->d - w0->pos >= 150) c = nullptr;
  const Climb* k = nullptr; if (cfg.climbAuto && cfg.shows(2) && route.on) for (auto& q : route.climbs) if (route.pos >= q.a - 30 && route.pos < q.b) k = &q;
  if (!c && turnK_ > -2) turnK_ = -1;
  if (turnK_ == -2) turnK_ = c ? -c->d - 3 : -1;  // strzalka: ten skret i podjazd juz pominiete
  if (climbK_ == -2) climbK_ = k ? -k->a - 3 : -1;
  bool cs = c && turnK_ != -c->d - 3, ks = k && climbK_ != -k->a - 3; int w = cs ? 1 : ks ? 2 : -1;
  if (mode != Mode::RIDE) return;
  if (w < 0) { if (back_ >= 0) { page = back_; back_ = -1; dirty = true; } return; }
  if (back_ < 0) back_ = page;
  if (page != w) { page = w; dirty = true; }
}
void App::startRide() {
  wait_ = false; if (!sd_) { say(tr("Brak karty SD", "No SD card")); return; }
  ride.start(s_.utc); trk_.clear(); goal_ = false; drank_ = ate_ = 0; beginRace();
  for (auto n : {"/active0.sta", "/active1.sta"}) remove((root_ + n).c_str());
  if (!fit_.begin(root_ + "/active.fit", s_.utc, hal_.serial())) { ride.st.reset(); say(tr("Błąd karty SD", "SD card error")); return; }
  fit_.event(s_.utc, true); checkpoint(); say(s_.fix ? tr("Start!", "Go!") : tr("Start, szukam GPS", "Started, no GPS yet"));
}
void App::doLap(int trig) { auto& l = ride.st.laps[ride.st.nlaps - 1]; fit_.lap(l, ride.st.lastUtc, ride.st.nlaps - 1, trig, ride.lat(), ride.lon()); }
void App::finishRide() {
  if (ride.st.running) { ride.pause(); fit_.event(ride.st.lastUtc, false); }
  if (ride.lap() || !ride.st.nlaps) { if (!ride.st.nlaps) ride.st.laps[ride.st.nlaps++] = ride.st.cur; doLap(7); }
  uint32_t t = local(ride.st.startUtc); bool ok = fit_.finish(ride.st, t - ride.st.startUtc);
  Civil c = civil(t); char n[64]; snprintf(n, sizeof n, "/rides/%04d-%02d-%02d_%02d%02d%02d.fit", c.y, c.mo, c.d, c.h, c.mi, c.s);
  std::string to = root_ + n; for (int i = 2; exists(to) && i < 100; i++) to = root_ + std::string(n, strlen(n) - 4) + "_" + std::to_string(i) + ".fit";
  ok = !rename((root_ + "/active.fit").c_str(), to.c_str()) && ok;
  if (ok) for (auto x : {"/active0.sta", "/active1.sta"}) remove((root_ + x).c_str());
  odo_ += ride.st.tot.dist / 1000; lastDist_ = ride.st.tot.dist; lastMov_ = ride.st.tot.moving; saveOdo(); saveLast();
  mode = Mode::END; full = true; endT_ = 0; endMsg_ = !ok ? tr("Błąd zapisu, sprawdź kartę!", "Save error, check the card!") : phone_ ? tr("Wysyłam do telefonu…", "Sending to phone…") : tr("Wyślę, gdy telefon będzie w pobliżu", "Will send when phone is near");
}
/** Podsumowanie jazdy razem z ksztaltem sladu, rozrzedzonym do 300 punktow. */
void App::sum(Last& l) const {  // 2,4 KB: bez kopii na stosie
  memset(&l, 0, sizeof l); auto& t = ride.st.tot; l.magic = 0x3154534C; l.at = local(ride.st.startUtc); l.dist = t.dist; l.moving = t.moving; l.asc = t.asc; l.mx = t.mx; l.kcal = ride.kcal(); l.hr = t.hrn ? t.hrs / t.hrn : 0;
  size_t n = trk_.size() / 2, m = std::min<size_t>(n, 300); for (size_t i = 0; i < m; i++) { size_t k = m < 2 ? 0 : i * (n - 1) / (m - 1); l.p[2 * i] = trk_[2 * k]; l.p[2 * i + 1] = trk_[2 * k + 1]; }
  l.n = m; l.crc = crc32(&l, offsetof(Last, crc));
}
void App::saveLast() { std::unique_ptr<Last> l(new Last); sum(*l); if (sd_) writeAtomic(root_ + "/last.bin", l.get(), sizeof *l); }
void App::saveOdo() { char b[80]; int n = snprintf(b, sizeof b, "%.3f %.0f %.0f\n", odo_, lastDist_, lastMov_); if (sd_) writeAtomic(root_ + "/odo.txt", b, n); }
void App::saveCfg() { ride.totalKg = cfg.kg + cfg.bikeKg; ride.useAutopause = cfg.autopause; ride.lapKm = cfg.lapKm; if (sd_) cfg.save(root_ + "/config.txt"); }
void App::addTrk(double a, double b) {
  int32_t x = (int32_t)(a * 1e7), y = (int32_t)(b * 1e7); size_t n = trk_.size();
  if (n && distM(trk_[n - 2] * 1e-7, trk_[n - 1] * 1e-7, a, b) < 12) return;
  if (n > 80000) { size_t k = 0; for (size_t i = 0; i < n; i += 4) { trk_[k++] = trk_[i]; trk_[k++] = trk_[i + 1]; } trk_.resize(k); }
  trk_.push_back(x); trk_.push_back(y);
}
void App::loadRoute(const std::string& f) {
  dropVia(); route.clear(); race.off(); retro = goal_ = false; beepK_ = beepC_ = turnK_ = climbK_ = -1; cfg.route = f;
  if (!f.empty() && (f.find('/') != std::string::npos || !route.load(root_ + "/routes/" + f))) { cfg.route.clear(); say(tr("Nie mogę wczytać trasy", "Can't load the route")); }
  saveCfg(); dirty = true; if (ride.st.started && mode != Mode::END) beginRace();
}
void App::beginRace() { if (route.ok() && !retro && sd_) race.begin(root_ + "/ghosts/" + cfg.route + ".gho", route.len()); else race.off(); }
std::string App::raceText() const { int d = (int)lroundf(fabsf(race.delta())); char b[16]; snprintf(b, sizeof b, "%s%d:%02d", !d ? "" : race.delta() > 0 ? "+" : "-", d / 60, d % 60); return b; }
/** Prowadzi z powrotem po wlasnym sladzie; wybrana wczesniej trasa zostaje w ustawieniach. */
void App::goBack() {
  if (retro) { loadRoute(cfg.route); say(tr("Powrót zakończony", "Return ended")); return; }
  if (trk_.empty()) { say(tr("Czekam na GPS", "Waiting for GPS")); return; }
  auto t = trk_; if (ride.hasPos()) { t.push_back((int32_t)(ride.lat() * 1e7)); t.push_back((int32_t)(ride.lon() * 1e7)); }
  Route r; r.back(t); if (r.len() < 100) { say(tr("Jesteś przy starcie", "You are at the start")); return; }
  dropVia(); route = std::move(r); route.name = tr("Powrót do startu", "Back to start"); race.off(); tgt_.on = goal_ = false; retro = true; beepK_ = turnK_ = climbK_ = -1; page = 1; back_ = -1; say(tr("Prowadzę do startu", "Heading back to start"));
}
void App::cuesSound(bool was) {
  if (was && !route.on && !tgt_.on) { beep(Beep::OFF); say(tr("Poza trasą", "Off route")); }
  auto w = way(); auto c = w ? w->next() : nullptr; if (c && c->d != beepK_ && c->d - w->pos < std::max(80.f, ride.speed * 10)) { beepK_ = c->d; beep(Beep::TURN); }
  if (route.on) for (auto& q : route.climbs) if (route.pos >= q.a && route.pos < q.b && q.a != beepC_) { beepC_ = q.a; if (q.b - route.pos > 100) beep(Beep::CLIMB); }
}
/** Raz na sekunde: czy potrzebny jest objazd, czy jedziesz po nim i czy trzeba policzyc go od nowa. */
void App::guide() {
  bool want = tgt_.on || (route.ok() && !route.on && ride.st.started && ride.st.running);
  if (!want || viaTo_.on != tgt_.on || (tgt_.on && (viaTo_.la != tgt_.la || viaTo_.lo != tgt_.lo))) { if (via_.ok()) dirty = true; dropVia(); viaTo_ = tgt_; if (!want) return; }
  offS_++; ridden_ += ride.speed; if (navIn_ > 0) navIn_--;
  if (via_.ok()) { via_.follow(ride.lat(), ride.lon(), ride.heading, ride.speed); if (via_.on) viaOff_ = 0; else if (++viaOff_ >= 6) { via_.clear(); viaOff_ = navIn_ = 0; dirty = true; } }
  if (nav_ || via_.ok() || navIn_ || (!tgt_.on && (offS_ < 10 || ride.speed < 1))) return;
  nav_.reset(new Nav(root_)); nav_->begin(ride.lat(), ride.lon(), ride.heading, ride.speed > 1.5f);
  if (tgt_.on) nav_->toPoint(tgt_.la, tgt_.lo, tgt_.name); else nav_->toRoute(route, route.everOn ? route.pos : 0, route.everOn ? ridden_ : 0, tr("na trasę", "to the route"));
}
bool App::work(int nodes) {
  if (!nav_) return false;
  int r = nav_->step(nodes); if (!r) return true;
  if (r > 0) { via_ = std::move(nav_->out); via_.follow(ride.lat(), ride.lon(), ride.heading, ride.speed); viaOff_ = 0; if (!tgt_.on) say(tr("Nowa droga na trasę", "New way to the route"), 4); dirty = true; } else navIn_ = 30;  // nie ma drogi albo mapy: sprobuj za pol minuty
  nav_.reset(); return false;
}
void App::listRoutes() {
  routes_.clear(); DIR* d = opendir((root_ + "/routes").c_str()); if (!d) return;
  while (auto e = readdir(d)) { std::string n = e->d_name; RouteFile r{n, "", 0}; if (n.size() > 4 && n.substr(n.size() - 4) == ".bmr" && Route::info(root_ + "/routes/" + n, r.name, r.len)) routes_.push_back(r); }
  closedir(d); std::sort(routes_.begin(), routes_.end(), [](auto& a, auto& b) { return a.name < b.name; });
}
void App::tick(const Sample& s) {
  s_ = s; ride.totalKg = cfg.kg + cfg.bikeKg; ride.useAutopause = cfg.autopause; ride.lapKm = cfg.lapKm; ride.hrMax = cfg.hrMax;
  bool run = ride.st.started && ride.st.running;
  uint32_t prevUtc = ride.st.lastUtc; ride.step(s);
  if (s.fix) {
    float was = route.pos; bool on = route.on;
    route.follow(s.lat, s.lon, ride.heading, ride.speed);
    if (on && !route.on) offT_ = 0;
    if (run) { cuesSound(on); race.step(route.pos, route.on, ride.st.tot.moving); }
    guide(); for (int i = 0; i < workPerTick && work(); i++) {}
    if (tgt_.on && (distM(s.lat, s.lon, tgt_.la, tgt_.lo) < 30 || (via_.ok() && via_.on && via_.len() - via_.pos < 12))) { tgt_.on = false; say(tr("Jesteś na miejscu", "You have arrived"), 6); beep(Beep::GOAL); }
    if (route.on && !goal_ && run && route.len() - route.pos < 25 && was > route.len() * .5f) {
      goal_ = true; float g = 0; std::string t = retro ? tr("Jesteś na starcie!", "Back at the start!") : tr("Cel osiągnięty!", "You have arrived!");
      if (race.finish(g) && g >= 1) { char b[48]; snprintf(b, sizeof b, tr("Rekord! O %d:%02d szybciej", "Record! %d:%02d faster"), (int)g / 60, (int)g % 60); t = b; }
      say(t, 8); beep(Beep::GOAL);
    }
    if (run) addTrk(s.lat, s.lon);
    if (offT_++ % 3 == 0) { street_ = map_.street(s.lat, s.lon, ride.heading, ride.speed > 1.5f); }
  }
  if (wait_) { if (s.utc) startRide(); else if (toastT_ < 2) say(tr("Start po złapaniu GPS", "Starts once GPS is ready"), 3); }
  if (run) {
    autoView(); int mn = ride.st.tot.moving / 60;
    if (cfg.drink && mn / cfg.drink != drank_) { if (mn / cfg.drink > drank_) { say(tr("Napij się", "Time to drink"), 8); beep(Beep::REMIND); } drank_ = mn / cfg.drink; }
    if (cfg.eat && mn / cfg.eat != ate_) { if (mn / cfg.eat > ate_) { say(tr("Zjedz coś", "Time to eat"), 8); beep(Beep::REMIND); } ate_ = mn / cfg.eat; }
    if (ride.pauseEdge) fit_.event(ride.st.lastUtc, !ride.autoPaused);
    if (ride.st.lastUtc > prevUtc && (!ride.autoPaused || sinceSync_ % 10 == 0)) { fit_.record(ride); ride.st.records++; }
    if (ride.lapDone) { doLap(2); auto& l = ride.st.laps[ride.st.nlaps - 1]; char b[64]; int m = l.moving; snprintf(b, sizeof b, tr("Okrążenie %d: %d:%02d", "Lap %d: %d:%02d"), ride.st.nlaps, m / 60, m % 60); say(b, 5); }
    if (++sinceSync_ >= 20) { sinceSync_ = 0; checkpoint(); }
  }
  still_ = ride.speed < .8f ? still_ + 1 : 0;
  bool act = (run && !ride.autoPaused) || ride.speed > 1.4f || transferring() || scan_ || pass_;
  idle_ = act ? 0 : idle_ + 1;
  if (idleSleep && mode != Mode::SLEEP && idle_ > cfg.sleepMin * 60 * (ride.st.started && mode != Mode::END ? 3 : 1)) goSleep();
  if (s.batt > 10) lowSaid_ = false; else if (s.batt >= 0 && !lowSaid_) { lowSaid_ = true; say(tr("Słaba bateria: 10%", "Low battery: 10%"), 8); }
  if (s.batt >= 0 && s.batt <= 2 && mode != Mode::SLEEP) goSleep();
  if (toastT_ > 0) toastT_--;
  if (phone_ && !get_ && !put_ && q_.size() < 4) sendStatus();
  if (mode != Mode::RIDE || toastT_ || ++tick_ >= cfg.refresh) { dirty = true; tick_ = 0; }
}
/** 0 = plik nadaje sie do wgrania. */
uint8_t App::checkUpdate() {
  if (ride.st.started && mode != Mode::END) return 6;
  if (s_.batt >= 0 && s_.batt < 20) return 7;
  FileH f(root_ + "/firmware.bin", "rb"); if (!f) return 2;
  std::vector<char> b(4096 + 32); size_t keep = 0, n; bool first = true, ok = false; const char* M = "WATTEVER-FW:"; std::string v;
  while ((n = fread(b.data() + keep, 1, 4096, f)) > 0) {
    n += keep; if (first && (uint8_t)b[0] != 0xE9) return 1;
    first = false; for (size_t i = 0; !ok && i + 24 < n; i++) if (b[i] == 'W' && !memcmp(&b[i], M, 12) && b[i + 12] >= '0' && b[i + 12] <= '9') { ok = true; for (size_t k = i + 12; k < i + 24 && b[k] > ' '; k++) v += b[k]; }
    keep = std::min<size_t>(n, 32); memmove(b.data(), b.data() + n - keep, keep);
  }
  if (!ok) return 1;
  return writeAtomic(root_ + "/update.txt", v.data(), v.size()) ? 0 : 3;
}
void App::runUpdate() {
  if (hal_.update(root_ + "/firmware.bin")) return;
  remove((root_ + "/firmware.bin").c_str()); remove((root_ + "/update.txt").c_str()); mode = Mode::RIDE; full = true; say(tr("Aktualizacja się nie udała", "The update failed"), 8);
}
void App::goSleep() {
  if (mode == Mode::END) ride.st.reset();
  if (ride.st.started && mode != Mode::END) { if (ride.st.running) { fit_.event(ride.st.lastUtc, false); ride.pause(); } checkpoint(); }
  if (scan_) { scan_ = false; hal_.scan(false); }
  dropVia(); askEnd_ = false; mode = Mode::SLEEP; full = dirty = sleepNow = true;
}
void App::found(const Sensor& s) { for (auto& f : found_) if (f.addr == s.addr) { f.hr |= s.hr; f.cad |= s.cad; if (!s.name.empty()) f.name = s.name; return; } if (found_.size() < 12) { found_.push_back(s); dirty = true; } }
// ---------- przyciski ----------
void App::key(int i, bool lg) {
  idle_ = 0; dirty = true; pass_ = 0; if (mode == Mode::UPDATE) return;
  auto openMenu = [&] { mode = Mode::MENU; sub_.clear(); sel_ = 0; };
  switch (mode) {
    case Mode::UPDATE: break;
    case Mode::SLEEP: mode = ride.st.started ? Mode::PAUSE : Mode::RIDE; full = true; break;
    case Mode::MENU: {
      auto m = menu(); int n = m.size(); if (sel_ >= n) sel_ = n - 1;
      if (i == 1 && lg) menuBack();
      else if (i == 1) { if (m[sel_].fn) m[sel_].fn(); } else sel_ = (sel_ + (i ? 1 : n - 1)) % n;
      break;
    }
    case Mode::PAUSE:
      if (askEnd_ && i != 1) { askEnd_ = false; if (i == 2) finishRide(); break; }  // "tak" pod innym przyciskiem niz "zakoncz": podwojne wcisniecie nie konczy jazdy
      askEnd_ = false;
      if (i == 1) { ride.resume(); fit_.event(s_.utc ? s_.utc : ride.st.lastUtc, true); mode = Mode::RIDE; if (lg) openMenu(); }
      else if (i == 0) askEnd_ = true; else openMenu();
      break;
    case Mode::END:
      if (i == 2) { goSleep(); break; }
      ride.st.reset(); trk_.clear();
      if (i == 1) openMenu(); else askStart();
      break;
    case Mode::RIDE:
      if (i == 1) {
        if (lg) { wait_ = false; openMenu(); } else if (wait_) { wait_ = false; say(tr("Start anulowany", "Start cancelled")); } else if (!ride.st.started) askStart();
        else { ride.pause(); fit_.event(ride.st.lastUtc, false); checkpoint(); mode = Mode::PAUSE; }
      } else if (!lg) { if (back_ >= 0) { turnK_ = climbK_ = -2; back_ = -1; } do page = (page + (i ? 1 : 5)) % 6; while (!cfg.shows(page)); }
      else if (i == 0) { if (ride.st.started && ride.lap()) { doLap(0); auto& l = ride.st.laps[ride.st.nlaps - 1]; char b[64]; int m = l.moving; snprintf(b, sizeof b, tr("Okrążenie %d: %d:%02d", "Lap %d: %d:%02d"), ride.st.nlaps, m / 60, m % 60); say(b); } }
      else if (page == 1) { static const char* z[] = {"100 m", "250 m", "500 m", "1 km"}; zoom = (zoom + 1) % 4; say(std::string(tr("Skala ", "Scale ")) + z[zoom]); } else page = 1;
  }
}
/** Podmenu wraca do menu, a menu i wybor trasy do jazdy. */
void App::menuBack() { if (scan_) { scan_ = false; hal_.scan(false); } if (!sub_.empty() && sub_ != "start") { sub_.clear(); sel_ = 0; } else mode = ride.st.started && !ride.st.running ? Mode::PAUSE : Mode::RIDE; }
std::vector<App::Item> App::menu() {
  std::vector<Item> m; char b[64];
  auto on = [](bool v) { return v ? std::string(tr("włączona", "on")) : std::string(tr("wyłączona", "off")); };
  if (sub_ == "start") {
    auto row = [&](const RouteFile& r) { snprintf(b, sizeof b, "%.1f km", r.len / 1000); std::string l = b, f = r.file; if (!EN) std::replace(l.begin(), l.end(), '.', ','); m.push_back({r.name, l, [this, f] { go(f); }}); };
    for (auto& r : routes_) if (r.file == cfg.route) row(r);
    m.push_back({tr("Bez trasy", "No route"), routes_.empty() ? tr("trasy wyślesz z telefonu", "send routes from your phone") : tr("tylko jazda i mapa", "just the ride and map"), [this] { go(""); }});
    for (auto& r : routes_) if (r.file != cfg.route) row(r);
  } else if (sub_ == "trasa") {
    for (auto& r : routes_) { snprintf(b, sizeof b, "%.1f km", r.len / 1000); std::string l = b; if (!EN) std::replace(l.begin(), l.end(), '.', ','); std::string f = r.file; m.push_back({r.name, f == cfg.route ? tr("wybrana", "selected") : l, [this, f] { loadRoute(f); if (route.ok()) say(tr("Trasa wczytana", "Route loaded")); mode = ride.st.started && !ride.st.running ? Mode::PAUSE : Mode::RIDE; page = 1; }}); }
    m.push_back({tr("Bez trasy", "No route"), cfg.route.empty() ? tr("wybrane", "selected") : "", [this] { loadRoute(""); mode = ride.st.started && !ride.st.running ? Mode::PAUSE : Mode::RIDE; }});
  } else if (sub_ == "czujniki") {
    m.push_back({tr("Tętno", "Heart rate"), cfg.hrAddr.empty() ? tr("brak", "none") : hrOn ? tr("połączony, wciśnij, żeby odłączyć", "connected, press to remove") : tr("szukam, wciśnij, żeby odłączyć", "searching, press to remove"), [this] { cfg.hrAddr.clear(); saveCfg(); hal_.sensorsChanged(); }});
    m.push_back({tr("Kadencja", "Cadence"), cfg.cadAddr.empty() ? tr("brak", "none") : cadOn ? tr("połączony, wciśnij, żeby odłączyć", "connected, press to remove") : tr("szukam, wciśnij, żeby odłączyć", "searching, press to remove"), [this] { cfg.cadAddr.clear(); saveCfg(); hal_.sensorsChanged(); }});
    m.push_back({scan_ ? tr("Szukam czujników…", "Searching…") : tr("Szukaj czujników", "Find sensors"), scan_ ? tr("włącz czujnik i poczekaj", "wake the sensor and wait") : "", [this] { found_.clear(); scan_ = !scan_; hal_.scan(scan_); }});
    if (scan_) for (auto& f : found_) { Sensor s = f; m.push_back({s.name.empty() ? s.addr : s.name, s.hr && s.cad ? tr("tętno i kadencja", "heart rate and cadence") : s.hr ? tr("tętno", "heart rate") : tr("kadencja", "cadence"), [this, s] { if (s.hr) cfg.hrAddr = s.addr; if (s.cad) cfg.cadAddr = s.addr; scan_ = false; hal_.scan(false); saveCfg(); hal_.sensorsChanged(); sel_ = 0; say(tr("Czujnik zapisany", "Sensor saved")); }}); }
  } else if (sub_ == "powrot") {  // pytanie; pierwsze i zaznaczone jest "Nie"
    m.push_back({retro ? tr("Tak, zakończ", "Yes, stop") : tr("Tak, prowadź", "Yes, guide me"), retro ? "" : route.ok() ? tr("zamiast obecnej trasy", "instead of the current route") : tr("tą samą drogą", "the way you came"), [this] { goBack(); mode = ride.st.started && !ride.st.running ? Mode::PAUSE : Mode::RIDE; }});
  } else if (sub_ == "telefon") {
    m.push_back({tr("Stan", "Status"), phone_ ? tr("połączony", "connected") : tr("czekam na aplikację", "waiting for the app"), nullptr});
    m.push_back({tr("Usuń sparowane telefony", "Remove paired phones"), tr("trzeba będzie sparować ponownie", "you will need to pair again"), [this] { hal_.forgetPhones(); say(tr("Telefony usunięte", "Phones removed")); }});
  } else if (sub_ == "punkty") {
    if (tgt_.on) m.push_back({tr("Zakończ prowadzenie", "Stop guiding"), tgt_.name, [this] { tgt_.on = false; mode = ride.st.started && !ride.st.running ? Mode::PAUSE : Mode::RIDE; }});
    for (auto& p : pois_) {
      std::string n = p.type == WATERPT ? tr("Woda pitna", "Drinking water") : p.type == SHOP ? tr("Sklep", "Shop") : tr("Serwis rowerowy", "Bike shop"), t = p.name.empty() ? n : p.name;
      float a = wrapPi(bearing(ride.lat(), ride.lon(), p.lat, p.lon) - ride.heading) * DEG; const char* w = fabsf(a) < 45 ? tr("przed Tobą", "ahead") : fabsf(a) > 135 ? tr("za Tobą", "behind") : a > 0 ? tr("w prawo", "right") : tr("w lewo", "left");
      std::string x = p.dist < 995 ? std::to_string((int)(p.dist / 10 + .5f) * 10) + " m" : [&] { snprintf(b, sizeof b, "%.1f km", p.dist / 1000); std::string q = b; if (!EN) std::replace(q.begin(), q.end(), '.', ','); return q; }();
      m.push_back({t, (p.name.empty() ? "" : n + ", ") + x + " " + w, [this, p, t] { tgt_ = {true, p.lat, p.lon, t}; mode = ride.st.started && !ride.st.running ? Mode::PAUSE : Mode::RIDE; page = 1; back_ = -1; }});
    }
    if (m.empty()) m.push_back({tr("Nic w pobliżu", "Nothing nearby"), ride.hasPos() ? tr("brak punktów w promieniu 3 km", "no points within 3 km") : tr("czekam na GPS", "waiting for GPS"), nullptr});
  } else {
    m.push_back({tr("Woda i sklepy", "Water and shops"), tgt_.on ? tgt_.name : tr("najbliżej Ciebie", "closest to you"), [this] { pois_ = ride.hasPos() ? map_.near(ride.lat(), ride.lon(), 4) : std::vector<Map::Poi>(); sub_ = "punkty"; sel_ = 0; }});
    m.push_back({tr("Trasa", "Route"), route.ok() ? route.name : tr("brak", "none"), [this] { listRoutes(); sub_ = "trasa"; sel_ = 0; }});
    if (retro || ride.st.started) m.push_back({retro ? tr("Zakończ powrót", "Stop returning") : tr("Wróć do startu", "Back to start"), retro ? "" : tr("tą samą drogą", "the way you came"), [this] { sub_ = "powrot"; sel_ = 0; }});
    m.push_back({tr("Czujniki", "Sensors"), std::to_string((int)hrOn + (int)cadOn) + tr(" z 2", " of 2"), [this] { sub_ = "czujniki"; sel_ = 0; }});
    m.push_back({tr("Telefon", "Phone"), phone_ ? tr("połączony", "connected") : tr("brak", "none"), [this] { sub_ = "telefon"; sel_ = 0; }});
    m.push_back({tr("Mapa", "Map"), cfg.north ? tr("północ u góry", "north up") : tr("kierunek jazdy", "heading up"), [this] { cfg.north = !cfg.north; saveCfg(); }});
    m.push_back({tr("Autopauza", "Auto pause"), on(cfg.autopause), [this] { cfg.autopause = !cfg.autopause; saveCfg(); }});
    m.push_back({tr("Automatyczne okrążenia", "Auto lap"), cfg.lapKm ? tr("co ", "every ") + std::to_string(cfg.lapKm) + " km" : tr("wyłączone", "off"), [this] { cfg.lapKm = cfg.lapKm == 0 ? 1 : cfg.lapKm < 5 ? 5 : cfg.lapKm < 10 ? 10 : 0; saveCfg(); }});
    m.push_back({"Język / Language", EN ? "English" : "Polski", [this] { EN = !EN; saveCfg(); }});
    m.push_back({tr("Uśpij licznik", "Sleep"), "", [this] { goSleep(); }});
  }
  // przy starcie na koncu, zeby drugie wcisniecie dalej ruszalo z trasa
  Item back{sub_ == "powrot" ? tr("Nie", "No") : tr("Powrót", "Back"), sub_ == "start" ? tr("bez rozpoczynania jazdy", "without starting a ride") : sub_.empty() ? tr("zamknij menu", "close the menu") : tr("do menu", "to the menu"), [this] { menuBack(); }};
  m.insert(sub_ == "start" ? m.end() : m.begin(), back);
  return m;
}
}
