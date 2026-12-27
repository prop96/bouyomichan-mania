/* Narrow guest for the eight verified beta21 x86 voice DLLs. No guest OS or guest syscalls. */
#include <jni.h>
#include "adapter.h"
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <android/log.h>

enum { BASE=0x10000000, ST=0x2000000, HEAP=0x3000000, GLUE=0x4000000,
       HEAP_LEN=0x1000000, STACK_LEN=0x400000, IMAGE_CAP=0x100000,
       TEXT_CAP=512, WAVE_CAP=1600000 };
enum { M_ALLOC, M_FREE, M_INIT, M_FDIV, M_EXCEPTION, M_NO_THREAD, M_CMP,
       M_COPY, M_TOKEN, M_CHR, M_ICMP };
static const char *const names[]={"malloc","free","_initterm","_adjust_fdiv","__CxxFrameHandler",
 "DisableThreadLibraryCalls","strncmp","strncpy","strtok","strchr","_stricmp"};
typedef struct {Guest *uc; uint32_t next, token; int bad;} Engine;
static uint16_t w16(const uint8_t *p){return p[0]|(p[1]<<8);}
static uint32_t w32(const uint8_t *p){return p[0]|((uint32_t)p[1]<<8)|((uint32_t)p[2]<<16)|((uint32_t)p[3]<<24);}
static int fits(size_t off,size_t take,size_t cap){return off<=cap && take<=cap-off;}
static uint32_t reg(Engine *e,int r){
 uint32_t v=0;if(guest_reg_read(e->uc,r,&v))e->bad=1;return v;
}
static uint32_t word(Engine *e,uint32_t addr){
 uint8_t b[4]={0};if(guest_mem_read(e->uc,addr,b,4))e->bad=1;return w32(b);
}
static int text_byte(Engine *e,uint32_t addr){
 uint8_t b=0;if(guest_mem_read(e->uc,addr,&b,1))e->bad=1;return b;
}
static size_t text(Engine *e,uint32_t addr,char *dst,size_t len){
 for(size_t i=0;i<len;i++){dst[i]=(char)text_byte(e,addr+(uint32_t)i);if(!dst[i])return i;}
 dst[len-1]=0;e->bad=1;return 0;
}
static int ascii_lower(int c){return c>='A'&&c<='Z'?c+32:c;}
static void thunk(Guest *uc,uint64_t address,uint32_t size,void *ctx){
 (void)size;Engine *e=ctx;
 if((address-(GLUE+16))%8){e->bad=1;guest_emu_stop(uc);return;}
 unsigned op=(unsigned)((address-(GLUE+16))/8);
 uint32_t sp=reg(e,G_ESP), a=word(e,sp+4), b=word(e,sp+8), c=word(e,sp+12), out=0;
 char sep[256]; uint8_t buf[512];
 switch(op){
  case M_ALLOC:
   if(a>WAVE_CAP || e->next+a+16>=HEAP+HEAP_LEN){e->bad=1;break;}
   out=e->next;e->next+=(a+15u)&~15u;break;
  case M_FREE:break;
  case M_NO_THREAD:out=1;break;
  case M_INIT:
   if(b<a || b-a>1024 || (b-a)%4){e->bad=1;break;}
   for(uint32_t i=a;i<b;i+=4)if(word(e,i))e->bad=1;
   break;
  case M_CHR:
   for(unsigned i=0;i<8192;i++){int x=text_byte(e,a+i);if(x==(int)(b&255)){out=a+i;break;}if(!x)break;}
   break;
  case M_CMP: case M_ICMP: {
   uint32_t n=op==M_ICMP?8192:c;
   if(n>8192){e->bad=1;break;}
   for(uint32_t i=0;i<n;i++){
    int x=text_byte(e,a+i),y=text_byte(e,b+i);
    if(op==M_ICMP){x=ascii_lower(x);y=ascii_lower(y);}
    if(x!=y){out=(uint32_t)(x-y);break;}if(!x)break;
   } break;
  }
  case M_COPY: {
   if(c>sizeof(buf)){e->bad=1;break;}
   int alive=1;
   for(uint32_t i=0;i<c;i++){
    buf[i]=alive?(uint8_t)text_byte(e,b+i):0;
    if(!buf[i])alive=0;
   }
   if(guest_mem_write(uc,a,buf,c))e->bad=1;
   out=a;break;
  }
  case M_TOKEN: {
   text(e,b,sep,sizeof(sep)); uint32_t p=a?a:e->token; e->token=0;
   if(!p)break;
   int n=0,x;
   for(;n<8192;n++,p++){x=text_byte(e,p);if(!x)return;if(!strchr(sep,x))break;}
   if(n==8192){e->bad=1;break;}
   out=p;
   for(;n<8192;n++,p++){
    x=text_byte(e,p);if(!x)break;
    if(strchr(sep,x)){uint8_t z=0;if(guest_mem_write(uc,p,&z,1))e->bad=1;e->token=p+1;break;}
   }
   if(n==8192)e->bad=1;break;
  }
  default:e->bad=1;break;
 }
 if(guest_reg_write(uc,G_EAX,&out))e->bad=1;
 if(e->bad)guest_emu_stop(uc);
}
static const char *string_at(const uint8_t *image,uint32_t size,uint32_t addr){
 if(addr>=size)return NULL;
 const char *p=(const char*)image+addr;
 return memchr(p,0,size-addr)?p:NULL;
}
static int invoke(Engine *e,uint32_t start,uint32_t a,uint32_t b,uint32_t c,uint32_t *ret){
 uint32_t sp=ST+STACK_LEN-4096;
 uint32_t args[]={GLUE,a,b,c};
 if(guest_reg_write(e->uc,G_ESP,&sp) || guest_mem_write(e->uc,sp,args,sizeof(args)))return 0;
 int err=guest_emu_start(e->uc,start,GLUE,3000000,60000000);
 if(err || e->bad || reg(e,G_EIP)!=GLUE){
  __android_log_print(ANDROID_LOG_WARN,"SingleVoiceNative","guest stopped: err=%d shim=%d pc=%08x",err,e->bad,reg(e,G_EIP));
  return 0;
 }
 *ret=reg(e,G_EAX);return !e->bad;
}

static jbyteArray synth(JNIEnv *env,const uint8_t *file,uint32_t n,const uint8_t *input,uint32_t count,int speed){
 uint8_t *img=NULL,*pcm=NULL; jbyteArray result=NULL;
 Engine e={0};e.next=HEAP+4096; 
 uint32_t sound=0,release=0,r=0;
 if(n<128 || w16(file)!=0x5a4d || count<1 || count>=TEXT_CAP || speed<25 || speed>300)return NULL;
 uint32_t pe=w32(file+0x3c);
 if(!fits(pe,144,n) || w32(file+pe)!=0x4550 || w16(file+pe+4)!=0x14c)return NULL;
 uint32_t nt=pe+24, sec=nt+w16(file+pe+20), sections=w16(file+pe+6);
 if(w16(file+nt)!=0x10b || w32(file+nt+28)!=BASE || !fits(sec,sections*40,n))return NULL;
 uint32_t image=w32(file+nt+56), headers=w32(file+nt+60), entry=w32(file+nt+16);
 if(image<4096 || image>IMAGE_CAP || headers>n || headers>image || entry>=image)return NULL;
 img=calloc(1,image);if(!img)goto done;
 memcpy(img,file,headers);
 for(uint32_t i=0;i<sections;i++){
  const uint8_t *s=file+sec+i*40;
  uint32_t addr=w32(s+12), bytes=w32(s+16), off=w32(s+20);
  if(!fits(addr,bytes,image)||!fits(off,bytes,n))goto done;
  memcpy(img+addr,file+off,bytes);
 }
 uint32_t imp=w32(file+nt+104), ex=w32(file+nt+96);
 if(!imp || !ex || !fits(ex,40,image))goto done;
 for(unsigned j=0;j<=8;j++,imp+=20){
  if(j==8 || !fits(imp,20,image))goto done;
  uint32_t lib=w32(img+imp+12); if(!lib)break;
  uint32_t src=w32(img+imp),iat=w32(img+imp+16);if(!src)src=iat;
  const char *dll=string_at(img,image,lib);
  if(!dll||(strcmp(dll,"MSVCRT.dll")&&strcmp(dll,"KERNEL32.dll")))goto done;
  for(unsigned k=0;k<=20;k++,src+=4,iat+=4){
   if(k==20 || !fits(src,4,image)||!fits(iat,4,image))goto done;
   uint32_t desc=w32(img+src); if(!desc)break;
   if(!fits(desc,3,image))goto done;
   const char *name=string_at(img,image,desc+2); unsigned op=0;
   if(!name)goto done;
   for(;op<sizeof(names)/sizeof(*names) && strcmp(names[op],name);op++){}
   if(op==sizeof(names)/sizeof(*names))goto done;
   uint32_t thunk_addr=GLUE+16+op*8;
   memcpy(img+iat,&thunk_addr,4);
  }
 }
 uint32_t slots=w32(img+ex+20), exports=w32(img+ex+24), funcs=w32(img+ex+28), strs=w32(img+ex+32), ords=w32(img+ex+36);
 if(slots>32||exports>32||!fits(funcs,4*slots,image)||!fits(strs,4*exports,image)||!fits(ords,2*exports,image))goto done;
 for(uint32_t i=0;i<exports;i++){
  const char *nm=string_at(img,image,w32(img+strs+4*i));uint16_t k=w16(img+ords+2*i);
  if(!nm||k>=slots)goto done;
  uint32_t off=w32(img+funcs+4*k);if(off>=image)goto done;
  if(!strcmp(nm,"AquesTalk_Synthe")) sound=BASE+off;
  if(!strcmp(nm,"AquesTalk_FreeWave")) release=BASE+off;
 }
 if(!sound||!release||guest_open(&e.uc))goto done;
 if(guest_mem_map(e.uc,0,4096,G_READ|G_WRITE)||
    guest_mem_map(e.uc,BASE,(image+4095)&~4095,G_ALL)||
    guest_mem_map(e.uc,ST,STACK_LEN,G_READ|G_WRITE)||
    guest_mem_map(e.uc,HEAP,HEAP_LEN,G_READ|G_WRITE)||
    guest_mem_map(e.uc,GLUE,4096,G_ALL)||
    guest_mem_write(e.uc,BASE,img,image))goto done;
 uint32_t seh=0xffffffff; if(guest_mem_write(e.uc,0,&seh,4))goto done;
 uint8_t code[120];memset(code,0xc3,sizeof(code));
 memset(code+16+M_FDIV*8,0,4);code[16+M_NO_THREAD*8]=0xc2;code[17+M_NO_THREAD*8]=4;code[18+M_NO_THREAD*8]=0;
 uint32_t fp=0x27f;uint8_t z=0;
 if(guest_reg_write(e.uc,G_FCW,&fp)||
    guest_mem_write(e.uc,GLUE,code,sizeof(code))||
    guest_hook(e.uc,thunk,&e,GLUE+16,GLUE+119)||
    !invoke(&e,BASE+entry,BASE,1,0,&r)||!r||
    guest_mem_write(e.uc,HEAP,input,count)||guest_mem_write(e.uc,HEAP+count,&z,1)||
    !invoke(&e,sound,HEAP,(uint32_t)speed,HEAP+2048,&r))goto done;
 uint32_t len=word(&e,HEAP+2048);
 if(len<44||len>WAVE_CAP||r<HEAP||!fits(r-HEAP,len,HEAP_LEN))goto done;
 pcm=malloc(len);if(!pcm)goto done;
 if(guest_mem_read(e.uc,r,pcm,len)||memcmp(pcm,"RIFF",4)||memcmp(pcm+8,"WAVE",4))goto done;
 if(!invoke(&e,release,r,0,0,&r))goto done;
 result=(*env)->NewByteArray(env,(jsize)len);
 if(result)(*env)->SetByteArrayRegion(env,result,0,(jsize)len,(const jbyte*)pcm);
done:
 if(e.uc)guest_close(e.uc);
 free(img);free(pcm);return result;
}
JNIEXPORT jbyteArray JNICALL Java_jp_nicoreader_SingleVoice_render(
 JNIEnv *env,jclass klass,jbyteArray binary,jbyteArray reading,jint speed){
 (void)klass;
 if(!binary||!reading)return NULL;
 jsize n=(*env)->GetArrayLength(env,binary), k=(*env)->GetArrayLength(env,reading);
 if(n<1||n>200000||k<1||k>=TEXT_CAP)return NULL;
 jbyte *f=(*env)->GetByteArrayElements(env,binary,NULL); if(!f)return NULL;
 uint8_t b[TEXT_CAP];(*env)->GetByteArrayRegion(env,reading,0,k,(jbyte*)b);
 jbyteArray v=synth(env,(const uint8_t*)f,(uint32_t)n,b,(uint32_t)k,speed);
 (*env)->ReleaseByteArrayElements(env,binary,f,JNI_ABORT);return v;
}