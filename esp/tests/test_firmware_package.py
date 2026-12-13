import importlib.util, pathlib, struct, tempfile, unittest, hashlib
ROOT=pathlib.Path(__file__).resolve().parents[1]
spec=importlib.util.spec_from_file_location('package_firmware',ROOT/'package-firmware.py')
m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
class FirmwareTests(unittest.TestCase):
 def test_transmitting_profiles_require_confirmed_cache_safe_driver(self):
  for profile in m.PROFILES:
   with self.subTest(profile=profile), tempfile.TemporaryDirectory() as d:
    p=pathlib.Path(d);self.fixture(p,profile);config=p/'sdkconfig'
    active=config.read_text().replace('CONFIG_CAN_LISTEN_ONLY=y','CONFIG_CAN_LISTEN_ONLY=n')
    config.write_text(active)
    with self.assertRaises(ValueError):m.describe(p,profile)
    config.write_text(active+'CONFIG_CAN_TX_CONFIRMATION=y\n')
    with self.assertRaises(ValueError):m.describe(p,profile)
    active+='CONFIG_CAN_TX_CONFIRMATION=y\nCONFIG_TWAI_ISR_CACHE_SAFE=y\n'
    config.write_text(active)
    if profile=='c5-v0.1':
     with self.assertRaises(ValueError):m.describe(p,profile)
     active+='CONFIG_RT3_TWAI_CONFIRMED_TX=y\n';config.write_text(active)
    self.assertEqual(m.describe(p,profile)['id'],profile)
 def test_bootloader_structure_digest_and_segment_bounds(self):
  with tempfile.TemporaryDirectory() as d:
   image=self.fixture(pathlib.Path(d));m.validate_esp_image(image,'c5-v0.1',0xe000)
   corrupt=bytearray(image);corrupt[100]^=1
   with self.assertRaises(ValueError):m.validate_esp_image(corrupt,'c5-v0.1',0xe000)
   with self.assertRaises(ValueError):m.validate_esp_image(image[:-1],'c5-v0.1',0xe000)
 def test_recovery_layout_is_explicit_and_legacy_still_verified(self):
  self.assertEqual(m.layout_for(0x20000,0x1e0000),'recovery')
  self.assertEqual(m.layout_for(0x10000,0x1f0000),'legacy')
  self.assertNotEqual(m.canonical_table('legacy'),m.canonical_table('recovery'))
  with self.assertRaises(ValueError):m.layout_for(0x30000,0x1d0000)
 def fixture(self, root, profile='c5-v0.1'):
  minimum=1 if profile=='c5-v0.1' else 100
  image=bytearray(24+8+256+16)
  image[0]=0xe9;image[1]=1;image[3]=0x40
  struct.pack_into('<H',image,12,23)
  struct.pack_into('<HH',image,15,minimum,99 if minimum==1 else 199)
  struct.pack_into('<II',image,24,0x42000020,256)
  struct.pack_into('<I',image,32,0xabcd5432)
  image[48:54]=b'1.0.0\0';image[80:95]=b'RT3_CAN_bridge\0'
  image[176:208]=bytes(range(32))
  # ESP image checksum at the final byte of a padded 16-byte block.
  checksum=0xef
  for value in image[32:288]:checksum^=value
  image[303]=checksum
  (root/'RT3_CAN_bridge.bin').write_bytes(image)
  (root/'RT3_CAN_bridge.elf').write_bytes(b'elf fixture')
  # Descriptor ELF hash must match the source ELF.
  image[176:208]=hashlib.sha256(b'elf fixture').digest()
  checksum=0xef
  for value in image[32:288]:checksum^=value
  image[303]=checksum;(root/'RT3_CAN_bridge.bin').write_bytes(image)
  table=bytearray()
  for typ,sub,offset,size,label in [(1,2,0x9000,0x6000,b'nvs'),(1,1,0xf000,0x1000,b'phy_init'),(0,0,0x10000,0x1f0000,b'factory'),(1,0x83,0x200000,0xe00000,b'storage')]:
   table+=struct.pack('<HBBII16sI',0x50aa,typ,sub,offset,size,label,0)
  table += b'\xeb\xeb' + b'\xff'*14 + hashlib.md5(table).digest()
  (root/'partition_table').mkdir();(root/'partition_table/partition-table.bin').write_bytes(table.ljust(3072,b'\xff'))
  import json
  (root/'flasher_args.json').write_text(json.dumps({'flash_files':{'0x10000':'RT3_CAN_bridge.bin','0x8000':'partition_table/partition-table.bin'}}))
  (root/'project_description.json').write_text(json.dumps({'project_version':'1.0.0','project_name':'RT3_CAN_bridge','target':'esp32c5','min_rev':str(minimum),'max_rev':str(99 if minimum==1 else 199)}))
  (root/'sdkconfig').write_text('CONFIG_CAN_LISTEN_ONLY=y\nCONFIG_CAN_CD_TX_GPIO=-1\nCONFIG_CAN_CD_RX_GPIO=-1\n')
  return image
 def test_expected_android_version(self):
  with tempfile.TemporaryDirectory() as d:
   root=pathlib.Path(d);builds={}
   for profile in m.PROFILES:
    build=root/profile;build.mkdir();self.fixture(build,profile);builds[profile]=build
   output=root/'output';m.bundle(builds,output)
   self.assertEqual(len(m.verify_bundle(output,expected_version='1.0.0')['profiles']),2)
   with self.assertRaises(ValueError):m.verify_bundle(output,expected_version='1.0.1')
 def test_valid_and_digest(self):
  with tempfile.TemporaryDirectory() as d:
   p=pathlib.Path(d);self.fixture(p);v=m.describe(p,'c5-v0.1')
   self.assertEqual(v['supported_revisions'],[1]);self.assertEqual(v['image_size'],304)
   self.assertEqual(v['partition_table_sha256'],hashlib.sha256((p/'partition_table/partition-table.bin').read_bytes().ljust(4096,b'\xff')).hexdigest())
 def test_reject_wrong_revision_and_corruption(self):
  with tempfile.TemporaryDirectory() as d:
   p=pathlib.Path(d);image=self.fixture(p)
   with self.assertRaises(ValueError):m.describe(p,'c5-v1.x')
   image[50]^=1;(p/'RT3_CAN_bridge.bin').write_bytes(image)
   with self.assertRaises(ValueError):m.describe(p,'c5-v0.1')
 def test_requires_both_profiles(self):
  with tempfile.TemporaryDirectory() as d:
   p=pathlib.Path(d);self.fixture(p)
   with self.assertRaises(ValueError):m.bundle({'c5-v0.1':p},p/'output')
 def test_reject_unsafe_metadata_and_layout(self):
  import json
  for change in ('offset','layout','listen','cd','version','family','elf','size','hash','revision'):
   with self.subTest(change=change), tempfile.TemporaryDirectory() as d:
    p=pathlib.Path(d);self.fixture(p)
    if change=='offset':
     f=p/'flasher_args.json';v=json.loads(f.read_text());v['flash_files']['0x10000']='other.bin';f.write_text(json.dumps(v))
    elif change=='layout':
     f=p/'partition_table/partition-table.bin';v=bytearray(f.read_bytes());v[12]^=1;f.write_bytes(v)
    elif change in ('listen','cd'):
     f=p/'sdkconfig';f.write_text(f.read_text().replace('CONFIG_CAN_LISTEN_ONLY=y','CONFIG_CAN_LISTEN_ONLY=n') if change=='listen' else f.read_text().replace('CONFIG_CAN_CD_TX_GPIO=-1','CONFIG_CAN_CD_TX_GPIO=7'))
    elif change=='version':
     f=p/'project_description.json';v=json.loads(f.read_text());v['project_version']='2.0.0';f.write_text(json.dumps(v))
    else:
     f=p/'RT3_CAN_bridge.bin';v=bytearray(f.read_bytes())
     if change=='family':v[12]=1
     elif change=='elf':v[176:208]=bytes(32)
     elif change=='size':v=v[:100]
     elif change=='hash':v[23]=1
     elif change=='revision':v[15]=100
     f.write_bytes(v)
    with self.assertRaises(ValueError):m.describe(p,'c5-v0.1')
 def test_combined_bundle_and_tamper(self):
  import json
  with tempfile.TemporaryDirectory() as d:
   root=pathlib.Path(d);artifacts=[]
   for profile in m.PROFILES:
    p=root/profile;p.mkdir();self.fixture(p,profile)
    entry=m.describe(p,profile)
    artifact=root/(profile+'-artifact');artifact.mkdir()
    (artifact/'descriptor.json').write_text(json.dumps(entry));(artifact/'app.bin').write_bytes((p/'RT3_CAN_bridge.bin').read_bytes());artifacts.append(artifact)
   output=root/'output';m.combine(artifacts,output)
   index=json.loads((output/'index.json').read_text())
   self.assertEqual(len(index['profiles']),2)
   self.assertEqual(sorted(p.name for p in output.iterdir()),['c5-v0.1.bin','c5-v1.x.bin','index.json'])
   for field,value in [('asset','../bad.bin'),('supported_revisions',[101]),('image_sha256','0'*64),('partition_table_sha256','f'*64),('app_offset',0x20000)]:
    with self.subTest(field=field):
     f=artifacts[1]/'descriptor.json';original=f.read_text();entry=json.loads(original);entry[field]=value;f.write_text(json.dumps(entry))
     with self.assertRaises(ValueError):m.combine(artifacts,output)
     f.write_text(original)
 def test_combiner_rejects_matching_but_noncanonical_partition_digest(self):
  import json
  with tempfile.TemporaryDirectory() as d:
   root=pathlib.Path(d);artifacts=[]
   for profile in m.PROFILES:
    p=root/profile;p.mkdir();self.fixture(p,profile);entry=m.describe(p,profile)
    entry['partition_table_sha256']='a'*64
    (p/'descriptor.json').write_text(json.dumps(entry));(p/'app.bin').write_bytes((p/'RT3_CAN_bridge.bin').read_bytes());artifacts.append(p)
   with self.assertRaises(ValueError):m.combine(artifacts,root/'output')
 def test_bundle_refuses_stale_or_bootloader_assets(self):
  with tempfile.TemporaryDirectory() as d:
   root=pathlib.Path(d);builds={}
   for profile in m.PROFILES:
    p=root/profile;p.mkdir();self.fixture(p,profile);builds[profile]=p
   output=root/'output';output.mkdir();(output/'bootloader.bin').write_bytes(b'old')
   with self.assertRaises(ValueError):m.bundle(builds,output)
   self.assertFalse((output/'index.json').exists())
 def test_verify_bundle_and_apk_exact_assets(self):
  import zipfile
  with tempfile.TemporaryDirectory() as d:
   root=pathlib.Path(d);builds={}
   for profile in m.PROFILES:
    p=root/profile;p.mkdir();self.fixture(p,profile);builds[profile]=p
   output=root/'output';m.bundle(builds,output);m.verify_bundle(output)
   apk=root/'app.apk'
   with zipfile.ZipFile(apk,'w') as archive:
    for path in output.iterdir():archive.writestr('assets/firmware/'+path.name,path.read_bytes())
   m.verify_apk(apk,output)
   with zipfile.ZipFile(apk,'a') as archive:archive.writestr('assets/firmware/bootloader.bin',b'unsafe')
   with self.assertRaises(ValueError):m.verify_apk(apk,output)
   (output/'c5-v1.x.bin').write_bytes(b'bad')
   with self.assertRaises(ValueError):m.verify_bundle(output)
 def test_verify_rejects_boolean_revision(self):
  import json
  with tempfile.TemporaryDirectory() as d:
   root=pathlib.Path(d);builds={}
   for profile in m.PROFILES:
    p=root/profile;p.mkdir();self.fixture(p,profile);builds[profile]=p
   output=root/'output';m.bundle(builds,output)
   index=json.loads((output/'index.json').read_text());index['profiles'][0]['supported_revisions']=[True]
   (output/'index.json').write_text(json.dumps(index))
   with self.assertRaises(ValueError):m.verify_bundle(output)
if __name__=='__main__':unittest.main()
