#include "bridge.hpp"
#include "sha256.hpp"
#include <cstdio>
#include <cstdlib>
#include <stdexcept>
using namespace canbridge;
static int checks = 0;
static void check(bool ok, const char *why) {
  ++checks;
  if (!ok)
    throw std::runtime_error(why);
}
int main() {
  try {
    check(
        sha256("abc") ==
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
        "SHA256 vector");
    check(
        sha256("") ==
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
        "SHA256 empty");
    check(!keyPinsAllowed({16, 17, 18, 20}), "reject MSPI KEY pins");
    check(!keyPinsAllowed({13, 1, 2, 3}), "reject USB KEY pins");
    check(!keyPinsAllowed({0, 0, 2, 3}), "reject duplicate KEY pins");
    check(keyPinsAllowed({0, 1, 2, 3}), "allow independent KEY pins");
    Frame mem[3];
    Bridge b(".", "test-boot");
    b.initRing(mem, 3);
    b.tick(1000000);
    Session s;
    auto h =
        b.command(s, R"({"type":"hello","version":1,"after":"0","boot":""})");
    check(Json(h).text("type") == "hello", "hello");
    check(Json(h).text("clock_us") == "1000000", "clock anchor");
    auto req =
        R"({"type":"send","rid":"a","bus":"Confort","id":54,"extended":false,"dlc":2,"data":"12AB"})";
    auto ack = Json(b.command(s, req));
    check(ack.text("type") == "ack", "send ack");
    check(ack.text("seq") == "1", "first seq");
    auto items = b.poll(s, 8);
    check(items.size() == 2, "frame and ready");
    check(Json(items[0]).text("data") == "12AB", "frame bytes");
    check(!Json(items[0]).boolean("historical"), "post-hello frame live");
    check(
        Json(
            b.command(
                s,
                R"({"type":"send","bus":"Confort","id":2048,"extended":false,"dlc":0,"data":""})"))
                .text("type") == "error",
        "11-bit validation");
    check(
        Json(
            b.command(
                s,
                R"({"type":"send","bus":"fake","id":1,"extended":false,"dlc":0,"data":""})"))
                .text("type") == "error",
        "bus validation");
    check(Json(b.command(s, R"({"type":"keys","value":true})")).text("type") ==
              "error",
          "no bool as mask");
    for (int n = 0; n < 16; n++) {
      Json q;
      q.put("type", "keys");
      q.put("value", n);
      check(Json(b.command(s, q.dump())).integer("value") == n,
            "all GPIO masks");
    }
    check(Json(b.command(s, R"({"type":"keys","value":16})")).text("type") ==
              "error",
          "4-bit bounds");
    check(Json(b.command(s, R"({"type":"keys","value":1.5})")).text("type") ==
              "error",
          "integer mask");
    b.disconnect(s);
    check(b.status().integer("keys") == 0, "keys reset");
    b.command(s,
              R"({"type":"hello","version":1,"after":"1","boot":"test-boot"})");
    for (int n = 0; n < 5; n++)
      b.command(s, req);
    Session slow;
    h = b.command(
        slow, R"({"type":"hello","version":1,"after":"0","boot":"test-boot"})");
    check(Json(h).text("oldest") == "4", "oldest retained");
    check(Json(h).text("lost") == "3", "overwritten count");
    items = b.poll(slow, 8);
    check(items.size() == 5, "gap, replay and ready");
    check(Json(items[1]).boolean("historical"), "replay marked historical");
    check(Json(items[1]).text("seq") == "4", "replay order");
    b.command(s, req);
    b.command(s, req);
    b.command(s, req);
    b.command(s, req);
    items = b.poll(slow, 8);
    check(Json(items.front()).text("type") == "gap", "slow consumer gap");
    auto hw = b.http("POST", "/api/backend", R"({"mode":"hardware"})");
    check(hw.status == 409, "hardware remains disabled");
    LineFramer lines;
    check(lines.feed("{\"a\":1}").empty(), "partial line");
    auto l = lines.feed("\n{}\r\n");
    check(l.size() == 2, "concat CRLF");
    lines.feed(std::string(2200, 'x'));
    l = lines.feed("\n{}\n");
    check(l.size() == 1 && l[0] == "{}" && lines.dropped() == 1,
          "oversize discarded");
    auto p = b.http(
        "POST", "/api/presets",
        R"([{"name":"bad","bus":"Confort","id":1,"extended":false,"dlc":2,"data":"00"}])");
    check(p.status == 400, "bad preset rejected");
    check(b.http("POST", "/api/presets", R"([{"name":"random test","bus":"Confort","id":42,"extended":false,"dlc":2,"data":"64A5"}])").status==200,"save periodic seed");
    check(b.http("POST", "/api/replay", R"({"index":0,"period_ms":20,"variations":[{"bits":[0,1,2,3,4,5,6,7],"signed":false,"min":"90","max":"110"}]})").status==200,"start bounded random replay");
    bool varied=false;
    for(int n=0;n<50;n++){
      b.tick(1100000+uint64_t(n)*20000);
      Json reply(b.http("GET","/api/frames?after=0&limit=3").body);
      const auto *frames=reply.get("frames");
      Json frame(cJSON_GetArrayItem(frames,cJSON_GetArraySize(frames)-1));
      auto data=frame.text("data");int value=std::stoi(data.substr(0,2),nullptr,16);
      check(value>=90&&value<=110&&data.substr(2)=="A5","bounded variation preserves unrelated bits");
      varied|=value!=100;
    }
    check(varied,"periodic sends do not repeat fixed seed bytes");
    check(b.http("POST","/api/replay",R"({"index":0,"period_ms":20,"variations":[{"bits":[0],"signed":false,"min":"0","max":"1","discrete":true,"hold_min":3,"hold_max":3}]})").status==200,"start held one-bit state");
    for(int n=0;n<12;n++){
      b.tick(3000000+uint64_t(n)*20000);
      Json reply(b.http("GET","/api/frames?after=0&limit=3").body);auto frames=reply.get("frames");
      Json frame(cJSON_GetArrayItem(frames,cJSON_GetArraySize(frames)-1));
      check(frame.text("data")==((n/3)%2?"65A5":"64A5"),"hold exactly three sends then toggle only selected bit");
    }
    check(b.http("POST","/api/replay",R"({"index":0,"period_ms":20,"variations":[{"bits":[0,1],"signed":false,"min":"0","max":"3","discrete":true,"hold_min":3,"hold_max":3,"values":["0","2","3"]}]})").status==200,"start discrete named states");
    std::string previousState;
    for(int n=0;n<24;n++){
      b.tick(4000000+uint64_t(n)*20000);
      Json reply(b.http("GET","/api/frames?after=0&limit=3").body);auto frames=reply.get("frames");
      Json frame(cJSON_GetArrayItem(frames,cJSON_GetArraySize(frames)-1));auto data=frame.text("data");
      check(data=="64A5"||data=="66A5"||data=="67A5","only allowed enum states, other bits fixed");
      if(n)check((n%3==0)?data!=previousState:data==previousState,"enum holds then chooses a different state");
      previousState=data;
    }
    check(b.http("POST","/api/replay",R"({"index":0,"period_ms":20,"variations":[{"bits":[0],"signed":false,"min":"0","max":"1","discrete":true,"hold_min":0,"hold_max":10}]})").status==400,"reject invalid state hold duration");
    check(b.http("POST","/api/replay",R"({"index":0,"period_ms":20,"variations":[{"bits":[0],"signed":false,"min":"0","max":"1","discrete":true,"hold_min":2,"hold_max":10}]})").status==200,"start random one-bit hold duration");
    int runLength=0,transitions=0;previousState.clear();
    for(int n=0;n<100;n++){
      b.tick(5000000+uint64_t(n)*20000);
      Json reply(b.http("GET","/api/frames?after=0&limit=3").body);auto frames=reply.get("frames");
      Json frame(cJSON_GetArrayItem(frames,cJSON_GetArraySize(frames)-1));auto data=frame.text("data");
      check(data=="64A5"||data=="65A5","one-bit toggle preserves every other bit");
      if(previousState.empty()||data==previousState)++runLength;
      else {check(runLength>=2&&runLength<=10,"one-bit state lasts 2 to 10 sends");runLength=1;++transitions;}
      previousState=data;
    }
    check(transitions>=9&&runLength<=10,"state changes continue without drifting or getting stuck");
    check(b.http("POST","/api/replay",R"({"index":0,"period_ms":20,"variations":[{"bits":[16],"signed":false,"min":"0","max":"1"}]})").status==400,"reject variation outside DLC");
    check(b.http("POST","/api/replay",R"({"index":0,"period_ms":20,"variations":[{"bits":[0,0],"signed":false,"min":"0","max":"1"}]})").status==400,"reject duplicate variation bits");
    b.http("POST","/api/replay",R"({"stop":true})");
    b.http("POST", "/api/simulation", R"({"enabled":true,"period_ms":20})");
    auto before = b.status().text("latest");
    b.tick(2000000);
    check(b.status().text("latest") != before, "autonomous simulated traffic");
    std::printf("PASS %d core checks\n", checks);
    return 0;
  } catch (const std::exception &e) {
    std::fprintf(stderr, "FAIL %s\n", e.what());
    return 1;
  }
}
