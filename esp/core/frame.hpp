#pragma once
#include <cstdint>
namespace canbridge {
struct Frame {
  uint64_t seq = 0, timestamp = 0;
  uint32_t id = 0;
  uint8_t data[8]{};
  uint8_t dlc = 0, bus = 0;
  bool extended = false, tx = false;
};
static_assert(sizeof(Frame) <= 40, "Keep raw ring records compact");
}
