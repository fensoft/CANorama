#pragma once
#include <cstdint>
namespace canbridge {
struct PanicSnapshot {uint32_t magic,build,pc,exception,cause,badaddr,ra,sp,fp,reason,description,check;};
constexpr uint32_t PanicMagic=0x43503531;
__attribute__((always_inline)) inline uint32_t panicChecksum(const PanicSnapshot &p){return PanicMagic^p.build^p.pc^p.exception^p.cause^p.badaddr^p.ra^p.sp^p.fp^p.reason^p.description;}
inline bool validPanicSnapshot(const PanicSnapshot &p,uint32_t build){return p.magic==PanicMagic&&build!=0&&p.build==build&&p.check==panicChecksum(p);}
void initializePanicSnapshot();
bool readPanicSnapshot(PanicSnapshot &out);
}
