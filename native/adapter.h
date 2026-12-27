#define _GNU_SOURCE
#include "i386.h"
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <time.h>

#define SPACE ((size_t)0x10200000)
typedef struct Guest Guest;
typedef void (*GuestHook)(Guest*,uint64_t,uint32_t,void*);
struct Guest {
 CPUI386 *cpu;
 uint8_t *ram;
 struct {uint32_t base,len; unsigned perm;} ranges[5];
 unsigned count;
 GuestHook hook;
 void *ctx;
 uint32_t first,last;
 int stopped;
};
enum { G_EAX=0,G_ESP=4,G_EIP=8,G_FCW=9,G_READ=1,G_WRITE=2,G_EXEC=4,G_ALL=7 };
void voice_cpu_pc(CPUI386*,uint32_t);
uint32_t voice_cpu_get_pc(CPUI386*);
void voice_cpu_fcw(CPUI386*,uint16_t);
static int guest_close(Guest *g) {
 if(!g)return 0;
 if(g->cpu)cpui386_delete(g->cpu);
 if(g->ram && g->ram!=MAP_FAILED)munmap(g->ram,SPACE);
 free(g);return 0;
}
static int guest_open(Guest **out) {
 Guest *g=calloc(1,sizeof(*g));if(!g)return 1;
 g->ram=mmap(NULL,SPACE,PROT_READ|PROT_WRITE,MAP_PRIVATE|MAP_ANONYMOUS,-1,0);
 if(g->ram==MAP_FAILED){guest_close(g);return 1;}
 g->cpu=cpui386_new(6,(char*)g->ram,SPACE,NULL);
 if(!g->cpu){guest_close(g);return 1;}
 cpui386_enable_fpu(g->cpu);cpui386_reset_pm(g->cpu,0);
 *out=g;return 0;
}
static int guest_mem_map(Guest *g,uint32_t a,uint32_t n,unsigned perm) {
 if(g->count>=5||a>=SPACE||n>SPACE-a)return 1;
 g->ranges[g->count].base=a;g->ranges[g->count].len=n;g->ranges[g->count].perm=perm;
 g->count++;return 0;
}
static int guest_check(Guest *g,uint32_t a,size_t n,unsigned perm) {
 for(unsigned i=0;i<g->count;i++){
  uint32_t b=g->ranges[i].base, l=g->ranges[i].len;
  if(a>=b && a-b<=l && n<=l-(a-b) && (g->ranges[i].perm&perm)==perm)return 1;
 }
 return 0;
}
static int guest_mem_read(Guest*g,uint32_t a,void*d,size_t n){
 if(!guest_check(g,a,n,0))return 1;
 memcpy(d,g->ram+a,n);return 0;
}
static int guest_mem_write(Guest*g,uint32_t a,const void*s,size_t n){
 if(!guest_check(g,a,n,0))return 1;
 memcpy(g->ram+a,s,n);return 0;
}
static int guest_reg_read(Guest*g,int r,uint32_t *v){
 if(r==G_EIP){*v=voice_cpu_get_pc(g->cpu);return 0;}
 CPUI386_State s; cpui386_get_state(g->cpu,&s);
 *v=s.gpr[r];return 0;
}
static int guest_reg_write(Guest*g,int r,const uint32_t*v){
 if(r==G_FCW)voice_cpu_fcw(g->cpu,(uint16_t)*v);else cpui386_set_gpr(g->cpu,r,*v);
 return 0;
}
static int guest_emu_stop(Guest*g){g->stopped=1;return 0;}
static int guest_hook(Guest*g,GuestHook h,void*ctx,uint32_t start,uint32_t end){
 g->hook=h;g->ctx=ctx;g->first=start;g->last=end;return 0;
}
static uint64_t guest_now_us(void){
 struct timespec t;clock_gettime(CLOCK_MONOTONIC,&t);
 return (uint64_t)t.tv_sec*1000000+(uint64_t)t.tv_nsec/1000;
}
static int guest_emu_start(Guest*g,uint32_t start,uint32_t end,uint32_t timeout,uint32_t count){
 voice_cpu_pc(g->cpu,start);g->stopped=0;
 uint64_t deadline=guest_now_us()+timeout;
 for(uint32_t k=0;k<count;k++){
  uint32_t pc=voice_cpu_get_pc(g->cpu);
  if(pc==end)return 0;
  if(!guest_check(g,pc,1,G_EXEC))return 2;
  if(g->hook && pc>=g->first && pc<=g->last)g->hook(g,pc,0,g->ctx);
  if(g->stopped)return 3;
  if(!cpui386_exec(g->cpu,1))return 256+cpui386_get_excno(g->cpu);
  if((k&2047)==0 && guest_now_us()>=deadline)return 4;
 }
 return 5;
}
