"""C5BL1 operator client: inspect/read partitions and boot, without ROM or writes.

--reset performs a native USB hard reset before requesting recovery.
--verify-build exercises HOLD for >5 seconds, validates table/NVS and boots the
matching application; it never sends BEGIN/DATA/END or CAN frames.
"""
import argparse, hashlib, importlib.util, json, time
from pathlib import Path
import serial

class Peer:
    def __init__(self,port,reset=False,enter=False):
        self.port=serial.Serial();self.port.port=port;self.port.baudrate=115200;self.port.timeout=.1;self.port.dtr=False;self.port.rts=False;self.port.open();self.rid=10;self.pending=bytearray()
        if reset:
            from esptool.reset import HardReset
            HardReset(self.port,uses_usb=True)()
        if enter:self.port.write(b'{"type":"hello","version":1,"boot":"","after":"0"}\n{"type":"recovery_enter","version":1,"rid":"recovery"}\n')
        self.port.write(b'C5BL1 1 HOLD\nC5BL1 2 HELLO\n')
        deadline=time.monotonic()+10
        while True:
            message=self.next(deadline)
            if message.get('type')=='bootloader':self.hello=message;break
        if self.hello.get('protocol')!=1 or self.hello.get('loader')!='C5BL1':raise ValueError('Unsupported recovery protocol')
        self.request('HOLD')
    def next(self,deadline):
        while time.monotonic()<deadline:
            if b'\n' in self.pending:
                raw,_,self.pending=self.pending.partition(b'\n')
                try:message=json.loads(raw)
                except (ValueError,UnicodeError):continue
                if isinstance(message,dict):return message
            else:
                # Do not wait for 256 bytes when the last USB packet is short.
                self.pending.extend(self.port.read(max(1,min(2048,self.port.in_waiting))))
                if len(self.pending)>4096:raise ValueError('Oversized serial line')
        raise TimeoutError('No C5BL1 response')
    def request(self,command):
        self.rid+=1;self.port.write(f'C5BL1 {self.rid} {command}\n'.encode('ascii'));deadline=time.monotonic()+10
        while True:
            try:message=self.next(deadline)
            except TimeoutError as error:raise TimeoutError('No C5BL1 reply to '+command[:80]) from error
            if message.get('type')=='bl_reply' and message.get('rid')==self.rid:
                if not message.get('ok'):raise ValueError(message)
                return message
    def read(self,offset,length):
        if offset<0 or length<0 or offset+length>0x1000000:raise ValueError('Read outside flash')
        result=bytearray()
        while len(result)<length:
            count=min(256,length-len(result));at=offset+len(result);message=self.request(f'READ {at} {count}')
            chunk=bytes.fromhex(message['data'])
            if message['offset']!=at or len(chunk)!=count:raise ValueError('Read offset/length mismatch')
            result.extend(chunk)
        return bytes(result)

def verify(peer,build,backup):
    root=Path(__file__).resolve().parent
    spec=importlib.util.spec_from_file_location('package_firmware',root/'package-firmware.py');package=importlib.util.module_from_spec(spec);spec.loader.exec_module(package)
    expected=package.describe(build,'c5-v0.1');identity=peer.hello['firmware']
    assert identity['device_id']=='6055f9fc7458' and identity['revision']==1
    assert identity['app_elf_sha256']==expected['app_elf_sha256'] and peer.hello['app_valid']
    parts=peer.request('PARTITIONS')['partitions'];assert [p['name'] for p in parts]==['bootloader','partition_table','nvs','phy_init','factory','storage']
    assert peer.read(0x10000,4096)==package.canonical_table('recovery')
    assert peer.read(0x11000,0x6000)==(backup/'nvs.bin').read_bytes()
    # Explicitly exercise hold beyond the automatic boot window.
    time.sleep(5.2);assert peer.request('HELLO')['loader']=='C5BL1'
    report={'bootloader':peer.hello,'partitions':parts,'held_over_5s':True,'table_read_verified':True,'nvs_read_verified':True}
    peer.request('BOOT');report['boot_ack']=True
    deadline=time.monotonic()+20;hello=None;ready=False;last_hello=0
    while time.monotonic()<deadline and not ready:
        if hello is None and time.monotonic()-last_hello>1:
            peer.port.write(b'{"type":"hello","version":1,"boot":"","after":"0"}\n');last_hello=time.monotonic()
        try:m=peer.next(min(deadline,time.monotonic()+1))
        except TimeoutError:continue
        if m.get('type')=='hello':hello=m
        if m.get('type')=='ready':ready=True
    assert hello and ready and hello['firmware']['app_elf_sha256']==expected['app_elf_sha256'],'Application handshake failed'
    report['application_hello']=hello;report['application_ready']=True
    # No DBC upload or CAN TX: keep the actual application session alive with ping.
    for i in range(6):
        peer.port.write(f'{{"type":"ping","rid":"health-{i}"}}\n'.encode());end=time.monotonic()+5;pong=False
        while time.monotonic()<end:
            try:m=peer.next(min(end,time.monotonic()+1))
            except TimeoutError:continue
            if m.get('type')=='hello':raise ValueError('Application restarted during observation')
            if m.get('type')=='pong' and m.get('rid')==f'health-{i}':pong=True
        assert pong,'Heartbeat failed'
    report['application_stable_seconds']=30
    return report

def flash(peer,build):
    root=Path(__file__).resolve().parent;spec=importlib.util.spec_from_file_location('package_firmware',root/'package-firmware.py');package=importlib.util.module_from_spec(spec);spec.loader.exec_module(package)
    entry=package.describe(build,'c5-v0.1');identity=peer.hello['firmware']
    if identity['device_id']!='6055f9fc7458' or identity['revision']!=1 or entry['app_offset']!=0x20000 or identity['partition_table_sha256']!=entry['partition_table_sha256']:raise ValueError('Pinned recovery identity/layout mismatch')
    if peer.read(0x10000,4096)!=package.canonical_table('recovery'):raise ValueError('Actual partition table mismatch')
    image=(build/'RT3_CAN_bridge.bin').read_bytes()
    # This entire prefix contains loader, table, NVS and PHY, but no app sector.
    protected=hashlib.sha256(peer.read(0x2000,0x1e000)).hexdigest()
    peer.request(f'BEGIN {len(image)} {entry["image_sha256"]}')
    last=-1
    for offset in range(0,len(image),256):
        peer.request(f'DATA {offset} {image[offset:offset+256].hex()}')
        progress=(offset+min(256,len(image)-offset))*100//len(image)
        if progress//10!=last:print('Recovery flash',progress,'%',flush=True);last=progress//10
    peer.request('END')
    if hashlib.sha256(peer.read(0x2000,0x1e000)).hexdigest()!=protected:raise ValueError('Protected prefix changed')
    if peer.read(0x20000,len(image))!=image:raise ValueError('Full application readback mismatch')
    return {'recovery_flash_verified':True,'image_sha256':entry['image_sha256'],'protected_prefix_sha256':protected,'loader_table_nvs_phy_unchanged':True,'full_application_readback':True}

if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--port',required=True);parser.add_argument('--reset',action='store_true');parser.add_argument('--enter',action='store_true');parser.add_argument('--verify-build',type=Path);parser.add_argument('--flash-build',type=Path);parser.add_argument('--backup',type=Path);parser.add_argument('--output',type=Path);parser.add_argument('--read',type=lambda s:int(s,0),nargs=2,metavar=('OFFSET','LENGTH'));parser.add_argument('--boot',action='store_true');args=parser.parse_args()
    peer=Peer(args.port,args.reset,args.enter)
    try:
        if args.flash_build:
            report=flash(peer,args.flash_build)
        elif args.verify_build:
            if not args.backup:raise ValueError('--backup required')
            report=verify(peer,args.verify_build,args.backup)
        elif args.read:
            if not args.output:raise ValueError('--output required for raw read')
            raw=peer.read(*args.read);args.output.write_bytes(raw);report={'bytes':len(raw),'sha256':hashlib.sha256(raw).hexdigest()}
        else:report={'bootloader':peer.hello,'partitions':peer.request('PARTITIONS')['partitions']}
        if args.boot:peer.request('BOOT')
        if args.output and not args.read:args.output.write_text(json.dumps(report,indent=2)+'\n')
        print(json.dumps(report,indent=2));print('PASS C5BL1 operator verification')
    finally:peer.port.close()
