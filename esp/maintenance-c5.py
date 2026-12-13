"""Explicit one-time PC migration. No stub, erase-all, eFuse or LittleFS writes."""
import argparse, hashlib, importlib.util, json, struct
from pathlib import Path
from esptool.targets.esp32c5 import ESP32C5ROM

ROOT=Path(__file__).resolve().parent
spec=importlib.util.spec_from_file_location('package_firmware',ROOT/'package-firmware.py')
package=importlib.util.module_from_spec(spec);spec.loader.exec_module(package)

def require(value,message):
    if not value: raise ValueError(message)

def digest(raw):return hashlib.sha256(raw).hexdigest()

def connect(port):
    rom=ESP32C5ROM(port,115200);rom.connect()
    identity=f'{rom.read_reg(0x600b4848)&65535:04x}{rom.read_reg(0x600b4844):08x}'
    revision=rom.read_reg(0x600b484c)
    require(identity=='6055f9fc7458' and ((revision>>4)&3)==0 and (revision&15)==1,'Wrong physical ESP')
    require(not(rom.read_reg(0x600b4834)&(7<<18)) and not(rom.read_reg(0x600b4838)&((1<<20)|(1<<25))),'Secured ESP refused')
    # Explicit native USB preparation: volatile watchdog RAM registers only.
    rom.write_reg(0x600b1c18,0x50d83aa1);rom.write_reg(0x600b1c00,0);rom.write_reg(0x600b1c18,0)
    rom.write_reg(0x600b1c20,0x50d83aa1);rom.write_reg(0x600b1c1c,rom.read_reg(0x600b1c1c)|(1<<18));rom.write_reg(0x600b1c20,0)
    rom.flash_spi_attach(0);rom.flash_set_parameters(0x1000000)
    require((rom.run_spiflash_command(0x9f,read_bits=24)>>16)&255==24,'Expected 16 MiB flash')
    print('Pinned native USB C5 rev0.1',identity,flush=True)
    return rom

def read_verified(rom,offset,length):
    raw=rom.read_flash(offset,length)
    require(len(raw)==length and hashlib.md5(raw).hexdigest()==rom.flash_md5sum(offset,length).lower(),'ROM backup MD5 mismatch')
    return raw

def backup(rom,directory):
    directory.mkdir(parents=True,exist_ok=True)
    report={'device_id':'6055f9fc7458','revision':1,'regions':{}}
    for name,offset,size in [('table',0x8000,4096),('nvs',0x9000,0x6000),('phy',0xf000,4096),('app-header',0x10000,288)]:
        raw=read_verified(rom,offset,size)
        if name=='table':require(raw==package.canonical_table('legacy'),'Unexpected old partition table')
        if name=='app-header':require(raw[176:208].hex()=='309bb6eac25890e32615147f7d84b440cad1c06b93be6f39b16ac003b6619721','Installed application changed')
        file=directory/(name+'.bin')
        if file.exists():require(file.read_bytes()==raw,'Refusing to overwrite differing backup')
        else:file.write_bytes(raw)
        report['regions'][name]={'offset':offset,'size':size,'sha256':digest(raw)}
        print('Backup verified',name,digest(raw),flush=True)
    (directory/'backup.json').write_text(json.dumps(report,indent=2)+'\n')
    return report

def provision(rom,build,directory,loader_sha):
    entry=package.describe(build,'c5-v0.1')
    require(entry['app_offset']==0x20000 and entry['app_partition_size']==0x1e0000,'Recovery layout required')
    loader=(build/'bootloader/bootloader.bin').read_bytes()
    package.validate_esp_image(loader,'c5-v0.1',0xe000)
    require(digest(loader)==loader_sha and b'C5BL1' in loader,'Bootloader artifact identity/digest mismatch')
    require(288<=len(loader)<=0xe000 and loader[0]==0xe9 and struct.unpack_from('<H',loader,12)[0]==23,'Invalid bootloader image')
    require(struct.unpack_from('<HH',loader,15)==(1,99),'Bootloader silicon profile mismatch')
    report=json.loads((directory/'backup.json').read_text())
    require(report['device_id']=='6055f9fc7458' and report['revision']==1,'Backup identity mismatch')
    # Verify original data on the connected chip again before first erase.
    nvs=(directory/'nvs.bin').read_bytes();phy=(directory/'phy.bin').read_bytes()
    for name,raw,offset,size in [('nvs',nvs,0x9000,0x6000),('phy',phy,0xf000,4096)]:
        require(len(raw)==size and digest(raw)==report['regions'][name]['sha256'],'Invalid backup')
        require(hashlib.md5(raw).hexdigest()==rom.flash_md5sum(offset,size).lower(),'Original data changed since backup')
    require(read_verified(rom,0x8000,4096)==package.canonical_table('legacy'),'Legacy layout changed')
    require(digest(read_verified(rom,0x10000,288))==report['regions']['app-header']['sha256'],'Installed application changed')
    files=[(0x20000,(build/'RT3_CAN_bridge.bin').read_bytes()),(0x11000,nvs),(0x17000,phy),
           (0x10000,package.canonical_table('recovery')),(0x2000,loader)]
    results=[]
    for offset,raw in files:
        padded=raw+b'\xff'*((-len(raw))%4)
        require(offset+len(padded)<=0x200000,'Migration must not touch storage')
        rom.flash_begin(len(padded),offset)
        for sequence,at in enumerate(range(0,len(padded),rom.FLASH_WRITE_SIZE)):
            block=padded[at:at+rom.FLASH_WRITE_SIZE].ljust(rom.FLASH_WRITE_SIZE,b'\xff')
            rom.flash_block(block,sequence)
        require(hashlib.md5(raw).hexdigest()==rom.flash_md5sum(offset,len(raw)).lower(),'Flashed region MD5 mismatch')
        results.append({'offset':offset,'size':len(raw),'sha256':digest(raw),'md5_verified':True})
        print('Written and MD5 verified',hex(offset),len(raw),flush=True)
    for offset,raw in [(0x11000,nvs),(0x17000,phy)]:require(hashlib.md5(raw).hexdigest()==rom.flash_md5sum(offset,len(raw)).lower(),'Restored settings mismatch')
    (directory/'provision.json').write_text(json.dumps({'device_id':'6055f9fc7458','firmware':entry,'writes':results},indent=2)+'\n')
    print('PASS migration, application/loader/table MD5, restored NVS/PHY; staying in ROM',flush=True)

def repair_loader(rom,build,directory,loader_sha):
    """Finish initial loader validation, before v1 is frozen. Not an app updater."""
    entry=package.describe(build,'c5-v0.1');loader=(build/'bootloader/bootloader.bin').read_bytes()
    package.validate_esp_image(loader,'c5-v0.1',0xe000)
    require(entry['app_offset']==0x20000 and digest(loader)==loader_sha and b'C5BL1' in loader,'Recovery loader preflight mismatch')
    require(read_verified(rom,0x10000,4096)==package.canonical_table('recovery'),'Installed recovery layout changed')
    image=(build/'RT3_CAN_bridge.bin').read_bytes();app_md5=hashlib.md5(image).hexdigest()
    require(rom.flash_md5sum(0x20000,len(image)).lower()==app_md5,'Installed app differs from pinned recovery build')
    saved={}
    for offset,size in [(0x11000,0x6000),(0x17000,4096)]:
        raw=read_verified(rom,offset,size);saved[offset]=(size,hashlib.md5(raw).hexdigest())
        (directory/f'before-loader-fix-{offset:x}.bin').write_bytes(raw)
    rom.flash_begin(len(loader),0x2000)
    for sequence,at in enumerate(range(0,len(loader),rom.FLASH_WRITE_SIZE)):
        rom.flash_block(loader[at:at+rom.FLASH_WRITE_SIZE].ljust(rom.FLASH_WRITE_SIZE,b'\xff'),sequence)
    require(rom.flash_md5sum(0x2000,len(loader)).lower()==hashlib.md5(loader).hexdigest(),'Revised loader MD5 mismatch')
    require(read_verified(rom,0x10000,4096)==package.canonical_table('recovery'),'Partition table changed')
    require(rom.flash_md5sum(0x20000,len(image)).lower()==app_md5,'App changed during loader repair')
    for offset,(size,md5) in saved.items():require(rom.flash_md5sum(offset,size).lower()==md5,'NVS/PHY changed during loader repair')
    report={'loader_sha256':digest(loader),'loader_size':len(loader),'loader_md5_verified':True,'app_table_nvs_phy_unchanged':True,'firmware':entry}
    (directory/'loader-repair.json').write_text(json.dumps(report,indent=2)+'\n')
    print('PASS revised loader installed and MD5 verified; app/table/NVS/PHY unchanged',flush=True)

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('mode',choices=['backup','provision','repair-loader']);parser.add_argument('--port',required=True);parser.add_argument('--directory',type=Path,required=True);parser.add_argument('--build',type=Path);parser.add_argument('--loader-sha256')
    args=parser.parse_args()
    if args.mode!='backup':require(args.build is not None and args.loader_sha256 is not None,'--build and --loader-sha256 required')
    rom=connect(args.port)
    try:
        if args.mode=='backup':backup(rom,args.directory)
        elif args.mode=='provision':provision(rom,args.build,args.directory,args.loader_sha256)
        else:repair_loader(rom,args.build,args.directory,args.loader_sha256)
    finally:rom._port.close()
