// Wywolywanie zdarzen przyciskami na stronie: stawia rowerzyste we wlasciwym miejscu i szybko przewija jazde, reszte robi prawdziwy program licznika.
namespace bm {
struct Pokaz {
  App& a; Rider& rd; std::string root; int left = 0; size_t nClimb = 0, nCue = 0, nVia = 0; bool turnMap = false, forced = false;
  template <class F> bool run(int n, F ok) { for (int i = 0; i < n; i++) { if (ok()) return true; a.tick(rd.step()); } return ok(); }
  void run(int n) { run(n, [] { return false; }); }
  void quiet() { a.toast_.clear(); a.toastT_ = 0; }
  bool lost = false;  // jedzie zle; gdy licznik znajdzie objazd, rowerzysta go slucha
  void calm() { rd.off = rd.stop = lost = false; rd.road.clear(); rd.gps = true; rd.low = -1; left = 0; }  // koniec wymuszonej sytuacji
  void step() {
    if (left && !--left) calm();
    if (lost && a.detour().ok()) { rd.take(a.detour()); lost = false; } else if (lost && rd.road.ok() && rd.rp > rd.road.len() - 12) rd.stop = true;
  }
  /** Skreca z trasy w boczna droge. Kierunek wybiera sam, na podstawie mapy. */
  bool wrong(float at) {
    jump(at); double x, y, u, v; rd.r.at(rd.d, x, y); rd.r.at(rd.d + 30, u, v); float h = bearing(x, y, u, v);
    for (float dist : {500.f, 800.f}) for (float w : {1.57f, -1.57f, .9f, -.9f}) {
      Nav n(root); n.begin(x, y, h, true); n.toPoint(x + cosf(h + w) * dist / M_LAT, y + sinf(h + w) * dist / mLon(x), ""); int k; while (!(k = n.step(1000))) {}
      if (k < 0 || n.out.len() < 350 || n.out.len() > 1600) continue;
      int away = 0; for (float q = 0; q < n.out.len(); q += 10) { double p, o; n.out.at(q, p, o); float m = 1e9; for (float z = std::max(0.f, rd.d - 1500); z < std::min(rd.r.len(), rd.d + 3000); z += 15) { double c, d; rd.r.at(z, c, d); m = std::min(m, (float)distM(p, o, c, d)); } if (m > 60) away++; }
      if (away < 25) continue;
      rd.take(n.out); rd.rp = 0; lost = true; return true;
    }
    return false;
  }                                       // raz na sekunde jazdy
  /** Objazd prowadzi dalej, a nie z powrotem, i jest na tyle dlugi, ze widac go na mapie. */
  bool onward() {
    auto& v = a.detour(); if (v.len() - v.pos < 300) return false;
    double p, q, r, s; v.at(v.pos, p, q); v.at(v.pos + 25, r, s); if (cosf(bearing(p, q, r, s) - a.ride.heading) < .3f) return false;
    auto c = v.next(); return !c || abs(c->turn * 2) < 130;
  }
  void ready(bool route = false) {  // bez trasy: ekran zostaje taki, jaki byl, bo komunikaty go nie zmieniaja
    int page = a.page, back = a.back_; float tk = a.turnK_, ck = a.climbK_;
    calm(); rd.side_ = 0; if (forced) { a.cfg.turnMap = turnMap; forced = false; }
    if (a.mode == Mode::END) { a.ride.st.reset(); a.trk_.clear(); }
    if (a.scan_) { a.scan_ = false; a.hal_.scan(false); }
    a.mode = Mode::RIDE; a.sub_.clear(); a.pass_ = 0; a.tgt_.on = a.wait_ = false; a.idle_ = 0; a.back_ = -1; a.turnK_ = a.climbK_ = -1;
    if (!a.s_.utc || !a.s_.fix) run(2);
    if (route && (a.cfg.route != "krakow.bmr" || !a.route.ok() || a.retro)) a.loadRoute("krakow.bmr"); else if (a.retro) { a.loadRoute(a.cfg.route); run(1); }
    if (!a.ride.st.started) a.startRide(); else if (!a.ride.st.running) { a.ride.resume(); a.fit_.event(a.s_.utc, true); }
    bool far = rd.d > rd.r.len() - 300; if (far) jump(rd.r.len() * .3f);
    if (rd.v < 4) { rd.v = 6; run(5); }
    if (route) a.page = 0; else if (far) a.page = page; else { a.page = page; a.back_ = back; a.turnK_ = tk; a.climbK_ = ck; }
    a.full = a.dirty = true; quiet();
  }
  void jump(float d) {  // bez zaliczania skoku jako podjazdu ani sladu
    rd.d = clampv(d, 0.f, rd.r.len() - 60); rd.v = 6; a.trk_.clear(); a.route.on = a.route.everOn = false; a.race.off(); a.goal_ = false; a.beepC_ = a.beepK_ = a.climbK_ = a.turnK_ = -1; a.back_ = -1;
    for (int i = 0; i < 6; i++) { a.ride.al.hold(); a.tick(rd.step()); } a.page = 0; a.back_ = -1; quiet();
  }
  void rival(float ahead) {  // udawany rekord trasy, od ktorego jestes szybszy o tyle sekund
    auto& r = a.race; r.begin(root + "/ghosts/pokaz.gho", a.route.len()); if (r.rec_.empty()) return;
    r.best_.assign(r.rec_.size(), 0); for (size_t i = Race::MARK; i < r.best_.size(); i++) r.best_[i] = (i - Race::MARK) * Race::STEP / 6;
    float p = a.route.pos, m = a.ride.st.tot.moving; r.last_ = (int)(p / Race::STEP); r.pp_ = p; r.pm_ = m; r.rec_[Race::MARK] = m + ahead - (p - Race::MARK * Race::STEP) / 6;
  }
  void toCue(float before) {
    auto& c = a.route.cues; for (size_t k = 0; k < c.size(); k++) { auto& q = c[nCue++ % c.size()]; if (abs(q.turn) < 20 || q.d < 300) continue; float d = q.d; jump(d - before - 110); run(80, [&] { return d - a.route.pos < before; }); return; }
  }
  bool phone(std::vector<uint8_t> m, const std::string& t) { m.insert(m.end(), t.begin(), t.end()); a.receive(m.data(), m.size()); if (!a.phone_) a.q_.clear(); return true; }
  void points() {
    double y = a.ride.lat(), x = a.ride.lon(); a.pois_ = a.map_.near(y, x, 4); if (!a.pois_.empty()) return;  // mapa bez punktow: przyklady
    auto add = [&](int type, const char* name, double dy, double dx) { Map::Poi p{}; p.type = type; p.name = name; p.lat = y + dy; p.lon = x + dx; p.dist = distM(y, x, p.lat, p.lon); a.pois_.push_back(p); };
    add(WATERPT, "", .002, .002); add(SHOP, "Sklep przykładowy", -.004, .003); add(BIKE, "Serwis przykładowy", .003, -.011);
  }
  bool show(const std::string& e) {
    auto say = [&](const char* pl, const char* en, int s = 8) { ready(); a.say(tr(pl, en), s); };
    if (e == "podjazd") { ready(true); a.cfg.climbAuto = true; auto& c = a.route.climbs; if (c.empty()) return false; float at = c[nClimb++ % c.size()].a; jump(at - 100); run(120, [&] { return a.page == 2 && a.route.pos > at + 25; }); quiet(); }
    else if (e == "skret") { ready(true); toCue(90); }
    else if (e == "mapa") { ready(true); turnMap = a.cfg.turnMap; forced = true; a.cfg.turnMap = true; toCue(120); }
    else if (e == "poza") { ready(true); jump(rd.r.len() * .5f); rd.off = true; run(60, [&] { return !a.route.on; }); left = 25; }
    else if (e == "objazd") {
      ready(true); bool ok = false; for (int i = 0; i < 79 && !ok; i++) { nVia = (nVia + 11) % 67; ok = wrong(rd.r.len() * (.1f + nVia * .0115f)) && (run(150, [&] { return a.detour().ok(); }), a.detour().ok()) && (i > 66 || onward()); }  // najpierw szuka miejsca, gdzie nie trzeba zawracac
      if (!ok) { calm(); return false; } a.page = 1; quiet();
    }
    else if (e == "wyscig") { ready(true); jump(rd.r.len() * .5f); rival(42); run(2); }
    else if (e == "cel") { ready(true); jump(rd.r.len() - 160); run(90, [&] { return a.goal_; }); }
    else if (e == "rekord") { ready(true); jump(rd.r.len() - 160); rival(42); run(90, [&] { return a.goal_; }); remove((root + "/ghosts/pokaz.gho").c_str()); }
    else if (e == "picie") say("Napij się", "Time to drink"); else if (e == "jedzenie") say("Zjedz coś", "Time to eat");
    else if (e == "okrazenie") { ready(); run(20); quiet(); a.key(0, true); }
    else if (e == "bateria") { ready(); a.lowSaid_ = false; rd.low = 10; run(1); left = 6; }
    else if (e == "gps") { ready(); rd.gps = false; run(2); left = 15; }
    else if (e == "wiadomosc") { ready(); phone({10}, tr("Jazda jest już na Stravie", "Your ride is on Strava")); }
    else if (e == "nowatrasa") { ready(); phone({9}, "krakow.bmr"); run(1); }
    else if (e == "karta") say("Błąd zapisu na kartę!", "SD card write error!", 10);
    else if (e == "autopauza") { ready(); a.ride.useAutopause = a.cfg.autopause = true; rd.stop = true; run(40, [&] { return a.ride.autoPaused; }); left = 20; }
    else if (e == "pauza") { ready(); a.key(1, false); }
    else if (e == "odzyskana") { ready(); a.key(1, false); a.say(tr("Odzyskano jazdę", "Ride recovered"), 8); }
    else if (e == "koniec") { ready(); if (a.trk_.size() < 40) run(90); a.finishRide(); quiet(); }
    else if (e == "wybor") { ready(); a.finishRide(); a.ride.st.reset(); a.trk_.clear(); quiet(); a.askStart(); }
    else if (e == "powrot") { ready(true); if (a.trk_.size() < 80) run(90); a.goBack(); run(2); }
    else if (e == "punkty") { ready(); points(); a.mode = Mode::MENU; a.sub_ = "punkty"; a.sel_ = 0; }
    else if (e == "prowadz") { ready(); points(); { auto& p = *std::min_element(a.pois_.begin(), a.pois_.end(), [](auto& x, auto& y) { return x.dist < y.dist; }); a.tgt_ = {true, p.lat, p.lon, p.name.empty() ? tr("Woda", "Water") : p.name}; } a.page = 1; run(2); }
    else if (e == "namiejscu") say("Jesteś na miejscu", "You have arrived");
    else if (e == "kod") { ready(); a.passkey(482915); }
    else if (e == "aktualizacja") { ready(); a.mode = Mode::UPDATE; }
    else if (e == "sen") { ready(); a.goSleep(); }
    else return false;
    a.full = a.dirty = true; return true;
  }
  void updated() { a.say(std::string(tr("Zaktualizowano do ", "Updated to ")) + VERSION, 10); }
};
}
