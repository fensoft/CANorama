#include "panic_snapshot.hpp"
#include "esp_attr.h"
#include "esp_app_desc.h"
#include "esp_private/panic_internal.h"
#include "riscv/rvruntime-frames.h"
#include "soc/soc.h"
namespace {
RTC_NOINIT_ATTR volatile canbridge::PanicSnapshot retained;
DRAM_ATTR uint32_t currentBuild;
}
namespace canbridge {
void initializePanicSnapshot(){const auto *b=esp_app_get_description()->app_elf_sha256;currentBuild=uint32_t(b[0])|(uint32_t(b[1])<<8)|(uint32_t(b[2])<<16)|(uint32_t(b[3])<<24);}
bool readPanicSnapshot(PanicSnapshot &p){
 p={retained.magic,retained.build,retained.pc,retained.exception,retained.cause,retained.badaddr,retained.ra,retained.sp,retained.fp,retained.reason,retained.description,retained.check};
 return validPanicSnapshot(p,currentBuild);
}
}
extern "C" void __real_esp_panic_handler(panic_info_t *) __attribute__((noreturn));
extern "C" void IRAM_ATTR __attribute__((noreturn)) __wrap_esp_panic_handler(panic_info_t *info){
 // Only fixed integer loads/stores in internal/RTC memory: no allocation,
 // filesystem, logging, flash reads or change to the SDK's panic behavior.
 canbridge::PanicSnapshot p;
 p.build=currentBuild;p.pc=info?uint32_t(uintptr_t(info->addr)):0;p.exception=info?uint32_t(info->exception):0;
 p.reason=info?uint32_t(uintptr_t(info->reason)):0;p.description=info?uint32_t(uintptr_t(info->description)):0;
 p.cause=0;p.badaddr=0;p.ra=0;p.sp=0;p.fp=0;
 uintptr_t at=info?uintptr_t(info->frame):0;
 if(!(at&3)&&at>=SOC_DRAM_LOW&&at<=SOC_DRAM_HIGH-sizeof(RvExcFrame)){
  const auto *f=reinterpret_cast<const RvExcFrame *>(at);p.cause=uint32_t(f->mcause);p.badaddr=uint32_t(f->mtval);p.ra=uint32_t(f->ra);p.sp=uint32_t(f->sp);p.fp=uint32_t(f->s0);
 }
 p.check=canbridge::panicChecksum(p);retained.magic=0;
 retained.build=p.build;retained.pc=p.pc;retained.exception=p.exception;retained.cause=p.cause;retained.badaddr=p.badaddr;retained.ra=p.ra;retained.sp=p.sp;retained.fp=p.fp;retained.reason=p.reason;retained.description=p.description;retained.check=p.check;
 asm volatile("fence rw,rw" ::: "memory");retained.magic=canbridge::PanicMagic;
 __real_esp_panic_handler(info);
}
