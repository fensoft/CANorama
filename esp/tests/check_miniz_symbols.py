"""Reject accidental binding of the bundled miniz ABI to ESP ROM implementations."""
import argparse, struct
from pathlib import Path

REQUIRED=('mz_inflate','mz_adler32','mz_crc32','tinfl_decompress','tdefl_init','tdefl_compress')
def check(path):
    raw=Path(path).read_bytes()
    if raw[:6]!=b'\x7fELF\x01\x01' or struct.unpack_from('<H',raw,18)[0]!=243:
        raise ValueError('Expected little-endian ELF32 RISC-V firmware')
    base=struct.unpack_from('<I',raw,32)[0];step,count=struct.unpack_from('<HH',raw,46)
    sections=[struct.unpack_from('<10I',raw,base+i*step) for i in range(count)]
    symbols={}
    for section in sections:
        if section[1]!=2:continue
        names=sections[section[6]];strings=raw[names[4]:names[4]+names[5]]
        for at in range(section[4],section[4]+section[5],section[9]):
            name,value,size,info,other,index=struct.unpack_from('<IIIBBH',raw,at)
            text=strings[name:].split(b'\0',1)[0].decode('utf-8','replace')
            symbols[text]=(value,info&15,index)
    for name in REQUIRED:
        symbol='rt3_'+name
        if symbol not in symbols:raise ValueError('Missing namespaced miniz function: '+symbol)
        value,kind,index=symbols[symbol]
        if kind!=2 or index in (0,0xfff1) or not(0x42000000<=value<0x43000000 or 0x40800000<=value<0x40860000):
            raise ValueError(f'{symbol} is not application code: 0x{value:08x}')
    print('PASS bundled miniz functions resolve to application code, never ESP ROM')
if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--elf',required=True);check(parser.parse_args().elf)
