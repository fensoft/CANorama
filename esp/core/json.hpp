#pragma once
#include "cJSON.h"
#include <cmath>
#include <cstdint>
#include <stdexcept>
#include <string>
#include <utility>
namespace canbridge {
class Json {
  cJSON *p_;

public:
  Json() : p_(cJSON_CreateObject()) {
    if (!p_)
      throw std::bad_alloc();
  }
  explicit Json(const std::string &s) : p_(nullptr) {
    const char *end = nullptr;
    p_ = cJSON_ParseWithLengthOpts(s.c_str(), s.size() + 1, &end, 1);
    if (!p_)
      throw std::runtime_error("JSON invalide");
  }
  explicit Json(const cJSON *p) : p_(cJSON_Duplicate(p, 1)) {
    if (!p_)
      throw std::bad_alloc();
  }
  Json(const Json &o) : Json(o.p_) {}
  Json(Json &&o) noexcept : p_(o.p_) { o.p_ = nullptr; }
  Json &operator=(Json o) {
    std::swap(p_, o.p_);
    return *this;
  }
  ~Json() { cJSON_Delete(p_); }
  cJSON *raw() const { return p_; }
  const cJSON *get(const char *k) const {
    return cJSON_GetObjectItemCaseSensitive(p_, k);
  }
  bool has(const char *k) const { return get(k) != nullptr; }
  std::string text(const char *k, const std::string &fallback = "") const {
    auto v = get(k);
    return cJSON_IsString(v) ? v->valuestring : fallback;
  }
  bool boolean(const char *k, bool fallback = false) const {
    auto v = get(k);
    return cJSON_IsBool(v) ? cJSON_IsTrue(v) : fallback;
  }
  bool number(const char *k) const { return cJSON_IsNumber(get(k)); }
  double num(const char *k, double fallback = 0) const {
    auto v = get(k);
    return cJSON_IsNumber(v) ? v->valuedouble : fallback;
  }
  int integer(const char *k, int fallback = 0) const {
    double n = num(k, fallback);
    return std::isfinite(n) && n >= INT32_MIN && n <= INT32_MAX ? int(n)
                                                                : fallback;
  }
  void put(const char *k, const std::string &v) {
    cJSON_DeleteItemFromObjectCaseSensitive(p_, k);
    cJSON_AddStringToObject(p_, k, v.c_str());
  }
  void put(const char *k, const char *v) { put(k, std::string(v)); }
  void put(const char *k, bool v) {
    cJSON_DeleteItemFromObjectCaseSensitive(p_, k);
    cJSON_AddBoolToObject(p_, k, v);
  }
  void put(const char *k, int v) { put(k, double(v)); }
  void put(const char *k, size_t v) { put(k, double(v)); }
  void put(const char *k, double v) {
    cJSON_DeleteItemFromObjectCaseSensitive(p_, k);
    cJSON_AddNumberToObject(p_, k, v);
  }
  void put(const char *k, const Json &v) {
    cJSON_DeleteItemFromObjectCaseSensitive(p_, k);
    cJSON_AddItemToObject(p_, k, cJSON_Duplicate(v.raw(), 1));
  }
  std::string dump() const {
    char *s = cJSON_PrintUnformatted(p_);
    if (!s)
      throw std::bad_alloc();
    std::string r(s);
    cJSON_free(s);
    return r;
  }
};
inline uint64_t counter(const Json &j, const char *k, uint64_t fallback = 0) {
  auto s = j.text(k);
  if (s.empty())
    return fallback;
  uint64_t n = 0;
  for (char c : s) {
    if (c < '0' || c > '9' || n > (UINT64_MAX - uint64_t(c - '0')) / 10)
      throw std::runtime_error("Compteur invalide");
    n = n * 10 + uint64_t(c - '0');
  }
  return n;
}
inline int requireInt(const Json &j, const char *k, int lo, int hi) {
  double d = j.num(k, NAN);
  if (!std::isfinite(d) || std::floor(d) != d || d < lo || d > hi)
    throw std::runtime_error(std::string(k) + " hors limites");
  return int(d);
}
} // namespace canbridge
