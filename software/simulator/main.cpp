// Symulator licznika: prawdziwy rdzen programu + udawany GPS, barometr i czujniki.
//   wattever-sim KATALOG_KARTY [--trasa plik.bmr] [--http 8090] [--tcp 8765] [--test KATALOG_WYNIKOW]
#include "app.h"
#include "nav.h"
#include <algorithm>
#include <arpa/inet.h>
#include <chrono>
#include <csignal>
#include <fcntl.h>
#include <netinet/tcp.h>
#include <poll.h>
#include <random>
#include <sys/socket.h>
#include <sys/stat.h>
#include <unistd.h>
using namespace bm;
struct Rider {  // rowerzysta jadacy po trasie
  Route r; float d = 0, v = 0, hr = 95, lat = 0; uint32_t t; bool gps = true, hrm = true, cadm = true, off = false, stop = false; float side = 0, side_ = 0, elSmooth = 0; Route road; float rp = 0;  // road: inna droga niz trasa, np. zly skret albo objazd
  int n = 0, low = -1; std::mt19937 rng{7}; float drift = 0, e1 = 0, e2 = 0;
  float gauss(float s) { return std::normal_distribution<float>(0, s)(rng); }
  void take(const Route& q) { road = q; rp = q.pos; }
  void back() {  // koniec innej drogi: dalej trasa, od najblizszego miejsca
    double a, b; road.at(road.len(), a, b); float best = 1e9, at = d; for (float x = std::max(0.f, d - 1500); x < std::min(r.len(), d + 7000); x += 5) { double p, q; r.at(x, p, q); float m = distM(a, b, p, q) + fabsf(x - d) * .001f; if (m < best) { best = m; at = x; } } d = at; road.clear();
  }
  Sample step() {
    n++; t++; float el = r.ele(d), g = (r.ele(d + 40) - r.ele(std::max(0.f, d - 40))) / 80 * 100, want = stop || d >= r.len() - 1 ? 0 : clampv(g > 0 ? 7.6f / (1 + g * .28f) : 7.6f - g * .75f, 2.2f, 14.f) + sinf(n / 17.f) * .5f;
    for (auto& c : r.cues) if (want > 0 && c.d > d - 5 && c.d - d < 35) want = std::min(want, abs(c.turn) > 35 ? 3.6f : 5.f);
    v = std::max(0.f, v + clampv(want - v, -1.6f, .5f)); if (road.ok()) { if (v < 2) v = 2; rp += v; if (rp >= road.len()) back(); } else d = std::min(r.len(), d + v); side_ += clampv((off ? 130.f : 0.f) - side_, -8.f, 8.f);
    double a, b, a2, b2; const Route& w = road.ok() ? road : r; float x = road.ok() ? rp : d; w.at(x, a, b); w.at(std::min(x + 8, w.len()), a2, b2); static float h = 0; if (distM(a, b, a2, b2) > 1) h = bearing(a, b, a2, b2);
    a += -sinf(h) * side_ / M_LAT; b += cosf(h) * side_ / mLon(a);
    e1 = e1 * .97f + gauss(.35f); e2 = e2 * .97f + gauss(.35f);  // blad GPS plynie, a nie skacze
    drift += gauss(.0008f); Sample s; s.utc = t; s.fix = gps; s.sats = gps ? 17 + n / 60 % 5 : 0; s.hdop = gps ? .8f : 99;
    s.lat = a + e1 / M_LAT; s.lon = b + e2 / mLon(a); s.speed = std::max(0.f, v + gauss(.08f)); s.course = fmodf(h * DEG + gauss(1.5f) + 360, 360); s.altGps = el + gauss(1.2f) + 3;
    s.press = 1008.f * powf(1 - el / 44330, 5.255f) + drift + gauss(.012f); s.temp = 17; hr += (std::min(181.f, 104 + std::max(0.f, g * 9 + v * 8)) - hr) * .025f; s.hr = hrm ? (int)hr : 0; s.cad = cadm ? (v < .5f || g < -2.5f ? 0 : (int)(78 - std::max(0.f, g) * 1.7f + sinf(n / 9.f) * 4)) : -1; s.batt = low >= 0 ? low : std::max(20, 86 - n / 900);
    return s;
  }
};
struct SimHal : Hal {
  int fd = -1; std::string out; App* app = nullptr; bool slow = false; std::vector<std::vector<uint8_t>> cap; bool capture = false;
  bool send(const uint8_t* d, size_t n) override {
    if (capture) { cap.emplace_back(d, d + n); return true; }
    if (fd < 0) return false; if (out.size() > 65536) return false;
    out += (char)(n & 255); out += (char)(n >> 8); out.append((const char*)d, n); return true;
  }
  std::string beeps; int updates = 0; bool updateOk = true;
  void beep(Beep b) override { beeps += "TOCGR"[(int)b]; }
  bool update(const std::string&) override { updates++; return updateOk; }
  void scan(bool on) override { if (on && app) { app->found({"c0:de:00:00:00:01", "fenix 6 Pro", true, false, -50}); app->found({"c0:de:00:00:00:02", "Czujnik korby", false, true, -60}); } }
  void sensorsChanged() override { if (app) { app->hrOn = !app->cfg.hrAddr.empty(); app->cadOn = !app->cfg.cadAddr.empty(); } }
};
static void pbm(const App& a, const std::string& p) { FileH f(p, "wb"); fprintf(f, "P4\n480 800\n"); fwrite(a.cv.fb.data(), 1, a.cv.fb.size(), f); }
#include "page.inc"
#include "demo.inc"
static int listen_(int port) { int s = socket(AF_INET, SOCK_STREAM, 0), o = 1; setsockopt(s, SOL_SOCKET, SO_REUSEADDR, &o, sizeof o); sockaddr_in a{}; a.sin_family = AF_INET; a.sin_port = htons(port); a.sin_addr.s_addr = htonl(INADDR_LOOPBACK); if (bind(s, (sockaddr*)&a, sizeof a) || listen(s, 8)) { perror("port"); exit(1); } return s; }
#include "tests.inc"
int main(int argc, char** argv) {
  std::string root, tr, test; int http = 8090, tcp = 8765;
  for (int i = 1; i < argc; i++) { std::string a = argv[i]; auto v = [&] { return std::string(i + 1 < argc ? argv[++i] : ""); }; if (a == "--trasa") tr = v(); else if (a == "--http") http = atoi(v().c_str()); else if (a == "--tcp") tcp = atoi(v().c_str()); else if (a == "--test") test = v(); else root = a; }
  if (root.empty() || tr.empty()) { fprintf(stderr, "Uzycie: wattever-sim KATALOG_KARTY --trasa plik.bmr [--http 8090] [--tcp 8765]\n"); return 2; }
  if (test == "droga") {  // z wejscia: lat lon lat lon; wypisuje dlugosc, koszt, liczbe wezlow i czas
    double a, b, c, d; while (scanf("%lf %lf %lf %lf", &a, &b, &c, &d) == 4) { auto t = std::chrono::steady_clock::now(); Nav n(root); n.begin(a, b, 0, false); n.toPoint(c, d, "cel"); int r; double mx = 0; while (true) { auto u = std::chrono::steady_clock::now(); r = n.step(200); mx = std::max(mx, std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - u).count()); if (r) break; } printf("%d %.1f %.1f %d %d %.1f %.2f %d\n", r, r > 0 ? n.out.len() : 0, n.cost, n.settled, (int)n.tiles(), std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t).count(), mx, (int)n.bytes()); } return 0;
  }
  signal(SIGPIPE, SIG_IGN); ensureDir(root); Rider rd; if (!rd.r.load(tr)) { fprintf(stderr, "Nie moge wczytac trasy %s\n", tr.c_str()); return 1; }
  rd.t = test.empty() ? time(nullptr) : 1789976520; SimHal hal; App app(root, hal); hal.app = &app; app.workPerTick = 100000; app.begin(true); hal.sensorsChanged();
  if (!test.empty()) return runTests(app, hal, rd, root, test);
  Pokaz show{app, rd, root}; int hs = listen_(http), ts = listen_(tcp), rate = 1; printf("Symulator: http://localhost:%d  (aplikacja: port %d)\n", http, tcp); fflush(stdout); std::string in; auto next = std::chrono::steady_clock::now();
  auto drop = [&] { if (hal.fd >= 0) close(hal.fd); hal.fd = -1; hal.out.clear(); in.clear(); app.phone(false); };
  while (true) {
    app.pump(); pollfd p[3] = {{hs, POLLIN, 0}, {ts, POLLIN, 0}, {hal.fd, (short)(POLLIN | (hal.out.empty() ? 0 : POLLOUT)), 0}}; poll(p, 3, app.transferring() ? 1 : 20);
    if (p[1].revents) { int c = accept(ts, 0, 0); drop(); hal.fd = c; int o = 1; setsockopt(c, IPPROTO_TCP, TCP_NODELAY, &o, sizeof o); fcntl(c, F_SETFL, O_NONBLOCK); app.phone(true, 500); }
    else if (hal.fd >= 0 && p[2].revents) {
      char b[8192]; int n; bool dead = false; while ((n = read(hal.fd, b, sizeof b)) > 0) in.append(b, n); if (n == 0 || (n < 0 && errno != EAGAIN)) dead = true;
      while (in.size() >= 2) { size_t k = (uint8_t)in[0] | (uint8_t)in[1] << 8; if (in.size() < k + 2) break; app.receive((const uint8_t*)in.data() + 2, k); in.erase(0, k + 2); }
      if (!hal.out.empty()) { n = write(hal.fd, hal.out.data(), hal.out.size()); if (n > 0) hal.out.erase(0, n); }
      if (dead) drop();
    }
    if (p[0].revents) {
      int c = accept(hs, 0, 0); timeval tv{0, 200000}; setsockopt(c, SOL_SOCKET, SO_RCVTIMEO, &tv, sizeof tv); char b[4096]; int n = read(c, b, sizeof b - 1); b[n > 0 ? n : 0] = 0; std::string q = b, body, ty = "text/html"; q = q.substr(0, q.find('\r'));
      auto has = [&](const char* s) { return q.find(s) != std::string::npos; }; bool post = !q.compare(0, 4, "POST");
      if (has("/fb")) { body.assign((char*)app.cv.fb.data(), app.cv.fb.size()); ty = "application/octet-stream"; }
      else if (post && has("/key?i=")) { app.key(clampv(q[q.find("i=") + 2] - '0', 0, 2), has("l=1")); }
      else if (post && has("/ctl?")) { auto tg = [&](const char* k, bool& f) { if (has(k)) f = !f; }; if (has("rate=")) rate = clampv(atoi(q.c_str() + q.find("rate=") + 5), 1, 50); tg("off=", rd.off); tg("gps=", rd.gps); tg("hr=", rd.hrm); tg("cad=", rd.cadm); tg("stop=", rd.stop); }
      else if (post && has("/pokaz?e=")) { rate = 1; size_t i = q.find("e=") + 2; body = show.show(q.substr(i, q.find(';', i) - i)) ? "ok" : "brak"; ty = "text/plain"; }
      else body = PAGE;
      body = "HTTP/1.1 200 OK\r\nContent-Type: " + ty + "; charset=utf-8\r\nConnection: close\r\nContent-Length: " + std::to_string(body.size()) + "\r\n\r\n" + body; size_t o = 0; while (o < body.size()) { n = write(c, body.data() + o, body.size() - o); if (n <= 0) break; o += n; } close(c);
    }
    auto now = std::chrono::steady_clock::now(); if (now >= next) { next = std::max(next + std::chrono::seconds(1), now); if (app.mode != Mode::SLEEP) for (int i = 0; i < rate; i++) { app.tick(rd.step()); show.step(); } }
    static int upd = 0; if (app.mode == Mode::UPDATE) { if (++upd > 150) { upd = 0; remove((root + "/firmware.bin").c_str()); remove((root + "/update.txt").c_str()); app.mode = Mode::RIDE; app.dirty = true; show.updated(); } }  // symulator tylko udaje wgrywanie
    if (app.dirty) app.render();
  }
}
