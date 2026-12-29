// Protokol licznik <-> telefon. Opis: software/PROTOCOL.md
#include "app.h"
#include <dirent.h>
#include <sys/stat.h>
#include <unistd.h>
namespace bm {
template <class T> static T gt(const uint8_t* p) { T v; memcpy(&v, p, sizeof v); return v; }
template <class T> static void ad(std::vector<uint8_t>& o, T v) { auto p = (const uint8_t*)&v; o.insert(o.end(), p, p + sizeof v); }
static void as(std::vector<uint8_t>& o, const std::string& s) { o.insert(o.end(), s.begin(), s.end()); }
static bool ends(const std::string& s, const char* e) { size_t n = strlen(e); return s.size() > n && !s.compare(s.size() - n, n, e); }
static bool starts(const std::string& s, const char* e) { return !s.compare(0, strlen(e), e); }
static bool allowed(const std::string& p, char m) {  // telefon widzi tylko te pliki
  if (p.size() < 2 || p.size() > 120 || p.find("..") != std::string::npos) return false;
  for (unsigned char c : p) if (c < 32 || strchr("\\:*?\"<>|", c)) return false;
  if (p == "/config.txt") return m != 'd';
  if (p == "/firmware.bin") return m == 'w';
  if (starts(p, "/rides/") && ends(p, ".fit")) return m != 'w';
  if (starts(p, "/routes/") && ends(p, ".bmr")) return true;
  if (starts(p, "/maps/") && ends(p, ".bmt")) { int x, y; char t; return sscanf(p.c_str(), "/maps/%d/%d.bm%c", &x, &y, &t) == 3 && m != 'r'; }
  return false;
}
void App::phone(bool c, int mx) {
  pay_ = clampv(mx, 20, 500);
  if (c == phone_) return;
  phone_ = c; dirty = true; if (!c) { abortXfer(); q_.clear(); }
}
void App::abortXfer() { if (get_) fclose(get_); if (put_) { fclose(put_); remove((root_ + putPath_ + ".part").c_str()); } get_ = put_ = nullptr; }
void App::list(const std::string& dir) {
  uint32_t cnt = 0; std::string base = root_ + dir;
  auto scan = [&](const std::string& d, const std::string& pre) {
    DIR* h = opendir(d.c_str()); if (!h) return;
    while (auto e = readdir(h)) {
      std::string n = e->d_name; if (n[0] == '.' || !(ends(n, ".fit") || ends(n, ".bmr") || ends(n, ".bmt"))) continue;
      struct stat s; if (stat((d + "/" + n).c_str(), &s)) continue;
      std::vector<uint8_t> o{0x82}; ad(o, (uint32_t)s.st_size); as(o, pre + n); reply(o); cnt++;
    }
    closedir(h);
  };
  if (dir == "/rides" || dir == "/routes") scan(base, "");
  else if (dir == "/maps") { std::vector<std::string> ds; if (DIR* h = opendir(base.c_str())) { while (auto e = readdir(h)) if (e->d_name[0] != '.') ds.push_back(e->d_name); closedir(h); } for (auto& d : ds) scan(base + "/" + d, d + "/"); }
  std::vector<uint8_t> o{0x83}; ad(o, cnt); reply(o);
}
void App::receive(const uint8_t* d, size_t n) {
  if (!n) return;
  auto path = [&](size_t o) { return n > o ? std::string((const char*)d + o, n - o) : std::string(); };
  auto bad = [&](uint8_t why) { reply({0x8F, d[0], why}); };
  if (d[0] == 2 && !sd_ && path(1) == "/routes") return reply({0x83, 0, 0, 0, 0});  // bez karty nie ma tras; telefon sprawdza tak lacznosc co kilka sekund
  if (d[0] != 1 && !sd_) return bad(3);
  switch (d[0]) {
    case 1: {  // HELLO: ver, u32 utc, i16 strefa, i32 lat, i32 lon
      if (n < 16) return bad(1);
      uint32_t t = gt<uint32_t>(d + 2); int tz = gt<int16_t>(d + 6); int32_t la = gt<int32_t>(d + 8), lo = gt<int32_t>(d + 12);
      if (t > 1700000000) {
        if (!s_.fix) { hal_.setClock(t); hal_.gpsAssist(t, la == 0x7fffffff ? NAN : la * 1e-7, la == 0x7fffffff ? NAN : lo * 1e-7); }
        bool au = tz == euOffsetMin(t); if (au != cfg.tzAuto || (!au && tz != cfg.tzMin)) { cfg.tzAuto = au; cfg.tzMin = tz; saveCfg(); }
      }
      std::vector<uint8_t> o{0x81, 1, (uint8_t)sd_}; as(o, VERSION); reply(o); sendStatus(); break;
    }
    case 2: list(path(1)); break;
    case 3: {  // GET: u32 od, sciezka
      std::string p = path(5); if (n < 6 || !allowed(p, 'r')) return bad(1);
      if (get_) fclose(get_);
      get_ = fopen((root_ + p).c_str(), "rb"); if (!get_) return bad(2);
      getPos_ = gt<uint32_t>(d + 1); getCrc_ = 0; fseek(get_, 0, SEEK_END); uint32_t z = ftell(get_); if (getPos_ > z) getPos_ = z; fseek(get_, getPos_, SEEK_SET);
      std::vector<uint8_t> o{0x84}; ad(o, z); reply(o); break;
    }
    case 4: {  // PUT: u32 rozmiar, u32 crc, sciezka
      std::string p = path(9); if (n < 10 || !allowed(p, 'w')) return bad(1);
      if (put_) { fclose(put_); remove((root_ + putPath_ + ".part").c_str()); put_ = nullptr; }
      putSize_ = gt<uint32_t>(d + 1); putWant_ = gt<uint32_t>(d + 5); if (putSize_ > 4000000) return bad(1);
      size_t sl = p.rfind('/'); if (starts(p, "/maps/")) ensureDir(root_ + p.substr(0, sl));
      putPath_ = p; putPos_ = putCrc_ = putAck_ = 0; put_ = fopen((root_ + p + ".part").c_str(), "wb"); if (!put_) return bad(3);
      std::vector<uint8_t> o{0x87}; ad(o, (uint32_t)0); reply(o); if (!putSize_) putDone(); break;
    }
    case 5: {  // dane: u32 pozycja, bajty
      if (!put_ || n < 6) return;
      uint32_t at = gt<uint32_t>(d + 1); size_t k = n - 5;
      if (at != putPos_ || putPos_ + k > putSize_) { std::vector<uint8_t> o{0x8C}; ad(o, putPos_); reply(o); return; }  // telefon cofa sie do tej pozycji
      if (fwrite(d + 5, 1, k, put_) != k) { fclose(put_); put_ = nullptr; remove((root_ + putPath_ + ".part").c_str()); return bad(3); }
      putCrc_ = crc32(d + 5, k, putCrc_); putPos_ += k;
      if (putPos_ == putSize_) putDone();
      else if (putPos_ - putAck_ >= 4096) { putAck_ = putPos_; std::vector<uint8_t> o{0x88}; ad(o, putPos_); reply(o); }
      break;
    }
    case 6: {
      std::string p = path(1); if (!allowed(p, 'd')) return bad(1);
      reply({0x8A, (uint8_t)(remove((root_ + p).c_str()) ? 2 : 0)});
      if (starts(p, "/routes/")) remove((root_ + "/ghosts/" + p.substr(8) + ".gho").c_str());
      if (p == "/routes/" + cfg.route) loadRoute("");
      break;
    }
    case 9: { std::string p = path(1); loadRoute(p); reply({0x8B, (uint8_t)(p.empty() || route.ok() ? 0 : 2)}); if (route.ok()) { if (mode == Mode::RIDE) page = 1; back_ = -1; say(tr("Nowa trasa z telefonu", "New route from phone")); } break; }
    case 10: say(cv.cut(path(1), 36, 390)); if (mode == Mode::END) endMsg_ = path(1); break;
    case 11: {  // WGRAJ PROGRAM z /firmware.bin
      uint8_t r = checkUpdate(); reply({0x8D, r}); if (r) { remove((root_ + "/firmware.bin").c_str()); break; }
      if (mode == Mode::END) { ride.st.reset(); trk_.clear(); }
      mode = Mode::UPDATE; full = dirty = true; break;
    }
    default: bad(4);
  }
}
void App::putDone() {
  bool ok = !fflush(put_) && putCrc_ == putWant_; fsync(fileno(put_)); fclose(put_); put_ = nullptr;
  std::string p = root_ + putPath_, t = p + ".part";
  if (ok) { remove(p.c_str()); ok = !rename(t.c_str(), p.c_str()); } else remove(t.c_str());
  reply({0x89, (uint8_t)(ok ? 0 : 5)});
  if (!ok) return;
  if (putPath_ == "/config.txt") { int z = cfg.zoom; cfg.load(p); if (cfg.zoom != z) zoom = cfg.zoom; int mn = ride.st.tot.moving / 60; drank_ = cfg.drink ? mn / cfg.drink : 0; ate_ = cfg.eat ? mn / cfg.eat : 0; if (!cfg.shows(page)) page = 0; hal_.sensorsChanged(); say(tr("Zapisano ustawienia", "Settings saved")); }
  if (starts(putPath_, "/maps/")) map_.drop();
}
void App::sendStatus() {
  auto& t = ride.st.tot; std::vector<uint8_t> o{0x90, (uint8_t)(mode == Mode::END ? 4 : !ride.st.started ? 0 : !ride.st.running ? 2 : ride.autoPaused ? 3 : 1), (uint8_t)(s_.batt < 0 ? 255 : s_.batt), (uint8_t)s_.sats, (uint8_t)s_.fix};
  ad(o, (uint16_t)(ride.speed * 100)); ad(o, (uint32_t)t.dist); ad(o, (uint32_t)t.moving); ad(o, (uint16_t)t.asc); o.push_back(clampv(s_.hr, 0, 255)); o.push_back(s_.cad < 0 ? 255 : clampv(s_.cad, 0, 254)); as(o, cfg.route);
  if ((int)o.size() > pay_) o.resize(pay_);
  reply(o);
}
void App::pump() {
  if (!phone_) return;
  for (int i = 0; i < 24; i++) {
    if (q_.empty() && get_) {
      std::vector<uint8_t> o{0x85}; ad(o, getPos_); o.resize(pay_); size_t k = fread(&o[5], 1, pay_ - 5, get_);
      if (k) { o.resize(5 + k); getCrc_ = crc32(&o[5], k, getCrc_); getPos_ += k; reply(o); }
      else { fclose(get_); get_ = nullptr; std::vector<uint8_t> e{0x86}; ad(e, getCrc_); reply(e); }
    }
    if (q_.empty() || !hal_.send(q_.front().data(), q_.front().size())) return;
    q_.pop_front();
  }
}
}
