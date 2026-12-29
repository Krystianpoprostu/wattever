#pragma once
#include "ride.h"
#include <functional>
namespace bm {
class FitWriter {  // plik FIT pisany na biezaco; naglowek i CRC uzupelniane na koncu
 public:
  ~FitWriter() { if (f_) fclose(f_); }
  bool begin(const std::string& path, uint32_t utc, uint32_t serial);
  bool resume(const std::string& path, uint32_t bytes);  // obcina niedokonczony koniec
  void event(uint32_t utc, bool start);
  void record(const Ride& r);
  void lap(const Lap& l, uint32_t end, int idx, int trigger, double la, double lo);
  bool finish(const RideState& st, uint32_t utcOffsetSec);
  uint32_t sync();  // zapis na karte, zwraca pewna dlugosc
  bool ok() const { return f_ && !err_; }
  // wywoluje cb dla kazdego punktu z pozycja z niedokonczonego pliku
  static void points(const std::string& path, uint32_t bytes, const std::function<void(double, double)>& cb);
 private:
  FILE* f_ = nullptr; std::string path_; bool err_ = false; uint32_t n_ = 0;
  void w(const void* p, size_t n); void u8(uint8_t v) { w(&v, 1); } void u16(uint16_t v) { w(&v, 2); } void u32(uint32_t v) { w(&v, 4); }
};
}
