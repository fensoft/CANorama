/* Permanent C5BL1: no filesystem, RTOS, CAN, heap, networking or raw writes. */
#include <stdio.h>
#include <string.h>
#include <sys/reent.h>
#include "sdkconfig.h"
#include "bootloader_init.h"
#include "bootloader_utility.h"
#include "bootloader_flash_priv.h"
#include "bootloader_sha.h"
#include "esp_image_format.h"
#include "esp_app_desc.h"
#include "esp_cpu.h"
#include "esp_rom_sys.h"
#include "hal/usb_serial_jtag_ll.h"
#include "hal/efuse_hal.h"
#include "hal/efuse_ll.h"
#include "hal/wdt_hal.h"
#include "recovery.h"

static bootloader_state_t partitions;
static bool layout_ok;
static C5Bl loader;
static void watchdog(void){
#ifdef CONFIG_BOOTLOADER_WDT_ENABLE
 wdt_hal_context_t ctx=RWDT_HAL_CONTEXT_DEFAULT();wdt_hal_write_protect_disable(&ctx);wdt_hal_feed(&ctx);wdt_hal_write_protect_enable(&ctx);
#endif
}
static bool tx_ready(void){
 uint32_t start=esp_cpu_get_cycle_count();
 while(!usb_serial_jtag_ll_txfifo_writable()){watchdog();if((uint32_t)(esp_cpu_get_cycle_count()-start)/esp_rom_get_cpu_ticks_per_us()>250000)return false;}
 return true;
}
static int tx_write(const uint8_t *bytes,unsigned n){return usb_serial_jtag_ll_write_txfifo(bytes,n);}
static void tx_flush(void){usb_serial_jtag_ll_txfifo_flush();}
static void emit(const char *text){static const C5BlTx tx={tx_ready,tx_write,tx_flush};(void)c5bl_send_record(&tx,text);}
static bool read_bytes(uint32_t at,void *out,uint32_t n){
 uint32_t data[65];uint32_t aligned=at&~3u,skip=at-aligned,total=(n+skip+3)&~3u;
 if(n>256||at>C5BL_FLASH_SIZE-n||bootloader_flash_read(aligned,data,total,false)!=ESP_OK)return false;
 memcpy(out,(uint8_t *)data+skip,n);return true;
}
static bool write_bytes(uint32_t at,const void *data,uint32_t n){return layout_ok&&at>=C5BL_APP_OFFSET&&n<=256&&at<=C5BL_APP_OFFSET+C5BL_APP_SIZE-n&&bootloader_flash_write(at,(void *)data,n,false)==ESP_OK;}
static bool erase_sector(uint32_t at){return layout_ok&&!(at&4095)&&at>=C5BL_APP_OFFSET&&at<=C5BL_APP_OFFSET+C5BL_APP_SIZE-4096&&bootloader_flash_erase_sector(at/4096)==ESP_OK;}
static bool hash(uint32_t at,uint32_t n,unsigned char *out){
 uint32_t data[256];void *ctx=bootloader_sha256_start();if(!ctx)return false;
 while(n){uint32_t count=n<sizeof data?n:sizeof data;if(bootloader_flash_read(at,data,count,false)!=ESP_OK){bootloader_sha256_finish(ctx,NULL);return false;}bootloader_sha256_data(ctx,data,count);at+=count;n-=count;watchdog();}bootloader_sha256_finish(ctx,out);return true;
}
static bool canonical_layout(void){
 static const unsigned char expected[32]={0xff,0x20,0xd5,0x3c,0x1a,0xbb,0x76,0x16,0x5c,0xdc,0xd7,0xcd,0x78,0xf6,0x24,0xbc,0xfc,0xc0,0xcb,0xca,0xa8,0x65,0x74,0x81,0xde,0xba,0xb3,0x3c,0x4e,0x80,0x89,0x94};
 unsigned char actual[32];return hash(C5BL_TABLE_OFFSET,4096,actual)&&!memcmp(expected,actual,32);
}
static bool valid(void){
 if(!layout_ok)return false;
 esp_partition_pos_t p={C5BL_APP_OFFSET,C5BL_APP_SIZE};esp_image_metadata_t m;
 return esp_image_verify(ESP_IMAGE_VERIFY_SILENT,&p,&m)==ESP_OK;
}
static void hex(const uint8_t *in,char *out,unsigned n){for(unsigned i=0;i<n;i++)c5bl_format(out+i*2,3,"%02x",in[i]);}
static void announce(void){
 esp_app_desc_t desc;uint8_t digest[32];char table[65],elf[65],out[900];bool app=valid();
 memset(&desc,0,sizeof desc);if(app&&bootloader_flash_read(C5BL_APP_OFFSET+32,&desc,sizeof desc,false)!=ESP_OK)app=false;
 desc.version[sizeof desc.version-1]=0;for(unsigned i=0;desc.version[i];i++)if(!((desc.version[i]>='a'&&desc.version[i]<='z')||(desc.version[i]>='A'&&desc.version[i]<='Z')||(desc.version[i]>='0'&&desc.version[i]<='9')||strchr(".-_",desc.version[i]))){app=false;break;}
 if(!app){strcpy(desc.version,"unknown");memset(desc.app_elf_sha256,0,32);}
 hex(desc.app_elf_sha256,elf,32);if(!hash(C5BL_TABLE_OFFSET,4096,digest))memset(digest,0,32);hex(digest,table,32);
 c5bl_format(out,sizeof out,"{\"type\":\"bootloader\",\"protocol\":1,\"loader\":\"C5BL1\",\"app_valid\":%s,\"firmware\":{\"chip_family\":\"esp32c5\",\"revision\":%u,\"flash_bytes\":16777216,\"app_offset\":131072,\"app_partition_size\":1966080,\"partition_table_sha256\":\"%s\",\"device_id\":\"%04lx%08lx\",\"version\":\"%s\",\"app_elf_sha256\":\"%s\",\"secure_boot\":false,\"flash_encryption\":false}}",app?"true":"false",(unsigned)efuse_hal_chip_revision(),table,(unsigned long)(efuse_ll_get_mac1()&65535),(unsigned long)efuse_ll_get_mac0(),desc.version,elf);emit(out);
}
void __attribute__((noreturn)) call_start_cpu0(void){
 if(bootloader_init()!=ESP_OK)bootloader_reset();
 // Fail closed on secured hardware and incompatible partition tables.
 layout_ok=!efuse_ll_get_secure_boot_v2_en()&&!efuse_ll_get_flash_crypt_cnt()&&canonical_layout()&&bootloader_utility_load_partition_table(&partitions)&&partitions.factory.offset==C5BL_APP_OFFSET&&partitions.factory.size==C5BL_APP_SIZE;
 static const C5BlOps ops={read_bytes,write_bytes,erase_sector,hash,valid,emit};c5bl_init(&loader,&ops);
 uint32_t previous=esp_cpu_get_cycle_count();uint64_t elapsed_us=0;uint32_t last_announcement=0;bool first=true,discard=false;unsigned used=0;char line[C5BL_LINE];
 while(!loader.boot){
  uint32_t now=esp_cpu_get_cycle_count();elapsed_us+=(uint32_t)(now-previous)/esp_rom_get_cpu_ticks_per_us();previous=now;watchdog();
  uint8_t input[64];int n=usb_serial_jtag_ll_read_rxfifo(input,sizeof input);
  for(int i=0;i<n&&!loader.boot;i++){
   if(input[i]=='\n'){
    if(!discard){line[used]=0;if(!strncmp(line,"C5BL1 ",6)){c5bl_command(&loader,line);if(used>=6&&!strcmp(line+used-6," HELLO"))announce();}else if(!loader.held||!strncmp(line,"{\"type\":\"hello\"",15))announce();}
    used=0;discard=false;
   }else if(!discard){if(used+1<sizeof line)line[used++]=(char)input[i];else{discard=true;used=0;}}
  }
  if(c5bl_tick(&loader,(uint32_t)(elapsed_us/1000)))break;
  if(!loader.held&&(first||(uint32_t)(elapsed_us/1000)-last_announcement>=500)){announce();first=false;last_announcement=(uint32_t)(elapsed_us/1000);}
  esp_rom_delay_us(1000);
 }
 // Let the BOOT acknowledgement leave the native USB FIFO before app takeover.
 usb_serial_jtag_ll_txfifo_flush();esp_rom_delay_us(100000);watchdog();
 bootloader_utility_load_boot_image(&partitions,FACTORY_INDEX);
 bootloader_reset();
}
#if CONFIG_LIBC_NEWLIB
struct _reent *__getreent(void){return _GLOBAL_REENT;}
#endif
