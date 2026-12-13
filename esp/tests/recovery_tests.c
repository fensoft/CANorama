#include "../recovery/recovery.h"
#undef NDEBUG
#include <assert.h>
#include <stdio.h>
#include <string.h>
static unsigned char flash[C5BL_FLASH_SIZE];
static int writes, erases;static bool valid=true;static char reply[1600];
static bool rd(uint32_t at,void *out,uint32_t n){memcpy(out,flash+at,n);return true;}
static bool wr(uint32_t at,const void *in,uint32_t n){assert(at>=C5BL_APP_OFFSET&&at+n<=C5BL_APP_OFFSET+C5BL_APP_SIZE);memcpy(flash+at,in,n);writes++;return true;}
static bool er(uint32_t at){assert(at>=C5BL_APP_OFFSET&&at+4096<=C5BL_APP_OFFSET+C5BL_APP_SIZE);memset(flash+at,255,4096);erases++;return true;}
static bool hash(uint32_t at,uint32_t n,unsigned char *out){(void)at;(void)n;memset(out,0,32);return true;}
static bool image(void){return valid;}
static void emit(const char *s){snprintf(reply,sizeof reply,"%s",s);}
static C5BlOps ops={rd,wr,er,hash,image,emit};
static bool fifo_ready=true,host=true;static unsigned fifo_bytes,flushes;
static bool wait_fifo(void){if(!host)return false;fifo_ready=true;fifo_bytes=0;return true;}
static int fifo_write(const uint8_t *p,unsigned n){(void)p;assert(fifo_ready);assert(n<=64);fifo_bytes=n;if(n==64)fifo_ready=false;return (int)n;}
static void fifo_flush(void){assert(fifo_ready);fifo_ready=false;flushes++;}
static void command(C5Bl *s,const char *line){c5bl_command(s,line);}
int main(void){
 char fmt[12];assert(c5bl_format(fmt,sizeof fmt,"%04lx-%u",(unsigned long)0x12,(unsigned)42)==7);assert(!strcmp(fmt,"0012-42"));
 assert(c5bl_format(fmt,4,"%s","abcdef")==6);assert(!strcmp(fmt,"abc"));
 C5BlTx tx={wait_fifo,fifo_write,fifo_flush};char exact[63];memset(exact,'a',62);exact[62]=0;
 assert(c5bl_send_record(&tx,exact));assert(flushes==1); // Full data packet needs terminal ZLP only after writable.
 assert(c5bl_send_record(&tx,"short"));assert(flushes==2);
 host=false;assert(!c5bl_send_record(&tx,"disconnected"));host=true;
 C5Bl s;c5bl_init(&s,&ops);assert(!c5bl_tick(&s,4999));assert(c5bl_tick(&s,5000));
 c5bl_init(&s,&ops);command(&s,"C5BL1 1 HOLD");assert(strstr(reply,"\"ok\":true"));assert(!c5bl_tick(&s,6000));
 command(&s,"C5BL1 2 READ 16777215 2");assert(strstr(reply,"\"ok\":false"));
 command(&s,"C5BL1 3 READ 4294967295 256");assert(strstr(reply,"\"ok\":false"));
 command(&s,"C5BL1 4 BEGIN 4294967295 0000000000000000000000000000000000000000000000000000000000000000");assert(!writes&&!erases);
 command(&s,"C5BL1 5 BEGIN 32 0000000000000000000000000000000000000000000000000000000000000000 trailing");assert(strstr(reply,"\"ok\":false"));
 command(&s,"C5BL1 6 BEGIN 32 0000000000000000000000000000000000000000000000000000000000000000");assert(!writes&&!erases);
 command(&s,"C5BL1 7 DATA 4 01020304");assert(!writes&&!erases);
 command(&s,"C5BL1 8 DATA 0 xxxx");assert(!writes&&!erases);
 command(&s,"C5BL1 9 DATA 0 01020304");assert(writes==1&&erases==1);
 command(&s,"C5BL1 10 BOOT");assert(strstr(reply,"\"ok\":false"));assert(!s.boot);
 command(&s,"C5BL1 11 END");assert(strstr(reply,"\"ok\":false"));
 command(&s,"C5BL1 12 DATA 4 00000000000000000000000000000000000000000000000000000000");
 command(&s,"C5BL1 13 END");assert(strstr(reply,"\"ok\":true"));
 command(&s,"C5BL1 14 BOOT");assert(s.boot);
 valid=false;c5bl_init(&s,&ops);assert(!c5bl_tick(&s,5000));command(&s,"C5BL1 15 BOOT");assert(!s.boot);
 valid=true;c5bl_init(&s,&ops);command(&s,"C5BL1 16 READ 0 256");assert(strstr(reply,"\"data\":\""));
 command(&s,"C5BL1 17 PARTITIONS");assert(strstr(reply,"\"offset\":131072"));
 // A failed digest does not authorize boot even when an image verifier says valid.
 c5bl_init(&s,&ops);command(&s,"C5BL1 18 BEGIN 4 1111111111111111111111111111111111111111111111111111111111111111");command(&s,"C5BL1 19 DATA 0 00000000");command(&s,"C5BL1 20 END");command(&s,"C5BL1 21 BOOT");assert(!s.boot);
 puts("PASS recovery lifecycle, bounds, write transaction, failed digest and invalid-image boot guards");return 0;
}
