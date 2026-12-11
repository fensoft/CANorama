#pragma once
static void checkSimulatedLibraryRx() {
  std::filesystem::create_directory("vehicle-rx");Frame mem[128];Bridge b("vehicle-rx","vehicle-rx");b.initRing(mem,128);
  auto sent=b.http("POST","/api/send",R"({"bus":"Confort","id":54,"extended":false,"dlc":8,"data":"0000000001000000"})");
  check(sent.status==200,"manual vehicle simulation accepted");
  Json first(b.http("GET","/api/frames?after=0&limit=1").body);
  check(Json(cJSON_GetArrayItem(first.get("frames"),0)).text("direction")=="rx","manual simulated vehicle frame is RX to the radio");
  check(b.http("POST","/api/presets",R"([{"name":"Contact actif","bus":"Confort","id":54,"extended":false,"dlc":8,"data":"0000000001000000"},{"name":"Radio active","bus":"Chargeur CD","id":305,"extended":false,"dlc":6,"data":"800001000100"}])").status==200,"CDC input models saved");
  // Independent minimal protocol fixture: no Android files are required.
  const std::string profile=R"({"version":1,"op":"replace","name":"CDC test","inputs":{"vehicle":{"bus":0,"id":54,"extended":false,"max_age_ms":2000},"radio":{"bus":1,"id":305,"extended":false,"max_age_ms":2000}},"when":{"all":[{"input":"vehicle","byte":4,"mask":1,"eq":1},{"input":"vehicle","byte":2,"mask":128,"eq":0}]},"transmit":[{"key":"status","bus":1,"id":354,"extended":false,"data":"A0020601000600","period_ms":100},{"key":"tracks","bus":1,"id":418,"extended":false,"data":"6358000000","period_ms":500,"when":{"input":"radio","byte":0,"mask":128,"eq":128}}]})";
  Session s;b.command(s,R"({"type":"hello","version":1})");uploadPlugin(b,s,profile);Json run;run.put("enabled",true);pluginCall(b,s,"plugin_run",run);
  check(b.http("POST","/api/replay",R"({"index":0,"period_ms":500})").status==200,"start vehicle contact RX replay");
  check(b.http("POST","/api/replay",R"({"index":1,"period_ms":500})").status==200,"start vehicle radio RX replay");
  for(int n=0;n<16;n++)b.tick(1000+uint64_t(n)*100000);
  Json frames(b.http("GET","/api/frames?after=0&limit=128").body);bool contact=false,radio=false,status=false,tracks=false;
  const cJSON *p;cJSON_ArrayForEach(p,frames.get("frames")) {
    Json f(p);int id=f.integer("id");
    if(id==54){contact=true;check(f.text("direction")=="rx","library vehicle contact stays RX");}
    if(id==305){radio=true;check(f.text("direction")=="rx","library radio simulation stays RX");}
    if(id==354){status=true;check(f.text("direction")=="tx","plugin status stays TX");}
    if(id==418){tracks=true;check(f.text("direction")=="tx","plugin radio-gated response stays TX");}
  }
  check(contact&&radio&&status&&tracks,"library RX actually unlocks plugin conditions and monitor shows both directions");
  b.http("POST","/api/replay",R"({"stop":true})");b.tick(4000000);
  auto before=b.status().text("latest");b.tick(5000000);
  check(b.status().text("latest")==before,"stopping RX models expires plugin conditions without bypassing sleep");
  check(b.http("POST","/api/send",R"({"bus":"Confort","id":54,"extended":false,"dlc":8,"data":"0000000001000000"})").status==200,"manual RX after idle");
  auto latest=std::stoull(b.status().text("latest"));Json recent(b.http("GET","/api/frames?after="+std::to_string(latest-1)).body);
  check(counter(Json(cJSON_GetArrayItem(recent.get("frames"),0)),"timestamp_us")==5000000,"new simulated RX gets current source clock");
}
