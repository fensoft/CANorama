#pragma once
#include <array>
#include <cstdint>
#include <string>
namespace canbridge {
class Sha256 {
  std::array<uint32_t, 8> state_{{0x6a09e667, 0xbb67ae85, 0x3c6ef372,
                                  0xa54ff53a, 0x510e527f, 0x9b05688c,
                                  0x1f83d9ab, 0x5be0cd19}};
  uint8_t block_[64]{};
  uint64_t bytes_ = 0;
  size_t used_ = 0;
  void transform();

public:
  void update(const void *data, size_t size);
  std::string finish();
};
std::string sha256(const std::string &data);
} // namespace canbridge
