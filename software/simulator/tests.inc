// Testy rdzenia: pelna jazda, awaria zasilania, protokol. Dolaczane do main.cpp.
static int bad_ = 0;
#define CHECK(c, ...) do { bool ok_ = (c); printf("%s %s", ok_ ? "ok  " : "BLAD", #c); printf("  " __VA_ARGS__); puts(""); if (!ok_) bad_++; } while (0)
static std::vector<std::vector<uint8_t>> ask(App& a, SimHal& h, std::vector<uint8_t> m, const std::string& p = "") { h.cap.clear(); m.insert(m.end(), p.begin(), p.end()); a.receive(m.data(), m.size()); for (int i = 0; i < 100000 && a.transferring(); i++) { size_t k = h.cap.size(); a.pump(); if (h.cap.size() == k) break; } a.pump(); return h.cap; }
static void le(std::vector<uint8_t>& v, uint32_t x) { for (int i = 0; i < 4; i++) v.push_back(x >> 8 * i); }
static std::vector<std::vector<uint8_t>> put(App& a, SimHal& h, const std::string& path, const std::string& data, uint32_t crcXor = 0) {
  std::vector<uint8_t> m{4}; le(m, data.size()); le(m, crc32(data.data(), data.size()) ^ crcXor); ask(a, h, m, path); std::vector<std::vector<uint8_t>> r;
  for (size_t i = 0; i < data.size(); i += 200) { std::vector<uint8_t> d{5}; le(d, i); r = ask(a, h, d, data.substr(i, 200)); } return r;
}
int runTests(App& app, SimHal& hal, Rider& rd, const std::string& root, const std::string& out) {
  ensureDir(out); app.idleSleep = false; int shot = 0; hal.capture = true;
  auto snap = [&](const char* n) { app.render(); char b[80]; snprintf(b, sizeof b, "/%02d_%s.pbm", shot++, n); pbm(app, out + b); };
  // zegar i kalendarz
  CHECK(fromCivil(2026, 12, 28, 0, 0, 0) == 1798416000); auto c = civil(1798416000 + 3661); CHECK(c.y == 2026 && c.mo == 12 && c.d == 28 && c.h == 1 && c.mi == 1 && c.s == 1);
  CHECK(euOffsetMin(fromCivil(2026, 3, 29, 0, 59, 59)) == 60); CHECK(euOffsetMin(fromCivil(2026, 3, 29, 1, 0, 0)) == 120); CHECK(euOffsetMin(fromCivil(2026, 10, 25, 1, 0, 0)) == 60);
  { uint32_t z = sunset(fromCivil(2026, 6, 21, 10, 0, 0), 50.06, 19.94); auto q = civil(z); CHECK(q.h == 18 && abs(q.mi - 53) <= 3, "Krakow 21.06: %d:%02d UTC (tablice: 18:53)", q.h, q.mi); }
  CHECK(crc32("123456789", 9) == 0xCBF43926);
  snap("gotowy"); app.key(1, false); CHECK(app.mode == Mode::MENU && !app.ride.st.started, "start pyta o trase"); snap("start_pusty");
  app.key(1, false); app.tick(Sample{}); CHECK(!app.ride.st.started, "bez czasu czeka"); app.key(1, false); app.tick(Sample{}); CHECK(app.mode == Mode::RIDE && !app.ride.st.started, "drugie wcisniecie anuluje");
  app.phone(true, 180); std::string rf; readAll("/proc/self/cmdline", rf); app.tick(rd.step());
  // protokol: trasa, zakazane sciezki, zepsute CRC
  { std::string t; readAll(root + "/../route.bmr", t); auto r = put(app, hal, "/routes/krakow.bmr", t); CHECK(!r.empty() && r.back()[0] == 0x89 && r.back()[1] == 0);
    r = put(app, hal, "/routes/zla.bmr", t, 1); CHECK(!r.empty() && r.back()[0] == 0x89 && r.back()[1] == 5); CHECK(!exists(root + "/routes/zla.bmr") && !exists(root + "/routes/zla.bmr.part"));
    for (auto p : {"/../x.fit", "/rides/../config.txt", "/odo.txt", "/active.fit"}) { std::vector<uint8_t> m{3}; le(m, 0); r = ask(app, hal, m, p); CHECK(!r.empty() && r[0][0] == 0x8F, "%s", p); }
    { SimHal h; h.capture = true; std::unique_ptr<App> q(new App(root + "/brak", h)); h.app = q.get(); q->idleSleep = false; q->begin(false); q->phone(true, 244);  // bez karty: lista tras pusta, reszta odrzucona, polaczenie zostaje
      r = ask(*q, h, {2}, "/routes"); CHECK(!r.empty() && r.back()[0] == 0x83 && r.back().size() == 5, "bez karty lista tras jest pusta"); r = ask(*q, h, {2}, "/rides"); CHECK(!r.empty() && r.back()[0] == 0x8F && r.back()[2] == 3, "bez karty blad 3"); }
    r = ask(app, hal, {9}, "krakow.bmr"); CHECK(r[0][0] == 0x8B && r[0][1] == 0 && app.route.ok()); }
  CHECK(app.route.climbs.size() == 3, "podjazdow: %d", (int)app.route.climbs.size());
  hal.capture = true; app.phone(false); app.page = 0; app.key(1, false); app.key(0, false); snap("start_powrot"); app.key(1, false); CHECK(app.mode == Mode::RIDE && !app.ride.st.started, "powrot z wyboru trasy"); app.key(1, false); snap("start"); app.key(1, true); CHECK(app.mode == Mode::RIDE && !app.ride.st.started, "dlugie cofa");
  app.key(1, false); app.key(1, false); CHECK(app.ride.st.started && app.route.ok() && app.page == 1, "dwa klikniecia: jazda z trasa i mapa"); app.phone(true, 180);
  auto go = [&](float d) { while (rd.d < d && rd.n < 40000) { app.tick(rd.step()); hal.cap.clear(); app.pump(); } };
  go(6350); auto P = [&](int p, const char* n) { app.page = p; snap(n); };
  P(0, "jazda"); P(1, "mapa"); app.zoom = 0; snap("mapa100"); app.zoom = 2; snap("mapa500"); app.zoom = 3; snap("mapa1km"); app.zoom = 1; P(2, "podjazd"); P(3, "dane"); P(4, "kompas");
  CHECK(app.route.on && fabsf(app.route.pos - rd.d) < 15, "na trasie %.0f, naprawde %.0f", app.route.pos, rd.d); CHECK(fabsf(app.ride.st.tot.dist - rd.d) < rd.d * .01f, "dystans %.0f / %.0f", app.ride.st.tot.dist, rd.d);
  float trueAsc = app.route.ascLeft(0) - app.route.ascLeft(rd.d); CHECK(fabsf(app.ride.st.tot.asc - trueAsc) < trueAsc * .12f + 5, "podjazdy %.0f, z profilu %.0f", app.ride.st.tot.asc, trueAsc);
  app.cfg.climbAuto = false;
  // jezyk: menu, zapis w ustawieniach, wszystkie ekrany po angielsku
  { app.key(1, true); app.key(0, false); app.key(0, false); app.key(1, false); std::string c; readAll(root + "/config.txt", c); CHECK(EN && c.find("lang=en\n") != std::string::npos); snap("en_menu"); app.key(1, true); for (int p = 0; p < 6; p++) P(p, "en"); CHECK(app.value("speed").find(',') == std::string::npos); app.cfg.parse("lang=xx\n"); CHECK(EN); app.cfg.parse("lang=pl\n"); CHECK(!EN); app.cfg.save(root + "/config.txt"); app.page = 1; }
  // ustawienia z telefonu: ukryte ekrany, odswiezanie, mapa przed skretem
  { std::string was = app.cfg.dump(); put(app, hal, "/config.txt", was + "pages=data\nrefresh=5\nzoom=2\nturnmap=1\n"); CHECK(app.zoom == 2 && app.cfg.refresh == 5); app.page = 0; std::string o; for (int i = 0; i < 3; i++) { app.key(2, false); o += char('0' + app.page); } CHECK(o == "130", "%s", o.c_str());
    for (int i = 0; i < 6; i++) app.tick(rd.step()); int n = 0; for (int i = 0; i < 20; i++) { app.dirty = false; app.tick(rd.step()); n += app.dirty; } CHECK(n == 4, "%d rysowan w 20 s", n);
    app.page = 0; int mapa = 0, wroc = 0; float od = rd.d; while (rd.d < od + 4000 && !wroc) { app.tick(rd.step()); hal.cap.clear(); app.pump(); if (app.page == 1) mapa++; else if (mapa) wroc++; } CHECK(mapa > 3 && mapa < 120 && wroc && app.page == 0, "mapa przez %d s", mapa);
    put(app, hal, "/config.txt", was + "pages=\nrefresh=1\nzoom=1\nturnmap=0\n"); app.page = 0; app.key(0, false); CHECK(app.page == 1, "same jazda i mapa"); put(app, hal, "/config.txt", was); CHECK(app.cfg.pages.size() == 4 && app.zoom == 1); }
  // swiatla: autopauza
  app.page = 1; auto ink = [](App& a) { int n = 0; a.render(); for (auto x : a.cv.fb) n += __builtin_popcount(x); return n; }; int ink0 = ink(app); snap("mapa_jazda");
  float m0 = app.ride.st.tot.moving; rd.stop = true; for (int i = 0; i < 60; i++) app.tick(rd.step()); { int k = ink(app); snap("mapa_postoj"); CHECK(k > ink0, "w ruchu mniej czerni na mapie: %d, na postoju %d", ink0, k); } CHECK(app.ride.autoPaused); CHECK(app.ride.st.tot.moving - m0 < 15, "%.0f s", app.ride.st.tot.moving - m0); rd.stop = false; go(rd.d + 150); CHECK(!app.ride.autoPaused);
  // zanik GPS i zjazd z trasy
  float d0 = app.ride.st.tot.dist, r0 = rd.d; rd.gps = false; for (int i = 0; i < 40; i++) app.tick(rd.step()); snap("brakgps"); CHECK(!app.ride.autoPaused, "tunel to nie postoj"); rd.gps = true; for (int i = 0; i < 5; i++) app.tick(rd.step()); CHECK(fabsf((app.ride.st.tot.dist - d0) - (rd.d - r0)) < 40, "przez dziure %.0f / %.0f", app.ride.st.tot.dist - d0, rd.d - r0);
  go(16000); rd.off = true; for (int i = 0; i < 40; i++) app.tick(rd.step()); CHECK(!app.route.on && app.route.off > 90, "obok o %.0f m", app.route.off); app.page = 1; snap("pozatrasa"); rd.off = false; for (int i = 0; i < 40; i++) app.tick(rd.step()); CHECK(app.route.on);
  go(19500); app.key(0, true); go(21000); P(5, "okrazenia"); app.key(1, true); snap("menu"); for (int i = 0; i < 2; i++) app.key(2, false); app.key(1, false); snap("menu_trasa"); app.key(1, false); CHECK(app.mode == Mode::MENU, "powrot z podmenu do menu"); app.key(1, false); CHECK(app.mode == Mode::RIDE, "powrot z menu do jazdy"); app.key(1, true); for (int i = 0; i < 2; i++) app.key(2, false); app.key(1, false); app.key(1, true); app.key(1, true);
  // zanik zasilania: nowa instancja na tej samej karcie
  { { FileH f(root + "/active.fit", "ab"); fwrite("smieci", 1, 6, f); } auto before = app.ride.st.tot.dist; SimHal h2; std::unique_ptr<App> b(new App(root, h2)); h2.app = b.get(); b->workPerTick = 100000; b->idleSleep = false; b->begin(true); CHECK(b->mode == Mode::PAUSE && b->ride.st.started); CHECK(before - b->ride.st.tot.dist < 200 && before >= b->ride.st.tot.dist, "stracone %.0f m", before - b->ride.st.tot.dist);
    b->tick(rd.step()); b->key(1, false); while (rd.d < rd.r.len() - 2) b->tick(rd.step()); for (int i = 0; i < 5; i++) b->tick(rd.step()); b->render(); pbm(*b, out + "/20_cel.pbm"); CHECK(b->value("remain") == "0,00" || b->route.len() - b->route.pos < 30);
    b->key(1, false); b->render(); pbm(*b, out + "/21_pauza.pbm");
    b->key(0, false); CHECK(b->mode == Mode::PAUSE && b->ride.st.started, "pyta przed zakonczeniem"); b->render(); pbm(*b, out + "/21_potwierdz.pbm"); b->key(0, false); CHECK(b->mode == Mode::PAUSE && b->ride.st.started && !b->ride.st.running, "podwojne wcisniecie nie konczy");
    b->key(0, false); b->key(1, false); CHECK(b->mode == Mode::RIDE && b->ride.st.running, "z pytania mozna wznowic"); b->key(1, false); b->key(2, false); CHECK(b->mode == Mode::MENU, "pytanie nie zostaje po wznowieniu"); b->key(1, true); CHECK(b->mode == Mode::PAUSE);
    b->key(0, false); b->key(2, false); CHECK(b->mode == Mode::END); b->render(); pbm(*b, out + "/22_koniec.pbm"); CHECK(!exists(root + "/active.fit") && !exists(root + "/active0.sta"));
    h2.capture = true; b->phone(true, 244); auto l = ask(*b, h2, {2}, "/rides"); std::string fn; for (auto& x : l) if (x[0] == 0x82) fn.assign(x.begin() + 5, x.end()); CHECK(!fn.empty(), "%s", fn.c_str());
    std::vector<uint8_t> g{3}; le(g, 0); l = ask(*b, h2, g, "/rides/" + fn); std::string data, disk; uint32_t crc = 0; for (auto& x : l) { if (x[0] == 0x85) data.append(x.begin() + 5, x.end()); if (x[0] == 0x86) memcpy(&crc, &x[1], 4); } readAll(root + "/rides/" + fn, disk); CHECK(data == disk && crc == crc32(disk.data(), disk.size()), "%d B", (int)disk.size());
    printf("SUMA dist=%.1f moving=%.0f asc=%.0f laps=%d\n", b->ride.st.tot.dist, b->ride.st.tot.moving, b->ride.st.tot.asc, b->ride.st.nlaps); b->key(2, false); CHECK(b->sleepNow); b->render(); pbm(*b, out + "/23_sen.pbm");
    { int n0 = ink(*b); std::string l; CHECK(readAll(root + "/last.bin", l) && l.size() > 2400, "podsumowanie na karcie");
      std::unique_ptr<App> z(new App(root, hal)); z->begin(true); z->tick(rd.step()); z->goSleep(); CHECK(ink(*z) == n0, "po restarcie ten sam ekran uspienia");
      l[40] ^= 1; writeAtomic(root + "/last.bin", l.data(), l.size()); CHECK(ink(*z) != n0, "zepsute podsumowanie pominiete"); l[40] ^= 1; writeAtomic(root + "/last.bin", l.data(), l.size()); } }
  // ---- nowe funkcje, na osobnej karcie ----
  { std::string r2 = root + "2"; (void)!system(("rm -rf '" + r2 + "'; mkdir -p '" + r2 + "/routes'; cp -r '" + root + "/maps' '" + r2 + "/'; cp '" + root + "/../route.bmr' '" + r2 + "/routes/a.bmr'").c_str());
    SimHal h; h.capture = true; std::unique_ptr<App> q(new App(r2, h)); App& b = *q; h.app = &b; b.workPerTick = 100000; b.idleSleep = false; b.begin(true); b.phone(true, 244); b.cfg.route = "a.bmr"; auto cfg0 = b.cfg.dump();
    int nr = 24; auto pic = [&](const char* n) { b.render(); char t[80]; snprintf(t, sizeof t, "/%02d_%s.pbm", nr++, n); pbm(b, out + t); };
    auto run = [&](Rider& r, float to, float k = 1) { while (r.d < to - 1 && r.n < 30000) { auto x = r.step(); if (k != 1) for (int i = 0; i < (int)k; i++) x = r.step(); b.tick(x); h.cap.clear(); b.pump(); } };
    auto mk = [&](uint32_t t) { std::unique_ptr<Rider> r(new Rider); r->r = rd.r; r->t = t; r->d = 30; return r; };
    auto start = [&](Rider& r) { b.tick(r.step()); b.key(1, false); b.key(1, false); CHECK(b.ride.st.started && b.route.ok()); };
    // pierwszy przejazd zapisuje rekord, drugi sciga sie z nim
    auto r = mk(1789976520); start(*r); int climbs = 0, other = 0; b.page = 0; b.cfg.climbAuto = true; while (r->d < 9000) { b.tick(r->step()); h.cap.clear(); b.pump(); (b.page == 2 ? climbs : other)++; }
    CHECK(climbs > 60 && other > 60 && b.ride.st.nlaps > 0, "podjazd sam: %d s, reszta %d s", climbs, other);
    { auto& c = b.route.climbs.back(); run(*r, c.a + 60); CHECK(b.page == 2, "ekran podjazdu"); b.key(0, false); int p = b.page; CHECK(p == 1); for (int i = 0; i < 20; i++) b.tick(r->step()); CHECK(b.page == p, "strzalka wylacza podjazd"); }
    CHECK(!b.race.live()); run(*r, r->r.len()); for (int i = 0; i < 6; i++) b.tick(r->step()); CHECK(exists(r2 + "/ghosts/a.bmr.gho"));
    { uint32_t z = 0; for (auto v : b.ride.st.zone) z += v; CHECK(fabsf(z - b.ride.st.tot.moving) < 5, "strefy %u s, jazda %.0f s", z, b.ride.st.tot.moving); }
    CHECK(std::count(h.beeps.begin(), h.beeps.end(), 'T') > 5 && std::count(h.beeps.begin(), h.beeps.end(), 'C') == 3 && std::count(h.beeps.begin(), h.beeps.end(), 'G') == 1 && h.beeps.find('O') == std::string::npos, "%s", h.beeps.c_str());
    float t1 = b.ride.st.tot.moving; b.key(1, false); b.key(0, false); b.key(2, false); CHECK(b.mode == Mode::END); pic("koniec_strefy"); b.key(0, false); b.key(1, false);
    r = mk(1789976520 + 86400); b.tick(r->step()); if (!b.ride.st.started) { b.key(1, false); b.key(1, false); } CHECK(b.ride.st.started);
    run(*r, 5000); for (int i = 0; i < 1; i++) b.tick(r->step()); CHECK(b.race.live() && fabsf(b.race.delta()) < 25, "po 5 km: %s", b.raceNow().c_str());
    r->stop = true; for (int i = 0; i < 120; i++) { auto x = r->step(); b.tick(x); } r->stop = false; b.page = 0; for (int i = 0; i < 90; i++) b.tick(r->step()); b.page = 0; pic("rekord");
    CHECK(fabsf(b.race.delta()) < 45, "postoj nie psuje wyniku: %s", b.raceNow().c_str());
    for (int i = 0; i < 60; i++) { r->d += 3; b.tick(r->step()); } float dl = b.race.delta(); CHECK(dl < -10, "szybciej: %s", b.raceNow().c_str()); run(*r, r->r.len()); for (int i = 0; i < 6; i++) b.tick(r->step()); CHECK(b.ride.st.tot.moving < t1); { std::string g; readAll(r2 + "/ghosts/a.bmr.gho", g); float last; memcpy(&last, &g[g.size() - 4], 4); CHECK(last < t1 - 10, "nowy rekord %.0f s", last); }
    b.key(1, false); b.key(0, false); b.key(2, false); b.key(0, false); b.key(2, false); b.key(1, false); CHECK(b.mode == Mode::RIDE && !b.route.ok(), "jazda bez trasy");
    // powrot po sladzie
    r = mk(1789976520 + 2 * 86400); b.tick(r->step()); if (!b.ride.st.started) { b.key(1, false); b.key(2, false); b.key(1, false); } CHECK(b.ride.st.started && !b.route.ok());
    auto doStartu = [&] { b.key(1, true); for (int i = 0; i < 3; i++) b.key(2, false); }; doStartu(); pic("menu_poczatek"); b.key(1, false); CHECK(b.mode == Mode::MENU); pic("poczatek_pytanie"); b.key(2, false); b.key(1, false); CHECK(!b.retro && b.mode == Mode::RIDE, "powrot jest w menu od poczatku jazdy"); pic("poczatek_start"); run(*r, 4000);
    doStartu(); pic("menu_powrot"); b.key(1, false); CHECK(b.mode == Mode::MENU && !b.retro, "pyta przed powrotem"); pic("powrot_pytanie");
    b.key(1, false); CHECK(b.mode == Mode::MENU && !b.retro, "podwojne wcisniecie nie wlacza powrotu"); b.key(1, true); doStartu(); b.key(1, false); b.key(2, false); b.key(1, false); CHECK(b.retro && b.route.ok() && fabsf(b.route.len() - 3970) < 160, "powrot %.0f m, skretow %d", b.route.len(), (int)b.route.cues.size());
    { Rider k; k.r = b.route; k.t = r->t; k.hr = 120; int offs = 0; h.beeps.clear(); bool shot = false; for (int i = 0; i < 6000 && k.d < k.r.len() - 1; i++) { b.tick(k.step()); offs += !b.route.on; if (!shot && k.d > 900) { shot = true; b.page = 1; pic("powrot"); } } for (int i = 0; i < 5; i++) b.tick(k.step()); CHECK(offs == 0 && std::count(h.beeps.begin(), h.beeps.end(), 'G') == 1, "poza sladem %d s, %s", offs, h.beeps.c_str()); r->t = k.t; }
    doStartu(); b.key(1, false); CHECK(b.retro, "pyta przed koncem powrotu"); b.key(2, false); b.key(1, false); CHECK(!b.retro && !b.route.ok(), "koniec powrotu");
    // przypomnienia co 5 i 10 minut jazdy
    { put(b, h, "/config.txt", b.cfg.dump() + "drink=5\neat=10\n"); h.beeps.clear(); r->d = 5000; int m0 = b.ride.st.tot.moving / 60; for (int i = 0; i < 900; i++) b.tick(r->step()); int m1 = b.ride.st.tot.moving / 60; int n = std::count(h.beeps.begin(), h.beeps.end(), 'R'); CHECK(n >= m1 / 5 - m0 / 5 + m1 / 10 - m0 / 10 - 2 && n <= m1 / 5 - m0 / 5 + m1 / 10 - m0 / 10 && n >= 3, "przypomnien %d", n); }
    // bateria: jeden komunikat, a nie co sekunde
    { int n = 0; bool was = false; for (int i = 0; i < 40; i++) { Sample q = r->step(); q.batt = 10; b.tick(q); bool on = b.toastNow().find("10%") != std::string::npos; n += on && !was; was = on; } CHECK(n == 1 && !was, "komunikatow %d", n); }
    // punkty: wlasny kafelek z woda i sklepem obok
    { double tx, ty; tileXY(b.ride.lat(), b.ride.lon(), tx, ty); int X = tx, Y = ty; std::string t = "BMT1"; auto u32 = [&](uint32_t v) { t.append((char*)&v, 4); }; auto u16 = [&](uint16_t v) { t.append((char*)&v, 2); }; auto zz = [&](int v) { uint32_t e = v << 1; while (e > 127) { t += (char)(e | 128); e >>= 7; } t += (char)e; };
      u32(X); u32(Y); u16(1); u32(3); t += (char)8; t += "Lewiatan"; int px = (tx - X) * 4096, py = (ty - Y) * 4096; struct { int ty, n, x, y; } F[] = {{WATERPT, 0xffff, std::min(4095, px + 120), py}, {SHOP, 0, px, std::max(0, py - 260)}, {BIKE, 0xffff, std::max(0, px - 300), py}}; for (auto& f : F) { t += (char)f.ty; u16(f.n); u16(1); zz(f.x); zz(f.y); }
      auto a = put(b, h, "/maps/" + std::to_string(X) + "/" + std::to_string(Y) + ".bmt", t); CHECK(a.back()[0] == 0x89 && a.back()[1] == 0); auto v = b.nearby(); CHECK(v.size() >= 3 && std::any_of(v.begin(), v.end(), [](const Map::Poi& p) { return p.name == "Lewiatan"; }) && v[0].type == WATERPT && v[0].dist > 40 && v[0].dist < 110, "%d punktow, woda %.0f m", (int)v.size(), v.empty() ? 0 : v[0].dist);
      b.key(1, true); b.key(2, false); b.key(1, false); pic("punkty"); b.key(2, false); b.key(1, false); CHECK(b.page == 1 && b.mode == Mode::RIDE && b.banner_()); b.zoom = 0; b.tick(r->step()); pic("prowadzi"); b.key(1, true); b.key(2, false); b.key(1, false); b.key(2, false); b.key(1, false); CHECK(b.banner_() == false, "koniec prowadzenia"); b.zoom = 1; }
    // aktualizacja: w trakcie jazdy nie, zly plik nie, dobry tak
    { std::string good(9000, '\0'); good[0] = (char)0xE9; good.replace(4090, 17, "WATTEVER-FW:9.9.9"); std::string evil(5000, 'x'); auto send = [&](const std::string& d) { auto a = put(b, h, "/firmware.bin", d); CHECK(a.back()[0] == 0x89 && a.back()[1] == 0); return ask(b, h, {11}); };
      auto a = send(good); CHECK(a[0][0] == 0x8D && a[0][1] == 6, "w trakcie jazdy"); CHECK(!exists(r2 + "/firmware.bin")); b.key(1, false); b.key(0, false); b.key(2, false); CHECK(b.mode == Mode::END); a = send(evil); CHECK(a[0][1] == 1, "zly plik"); h.updateOk = false; a = send(good); CHECK(a[0][1] == 0 && b.mode == Mode::UPDATE); pic("aktualizacja"); b.runUpdate(); CHECK(b.mode == Mode::RIDE && h.updates == 1 && !exists(r2 + "/update.txt"));
      h.updateOk = true; a = send(good); b.runUpdate(); CHECK(h.updates == 2); std::string t; readAll(r2 + "/update.txt", t); CHECK(t == "9.9.9"); SimHal h3; App* c = new App(r2, h3); h3.app = c; c->begin(true); CHECK(!exists(r2 + "/update.txt") && !exists(r2 + "/firmware.bin")); delete c;
      std::vector<uint8_t> g{3}; le(g, 0); a = ask(b, h, g, "/firmware.bin"); CHECK(a[0][0] == 0x8F, "programu nie da sie pobrac"); }
  }
  // objazd: 12 zlych skretow w roznych miejscach prawdziwej trasy
  { std::string r3 = root + "3"; (void)!system(("rm -rf '" + r3 + "'; mkdir -p '" + r3 + "/routes'; cp -r '" + root + "/maps' '" + r3 + "/'; cp '" + root + "/../route.bmr' '" + r3 + "/routes/a.bmr'").c_str());
    SimHal h; std::unique_ptr<App> q(new App(r3, h)); App& b = *q; h.app = &b; b.workPerTick = 100000; b.idleSleep = false; b.begin(true); b.cfg.route = "a.bmr"; std::unique_ptr<Rider> r(new Rider); r->r = rd.r; r->t = rd.t + 9000; Pokaz p{b, *r, r3};
    b.key(1, false); b.key(1, false); Nav pr(r3); bool siec = false; { FILE* f = popen(("grep -l GRF1 '" + r3 + "'/maps/*/*.bmt 2>/dev/null | wc -l").c_str(), "r"); int n = 0; if (f) { if (fscanf(f, "%d", &n) != 1) n = 0; pclose(f); } siec = n > 0; }
    auto sec = [&] { b.tick(r->step()); p.step(); h.cap.clear(); };
    if (!siec) { p.show("poza"); for (int i = 0; i < 20; i++) sec(); CHECK(!b.route.on && !b.detour().ok(), "stara mapa: bez objazdu"); b.render(); }
    else {
      int jest = 0, wrocil = 0, dalej = 0, prob = 0, zawr = 0; float suma = 0;
      for (int i = 0; i < 12; i++) {
        if (!p.wrong(rd.r.len() * (.06f + i * .072f))) { p.calm(); continue; }
        prob++; float z = r->d; int k = 0; while (k++ < 200 && !b.detour().ok()) sec();
        if (!b.detour().ok()) { printf("  bez objazdu: %.0f m\n", z); p.calm(); continue; }
        jest++; float len = b.detour().len(), cuesN = b.detour().cues.size(); if (i % 4 == 0) { for (int j = 0; j < 5; j++) sec(); b.page = 1; b.render(); char t[60]; snprintf(t, sizeof t, "/6%d_objazd.pbm", i / 4); pbm(b, out + t); }
        k = 0; while (k++ < 900 && !b.route.on) sec();
        for (int j = 0; j < 15; j++) sec();
        bool ok = b.route.on && !b.detour().ok(); wrocil += ok; dalej += ok && b.route.pos > z; zawr += ok && b.route.pos <= z; suma += len; printf("  zjazd %5.0f m, objazd %4.0f m, skretow %.0f, powrot na trase %5.0f m po %d s%s\n", z, len, cuesN, b.route.pos, k, ok ? "" : "  NIE WROCIL"); p.calm();
      }
      CHECK(prob >= 8 && jest == prob && wrocil == jest, "zjazdow %d, objazdow %d, powrotow %d", prob, jest, wrocil); CHECK(dalej >= wrocil * 2 / 3, "dalej na trasie %d z %d", dalej, wrocil);
      // zle skrecil tez z objazdu: liczy od nowa
      int zmian = 0, prob2 = 0;
      for (int i = 0; i < 20; i++) {
        if (!p.wrong(rd.r.len() * (.05f + i * .045f))) { p.calm(); continue; } int k = 0; while (k++ < 200 && !b.detour().ok()) sec(); if (!b.detour().ok() || b.detour().len() < 90) { p.calm(); continue; }
        double la = b.ride.lat(), lo = b.ride.lon(), x, y; b.detour().at(b.detour().len(), x, y); float h = bearing(x, y, la, lo); Nav n(r3); n.begin(la, lo, h, true); n.toPoint(la + cosf(h) * 500 / M_LAT, lo + sinf(h) * 500 / mLon(la), ""); int z; while (!(z = n.step(1000))) {}
        if (z < 0 || n.out.len() < 200) { p.calm(); continue; }
        prob2++; r->take(n.out); r->rp = 0; r->stop = p.lost = false; bool zgubil = false, nowy = false; float l0 = b.detour().len(); for (k = 0; k < 80 && !nowy && !b.route.on && r->road.ok(); k++) { sec(); if (!b.detour().ok() || b.detour().len() != l0) zgubil = true; nowy = zgubil && b.detour().ok(); }
        zmian += nowy || b.route.on; p.calm();
      }
      CHECK(prob2 >= 2 && zmian == prob2, "liczy od nowa po zjezdzie z objazdu: %d z %d", zmian, prob2);
      // do punktu drogami, w dowolnym miejscu trasy
      p.jump(rd.r.len() * .3f); auto v = b.nearby(); CHECK(!v.empty()); for (auto& o : v) { Nav n(r3); n.begin(b.ride.lat(), b.ride.lon(), 0, false); n.toPoint(o.lat, o.lon, ""); int z; while (!(z = n.step(1000))) {} printf("  punkt %d %.0f m: wynik %d, droga %.0f m, wezlow %d, kafelkow %d\n", o.type, o.dist, z, z > 0 ? n.out.len() : 0, n.settled, (int)n.tiles()); }
        if (!v.empty()) { p.a.key(1, true); b.key(2, false); b.key(1, false); b.key(2, false); b.key(1, false); for (int i = 0; i < 4; i++) sec(); CHECK(b.detour().ok(), "droga do punktu %.0f m, w linii prostej %.0f m", b.detour().ok() ? b.detour().len() : 0, v[0].dist); b.render(); pbm(b, out + "/64_droga_do_punktu.pbm"); r->take(b.detour()); int k = 0; while (k++ < 3000 && b.detour().ok()) sec(); CHECK(k < 3000 && !b.detour().ok(), "dojechal po %d s", k); }
        // wyczerpana siec dookola: duzo liczenia, ale w granicach pamieci
        Nav n(r3); double x, y; rd.r.at(rd.r.len() * .5f, x, y); n.begin(x, y, 0, false); n.toPoint(x, y + .11, ""); int z; while (!(z = n.step(200))) {} CHECK(n.bytes() < 3000000, "pamiec %d KB, kafelkow %d, wezlow %d", (int)n.bytes() / 1024, (int)n.tiles(), n.settled);
    } }
  printf(bad_ ? "NIEUDANE: %d\n" : "WSZYSTKO OK\n", bad_); return bad_ != 0;
}
