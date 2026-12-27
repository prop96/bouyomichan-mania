package jp.nicoreader;
import java.util.function.*;
/** DNS result classification and finite same-host waiting, no addresses are returned or persisted. */
final class KickPhoneDnsWait {
 enum Status { POSITIVE,NODATA,NXDOMAIN,SERVFAIL,REFUSED,TIMEOUT,ERROR,PARSE,TRUNCATED,OTHER }
 static final class Pair {
  final Status a,aaaa;Pair(Status a,Status b){this.a=a;aaaa=b;}
  boolean positive(){return a==Status.POSITIVE||aaaa==Status.POSITIVE;}
  boolean refused(){return a==Status.REFUSED&&aaaa==Status.REFUSED;}
  boolean anyRefused(){return a==Status.REFUSED||aaaa==Status.REFUSED;}
  String code(){return "A_"+a.name()+"_AAAA_"+aaaa.name();}
 }
 static final class Observation {
  final int attempt;final long elapsed;final Pair system;final KickPhonePublicProbe.Result http;
  Observation(int n,long e,Pair d,KickPhonePublicProbe.Result h){attempt=n;elapsed=e;system=d;http=h;}
 }
 static final class End {
  final Pair dns;final KickPhonePublicProbe.Result http;final boolean cancelled;
  End(Pair d,KickPhonePublicProbe.Result h,boolean c){dns=d;http=h;cancelled=c;}
  boolean ok(){return !cancelled&&dns!=null&&dns.positive()&&http!=null&&http.ok();}
  String code(){return cancelled?"CANCELLED":http!=null?"HTTPS_"+http.code():dns==null?"DNS_NOT_QUERIED":"DNS_"+dns.code();}
 }
 interface Resolver {Pair resolve(int timeoutMs);}
 interface Https {KickPhonePublicProbe.Result get(int timeoutMs);}
 interface Sleeper {void sleep(long millis)throws InterruptedException;}
 static End run(long budget,LongSupplier clock,Sleeper sleeper,BooleanSupplier active,Resolver dns,Https https,Consumer<Observation> observe)throws InterruptedException{
  final long start=clock.getAsLong(),end=start+budget;Pair last=null;KickPhonePublicProbe.Result h=null;int attempts=0;
  while(active.getAsBoolean()&&clock.getAsLong()<end&&attempts<90){
   int dnsTimeout=(int)Math.max(1,Math.min(4000,end-clock.getAsLong()));last=dns.resolve(dnsTimeout);h=null;attempts++;
   if(!active.getAsBoolean())return new End(last,null,true);
   if(last.positive()&&clock.getAsLong()<end){h=https.get((int)Math.max(1,Math.min(5000,(end-clock.getAsLong())/2)));}
   long elapsed=Math.max(0,clock.getAsLong()-start);observe.accept(new Observation(attempts,elapsed,last,h));
   if(last.refused()||h!=null&&h.terminal())return new End(last,h,false);
   long left=end-clock.getAsLong();if(left<=0)break;
   // Avoid hammering both OS and Cloudflare DNS during an upstream propagation incident.
   long delay=elapsed<60000?8000L:elapsed<180000?15000L:25000L;
   sleeper.sleep(Math.min(left,delay));
  }
  return new End(last,h,!active.getAsBoolean());
 }
 static Status rcode(int r){switch(r){case 0:return Status.NODATA;case 2:return Status.SERVFAIL;case 3:return Status.NXDOMAIN;case 5:return Status.REFUSED;default:return Status.OTHER;}}
 static int u16(byte[] b,int p){if(p<0||p+2>b.length)throw new IllegalArgumentException();return (b[p]&255)<<8|(b[p+1]&255);}
 private static int name(byte[] b,int p){
  int labels=0;while(p<b.length&&labels++<128){int k=b[p++]&255;if(k==0)return p;
   if((k&0xc0)==0xc0){if(p>=b.length||((k&63)<<8|(b[p]&255))>=b.length)throw new IllegalArgumentException();return p+1;}
   if(k>63||p+k>b.length)throw new IllegalArgumentException();p+=k;}
  throw new IllegalArgumentException();
 }
 /** Parse only DNS answer RR lengths/types and response code, not addresses/names. */
 static Status wire(byte[] b,int callbackRcode,int queryType){
  try{
   if(callbackRcode!=0)return rcode(callbackRcode);
   if(b==null||b.length<12||b.length>65535||queryType!=1&&queryType!=28)return Status.PARSE;
   int flags=u16(b,2);if((flags&0x8000)==0)return Status.PARSE;if((flags&0x0200)!=0)return Status.TRUNCATED;
   int r=flags&15;if(callbackRcode!=0||r!=0)return rcode(callbackRcode!=0?callbackRcode:r);
   int q=u16(b,4),an=u16(b,6);if(q!=1||an>128)return Status.PARSE;int p=name(b,12);
   if(u16(b,p)!=queryType||u16(b,p+2)!=1)return Status.PARSE;p+=4;boolean positive=false;
   for(int i=0;i<an;i++){p=name(b,p);int type=u16(b,p),cls=u16(b,p+2),len=u16(b,p+8);p+=10;if(p+len>b.length)return Status.PARSE;
    if(type==queryType&&cls==1&&len==(queryType==1?4:16))positive=true;p+=len;}
   return positive?Status.POSITIVE:Status.NODATA;
  }catch(RuntimeException malformed){return Status.PARSE;}
 }
}