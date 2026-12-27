package jp.nicoreader;
import android.content.Context;
import java.util.concurrent.Callable;
import java.util.function.BiConsumer;
/** Production-only factory. No fixture classes in this source set. */
final class KickPhonePlatform {
 KickPhonePlatform(Context context){}
 long pollMs(){return 12000;}
 KickPhoneApi open(KickPhoneCredentials c)throws Exception{return KickPhoneApi.live(c.id,c.secret);}
 KickPhoneTunnelHandle tunnel(Context c,int port,BiConsumer<KickPhoneNativeTunnel.Signal,String> callback){
  KickPhoneNativeTunnel t=new KickPhoneNativeTunnel(c,port,callback,ignored->{});
  return new KickPhoneTunnelHandle(){public void start(){t.start();}public boolean connected(){return t.connected();}public boolean childAlive(){return t.childAlive();}public void close(){t.close();}};
 }
 boolean validUrl(String url){return url.matches("https://[a-z0-9-]{3,120}\\.trycloudflare\\.com/webhook/kick");}
 KickPhoneDnsWait.End proof(Callable<KickPhoneDnsWait.End> real)throws Exception{return real.call();}
 void afterReady(int port){}
}
