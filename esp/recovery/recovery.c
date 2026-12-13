#include "recovery.h"
#include <string.h>
#include <stdarg.h>

bool c5bl_send_record(const C5BlTx *tx,const char *text){
 size_t n=strlen(text),at=0,total=n+2;uint8_t packet[64];
 while(at<total){
  unsigned count=0;while(count<sizeof packet&&at<total){packet[count++]=(at==0||at==total-1)?'\n':(uint8_t)text[at-1];at++;}
  if(!tx->wait_ready())return false;
  if(tx->write(packet,count)!=(int)count)return false;
  // Full packets auto-flush. Never assert WR_DONE while that packet is busy.
  if(count<64)tx->flush();
  if(!tx->wait_ready())return false;
  if(at==total&&count==64){tx->flush();if(!tx->wait_ready())return false;}
 }
 return true;
}

static void put(char *out,size_t cap,size_t *at,char c){if(*at+1<cap)out[*at]=c;(*at)++;}
int c5bl_format(char *out,size_t cap,const char *format,...){
 va_list args;va_start(args,format);size_t at=0;
 while(*format){if(*format!='%'){put(out,cap,&at,*format++);continue;}format++;
  unsigned width=0;bool zero=*format=='0';if(zero)format++;
  while(*format>='0'&&*format<='9'){width=width*10+(unsigned)(*format++-'0');if(width>32)width=32;}
  bool wide=*format=='l';if(wide)format++;
  if(*format=='s'){const char *s=va_arg(args,const char *);while(*s)put(out,cap,&at,*s++);}
  else if(*format=='u'||*format=='x'){
   unsigned long n=wide?va_arg(args,unsigned long):(unsigned long)va_arg(args,unsigned);unsigned base=*format=='x'?16:10;char buf[32];unsigned count=0;
   do{buf[count++]="0123456789abcdef"[n%base];n/=base;}while(n&&count<sizeof buf);
   while(width>count){put(out,cap,&at,zero?'0':' ');width--;}while(count)put(out,cap,&at,buf[--count]);
  }else if(*format=='%')put(out,cap,&at,'%');
  if(*format)format++;
 }
 va_end(args);if(cap)out[at<cap?at:cap-1]=0;return (int)at;
}

static bool number(const char *s,uint32_t *n){
 if(!s||!*s)return false;
 uint32_t v=0;for(const char *p=s;*p;p++){if(*p<'0'||*p>'9')return false;unsigned d=(unsigned)(*p-'0');if(v>(UINT32_MAX-d)/10)return false;v=v*10+d;}
 *n=v;return true;
}
static int digit(char c){return c>='0'&&c<='9'?c-'0':c>='a'&&c<='f'?c-'a'+10:-1;}
static bool unhex(const char *s,unsigned char *out,unsigned n){
 if(!s||strlen(s)!=n*2)return false;
 for(unsigned i=0;i<n;i++){int a=digit(s[i*2]),b=digit(s[i*2+1]);if(a<0||b<0)return false;out[i]=(unsigned char)((a<<4)|b);}return true;
}
static void hex(const unsigned char *in,char *out,unsigned n){static const char d[]="0123456789abcdef";for(unsigned i=0;i<n;i++){out[i*2]=d[in[i]>>4];out[i*2+1]=d[in[i]&15];}out[n*2]=0;}
static void response(C5Bl *s,uint32_t rid,bool ok,const char *fields){char out[1400];c5bl_format(out,sizeof out,"{\"type\":\"bl_reply\",\"rid\":%lu,\"ok\":%s%s}",(unsigned long)rid,ok?"true":"false",fields);s->ops->emit(out);}
static void error(C5Bl *s,uint32_t rid,const char *code){char out[100];c5bl_format(out,sizeof out,",\"error\":\"%s\"",code);response(s,rid,false,out);}
void c5bl_init(C5Bl *s,const C5BlOps *ops){memset(s,0,sizeof *s);s->ops=ops;}
bool c5bl_tick(C5Bl *s,uint32_t elapsed_ms){if(!s->held&&!s->active&&!s->tainted&&elapsed_ms>=5000){s->boot=s->ops->valid();if(!s->boot)s->held=true;}return s->boot;}
void c5bl_command(C5Bl *s,const char *input){
 char line[C5BL_LINE];size_t length=strlen(input);uint32_t rid=0;
 if(length>=sizeof line){error(s,0,"line_too_long");return;}memcpy(line,input,length+1);
 char *t[7];unsigned count=0;char *at=line;
 while(*at){while(*at==' '||*at=='\r')at++;if(!*at)break;if(count==7){error(s,0,"syntax");return;}t[count++]=at;while(*at&&*at!=' '&&*at!='\r')at++;if(*at)*at++=0;}
 if(count<3||strcmp(t[0],"C5BL1")||!number(t[1],&rid)){error(s,0,"syntax");return;}
 const char *cmd=t[2];uint32_t n=0,offset=0;
 if(!strcmp(cmd,"HOLD")&&count==3){s->held=true;response(s,rid,true,"");}
 else if(!strcmp(cmd,"HELLO")&&count==3){response(s,rid,true,",\"protocol\":1,\"loader\":\"C5BL1\"");}
 else if(!strcmp(cmd,"PARTITIONS")&&count==3){response(s,rid,true,",\"partitions\":[{\"name\":\"bootloader\",\"offset\":8192,\"size\":57344,\"writable\":false},{\"name\":\"partition_table\",\"offset\":65536,\"size\":4096,\"writable\":false},{\"name\":\"nvs\",\"offset\":69632,\"size\":24576,\"writable\":false},{\"name\":\"phy_init\",\"offset\":94208,\"size\":4096,\"writable\":false},{\"name\":\"factory\",\"offset\":131072,\"size\":1966080,\"writable\":true},{\"name\":\"storage\",\"offset\":2097152,\"size\":14680064,\"writable\":false}]");}
 else if(!strcmp(cmd,"READ")&&count==5&&number(t[3],&offset)&&number(t[4],&n)&&n>0&&n<=256&&offset<=C5BL_FLASH_SIZE-n){
  // The IDF adapter handles unaligned logical reads without crossing flash.
  unsigned char data[256];char encoded[513],fields[600];if(!s->ops->read(offset,data,n)){error(s,rid,"read_failed");return;}hex(data,encoded,n);c5bl_format(fields,sizeof fields,",\"offset\":%lu,\"data\":\"%s\"",(unsigned long)offset,encoded);response(s,rid,true,fields);
 }
 else if(!strcmp(cmd,"BEGIN")&&count==5&&number(t[3],&n)&&n>=4&&n<=C5BL_APP_SIZE&&!(n&3)){
  unsigned char digest[32];if(!unhex(t[4],digest,32)){error(s,rid,"digest");return;}
  memcpy(s->digest,digest,32);s->size=n;s->written=0;s->erased=0;s->active=true;s->held=true;s->tainted=true;response(s,rid,true,"");
 }
 else if(!strcmp(cmd,"DATA")&&count==5&&s->active&&number(t[3],&offset)){
  size_t chars=strlen(t[4]);unsigned char data[256] __attribute__((aligned(4)));
  n=(uint32_t)(chars/2);
  if((chars&1)||!n||n>256||(n&3)||offset!=s->written||n>s->size-s->written||!unhex(t[4],data,n)){error(s,rid,"data_bounds_or_sequence");return;}
  while(s->erased<offset+n){if(!s->ops->erase(C5BL_APP_OFFSET+s->erased)){error(s,rid,"erase_failed");return;}s->erased+=4096;}
  if(!s->ops->write(C5BL_APP_OFFSET+offset,data,n)){error(s,rid,"write_failed");return;}s->written+=n;response(s,rid,true,"");
 }
 else if(!strcmp(cmd,"END")&&count==3&&s->active){
  unsigned char digest[32];if(s->written!=s->size||!s->ops->hash(C5BL_APP_OFFSET,s->size,digest)||memcmp(digest,s->digest,32)||!s->ops->valid()){error(s,rid,"image_verification_failed");return;}
  s->active=false;s->tainted=false;response(s,rid,true,"");
 }
 else if(!strcmp(cmd,"BOOT")&&count==3){
  if(s->active||s->tainted||!s->ops->valid()){error(s,rid,"application_invalid");return;}response(s,rid,true,",\"state\":\"booting\"");s->boot=true;
 }else error(s,rid,"invalid_command_or_bounds");
}
