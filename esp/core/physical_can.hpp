#pragma once
#include <array>
#include <string>
namespace canbridge {
struct PhysicalCanBus {
  int tx = -1, rx = -1;
  unsigned bitrate = 125000;
  bool enabled() const { return tx >= 0 || rx >= 0; }
};
inline bool physicalCanPinAllowed(int pin) {
  return pin >= 0 && pin <= 26 && pin != 11 && pin != 12 && pin != 13 &&
         pin != 14 && !(pin >= 15 && pin <= 22);
}
inline std::string
physicalCanConfigError(const std::array<PhysicalCanBus, 2> &buses,
                       const std::array<int, 4> &keys) {
  std::array<bool, 29> used{};
  bool any = false;
  for (const auto &bus : buses) {
    if (!bus.enabled())
      continue;
    any = true;
    if (bus.bitrate < 10000 || bus.bitrate > 1000000)
      return "Debit CAN invalide";
    for (int pin : {bus.tx, bus.rx}) {
      if (!physicalCanPinAllowed(pin))
        return "GPIO CAN absent ou reserve (memoire/USB/UART/boot)";
      if (used[size_t(pin)])
        return "Collision entre GPIO CAN";
      for (int key : keys)
        if (key == pin)
          return "Collision GPIO CAN / KEY";
      used[size_t(pin)] = true;
    }
  }
  return any ? "" : "Aucune voie CAN physique configuree";
}
} // namespace canbridge
