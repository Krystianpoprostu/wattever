#pragma once
#include "canvas.h"
#include "config.h"
#include "fit.h"
#include "map.h"
#include "nav.h"
#include "race.h"
#include "ride.h"
#include "route.h"
#include <deque>
#include <functional>
namespace bm {
extern const char* const VERSION;  // app.cpp
enum class Beep { TURN, OFF, CLIMB, GOAL, REMIND };
struct Hal {  // wszystko, czego rdzen nie umie sam
  virtual ~Hal() = default;
  virtual bool send(const uint8_t* d, size_t n) = 0;  // false = kolejka pelna, sprobuj pozniej
  virtual void setClock(uint32_t utc) {}
  virtual void gpsAssist(uint32_t utc, double lat, double lon) {}
  virtual void scan(bool on) {}                   // wyniki przez App::found
  virtual void sensorsChanged() {}
  virtual void forgetPhones() {}
  virtual void disconnect() {}
  virtual void beep(Beep) {}  // zdarzenia; sprzet ich nie uzywa, sprawdzaja je testy
  virtual bool update(const std::string& path) { return false; }  // wgrywa program; po udanym wgraniu licznik sam sie uruchamia ponownie
  virtual uint32_t serial() { return 1; }
};
struct Sensor { std::string addr, name; bool hr, cad; int rssi; };
enum class Mode { RIDE, MENU, PAUSE, END, SLEEP, UPDATE };
class App {
  friend struct Pokaz;  // symulator: wywolywanie zdarzen na zyczenie
 public:
  App(std::string root, Hal& hal);
  void begin(bool sdOk);
  void tick(const Sample& s);             // raz na sekunde
  void key(int i, bool lng);
  void render();
  void phone(bool connected, int maxPayload = 180);
  void receive(const uint8_t* d, size_t n);  // jedna ramka z telefonu
  void pump();                               // wolac czesto: wysyla zalegle ramki
  void found(const Sensor& s);
  void passkey(uint32_t code) { pass_ = code; dirty = true; }  // 0 = schowaj
  std::string raceNow() const { return raceText(); } std::string toastNow() const { return toastT_ > 0 ? toast_ : ""; } bool banner_() const { return banner(); }  // do testow
  std::vector<Map::Poi> nearby() { return map_.near(ride.lat(), ride.lon(), 4); }
  void runUpdate();  // gdy mode == UPDATE i ekran juz to pokazuje
  void goSleep();
  bool work(int nodes = 200);  // kawalek szukania drogi; wolac czesto, false = nie ma nic do liczenia
  int workPerTick = 0;         // ile takich kawalkow robi samo tick (symulator)
  const Route& detour() const { return via_; } bool searching() const { return !!nav_; }
  bool idleSleep = true;
  Canvas cv; Config cfg; Ride ride; Route route; Race race;
  bool retro = false;  // powrot do startu
  bool dirty = true, full = true, sleepNow = false, hrOn = false, cadOn = false;
  Mode mode = Mode::RIDE; int page = 0, zoom = 1;
  std::string value(const std::string& id);
  bool transferring() const { return get_ || put_ || !q_.empty(); }
 private:
  std::string root_; Hal& hal_; Map map_; FitWriter fit_; Sample s_;
  bool sd_ = false, phone_ = false, sentPhone_ = false, goal_ = false, wait_ = false, lowSaid_ = false, askEnd_ = false; int back_ = -1, tick_ = 0; float turnK_ = -1, climbK_ = -1, beepK_ = -1, beepC_ = -1; int drank_ = 0, ate_ = 0;
  struct Target { bool on = false; double la = 0, lo = 0; std::string name; } tgt_; std::vector<Map::Poi> pois_;
 int idle_ = 0, sel_ = 0, sinceSync_ = 0, toastT_ = 0, sta_ = 0, offT_ = 0, endT_ = 0;
  std::string sub_, toast_, street_, endMsg_; uint32_t pass_ = 0; double odo_ = 0; float lastDist_ = 0, lastMov_ = 0; int still_ = 99; float rot_ = 0;  // sekundy postoju; kierunek, w ktorym stoi mapa
  struct Last { uint32_t magic, at; float dist, moving, asc, mx, kcal; int32_t hr, n; int32_t p[600]; uint32_t crc; };  // ostatnia jazda na ekran uspienia (/last.bin)
  void sum(Last& l) const; void saveLast(); bool scan_ = false;
  std::vector<int32_t> trk_; std::vector<Sensor> found_;
  struct RouteFile { std::string file, name; float len; }; std::vector<RouteFile> routes_;
  // jazda
  void askStart(); void go(const std::string& file); void autoView(); void cuesSound(bool was); void goBack(); void beginRace(); void beep(Beep b) { hal_.beep(b); } uint8_t checkUpdate();
  std::string raceText() const;
  void startRide(); void finishRide(); void checkpoint(); void recover(); void addTrk(double, double); void doLap(int trig); void saveOdo(); void saveCfg();
  void loadRoute(const std::string& f); void listRoutes(); void say(const std::string& t, int s = 3) { toast_ = t; toastT_ = s; dirty = true; }
  uint32_t local(uint32_t utc) const { return utc ? utc + 60 * (cfg.tzAuto ? euOffsetMin(utc) : cfg.tzMin) : 0; }
  // objazd: droga z powrotem na trase albo do wybranego punktu
  std::unique_ptr<Nav> nav_; Route via_; Target viaTo_; int offS_ = 0, viaOff_ = 0, navIn_ = 0; float ridden_ = 0;
  void guide(); void dropVia() { nav_.reset(); via_.clear(); viaTo_ = Target(); offS_ = viaOff_ = navIn_ = 0; ridden_ = 0; }
  const Route* way() const { return via_.ok() && via_.on ? &via_ : route.on && !tgt_.on ? &route : nullptr; }  // po czym teraz prowadzi
  // rysowanie
  struct Field { const char *id, *name, *en, *unit; }; static const Field FIELDS[]; static const Field* field(const std::string&);
  void cell(const std::string& id, int x, int y, int w, int h, bool big = false, const std::string* val = nullptr); void grid(std::vector<std::string> ids, int y, int h, bool hero);
  void bar(); void turn(int y); void arrow(float x, float y, float s, float deg); bool banner() const; std::string cueText(const Cue& c) const;
  void pMap(int y, int h); void pClimb(); void pCompass(); void pLaps(); void profile(float a, float b, int y, int h, float done);
  void soft(const char*, const char*, const char*); void rMenu(); void rPause(); void rEnd(); void rSleep(); void shape(const std::vector<int32_t>& t, int x, int y, int w, int h);
  struct Item { std::string a, b; std::function<void()> fn; }; std::vector<Item> menu(); void menuBack();
  // protokol
  std::deque<std::vector<uint8_t>> q_; FILE *get_ = nullptr, *put_ = nullptr; uint32_t getPos_ = 0, getCrc_ = 0, putPos_ = 0, putSize_ = 0, putCrc_ = 0, putWant_ = 0, putAck_ = 0; std::string putPath_; int pay_ = 180;
  void reply(std::vector<uint8_t> v) { q_.push_back(std::move(v)); } void abortXfer(); void sendStatus(); void list(const std::string& dir); void putDone();
};
}
