#include "plugin.hpp"
#include "bridge.hpp"
#include "sha256.hpp"
#include <algorithm>
#include <cerrno>
#include <exception>
#include <set>

namespace canbridge {
namespace {
void object(const cJSON *p) {
  if (!cJSON_IsObject(p)) throw std::runtime_error("Objet plugin attendu");
}
void fields(const Json &j, std::initializer_list<const char *> allowed) {
  object(j.raw());
  std::set<std::string> seen;
  const cJSON *p;
  cJSON_ArrayForEach(p, j.raw()) {
    if (!p->string || !seen.insert(p->string).second ||
        std::none_of(allowed.begin(), allowed.end(), [&](const char *k) { return std::string(k)==p->string; }))
      throw std::runtime_error("Champ plugin inconnu ou duplique");
  }
}
bool boolean(const Json &j, const char *key) {
  if (!cJSON_IsBool(j.get(key))) throw std::runtime_error("Booleen plugin requis");
  return j.boolean(key);
}
std::string name(const Json &j, const char *key) {
  auto s=j.text(key);
  if(s.empty() || s.size()>64) throw std::runtime_error("Nom plugin invalide");
  return s;
}
bool validHash(const std::string &s) {
  return s.size()==64 && std::all_of(s.begin(),s.end(),[](char c){return (c>='0'&&c<='9')||(c>='a'&&c<='f');});
}
Frame identity(const Json &j) {
  Frame f;
  f.bus=uint8_t(requireInt(j,"bus",0,1));
  f.extended=boolean(j,"extended");
  f.id=uint32_t(requireInt(j,"id",0,f.extended?0x1fffffff:0x7ff));
  return f;
}
bool same(const Frame &a,const Frame &b) {return a.bus==b.bus&&a.id==b.id&&a.extended==b.extended;}
void boundedJson(const std::string &text) {
  bool quoted=false,escape=false;int depth=0;
  for(char c:text) {
    if(quoted){if(escape)escape=false;else if(c=='\\')escape=true;else if(c=='"')quoted=false;continue;}
    if(c=='"')quoted=true;
    else if(c=='{'||c=='['){if(++depth>32)throw std::runtime_error("JSON plugin profondeur maximale 32");}
    else if(c=='}'||c==']'){if(--depth<0)throw std::runtime_error("JSON plugin invalide");}
  }
  if(quoted||depth)throw std::runtime_error("JSON plugin incomplet");
}
}

EspPlugin::Program EspPlugin::compile(const std::string &raw) {
  if(raw.empty()||raw.size()>MaxPluginBytes) throw std::runtime_error("Plugin limite a 32768 octets");
  boundedJson(raw); // Bound stack use before entering the recursive JSON parser.
  Json root(raw);
  fields(root,{"version","op","name","policy","inputs","conditions","when","transmit"});
  requireInt(root,"version",1,1);
  if(root.text("op")!="replace") throw std::runtime_error("Operation plugin replace requise");
  name(root,"name");
  if(root.has("policy")) {
    Json p(root.get("policy"));
    fields(p,{"missing_rx","expired_rx","short_rx","resume","catch_up"});
    for(auto key:{"missing_rx","expired_rx","short_rx"})
      if(p.has(key)&&p.text(key)!="false") throw std::runtime_error("Politique RX non supportee");
    if(p.has("resume")&&p.text("resume")!="next_period") throw std::runtime_error("Politique reprise non supportee");
    if(p.has("catch_up")&&boolean(p,"catch_up")) throw std::runtime_error("Rattrapage non supporte");
  }
  Program out;
  out.name=root.text("name");
  std::map<std::string,size_t> indices;
  if(root.has("inputs")) {
    object(root.get("inputs"));
    const cJSON *p;
    cJSON_ArrayForEach(p,root.get("inputs")) {
      if(out.inputs.size()>=64||!p->string||std::string(p->string).empty()||std::string(p->string).size()>64||indices.count(p->string))
        throw std::runtime_error("Entree plugin invalide ou dupliquee (max 64)");
      Json j(p);fields(j,{"bus","id","extended","max_age_ms"});
      Input input;input.identity=identity(j);
      input.maxAge=uint64_t(requireInt(j,"max_age_ms",1,60000))*1000;
      indices[p->string]=out.inputs.size();out.inputs.push_back(input);
    }
  }
  std::map<std::string,const cJSON *> named;
  if(root.has("conditions")) {
    object(root.get("conditions"));
    const cJSON *p;
    cJSON_ArrayForEach(p,root.get("conditions")) {
      if(named.size()>=64||!p->string||std::string(p->string).empty()||std::string(p->string).size()>64||named.count(p->string))
        throw std::runtime_error("Condition plugin invalide ou dupliquee (max 64)");
      named[p->string]=p;
    }
  }
  size_t nodes=0;
  std::function<Condition(const cJSON *,int)> parse=[&](const cJSON *p,int depth)->Condition {
    if(depth>12||++nodes>4096) throw std::runtime_error("Conditions plugin trop complexes ou cycliques");
    Json j(p);object(p);Condition c;
    if(j.has("ref")) {
      fields(j,{"ref"});auto it=named.find(name(j,"ref"));
      if(it==named.end()) throw std::runtime_error("Reference condition inconnue");
      return parse(it->second,depth+1);
    }
    if(j.has("all")||j.has("any")) {
      const char *key=j.has("all")?"all":"any";fields(j,{key});
      auto list=j.get(key);
      if(!cJSON_IsArray(list)||cJSON_GetArraySize(list)<1||cJSON_GetArraySize(list)>64)
        throw std::runtime_error("Liste de conditions invalide");
      c.kind=j.has("all")?Condition::All:Condition::Any;
      const cJSON *child;cJSON_ArrayForEach(child,list)c.children.push_back(parse(child,depth+1));
      return c;
    }
    fields(j,{"input","byte","mask","eq"});auto it=indices.find(name(j,"input"));
    if(it==indices.end())throw std::runtime_error("Entree RX inconnue");
    c.kind=Condition::Leaf;c.input=it->second;
    c.byte=requireInt(j,"byte",0,7);c.mask=requireInt(j,"mask",0,255);c.eq=requireInt(j,"eq",0,255);
    if(c.eq & ~c.mask)throw std::runtime_error("Comparaison hors masque");
    return c;
  };
  // Validate unused definitions too: typos/cycles must not hide in a profile.
  for(const auto &n:named)parse(n.second,0);
  if(root.has("when"))out.when=parse(root.get("when"),0);
  auto list=root.get("transmit");
  if(!cJSON_IsArray(list)||cJSON_GetArraySize(list)>64)throw std::runtime_error("Liste emissions requise (max 64)");
  std::set<std::string> keys,identities;
  const cJSON *p;
  cJSON_ArrayForEach(p,list) {
    Json j(p);fields(j,{"key","bus","id","extended","data","period_ms","when"});
    if(!keys.insert(name(j,"key")).second)throw std::runtime_error("Cle emission dupliquee");
    auto id=identity(j);
    auto k=std::to_string(id.bus)+":"+std::to_string(id.id)+":"+std::to_string(id.extended);
    if(!identities.insert(k).second)throw std::runtime_error("Identite CAN emission dupliquee");
    auto data=j.text("data");
    if(!cJSON_IsString(j.get("data"))||data.size()>16||data.size()%2)throw std::runtime_error("Octets plugin invalides");
    Json frame(j);frame.put("bus",id.bus==0?"Confort":"Chargeur CD");frame.put("dlc",int(data.size()/2));
    Emission e;e.key=j.text("key");e.frame=parseFrame(frame);e.period=uint64_t(requireInt(j,"period_ms",20,60000))*1000;
    if(j.has("when"))e.when=parse(j.get("when"),0);
    out.emissions.push_back(std::move(e));
  }
  return out;
}
bool EspPlugin::evaluate(const Condition &c,const Program &p,uint64_t now) {
  if(c.kind==Condition::Always)return true;
  if(c.kind==Condition::Leaf) {
    const auto &i=p.inputs[c.input];
    return i.seen&&now>=i.latest.timestamp&&now-i.latest.timestamp<i.maxAge&&
      c.byte<i.latest.dlc&&(i.latest.data[c.byte]&c.mask)==c.eq;
  }
  if(c.kind==Condition::All)return std::all_of(c.children.begin(),c.children.end(),[&](const Condition &v){return evaluate(v,p,now);});
  return std::any_of(c.children.begin(),c.children.end(),[&](const Condition &v){return evaluate(v,p,now);});
}
EspPlugin::EspPlugin(Storage &storage,std::string file):storage_(storage),file_(std::move(file)) {
  try {
    auto bytes=storage_.read(file_,MaxPluginBytes*2+4096);
    if(bytes.empty())return;
    Json saved(bytes);requireInt(saved,"version",1,1);
    auto raw=saved.text("json");
    if(sha256(raw)!=saved.text("hash"))throw std::runtime_error("Empreinte plugin stocke invalide");
    auto program=compile(raw);
    bool enabled=boolean(saved,"enabled");auto backend=saved.text("backend");
    if(backend!="simulated"&&backend!="hardware")throw std::runtime_error("Backend plugin stocke invalide");
    program_=std::move(program);raw_=std::move(raw);hash_=sha256(raw_);enabled_=enabled;backend_=backend;
    error_=saved.text("error");fault_=!error_.empty();
    log("loaded","Profil chargé depuis LittleFS");
  }catch(const std::exception &e){error_=e.what();}
}
void EspPlugin::save(const std::string &raw,bool enabled,const std::string &backend,const std::string &error) {
  Json j;j.put("version",1);j.put("json",raw);j.put("hash",sha256(raw));j.put("enabled",enabled);j.put("backend",backend);
  j.put("error",error);
  if(!storage_.writeAtomic(file_,j.dump()))throw std::runtime_error(storage_.error);
}
void EspPlugin::suspend(const std::string &error) {
  enabled_=false;fault_=true;error_=error;
  log("error",error);
  // One write on transition, never on every failed tick. Preserve the stop
  // across reboot, not just in RAM. A storage fault remains explicitly visible.
  try {save(raw_,false,backend_,error_);}
  catch(const std::exception &e){error_+="; arret non persiste: ";error_+=e.what();}
}
void EspPlugin::resetRuntime() {
  for(auto &i:program_.inputs)i.seen=false;
  for(auto &e:program_.emissions){e.eligible=false;e.next=0;}
}
void EspPlugin::receive(const Frame &f,uint64_t now) {
  now_=now;
  if(f.tx)return;
  // A queued fresh frame must not conceal expiry of the previous sample.
  // Preserve the false transition before replacing any cached input.
  for(auto &e:program_.emissions)
    if(!evaluate(program_.when,program_,now)||!evaluate(e.when,program_,now)) {
      if(enabled_&&e.eligible)log("condition_off",e.key+" : condition inactive");
      e.eligible=false;
    }
  for(auto &i:program_.inputs)if(same(i.identity,f)) {
    i.latest=f;i.latest.timestamp=f.timestamp?std::min(f.timestamp,now):now;i.seen=true;
  }
  // Observe false transitions even if another RX makes the condition true
  // before the next tick. Never send directly from this callback.
  for(auto &e:program_.emissions)
    if(!evaluate(program_.when,program_,now)||!evaluate(e.when,program_,now)) {
      if(enabled_&&e.eligible)log("condition_off",e.key+" : condition inactive");
      e.eligible=false;
    }
}
void EspPlugin::backendChanged(const std::string &backend) {
  resetRuntime();
  if(enabled_&&backend_!=backend){suspended_=true;suspend("Backend change : reprise explicite requise");}
}
void EspPlugin::tick(uint64_t now,const std::string &backend,bool writable,
                     const std::function<void(const Frame &)> &send) {
  now_=now;
  if(!enabled_||suspended_||fault_||backend_!=backend)return;
  if(!writable){suspend("CAN non inscriptible : plugin suspendu");return;}
  for(auto &e:program_.emissions) {
    if(!evaluate(program_.when,program_,now)||!evaluate(e.when,program_,now)){if(e.eligible)log("condition_off",e.key+" : condition inactive");e.eligible=false;continue;}
    if(!e.eligible){e.eligible=true;e.next=now+e.period;log("condition_on",e.key+" : condition active");continue;}
    if(now<e.next)continue;
    e.next=now+e.period;
    try {
      send(e.frame);++sent_;char text[100],data[17]{};
      for(int n=0;n<e.frame.dlc;++n)std::snprintf(data+2*n,3,"%02X",e.frame.data[n]);
      std::snprintf(text,sizeof(text),"TX bus=%u id=0x%X dlc=%u %s",unsigned(e.frame.bus),unsigned(e.frame.id),unsigned(e.frame.dlc),data);
      log("tx",text);
    }
    catch(const std::exception &ex){suspend(ex.what());break;}
  }
}
void EspPlugin::abortUpload(){uploading_=false;upload_.clear();uploadHash_.clear();uploadSize_=0;}
Json EspPlugin::info() const {
  Json j;j.put("type","plugin_info");j.put("hash",hash_);j.put("size",raw_.size());
  j.put("name",program_.name);
  j.put("enabled",enabled_);j.put("suspended",suspended_||fault_);j.put("backend",backend_);
  j.put("error",error_.substr(0,160));j.put("sent",std::to_string(sent_));j.put("emissions",program_.emissions.size());
  return j;
}
void EspPlugin::log(const char *event,const std::string &message) noexcept {
  try {
    std::string text=message.substr(0,160);
    if(message.size()>160)while(!text.empty()&&(uint8_t(message[text.size()])&0xc0)==0x80)text.pop_back();
    for(char &c:text)if(uint8_t(c)<0x20)c=' ';
    if(log_.size()>=64)log_.pop_front();
    log_.push_back({logSeq_+1,now_,event,std::move(text)});++logSeq_;
  }catch(...){/* Diagnostics must never stop the CAN scheduler. */}
}
Json EspPlugin::logPage(const Json &q) const {
  if(q.has("after")&&!cJSON_IsString(q.get("after")))throw std::runtime_error("Curseur log texte requis");
  auto after=std::min(counter(q,"after"),logSeq_);
  int limit=q.has("limit")?requireInt(q,"limit",1,4):4;
  uint64_t oldest=log_.empty()?logSeq_+1:log_.front().seq;
  Json r;r.put("type","plugin_log");r.put("oldest",std::to_string(oldest));r.put("latest",std::to_string(logSeq_));
  r.put("gap",oldest>0&&after<oldest-1);Json events("[]");int count=0;
  for(const auto &event:log_)if(event.seq>after&&count++<limit){
    Json e;e.put("seq",std::to_string(event.seq));e.put("timestamp_us",std::to_string(event.timestamp));e.put("event",event.event);e.put("message",event.message);
    cJSON_AddItemToArray(events.raw(),cJSON_Duplicate(e.raw(),1));after=event.seq;
  }
  r.put("events",events);r.put("next",std::to_string(after));return r;
}
Json EspPlugin::command(const std::string &type,const Json &q,const std::string &backend,bool writable,uint64_t now) {
  now_=now;
  if(type=="plugin_info")return info();
  if(type=="plugin_log")return logPage(q);
  Json r;r.put("type","ack");
  if(type=="plugin_begin") {
    auto size=size_t(requireInt(q,"size",1,MaxPluginBytes));auto hash=q.text("hash");
    if(!validHash(hash))throw std::runtime_error("Empreinte plugin invalide");
    abortUpload();uploadSize_=size;uploadHash_=hash;uploading_=true;upload_.reserve(size);r.put("offset",0);
  }else if(type=="plugin_chunk") {
    auto off=size_t(requireInt(q,"offset",0,MaxPluginBytes));auto bytes=base64Decode(q.text("data"));
    if(!uploading_||off!=upload_.size()||bytes.empty()||bytes.size()>768||off+bytes.size()>uploadSize_)
      throw std::runtime_error("Bloc plugin hors sequence");
    upload_+=bytes;r.put("offset",upload_.size());
  }else if(type=="plugin_commit") {
    if(!uploading_||upload_.size()!=uploadSize_||sha256(upload_)!=uploadHash_)
      throw std::runtime_error("Transfert plugin incomplet ou empreinte invalide");
    auto next=compile(upload_);
    save(upload_,false,backend);
    program_=std::move(next);raw_=std::move(upload_);hash_=std::move(uploadHash_);
    enabled_=suspended_=fault_=false;backend_=backend;error_.clear();sent_=0;abortUpload();
    log("synced","Définition Android synchronisée · "+std::to_string(raw_.size())+" octets");
    r.put("plugin",info());
  }else if(type=="plugin_get") {
    auto off=size_t(requireInt(q,"offset",0,MaxPluginBytes));auto len=size_t(requireInt(q,"length",1,768));
    if(raw_.empty()||q.text("hash")!=hash_||off>raw_.size())throw std::runtime_error("Plugin absent ou modifie");
    auto block=raw_.substr(off,len);r.put("type","plugin_chunk");r.put("offset",off);
    r.put("data",base64Encode(block));r.put("eof",off+block.size()==raw_.size());r.put("hash",hash_);
  }else if(type=="plugin_run") {
    bool enabled=boolean(q,"enabled");
    if(raw_.empty())throw std::runtime_error("Aucun plugin installe");
    if(enabled&&!writable)throw std::runtime_error("CAN non inscriptible : execution refusee");
    save(raw_,enabled,backend);
    enabled_=enabled;backend_=backend;suspended_=fault_=false;error_.clear();
    // Keep current source's RX, but restart all periodic deadlines.
    for(auto &e:program_.emissions)e.eligible=false;
    log(enabled?"started":"stopped",enabled?"Plugin lancé · attente des conditions":"Plugin arrêté");
    r.put("plugin",info());
  }else throw std::runtime_error("Commande plugin inconnue");
  return r;
}

namespace {
void pluginId(const std::string &id) {
  if(id.empty()||id.size()>48||!std::all_of(id.begin(),id.end(),[](char c){
    return (c>='a'&&c<='z')||(c>='0'&&c<='9')||c=='-'||c=='_';
  }))throw std::runtime_error("Identifiant plugin invalide");
}
Json emptyPlugin() {
  return Json(R"({"type":"plugin_info","hash":"","size":0,"name":"","enabled":false,"suspended":false,"backend":"","error":"","sent":"0","emissions":0})");
}
}
std::string EspPlugins::file(const std::string &id) {
  pluginId(id);
  // Keep the existing file intact during migration; no CDC-specific ID exists.
  return id=="default"?"esp-plugin.json":"esp-plugin-"+id+".json";
}
EspPlugins::EspPlugins(Storage &storage):storage_(storage) {
  try {
    auto bytes=storage_.read("esp-plugins.json",4096);
    if(bytes.empty()) {
      if(!storage_.read("esp-plugin.json",MaxPluginBytes*2+4096).empty()) {
        ids_.push_back("default");entries_["default"]=std::make_unique<EspPlugin>(storage_);
      }
      return;
    }
    boundedJson(bytes);Json saved(bytes);fields(saved,{"version","ids"});requireInt(saved,"version",1,1);
    auto ids=saved.get("ids");
    if(!cJSON_IsArray(ids)||cJSON_GetArraySize(ids)>16)throw std::runtime_error("Index plugins invalide");
    std::set<std::string> seen;
    const cJSON *p;cJSON_ArrayForEach(p,ids) {
      if(!cJSON_IsString(p))throw std::runtime_error("Identifiant plugin requis");
      std::string id=p->valuestring;pluginId(id);
      if(!seen.insert(id).second)throw std::runtime_error("Identifiant plugin duplique");
      ids_.push_back(id);
    }
    size_t total=0;
    for(const auto &id:ids_) {
      auto entry=std::make_unique<EspPlugin>(storage_,file(id));total+=entry->info().integer("size");
      if(total>128*1024)throw std::runtime_error("Collection plugins limitee a 128 Kio");
      entries_[id]=std::move(entry);
    }
  }catch(const std::exception &e){ids_.clear();entries_.clear();error_=e.what();}
}
void EspPlugins::manifest(const std::vector<std::string> &ids) {
  Json saved;saved.put("version",1);Json list("[]");
  for(const auto &id:ids)cJSON_AddItemToArray(list.raw(),cJSON_CreateString(id.c_str()));
  saved.put("ids",list);
  if(!storage_.writeAtomic("esp-plugins.json",saved.dump()))throw std::runtime_error(storage_.error);
  removalIndexDirty_=false;
}
void EspPlugins::receive(const Frame &frame,uint64_t now){for(auto &p:entries_)p.second->receive(frame,now);}
void EspPlugins::backendChanged(const std::string &backend){for(auto &p:entries_)p.second->backendChanged(backend);}
void EspPlugins::tick(uint64_t now,const std::string &backend,bool writable,const std::function<void(const Frame &)> &send){
  now_=now;
  // One uncertain physical TX must not be followed by sends from another plugin.
  bool failed=false;
  for(const auto &id:ids_) {
    auto &entry=*entries_.at(id);
    entry.tick(now,backend,writable,[&](const Frame &f){try{send(f);}catch(...){failed=true;throw;}});
    if(failed)break;
  }
  if(failed)for(auto &entry:entries_)if(entry.second->info().boolean("enabled"))
    entry.second->stopForError("Erreur TX dans un autre plugin : reprise explicite requise");
}
void EspPlugins::abortUpload(){for(auto &p:entries_)p.second->abortUpload();staged_.reset();uploadId_.clear();uploadSize_=0;}
Json EspPlugins::info() const {auto it=entries_.find("default");return it==entries_.end()?emptyPlugin():it->second->info();}
Json EspPlugins::command(const std::string &type,const Json &q,const std::string &backend,bool writable) {
  if(type=="plugin_list") {
    int offset=q.has("offset")?requireInt(q,"offset",0,16):0;
    int limit=q.has("limit")?requireInt(q,"limit",1,2):2;
    Json r;r.put("type","plugin_list");r.put("total",ids_.size());r.put("offset",offset);
    Json list("[]");size_t end=std::min(ids_.size(),size_t(offset+limit));
    for(size_t i=size_t(offset);i<end;++i){auto item=entries_.at(ids_[i])->info();item.put("plugin_id",ids_[i]);item.put("plugin_type","esp");cJSON_AddItemToArray(list.raw(),cJSON_Duplicate(item.raw(),1));}
    r.put("plugins",list);r.put("eof",end>=ids_.size());r.put("error",error_);return r;
  }
  auto id=q.has("plugin_id")?name(q,"plugin_id"):"default";pluginId(id);
  auto it=entries_.find(id);bool exists=it!=entries_.end();
  if(type=="plugin_info") {auto r=exists?it->second->info():emptyPlugin();r.put("plugin_id",id);r.put("can_write",writable);return r;}
  if(type=="plugin_delete") {
    if(uploadId_==id)abortUpload();
    const auto path=storage_.path(file(id));
    if(exists) {
      auto next=ids_;next.erase(std::remove(next.begin(),next.end(),id),next.end());
      // Stop and release compiled state before storage I/O. A persistence fault
      // must not leave the scheduler executing the plugin the user just stopped.
      entries_.erase(id);ids_=std::move(next);
      removalIndexDirty_=true;
    }
    std::exception_ptr indexFailure;
    if(removalIndexDirty_)try{manifest(ids_);}catch(...){indexFailure=std::current_exception();}
    // Retry an orphan even when a previous call already unloaded its runtime ID.
    // ENOENT is the sole idempotent success; never ACK a failed filesystem delete.
    const int removed=std::remove(path.c_str());const int removeError=errno;
    if(removed!=0&&removeError!=ENOENT){
      storage_.error="Suppression plugin incomplete : nettoyage LittleFS impossible";
      throw std::runtime_error(storage_.error);
    }
    if(indexFailure)std::rethrow_exception(indexFailure);
    Json r;r.put("type","ack");r.put("plugin_id",id);return r;
  }
  if(type=="plugin_begin") {
    auto size=size_t(requireInt(q,"size",1,MaxPluginBytes));
    if(!exists&&ids_.size()>=16)throw std::runtime_error("16 plugins maximum");
    size_t total=size;for(const auto &p:entries_)if(p.first!=id)total+=p.second->info().integer("size");
    if(total>128*1024)throw std::runtime_error("Collection plugins limitee a 128 Kio");
    // Establish the index before a new file can appear, so a failed first
    // commit never becomes a legacy migration after reboot.
    manifest(ids_);abortUpload();
    if(!exists)staged_=std::make_unique<EspPlugin>(storage_,file(id));
    auto &entry=exists?*it->second:*staged_;
    auto r=entry.command(type,q,backend,writable,now_);uploadId_=id;uploadSize_=size;r.put("plugin_id",id);return r;
  }
  if(type=="plugin_chunk"||type=="plugin_commit") {
    if(uploadId_!=id)throw std::runtime_error("Transfert plugin absent ou autre identifiant");
    auto &entry=exists?*it->second:*staged_;
    auto r=entry.command(type,q,backend,writable,now_);
    if(type=="plugin_commit") {
      if(!exists) {
        auto next=ids_;next.push_back(id);
        try{manifest(next);}catch(...){std::remove(storage_.path(file(id)).c_str());abortUpload();throw;}
        entries_[id]=std::move(staged_);ids_=std::move(next);
      }
      uploadId_.clear();uploadSize_=0;error_.clear();
    }
    r.put("plugin_id",id);return r;
  }
  if(!exists)throw std::runtime_error("Plugin introuvable");
  try {
    auto r=it->second->command(type,q,backend,writable,now_);r.put("plugin_id",id);return r;
  }catch(const std::exception &e){it->second->recordError(e.what());throw;}
}
}
