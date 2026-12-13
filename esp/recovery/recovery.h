#pragma once
#include <stdbool.h>
#include <stdint.h>
#include <stddef.h>
#define C5BL_FLASH_SIZE 0x1000000u
#define C5BL_TABLE_OFFSET 0x10000u
#define C5BL_APP_OFFSET 0x20000u
#define C5BL_APP_SIZE 0x1e0000u
#define C5BL_LINE 640
typedef struct {
 bool (*read)(uint32_t,void *,uint32_t);
 bool (*write)(uint32_t,const void *,uint32_t);
 bool (*erase)(uint32_t);
 bool (*hash)(uint32_t,uint32_t,unsigned char *);
 bool (*valid)(void);
 void (*emit)(const char *);
} C5BlOps;
typedef struct {const C5BlOps *ops;bool held,active,tainted,boot;uint32_t size,written,erased;unsigned char digest[32];} C5Bl;
void c5bl_init(C5Bl *,const C5BlOps *);
bool c5bl_tick(C5Bl *,uint32_t elapsed_ms);
void c5bl_command(C5Bl *,const char *);
/* Heap-free integer/string formatting for the restricted non-OS bootloader. */
int c5bl_format(char *,size_t,const char *,...);
typedef struct {bool (*wait_ready)(void);int (*write)(const uint8_t *,unsigned);void (*flush)(void);} C5BlTx;
bool c5bl_send_record(const C5BlTx *,const char *);
