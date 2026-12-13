static void checkDbcArchiveNames() {
  // Keep the legacy 136-character basename below Windows MAX_PATH as well.
  const auto dir = (std::filesystem::temp_directory_path() /
      ("dbc-" + sha256(std::filesystem::current_path().string()).substr(0,12))).string();
  std::filesystem::create_directory(dir);
  const std::string raw="VERSION \"test\"\nBO_ 123 Test: 1 ECU\n SG_ Value : 0|8@1+ (1,0) [0|255] \"\" ECU\n";
  mz_ulong length=mz_compressBound(raw.size());std::string z(length,'\0');
  check(mz_compress2(reinterpret_cast<unsigned char *>(&z[0]),&length,reinterpret_cast<const unsigned char *>(raw.data()),raw.size(),6)==MZ_OK,"fixture compression");z.resize(length);
  const char header[10]={char(0x1f),char(0x8b),8,0,0,0,0,0,0,char(0xff)};
  std::string gzip(header,10);gzip+=z.substr(2,z.size()-6);
  const uint32_t crc=uint32_t(mz_crc32(0,reinterpret_cast<const unsigned char *>(raw.data()),raw.size()));
  for(auto value:{crc,uint32_t(raw.size())})for(unsigned i=0;i<4;i++)gzip+=char(value>>(8*i));
  auto upload=[&](Storage &s,const std::string &bytes){s.begin({sha256(raw),raw.size(),bytes.size()});s.chunk(0,bytes);s.commit();};
  Storage store(dir);upload(store,gzip);
  check(std::filesystem::path(store.dbcPath()).filename().string().size()<=63,"DBC archive fits ESP LittleFS name limit including NUL");
  check(store.dbc().archive==sha256(gzip)&&store.dbc().hash==sha256(raw),"Full archive and raw SHA256 remain in metadata");
  Storage reload(dir);check(reload.download(0,gzip.size())==gzip,"Compact archive reloads byte-exact");
  const auto legacy=store.path("dbc-"+store.dbc().hash+"-"+store.dbc().archive+".gz");
  std::filesystem::rename(store.dbcPath(),legacy);Storage old(dir);
  check(old.dbcPath()==legacy&&old.download(0,gzip.size())==gzip,"Legacy long archive remains readable");
  auto changed=gzip;changed[4]=1;upload(old,changed);
  check(old.dbc().archive==sha256(changed)&&old.download(0,changed.size())==changed,"Alternative gzip encoding retains full content identity");
  check(!std::filesystem::exists(legacy),"Successful replacement cleans actual legacy path");
}
