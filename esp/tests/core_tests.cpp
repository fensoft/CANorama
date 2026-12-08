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
static void checkSimulationDrift() {
  Frame mem[256]; Bridge b(".", "simulation-drift"); b.initRing(mem, 256);
  b.http("POST","/api/replay",R"({"stop":true})");
  auto configure=b.http("POST","/api/simulation",R"({"enabled":true,"period_ms":20,"drift_percent":5,"definitions":[
    {"bus":"Confort","id":42,"extended":false,"dlc":2,"data":"6464","variations":[{"bits":[0,1,2,3,4,5,6,7],"signed":false,"min":"0","max":"200"},{"bits":[8,9,10,11,12,13,14,15],"signed":false,"min":"100","max":"100"}]},
    {"bus":"Chargeur CD","id":43,"extended":false,"dlc":1,"data":"00","variations":[{"bits":[0,1,2,3,4,5,6,7],"signed":false,"min":"0","max":"200","discrete":true,"hold_min":1,"hold_max":1,"values":["0","10","200"]}]}
  ]})");
  check(configure.status==200,configure.body.c_str());
  int previous=-1,previousEnum=-1;uint64_t seq=0;
  for(int n=0;n<40;++n){
    b.tick(100000+uint64_t(n)*20000);
    Json reply(b.http("GET","/api/frames?after="+std::to_string(seq)+"&limit=200").body);
    auto frames=reply.get("frames");check(cJSON_GetArraySize(frames)==2,"simulation sends every definition exactly once per cycle");
    Json a(cJSON_GetArrayItem(frames,0)),e(cJSON_GetArrayItem(frames,1));
    int current=std::stoi(a.text("data").substr(0,2),nullptr,16),en=std::stoi(e.text("data"),nullptr,16);
    check(current>=0&&current<=200&&a.text("data").substr(2)=="64","drift keeps DBC bounds and constant signal");
    if(n){check(current!=previous&&std::abs(current-previous)<=10,"nonzero drift around previous value, not seed");check(en!=previousEnum,"enum changes every cycle");}
    check(en==0||en==10||en==200,"only named enum states");check(e.text("bus")=="Chargeur CD","simulation preserves bus");
    previous=current;previousEnum=en;seq=std::stoull(reply.text("latest"));
    check(reply.text("simulation_sent")==std::to_string((n+1)*2),"dedicated simulation frame counter");
  }
  check(b.http("POST","/api/simulation",R"({"enabled":true,"drift_percent":101})").status==400,"reject invalid drift atomically");
  check(b.http("POST","/api/simulation",R"({"enabled":true,"definitions":[]})").status==400,"empty catalogue must not silently produce default traffic");
  check(b.http("POST","/api/simulation",R"({"enabled":true,"drift_percent":0})").status==200,"zero drift configuration");
  b.tick(1000000);auto fixed=b.status().text("latest");
  Json first(b.http("GET","/api/frames?after="+std::to_string(seq)).body);
  b.tick(1020000);Json second(b.http("GET","/api/frames?after="+fixed).body);
  check(Json(cJSON_GetArrayItem(first.get("frames"),0)).text("data")==Json(cJSON_GetArrayItem(second.get("frames"),0)).text("data"),"zero percent freezes values");
  auto stopped=b.http("POST","/api/simulation",R"({"enabled":false})");check(stopped.status==200,"stop without DBC");
  auto latest=b.status().text("latest"),sent=b.status().text("simulation_sent");b.tick(9999999);
  check(b.status().text("latest")==latest&&b.status().text("simulation_sent")==sent,"stop freezes traffic and counter");
  b.http("POST","/api/simulation",R"({"enabled":true})");check(b.status().text("simulation_sent")=="0","restart resets counter");
  b.tick(10000000);check(b.status().text("simulation_sent")=="2","restart emits immediately");
}
static void checkMergedReplay() {
  Frame mem[128]; Bridge b(".", "merge-test"); b.initRing(mem, 128);
  auto saved = b.http("POST", "/api/presets", R"([
    {"name":"A","bus":"Confort","id":42,"extended":false,"dlc":2,"data":"11A5","signal":"A","dbc_hash":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"},
    {"name":"B","bus":"Confort","id":42,"extended":false,"dlc":2,"data":"EEC7","signal":"B","dbc_hash":"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"},
    {"name":"Other","bus":"Confort","id":43,"extended":false,"dlc":1,"data":"99"},
    {"name":"CD","bus":"Chargeur CD","id":42,"extended":false,"dlc":1,"data":"88"},
    {"name":"Extended","bus":"Confort","id":42,"extended":true,"dlc":1,"data":"77"},
    {"name":"Wrong DLC","bus":"Confort","id":42,"extended":false,"dlc":1,"data":"00"},
    {"name":"Wrong hash","bus":"Confort","id":42,"extended":false,"dlc":2,"data":"11A5","signal":"A","dbc_hash":"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"}
  ])");
  check(saved.status==200,saved.body.c_str());
  auto replay=[&](const std::string &q){return b.http("POST","/api/replay",q).status;};
  auto last=[&](){Json r(b.http("GET","/api/frames?after=0&limit=128").body);auto a=r.get("frames");return Json(cJSON_GetArrayItem(a,cJSON_GetArraySize(a)-1));};
  check(replay(R"({"index":0,"period_ms":20,"signal_bits":[0,1,2,3,4,5,6,7],"variations":[{"bits":[0],"signed":false,"min":"0","max":"1","discrete":true,"hold_min":3,"hold_max":3}]})")==200,"start first merged signal");
  b.tick(100000); check(last().text("data")=="11A5","first signal seed");
  check(replay(R"({"index":1,"period_ms":40,"signal_bits":[8,9,10,11,12,13,14,15]})")==200,"add second fixed signal");
  b.tick(100000); check(last().text("data")=="11C7","merge only selected bits, keep first signal");
  auto seq=b.status().text("latest"); b.tick(120000);
  check(b.status().text("latest")==seq,"latest group period applies");
  b.tick(140000);check(last().text("data")=="11C7","adding signal preserves existing hold counter");
  b.tick(180000);check(last().text("data")=="10C7","existing discrete signal continues in merged frame");
  check(replay(R"({"index":1,"period_ms":40,"signal_bits":[15,14,13,12,11,10,9,8]})")==200,"reactivate same mask in another order");
  auto n=std::stoull(b.status().text("latest"));b.tick(180000);
  check(std::stoull(b.status().text("latest"))==n+1,"one frame per identity, no duplicate activation");
  for(auto q:{R"({"index":5,"period_ms":20,"signal_bits":[0]})",
              R"({"index":6,"period_ms":20,"signal_bits":[0,1,2,3,4,5,6,7]})",
              R"({"index":0,"period_ms":20,"signal_bits":[0,1]})",
              R"({"index":0,"period_ms":20,"signal_bits":[0,0]})",
              R"({"index":0,"period_ms":20,"signal_bits":[16]})",
              R"({"index":0,"period_ms":20,"signal_bits":[]})",
              R"({"index":0,"period_ms":20,"signal_bits":[0],"variations":[{"bits":[1],"signed":false,"min":"0","max":"1"}]})"})
    check(replay(q)==400,"invalid merge rejected atomically");
  n=std::stoull(b.status().text("latest")); b.tick(200000);
  check(std::stoull(b.status().text("latest"))==n,"failed merge preserves deadline");
  b.tick(220000);check(last().text("data")=="10C7","failed merge preserves contents");
  for(int i=2;i<=4;++i)check(replay("{\"index\":"+std::to_string(i)+",\"period_ms\":20}")==200,"start independent CAN identity");
  n=std::stoull(b.status().text("latest"));b.tick(260000);
  check(std::stoull(b.status().text("latest"))==n+4,"ID bus and extended flag define separate schedules");
  check(replay(R"({"index":0,"period_ms":20})")==200,"raw replay replaces only its identity");
  n=std::stoull(b.status().text("latest"));b.tick(280000);
  check(std::stoull(b.status().text("latest"))==n+4,"raw replacement leaves other groups running");
  check(!b.status().boolean("periodic_random"),"fixed replacement removes previous variations");
  replay(R"({"stop":true})");n=std::stoull(b.status().text("latest"));b.tick(300000);
  check(std::stoull(b.status().text("latest"))==n&&!b.status().boolean("periodic"),"global stop clears all groups");
  Bridge restarted(".","restart");check(!restarted.status().boolean("periodic"),"groups never restart from storage");
  // Multiplexed seeds must agree on their selector, regardless of disjoint payload bits.
  check(replay(R"({"index":0,"period_ms":20,"signal_bits":[0,1,2,3,4,5,6,7],"context_bits":[8]})")==200,"start mux context");
  check(replay(R"({"index":1,"period_ms":20,"signal_bits":[1],"context_bits":[8]})")==400,"reject partial alias mask");
  check(replay(R"({"index":1,"period_ms":20,"signal_bits":[9,10,11,12,13,14,15],"context_bits":[5]})")==400,"reject incompatible mux selector seed");
  replay(R"({"stop":true})");
  check(replay(R"({"index":0,"period_ms":20,"variations":[{"bits":[0],"signed":false,"min":"0","max":"1"}]})")==200,"start legacy variable replay");
  check(replay(R"({"index":0,"period_ms":20,"signal_bits":[0,1,2,3,4,5,6,7]})")==400,"legacy variable replay cannot silently overlap a selected signal");
  replay(R"({"stop":true})");
  check(replay(R"({"index":0,"period_ms":20,"signal_bits":[0,1,2,3,4,5,6,7],"variations":[{"bits":[0],"signed":false,"min":"0","max":"1"}]})")==200,"first variable signal");
  check(replay(R"({"index":1,"period_ms":20,"signal_bits":[8,9,10,11,12,13,14,15],"variations":[{"bits":[8,9,10,11,12,13,14,15],"signed":false,"min":"190","max":"210"}]})")==200,"second variable signal");
  bool firstChanged=false,secondChanged=false;
  for(int i=0;i<30;++i){
    auto before=std::stoull(b.status().text("latest"));b.tick(400000+uint64_t(i)*20000);
    auto data=last().text("data");int a=std::stoi(data.substr(0,2),nullptr,16),v=std::stoi(data.substr(2),nullptr,16);
    check((a==16||a==17)&&v>=190&&v<=210,"both merged signals vary within their own bounds");
    check(std::stoull(b.status().text("latest"))==before+1,"multiple varying signals produce one frame");
    firstChanged|=a!=17;secondChanged|=v!=199;
  }
  check(firstChanged&&secondChanged,"both variations remain active");
}
static void checkPausedReplay() {
  Frame mem[64];Bridge b(".","pause-test");b.initRing(mem,64);
  check(b.http("POST","/api/presets",R"([
    {"name":"A","bus":"Confort","id":42,"extended":false,"dlc":2,"data":"11A5"},
    {"name":"B","bus":"Confort","id":42,"extended":false,"dlc":2,"data":"EEC7"},
    {"name":"Other","bus":"Confort","id":43,"extended":false,"dlc":1,"data":"99"}
  ])").status==200,"save pause fixtures");
  auto replay=[&](const std::string &q){return b.http("POST","/api/replay",q).status;};
  auto last42=[&](){Json r(b.http("GET","/api/frames?after=0&limit=64").body);auto a=r.get("frames");for(int i=cJSON_GetArraySize(a)-1;i>=0;--i){Json f(cJSON_GetArrayItem(a,i));if(f.integer("id")==42)return f.text("data");}return std::string();};
  auto paused=[&](int index){auto status=b.status();const cJSON *item;cJSON_ArrayForEach(item,status.get("replays")){Json r(item);if(r.integer("index")==index)return r.boolean("paused")?1:0;}return -1;};
  check(replay(R"({"index":0,"period_ms":20,"signal_bits":[0,1,2,3,4,5,6,7],"variations":[{"bits":[0],"signed":false,"min":"0","max":"1","discrete":true,"hold_min":3,"hold_max":3}]})")==200,"play signal A");
  check(replay(R"({"index":1,"period_ms":20,"signal_bits":[8,9,10,11,12,13,14,15]})")==200,"play signal B");
  check(replay(R"({"index":2,"period_ms":20})")==200,"play another ID");
  check(paused(0)==0&&paused(1)==0&&paused(2)==0,"source reports every playing model");
  b.tick(1000000);check(last42()=="11C7","initial merged paused test frame");
  check(replay(R"({"index":0,"paused":true})")==200&&paused(0)==1,"pause selected signal without DBC");
  auto seq=std::stoull(b.status().text("latest"));b.tick(1020000);
  check(std::stoull(b.status().text("latest"))==seq+2&&last42()=="11C7","paused signal frozen while both IDs continue");
  check(!b.status().boolean("periodic_random"),"paused variation is not reported active");
  check(replay(R"({"index":1,"paused":true})")==200,"pause second merged signal");
  seq=std::stoull(b.status().text("latest"));b.tick(1040000);
  check(std::stoull(b.status().text("latest"))==seq+1&&b.status().integer("periodic_groups")==1,"all-paused ID silent, other ID remains");
  check(replay(R"({"index":0,"paused":false})")==200&&paused(0)==0,"resume existing configuration");
  b.tick(1040000);check(last42()=="11C7","resume does not reset or advance hold while paused");
  b.tick(1060000);check(last42()=="11C7","hold counter preserved on resume");
  b.tick(1080000);check(last42()=="10C7","resumed discrete state transitions normally");
  replay(R"({"index":0,"paused":true})");replay(R"({"index":1,"paused":false})");
  b.tick(1100000);check(last42()=="10C7","pause freezes last emitted state rather than original seed");
  replay(R"({"index":1,"paused":true})");replay(R"({"index":2,"paused":true})");
  seq=std::stoull(b.status().text("latest"));b.tick(2000000);
  check(std::stoull(b.status().text("latest"))==seq&&!b.status().boolean("periodic")&&b.status().integer("periodic_groups")==0,"all models paused means no emission");
  check(replay(R"({"index":2,"paused":"false"})")==400,"reject nonboolean pause");
  replay(R"({"index":1,"paused":false})");
  Json library(b.http("GET","/api/presets").body);cJSON_DeleteItemFromArray(library.raw(),0);
  check(b.http("POST","/api/presets",library.dump()).status==200,"delete preceding preset while playing");
  check(paused(0)==0&&paused(1)==1&&paused(2)==-1,"library reindex preserves unrelated playing and paused states");
  Json reordered(cJSON_GetArrayItem(library.raw(),0));auto name=reordered.text("name");reordered.put("name",name);
  cJSON_ReplaceItemInArray(library.raw(),0,cJSON_Duplicate(reordered.raw(),1));
  check(b.http("POST","/api/presets",library.dump()).status==200&&paused(0)==0,"JSON property order does not stop unchanged models");
  Json edited(cJSON_GetArrayItem(library.raw(),0));edited.put("data","FFFF");
  cJSON_ReplaceItemInArray(library.raw(),0,cJSON_Duplicate(edited.raw(),1));
  check(b.http("POST","/api/presets",library.dump()).status==200&&paused(0)==-1&&paused(1)==1,"editing configured preset removes only its replay");
  check(replay(R"({"index":0,"paused":false})")==409,"resume unconfigured model rejected");
  replay(R"({"stop":true})");check(cJSON_GetArraySize(b.status().get("replays"))==0,"stop clears paused as well as running models");
  const std::string duplicates=R"([
    {"name":"Duplicate","bus":"Confort","id":1,"extended":false,"dlc":1,"data":"AA"},
    {"name":"Duplicate","bus":"Confort","id":1,"extended":false,"dlc":1,"data":"AA"}
  ])";
  check(b.http("POST","/api/presets",duplicates).status==200,"save identical models");
  check(replay(R"({"index":1,"period_ms":20})")==200,"play second identical model");
  check(b.http("POST","/api/presets",duplicates).status==200&&paused(1)==0&&paused(0)==-1,"unchanged save does not transfer replay to another identical card");
}
static void checkResetReplay() {
  Frame mem[64];Bridge b(".","reset-test");b.initRing(mem,64);
  check(b.http("POST","/api/presets",R"([
    {"name":"A","bus":"Confort","id":42,"extended":false,"dlc":2,"data":"11A5"},
    {"name":"B","bus":"Confort","id":42,"extended":false,"dlc":2,"data":"EEC7"}
  ])").status==200,"save reset fixtures");
  auto replay=[&](const std::string &q){return b.http("POST","/api/replay",q).status;};
  auto last=[&](){Json r(b.http("GET","/api/frames?after=0&limit=64").body);auto a=r.get("frames");return Json(cJSON_GetArrayItem(a,cJSON_GetArraySize(a)-1)).text("data");};
  replay(R"({"index":0,"period_ms":20,"signal_bits":[0,1,2,3,4,5,6,7]})");
  replay(R"({"index":1,"period_ms":20,"signal_bits":[8,9,10,11,12,13,14,15]})");
  b.tick(1000000);check(last()=="11C7","reset fixture merged");
  replay(R"({"index":0,"paused":true})");
  check(replay(R"({"index":0,"reset":true,"data":"0000","signal_bits":[0,1,2,3,4,5,6,7]})")==200,"reset paused CAN signal");
  check(last()=="00C7","reset emits zero immediately preserving other signals");
  b.tick(1020000);check(last()=="00C7","shared periodic frames retain reset zero");
  check(replay(R"({"index":1,"reset":true,"data":"0000","signal_bits":[8,9,10,11,12,13,14,15]})")==200,"reset playing CAN signal");
  check(last()=="0000"&&!b.status().boolean("periodic"),"reset pauses only selected signal");
  auto seq=b.status().text("latest");b.tick(1040000);
  check(b.status().text("latest")==seq,"all reset signals stay silent after final zero");
  check(replay(R"({"index":1,"reset":true,"data":"GG00","signal_bits":[8]})")==400,"reject malformed reset without mutation");
  check(b.status().text("latest")==seq,"rejected reset never emits");
  replay(R"({"stop":true})");
  b.http("POST","/api/send",R"({"bus":"Confort","id":42,"extended":false,"dlc":2,"data":"7788"})");
  check(replay(R"({"index":0,"reset":true,"data":"0000","signal_bits":[0,1,2,3,4,5,6,7]})")==200&&last()=="0088","unconfigured reset preserves latest bus values rather than saved preset");
}
static void checkRestartReplay() {
  Frame mem[128]; Bridge b(".", "persist-before"); b.initRing(mem, 128);
  const std::string models = R"([
    {"name":"A","bus":"Confort","id":42,"extended":false,"dlc":2,"data":"11A5"},
    {"name":"B","bus":"Confort","id":42,"extended":false,"dlc":2,"data":"EEC7"},
    {"name":"CD","bus":"Chargeur CD","id":42,"extended":true,"dlc":1,"data":"88"}
  ])";
  check(b.http("POST","/api/presets",models).status==200,"save restart library");
  check(b.http("POST","/api/replay",R"({"index":0,"period_ms":20,"signal_bits":[0,1,2,3,4,5,6,7],"variations":[{"bits":[0],"signed":false,"min":"0","max":"1","discrete":true,"hold_min":3,"hold_max":3}]})").status==200,"persist varied signal");
  check(b.http("POST","/api/replay",R"({"index":1,"period_ms":40,"signal_bits":[8,9,10,11,12,13,14,15]})").status==200,"persist merged signal");
  check(b.http("POST","/api/replay",R"({"index":2,"period_ms":60})").status==200,"persist other bus and type");
  b.tick(100000);
  check(b.http("POST","/api/replay",R"({"index":1,"paused":true})").status==200,"persist pause");
  Bridge restored(".", "persist-after"); Frame again[128]; restored.initRing(again,128);
  check(restored.status().integer("periodic_groups")==2,"restart restores playing groups");
  check(restored.status().boolean("periodic_random"),"restart restores variation");
  check(cJSON_Compare(b.status().get("replays"),restored.status().get("replays"),true),"restart restores every play and pause");
  restored.tick(1);
  Json frames(restored.http("GET","/api/frames?after=0&limit=128").body);
  check(cJSON_GetArraySize(frames.get("frames"))==2,"restart emits once per merged group");
  check(Json(cJSON_GetArrayItem(frames.get("frames"),0)).text("data")=="11C7","restart preserves paused merged bits");
  auto latest=restored.status().text("latest");restored.tick(20001);
  check(restored.status().text("latest")==latest,"restart retains group period");
  check(restored.http("POST","/api/replay",R"({"stop":true})").status==200,"persist global stop");
  Bridge stopped(".","stopped-again");check(!stopped.status().boolean("periodic"),"stopped models stay stopped after restart");
}
static void checkKeyPulse() {
  Frame mem[8]; Bridge b(".", "key-pulse"); b.initRing(mem, 8);
  Session s;
  auto command=[&](const std::string &text){return Json(b.command(s,text));};
  const std::string pulse=R"({"type":"keys_pulse","rid":"pulse","value":3,"duration_ms":500})";
  check(command(pulse).text("type")=="error","pulse requires hello");
  auto hello=command(R"({"type":"hello","version":1,"after":"0","boot":""})");
  check(hello.boolean("key_pulse")&&b.status().boolean("key_pulse"),"pulse capability in hello and status");
  int hardware=0,writes=0;bool failPress=false,failRelease=false,partialPress=false;
  b.setGpio([&](uint8_t mask){++writes;if(mask&&failPress){if(partialPress)hardware=mask&1;return false;}if(!mask&&failRelease)return false;hardware=mask;return true;});
  auto ack=command(pulse);
  check(ack.text("type")=="ack"&&ack.text("rid")=="pulse"&&ack.integer("value")==3&&ack.integer("duration_ms")==500,"pulse acknowledged with accepted mask and duration");
  check(hardware==3&&b.status().integer("keys")==3,"pulse starts immediately without client receiving ACK");
  b.tick(499999);check(hardware==3,"pulse remains held before exact deadline");
  b.tick(500000);check(hardware==0&&b.status().integer("keys")==0,"pulse releases at exact 500000us deadline");
  b.tick(1000000);check(writes==2,"completed pulse does not repeat GPIO writes");

  check(command(pulse).text("type")=="ack","start another pulse");
  const char *invalid[]={R"({"type":"keys_pulse","value":0,"duration_ms":500})",R"({"type":"keys_pulse","value":16,"duration_ms":500})",R"({"type":"keys_pulse","value":true,"duration_ms":500})",R"({"type":"keys_pulse","value":1.5,"duration_ms":500})",R"({"type":"keys_pulse","value":1,"duration_ms":0})",R"({"type":"keys_pulse","value":1,"duration_ms":5001})",R"({"type":"keys_pulse","value":1,"duration_ms":false})",R"({"type":"keys_pulse","value":1,"duration_ms":0.5})",R"({"type":"keys_pulse","value":1})"};
  for(auto q:invalid)check(command(q).text("type")=="error","invalid pulse arguments rejected");
  check(command(pulse).text("type")=="error","overlapping pulse rejected");
  check(command(R"({"type":"keys","value":16})").text("type")=="error","invalid manual override rejected");
  failPress=true;
  check(command(R"({"type":"keys","value":4})").text("type")=="error","GPIO failure rejects manual override");
  failPress=false;
  b.tick(1499999);check(hardware==3,"invalid requests and failed override preserve previous deadline");
  b.tick(1500000);check(hardware==0,"original pulse still releases after rejected operations");
  for(auto q:invalid)check(command(q).text("type")=="error","invalid pulse rejected when idle too");
  check(hardware==0&&!b.status().boolean("keys_pulse_active"),"invalid arguments never energize idle outputs");

  command(pulse);command(R"({"type":"keys","value":4})");
  b.tick(2000000);check(hardware==4,"successful manual override cancels pulse deadline");
  check(command(pulse).text("type")=="error","pulse does not release another manual hold");
  command(R"({"type":"keys","value":0})");
  check(command(pulse).text("type")=="ack","manual zero permits subsequent pulse");
  command(R"({"type":"keys","value":0})");b.tick(2500000);
  check(hardware==0&&!b.status().boolean("keys_pulse_active"),"manual zero cancels pulse");
  command(pulse);check(b.http("POST","/api/keys",R"({"value":5})").status==200,"HTTP manual keys can override pulse");
  b.tick(3000000);check(hardware==5,"HTTP override cancels old lease");
  command(R"({"type":"keys","value":0})");

  partialPress=failPress=true;check(command(pulse).text("type")=="error","failed initial GPIO press rejected");partialPress=failPress=false;
  check(hardware==0&&!b.status().boolean("keys_pulse_active"),"failed initial press creates no lease");
  command(pulse);failRelease=true;b.tick(3500000);
  check(hardware==3&&b.status().integer("keys")==3,"failed release never falsely reports zero");
  check(b.status().boolean("keys_release_pending")&&!b.status().text("keys_error").empty(),"failed release is visible in status");
  check(command(pulse).text("type")=="error","pending release rejects another pulse");
  b.tick(3500001);check(hardware==3,"failed release can retry without throwing from tick");
  failRelease=false;b.tick(3500002);
  check(hardware==0&&!b.status().boolean("keys_release_pending")&&b.status().text("keys_error").empty(),"successful retry clears failed release and error");

  command(pulse);b.disconnect(s);
  check(hardware==0&&b.status().integer("keys")==0&&!b.status().boolean("keys_pulse_active"),"disconnect immediately releases and cancels pulse");
  command(R"({"type":"hello","version":1,"after":"0","boot":""})");
  b.tick(4000000);check(hardware==0,"old pulse never returns on reconnect");
  command(pulse);failRelease=true;b.disconnect(s);
  check(hardware==3&&b.status().integer("keys")==3&&b.status().boolean("keys_release_pending"),"disconnect release failure retained for retry");
  failRelease=false;b.tick(4000001);check(hardware==0,"disconnected outputs retry release on next tick");
  command(R"({"type":"hello","version":1,"after":"0","boot":""})");
  check(command(R"({"type":"keys_pulse","value":15,"duration_ms":1})").text("type")=="ack","minimum duration and maximum mask supported");
  b.tick(4001000);check(hardware==15,"minimum pulse held before its deadline");
  b.tick(4001001);check(hardware==0,"minimum pulse releases after 1000us");
  check(command(R"({"type":"keys_pulse","value":1,"duration_ms":5000})").text("type")=="ack","maximum duration accepted");
  b.tick(9001001);check(hardware==0,"maximum duration releases");
  Bridge restarted(".","key-pulse-restart");check(restarted.status().integer("keys")==0&&!restarted.status().boolean("keys_pulse_active"),"no pulse persisted across boot");
}
int main() {
  try {
    checkKeyPulse();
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
    checkSimulationDrift();
    checkMergedReplay();
    checkPausedReplay();
    checkResetReplay();
    checkRestartReplay();
    std::printf("PASS %d core checks\n", checks);
    return 0;
  } catch (const std::exception &e) {
    std::fprintf(stderr, "FAIL %s\n", e.what());
    return 1;
  }
}
