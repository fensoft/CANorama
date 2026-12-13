#include "../main/usb_presence_beacon.hpp"
#include "../main/panic_snapshot.hpp"
#include <cassert>
#include <iostream>
using canbridge::UsbPresenceBeacon;
int main() {
  canbridge::PanicSnapshot record{};assert(!canbridge::validPanicSnapshot(record,123));
  record.magic=canbridge::PanicMagic;record.build=123;record.pc=0x42001234;record.cause=5;record.check=canbridge::panicChecksum(record);
  assert(canbridge::validPanicSnapshot(record,123));assert(!canbridge::validPanicSnapshot(record,124));record.pc^=4;assert(!canbridge::validPanicSnapshot(record,123));
  UsbPresenceBeacon beacon;
  beacon.tick(0, false, false, false);
  const auto first = beacon.pending();
  assert(first == "{\"type\":\"usb_beacon\",\"version\":1,\"uptime_ms\":\"0\",\"phase\":\"starting\",\"host_detected\":false,\"reset_reason\":0}\n");
  for (uint64_t t = 1; t < 10000; ++t) beacon.tick(t, false, false, true);
  assert(beacon.pending() == first); // No host/backpressure retains exactly one bounded line.
  beacon.consume(first.size());
  beacon.tick(10000, true, false, true);
  assert(beacon.pending().find("\"phase\":\"ready\"") != std::string::npos);
  assert(beacon.pending().find("\"host_detected\":true") != std::string::npos);
  beacon.consume(beacon.pending().size());
  beacon.tick(11999, true, false, true);
  assert(beacon.pending().empty());
  beacon.tick(12000, true, false, true);
  assert(!beacon.pending().empty());
  beacon.beforeHello(); // Entire unsent beacon may be dropped.
  assert(beacon.pending().empty());
  beacon.tick(14000, true, true, true);
  assert(beacon.pending().empty());
  beacon.tick(14001, true, false, true); // Session disconnect resumes immediately.
  auto whole = beacon.pending();
  assert(!whole.empty());
  beacon.consume(11);
  beacon.beforeHello();
  beacon.tick(20000, true, true, true);
  assert(whole.substr(0, 11) + beacon.pending() == whole); // Never cut a partial JSON frame.
  beacon.consume(beacon.pending().size());
  assert(beacon.pending().empty());
  beacon.tick(30000, false, false, true);
  beacon.tick(30001, true, false, true);
  assert(beacon.pending().find("\"30000\"") != std::string::npos);
  assert(beacon.pending().find("\"host_detected\":false") != std::string::npos);
  assert(beacon.pending().size() < 128);
  beacon.consume(beacon.pending().size());
  beacon.tick(31999, false, false, true);
  assert(beacon.pending().empty());
  beacon.tick(32000, false, false, true);
  assert(!beacon.pending().empty()); // Periodic attempts continue even when host detection stays false.
  UsbPresenceBeacon reset(6);
  reset.tick(0, true, false, false);
  assert(reset.pending().find("\"reset_reason\":6") != std::string::npos);
  UsbPresenceBeacon busy;
  busy.tick(0, true, false, true, false);
  assert(busy.pending().empty()); // Never insert a beacon into a partial reply.
  busy.tick(1, true, false, true, true);
  assert(!busy.pending().empty());
  std::cout << "USB beacon tests passed\n";
}
