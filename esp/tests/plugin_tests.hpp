#pragma once

static Json pluginCall(Bridge &b, Session &s, const std::string &type, Json q = Json()) {
  q.put("type", type);q.put("rid", "plugin-test");
  return Json(b.command(s, q.dump()));
}
static std::string testPluginProfile() {
  return R"({"version":1,"op":"replace","name":"test","policy":{"missing_rx":"false","expired_rx":"false","short_rx":"false","resume":"next_period","catch_up":false},"inputs":{"v":{"bus":0,"id":54,"extended":false,"max_age_ms":200}},"conditions":{"awake":{"input":"v","byte":4,"mask":1,"eq":1}},"when":{"ref":"awake"},"transmit":[{"key":"status","bus":1,"id":354,"extended":false,"data":"A0020601000600","period_ms":100}]})";
}
static Json uploadPlugin(Bridge &b, Session &s, const std::string &raw, const std::string &id = "") {
  Json q;q.put("size", raw.size());q.put("hash", sha256(raw));
  if(!id.empty())q.put("plugin_id",id);
  auto r=pluginCall(b,s,"plugin_begin",q);
  if(r.text("type")=="error")return r;
  for(size_t off=0;off<raw.size();) {
    auto block=raw.substr(off,123);q=Json();q.put("offset",off);q.put("data",base64Encode(block));if(!id.empty())q.put("plugin_id",id);
    r=pluginCall(b,s,"plugin_chunk",q);off+=block.size();
    check(r.integer("offset")==int(off),"plugin sequential upload offset");
  }
  q=Json();if(!id.empty())q.put("plugin_id",id);return pluginCall(b,s,"plugin_commit",q);
}
static void checkPluginCollection() {
  std::filesystem::create_directory("plugin-collection");
  Frame mem[256];Bridge b("plugin-collection","collection");b.initRing(mem,256);
  Session s;b.command(s,R"({"type":"hello","version":1})");
  auto first=testPluginProfile();
  check(uploadPlugin(b,s,first).text("type")=="ack","legacy first plugin remains supported");
  auto list=pluginCall(b,s,"plugin_list");
  check(list.text("type")=="plugin_list"&&list.integer("total")==1,"plugin collection lists legacy first entry");
  Json second(first);second.put("name","Second");Json tx(second.get("transmit"));
  cJSON_SetNumberValue(cJSON_GetObjectItem(cJSON_GetArrayItem(tx.raw(),0),"id"),600);second.put("transmit",tx);
  check(uploadPlugin(b,s,second.dump(),"second").text("type")=="ack","second plugin uploaded independently");
  list=pluginCall(b,s,"plugin_list");check(list.integer("total")==2,"two plugins coexist");
  Json q;q.put("plugin_id","second");
  check(pluginCall(b,s,"plugin_info",q).text("hash")==sha256(second.dump()),"second plugin selected by stable id");
  check(pluginCall(b,s,"plugin_info").text("hash")==sha256(first),"adding plugin does not overwrite first");
  q.put("enabled",true);check(pluginCall(b,s,"plugin_run",q).text("type")=="ack","start second plugin");
  Json run;run.put("enabled",true);pluginCall(b,s,"plugin_run",run);
  b.tick(1000);Frame rx;rx.bus=0;rx.id=54;rx.dlc=8;rx.data[4]=1;b.receive(rx);b.tick(2000);b.tick(102000);
  check(Json(b.status().get("plugin")).text("sent")=="1"&&pluginCall(b,s,"plugin_info",q).text("sent")=="1","both plugin schedulers execute");
  auto before=pluginCall(b,s,"plugin_info",q).text("hash");
  check(uploadPlugin(b,s,"{}","second").text("type")=="error","invalid second plugin rejected");
  check(pluginCall(b,s,"plugin_info",q).text("hash")==before,"invalid update preserves second");
  second.put("name","Second renamed");
  check(uploadPlugin(b,s,second.dump(),"second").text("type")=="ack","second plugin can be renamed and updated");
  check(!pluginCall(b,s,"plugin_info",q).boolean("enabled")&&pluginCall(b,s,"plugin_info").boolean("enabled"),"updating second stops only second");
  before=sha256(second.dump());
  // Fail the collection index save after a new profile file was committed.
  Json begin;begin.put("plugin_id","third");begin.put("hash",sha256(first));begin.put("size",first.size());
  check(pluginCall(b,s,"plugin_begin",begin).text("type")=="ack","stage third plugin");
  for(size_t off=0;off<first.size();) {auto block=first.substr(off,123);Json chunk;chunk.put("plugin_id","third");chunk.put("offset",off);chunk.put("data",base64Encode(block));pluginCall(b,s,"plugin_chunk",chunk);off+=block.size();}
  std::filesystem::create_directory("plugin-collection/esp-plugins.json.tmp");
  Json third;third.put("plugin_id","third");
  check(pluginCall(b,s,"plugin_commit",third).text("type")=="error","failed manifest rejects new plugin");
  check(pluginCall(b,s,"plugin_list").integer("total")==2&&!std::filesystem::exists("plugin-collection/esp-plugin-third.json"),"failed index leaves no published or orphan plugin");
  std::filesystem::remove("plugin-collection/esp-plugins.json.tmp");
  check(pluginCall(b,s,"plugin_delete").text("type")=="ack","delete first plugin independently");
  check(pluginCall(b,s,"plugin_list").integer("total")==1,"only second remains");
  Bridge restored("plugin-collection","collection-reboot");Frame mem2[32];restored.initRing(mem2,32);
  Session r;restored.command(r,R"({"type":"hello","version":1})");
  check(pluginCall(restored,r,"plugin_list").integer("total")==1,"collection survives reboot");
  check(pluginCall(restored,r,"plugin_info").integer("size")==0,"deleted first is not resurrected by migration");
  check(pluginCall(restored,r,"plugin_info",q).text("hash")==before,"second persisted independently");
  q=Json();q.put("plugin_id","../outside");
  check(pluginCall(restored,r,"plugin_begin",q).text("type")=="error","plugin ids cannot escape storage");
  // Load a real pre-collection envelope, retaining JSON and execution state.
  std::filesystem::create_directory("plugin-legacy-migration");
  Json legacy;legacy.put("version",1);legacy.put("json",first);legacy.put("hash",sha256(first));legacy.put("enabled",false);legacy.put("backend","simulated");legacy.put("error","");
  check(Storage("plugin-legacy-migration").writeAtomic("esp-plugin.json",legacy.dump()),"seed legacy singleton file");
  Bridge migrated("plugin-legacy-migration","migration");Frame migratedMem[16];migrated.initRing(migratedMem,16);Session ms;migrated.command(ms,R"({"type":"hello","version":1})");
  check(pluginCall(migrated,ms,"plugin_list").integer("total")==1&&pluginCall(migrated,ms,"plugin_info").text("hash")==sha256(first),"legacy JSON migrated without loss");
  {
    struct PartialFailure final:CanBackend {
      int sends=0;bool start()override{return true;}void stop()override{}
      bool send(const Frame &f)override{++sends;return f.id!=600;}
      std::string name()const override{return "hardware";}
      void poll(uint64_t,std::vector<Frame>&)override{}
    } hw;
    std::filesystem::create_directory("plugin-collection-fault");Frame fm[32];Bridge f("plugin-collection-fault","fault");f.initRing(fm,32);f.setHardwareBackend(hw);Session fs;f.command(fs,R"({"type":"hello","version":1})");
    uploadPlugin(f,fs,first);uploadPlugin(f,fs,second.dump(),"second");
    pluginCall(f,fs,"plugin_run",run);Json rs(run);rs.put("plugin_id","second");pluginCall(f,fs,"plugin_run",rs);
    f.tick(1000);f.receive(rx);f.tick(2000);f.tick(102000);
    check(hw.sends==2&&!pluginCall(f,fs,"plugin_info").boolean("enabled")&&!pluginCall(f,fs,"plugin_info",rs).boolean("enabled"),"uncertain TX in second plugin stops earlier and later plugins");
    f.tick(202000);check(hw.sends==2,"no other plugin retries after collection TX fault");
  }
}
static void checkPluginRemoval() {
  const std::string raw=testPluginProfile();
  auto seed=[&](Bridge &b,Session &s){
    b.command(s,R"({"type":"hello","version":1})");
    check(uploadPlugin(b,s,raw).text("type")=="ack","removal fixture installed");
    Json run;run.put("enabled",true);check(pluginCall(b,s,"plugin_run",run).text("type")=="ack","removal fixture running");
  };
  {
    struct ReadOnly final:CanBackend {
      bool writableFlag=false;int sends=0;
      bool start()override{return true;}void stop()override{}
      bool writable()const override{return writableFlag;}
      bool send(const Frame&)override{++sends;return true;}
      std::string name()const override{return "hardware";}
      void poll(uint64_t,std::vector<Frame>&)override{}
    } hardware;
    std::filesystem::create_directory("plugin-write-capability");Frame memory[16];Bridge b("plugin-write-capability","capability");b.initRing(memory,16);b.setHardwareBackend(hardware);Session s;b.command(s,R"({"type":"hello","version":1})");
    auto info=pluginCall(b,s,"plugin_info");check(info.has("can_write")&&!info.boolean("can_write"),"absent plugin reports backend nonwritable without installing or running");
    hardware.writableFlag=true;check(pluginCall(b,s,"plugin_info").boolean("can_write"),"plugin capability follows current backend writability");
    check(hardware.sends==0&&pluginCall(b,s,"plugin_list").integer("total")==0,"capability query has no CAN or storage mutation");
  }
  {
    const std::string dir="plugin-remove-file";std::filesystem::create_directory(dir);Frame memory[32];Bridge b(dir,"unlink");b.initRing(memory,32);Session s;seed(b,s);
    const auto file=dir+"/esp-plugin.json";const auto envelope=Storage(dir).read("esp-plugin.json",65536);
    std::filesystem::remove(file);std::filesystem::create_directory(file);FILE *block=std::fopen((file+"/block").c_str(),"wb");check(block!=nullptr,"create isolated unlink failure");std::fputs("keep",block);std::fclose(block);
    check(pluginCall(b,s,"plugin_delete").text("type")=="error","failed LittleFS-equivalent unlink is not acknowledged as removed");
    check(pluginCall(b,s,"plugin_info").integer("size")==0&&pluginCall(b,s,"plugin_list").integer("total")==0,"unlink failure still unloads runtime immediately");
    check(std::filesystem::exists(file+"/block"),"delete failure does not recursively remove unrelated paths");
    Bridge reboot(dir,"unlink-reboot");Frame rebootMemory[16];reboot.initRing(rebootMemory,16);Session rs;reboot.command(rs,R"({"type":"hello","version":1})");
    check(pluginCall(reboot,rs,"plugin_list").integer("total")==0,"successful index removal prevents orphan legacy resurrection");
    std::filesystem::remove(file+"/block");std::filesystem::remove(file);
    FILE *orphan=std::fopen(file.c_str(),"wb");check(orphan!=nullptr,"recreate orphan cleanup fixture");std::fwrite(envelope.data(),1,envelope.size(),orphan);std::fclose(orphan);
    check(pluginCall(b,s,"plugin_delete").text("type")=="ack"&&!std::filesystem::exists(file),"retry removes orphan file even after runtime ID disappeared");
    check(pluginCall(b,s,"plugin_delete").text("type")=="ack","already absent removal stays idempotent");
  }
  {
    const std::string dir="plugin-remove-index";std::filesystem::create_directory(dir);Frame memory[32];Bridge b(dir,"manifest");b.initRing(memory,32);Session s;seed(b,s);
    check(uploadPlugin(b,s,raw,"other").text("type")=="ack","independent plugin fixture installed");Json other;other.put("plugin_id","other");other.put("enabled",true);pluginCall(b,s,"plugin_run",other);
    std::filesystem::create_directory(dir+"/esp-plugins.json.tmp");
    check(pluginCall(b,s,"plugin_delete").text("type")=="error","failed manifest removal reported incomplete");
    check(pluginCall(b,s,"plugin_info").integer("size")==0&&!std::filesystem::exists(dir+"/esp-plugin.json"),"manifest failure still frees runtime and attempts file cleanup");
    check(pluginCall(b,s,"plugin_info",other).boolean("enabled")&&pluginCall(b,s,"plugin_list").integer("total")==1,"removal failure preserves other plugin runtime");
    auto latest=b.status().text("latest");b.tick(100000);b.tick(200000);check(b.status().text("latest")==latest,"removed runtime cannot emit on subsequent ticks");
    std::filesystem::remove(dir+"/esp-plugins.json.tmp");
    check(pluginCall(b,s,"plugin_delete").text("type")=="ack","retry persists dirty manifest after absent-file cleanup");
    Bridge reboot(dir,"manifest-reboot");Frame rebootMemory[16];reboot.initRing(rebootMemory,16);Session rs;reboot.command(rs,R"({"type":"hello","version":1})");
    check(pluginCall(reboot,rs,"plugin_list").integer("total")==1&&pluginCall(reboot,rs,"plugin_info").integer("size")==0,"reboot retains only unrelated plugin after retry");
    check(pluginCall(reboot,rs,"plugin_info",other).boolean("enabled"),"unrelated persisted plugin retains prior enabled state");
  }
}
static void checkPluginLogs() {
  std::filesystem::create_directory("plugin-logs");Frame mem[256];Bridge b("plugin-logs","log-boot");b.initRing(mem,256);Session s;b.command(s,R"({"type":"hello","version":1})");
  auto raw=testPluginProfile();uploadPlugin(b,s,raw);uploadPlugin(b,s,raw,"other");
  Json q;q.put("after","0");q.put("limit",4);
  auto logs=pluginCall(b,s,"plugin_log",q);
  check(logs.text("type")=="plugin_log"&&logs.text("boot")=="log-boot","per-plugin log protocol with boot identity");
  auto events=logs.get("events");check(cJSON_IsArray(events)&&cJSON_GetArraySize(events)>0,"sync operation appears in plugin log");
  Json run;run.put("enabled",true);pluginCall(b,s,"plugin_run",run);
  b.tick(1000);Frame rx;rx.bus=0;rx.id=54;rx.dlc=8;rx.data[4]=1;b.receive(rx);b.tick(2000);b.tick(102000);
  bool tx=false;uint64_t after=0;
  for(int n=0;n<6;++n){q.put("after",std::to_string(after));q.put("boot","log-boot");logs=pluginCall(b,s,"plugin_log",q);const cJSON *p;cJSON_ArrayForEach(p,logs.get("events")){Json e(p);if(e.text("event")=="tx"){tx=true;check(e.text("message").find("A0020601000600")!=std::string::npos,"TX log contains actual plugin payload");}}after=counter(logs,"next");if(after>=counter(logs,"latest"))break;}
  check(tx,"successful emission is logged for its owning plugin");
  q.put("plugin_id","other");q.put("after","0");logs=pluginCall(b,s,"plugin_log",q);
  const cJSON *p;cJSON_ArrayForEach(p,logs.get("events"))check(Json(p).text("event")!="tx","other plugin log excludes unrelated TX");
  q=Json();q.put("boot","log-boot");q.put("after","0");
  for(int n=0;n<90;++n){b.tick(202000+uint64_t(n)*100000);b.receive(rx);b.tick(203000+uint64_t(n)*100000);}
  logs=pluginCall(b,s,"plugin_log",q);check(logs.boolean("gap"),"bounded log reports overwritten entries");
  check(logs.dump().size()<=2048,"log pages fit wire line limit");
  Bridge reboot("plugin-logs","log-reboot");Frame rm[16];reboot.initRing(rm,16);Session rs;reboot.command(rs,R"({"type":"hello","version":1})");
  q.put("after","99999");logs=pluginCall(reboot,rs,"plugin_log",q);
  check(logs.text("boot")=="log-reboot"&&cJSON_GetArraySize(logs.get("events"))>0,"old boot cursor resets to new plugin log");
  Json weird(raw);Json emissions("[]");
  for(int n=0;n<4;++n){Json e(cJSON_GetArrayItem(weird.get("transmit"),0));e.put("key",std::string(63,char(1))+std::to_string(n));e.put("id",610+n);cJSON_AddItemToArray(emissions.raw(),cJSON_Duplicate(e.raw(),1));}
  weird.put("transmit",emissions);uploadPlugin(b,s,weird.dump(),"controls");
  Json cr(run);cr.put("plugin_id","controls");pluginCall(b,s,"plugin_run",cr);b.tick(10000000);b.receive(rx);b.tick(10001000);
  Json cursor;cursor.put("plugin_id","controls");cursor.put("boot","log-boot");cursor.put("after","2");cursor.put("limit",4);
  logs=pluginCall(b,s,"plugin_log",cursor);
  check(logs.dump().size()<=2048,"control characters cannot expand a log page past wire bound");
  Storage diagnosticStorage("plugin-logs");EspPlugin diagnostic(diagnosticStorage);
  for(int n=0;n<4;++n)diagnostic.recordError(std::string(160,char(1)));
  Json diagnosticCursor;diagnosticCursor.put("after","1");diagnosticCursor.put("limit",4);
  check(diagnostic.command("plugin_log",diagnosticCursor,"simulated",true).dump().size()<1800,"escaped backend error diagnostics remain bounded on wire");
}
static void checkPlugins() {
  std::filesystem::create_directory("plugins");
  Frame mem[256];Bridge b("plugins","plugin-boot");b.initRing(mem,256);
  Session s;b.command(s,R"({"type":"hello","version":1})");
  check(b.status().boolean("esp_plugins"),"generic ESP plugin capability");
  auto raw=testPluginProfile();
  check(uploadPlugin(b,s,raw).text("type")=="ack","upload and persist plugin");
  auto info=pluginCall(b,s,"plugin_info");
  check(info.text("hash")==sha256(raw)&&info.integer("size")==int(raw.size()),"plugin exact byte hash and size");
  check(!info.boolean("enabled"),"upload does not start transmitting");
  std::string downloaded;
  while(downloaded.size()<raw.size()) {
    Json q;q.put("offset",downloaded.size());q.put("length",97);q.put("hash",sha256(raw));
    auto r=pluginCall(b,s,"plugin_get",q);
    check(r.text("type")=="plugin_chunk","read persisted JSON in chunks");
    downloaded+=base64Decode(r.text("data"));
    check(r.boolean("eof")== (downloaded.size()==raw.size()),"plugin EOF consistent");
  }
  check(downloaded==raw,"plugin read returns exact uploaded JSON");
  Json run;run.put("enabled",true);
  check(pluginCall(b,s,"plugin_run",run).text("type")=="ack","explicit plugin start");
  b.tick(1000);check(b.status().text("latest")=="0","no RX means no TX");
  Frame rx;rx.bus=0;rx.id=54;rx.dlc=8;rx.data[4]=1;b.receive(rx);
  b.tick(2000);b.tick(101999);check(b.status().text("latest")=="1","resume waits full period");
  b.tick(102000);check(b.status().text("latest")=="2","eligible periodic plugin TX");
  b.tick(103000);check(b.status().text("latest")=="2","no early TX");
  b.tick(250000);check(b.status().text("latest")=="2","expired RX stops TX");
  rx.tx=true;b.receive(rx);b.tick(251000);b.tick(351000);
  check(b.status().text("latest")=="3","TX echo cannot refresh RX condition");
  rx.tx=false;rx.dlc=2;b.receive(rx);b.tick(352000);b.tick(452000);
  check(b.status().text("latest")=="4","short RX invalidates old valid value");
  rx.dlc=8;rx.data[4]=0;b.receive(rx);b.tick(453000);b.tick(553000);
  check(b.status().text("latest")=="5","sleep blocks all TX");
  rx.data[4]=1;b.receive(rx);b.tick(554000);b.tick(654000);
  check(b.status().text("latest")=="7","wake resumes without catch-up");
  check(uploadPlugin(b,s,"{}").text("type")=="error","invalid plugin rejected");
  check(pluginCall(b,s,"plugin_info").text("hash")==sha256(raw),"invalid update preserves active plugin");
  Bridge restored("plugins","plugin-reboot");Frame restoredMem[32];restored.initRing(restoredMem,32);
  restored.tick(1000000);check(restored.status().text("latest")=="0","reboot never restores cached RX");
  Session r;restored.command(r,R"({"type":"hello","version":1})");
  check(pluginCall(restored,r,"plugin_info").boolean("enabled"),"saved execution restored on same backend");
  Json stop;stop.put("enabled",false);
  check(pluginCall(b,s,"plugin_run",stop).text("type")=="ack","stop plugin");
  b.disconnect(s);Session reconnect;b.command(reconnect,R"({"type":"hello","version":1})");
  check(pluginCall(b,reconnect,"plugin_info").text("hash")==sha256(raw),"disconnect retains saved plugin");

  // A fresh RX arriving after expiry must not reuse an old due deadline.
  pluginCall(b,reconnect,"plugin_run",run);
  b.tick(700000);rx.data[4]=1;b.receive(rx);b.tick(701000);b.tick(801000);
  auto latest=b.status().text("latest");
  // Advance source time without a receive/tick callback at the expiry instant.
  // A physical queue timestamps its frame later than the previous source tick.
  b.tick(1000000); // Last RX (700000) has expired here.
  rx.timestamp=1000000;b.receive(rx);b.tick(1001000);
  check(b.status().text("latest")==std::to_string(std::stoull(latest)+1),"fresh RX after expiry waits next period");

  Json bad(raw);bad.put("version",2);
  check(uploadPlugin(b,reconnect,bad.dump()).text("type")=="error","unsupported plugin version rejected");
  bad=Json(raw);Json cyclic(R"({"awake":{"ref":"awake"}})");bad.put("conditions",cyclic);
  check(uploadPlugin(b,reconnect,bad.dump()).text("type")=="error","condition cycle rejected without activation");
  bad=Json(raw);Json unknown(R"({"ref":"typo"})");bad.put("when",unknown);
  check(uploadPlugin(b,reconnect,bad.dump()).text("type")=="error","unknown condition rejected");
  std::string nested="1";for(int n=0;n<40;++n)nested="["+nested+"]";
  auto deep=uploadPlugin(b,reconnect,std::string("{\"unexpected\":")+nested+"}");
  check(deep.text("type")=="error"&&deep.text("message").find("profondeur")!=std::string::npos,"deep JSON rejected before recursive parser");
  bad=Json(raw);Json any(R"({"any":[{"input":"v","byte":4,"mask":3,"eq":1},{"input":"v","byte":4,"mask":3,"eq":3}]})");bad.put("when",any);
  check(uploadPlugin(b,reconnect,bad.dump()).text("type")=="ack","generic any accepted");
  pluginCall(b,reconnect,"plugin_run",run);b.tick(1100000);rx.timestamp=0;rx.data[4]=3;b.receive(rx);b.tick(1101000);b.tick(1201000);
  check(Json(b.status().get("plugin")).text("sent")=="1","any alternative enables transmission");
  // Persistence failure must not replace the live program or hash.
  auto stable=pluginCall(b,reconnect,"plugin_info").text("hash");
  std::filesystem::create_directory("plugins/esp-plugin.json.tmp");
  check(uploadPlugin(b,reconnect,raw).text("type")=="error","storage failure rejects commit");
  check(pluginCall(b,reconnect,"plugin_info").text("hash")==stable,"failed save leaves live program unchanged");
  std::filesystem::remove("plugins/esp-plugin.json.tmp");

  struct Hardware final:CanBackend {
    bool writableFlag=false,fail=false;int sends=0;
    std::vector<Frame> incoming;
    bool start()override{return true;}void stop()override{}
    bool send(const Frame &)override{++sends;return !fail;}
    bool writable()const override{return writableFlag;}
    std::string name()const override{return "hardware";}
    void poll(uint64_t,std::vector<Frame>&out)override{out.swap(incoming);}
  } hw;
  b.setHardwareBackend(hw);b.tick(1300000);
  check(hw.sends==0,"simulated plugin cannot migrate to hardware");
  check(pluginCall(b,reconnect,"plugin_run",run).text("type")=="error","listen-only rejects plugin execution");
  hw.writableFlag=true;pluginCall(b,reconnect,"plugin_run",run);
  b.tick(1400000);b.receive(rx);b.tick(1401000);hw.fail=true;b.tick(1501000);
  check(hw.sends==1&&Json(b.status().get("plugin")).boolean("suspended"),"uncertain TX suspends plugin");
  b.tick(1502000);b.tick(1550000);check(hw.sends==1,"failed TX never automatically retried");
  {
    Hardware rebootHardware;rebootHardware.writableFlag=true;
    Bridge faulted("plugins","after-tx-fault");Frame rebootMem[32];faulted.initRing(rebootMem,32);
    faulted.setHardwareBackend(rebootHardware);faulted.tick(1600000);faulted.receive(rx);
    faulted.tick(1601000);faulted.tick(1701000);
    check(rebootHardware.sends==0,"TX failure stays stopped after reboot until explicit resume");
  }
  hw.fail=false;pluginCall(b,reconnect,"plugin_run",run);
  rx.timestamp=1600000;hw.incoming.push_back(rx);b.tick(1600000);b.tick(1700000);
  check(hw.sends==2,"explicit resume restarts TX");
  rx.timestamp=2000000;hw.incoming.push_back(rx);b.tick(2000000);
  check(hw.sends==2,"RX after silent expiry must wait full period even when polled before tick");
  b.tick(2100000);check(hw.sends==3,"fresh RX resumes once after full period");
  // An incomplete upload dies with its owning connection.
  Json begin;begin.put("size",raw.size());begin.put("hash",sha256(raw));pluginCall(b,reconnect,"plugin_begin",begin);
  b.disconnect(reconnect);b.command(reconnect,R"({"type":"hello","version":1})");
  check(pluginCall(b,reconnect,"plugin_commit").text("type")=="error","disconnect aborts unfinished plugin upload");
}
