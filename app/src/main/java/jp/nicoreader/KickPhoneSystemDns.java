package jp.nicoreader;
import android.net.*;
import android.os.CancellationSignal;
import java.util.*;
import java.util.concurrent.*;
/** Fresh lookups via Android's default network and configured resolver, respecting VPN/Private DNS. */
final class KickPhoneSystemDns implements AutoCloseable {
 private final Set<CancellationSignal> active=ConcurrentHashMap.newKeySet();private volatile boolean closed;
 // Android DnsResolver.rawQuery documents flags as a bitmask; SDK lint metadata marks it as single-choice.
 @android.annotation.SuppressLint("WrongConstant")
 private CompletableFuture<KickPhoneDnsWait.Status> query(String host,int type,CancellationSignal cancel){
  CompletableFuture<KickPhoneDnsWait.Status> result=new CompletableFuture<>();
  if(closed){result.complete(KickPhoneDnsWait.Status.ERROR);return result;}
  active.add(cancel);
  if(closed){cancel.cancel();active.remove(cancel);result.complete(KickPhoneDnsWait.Status.ERROR);return result;}
  try{
   int flags=DnsResolver.FLAG_NO_CACHE_LOOKUP|DnsResolver.FLAG_NO_CACHE_STORE;
   DnsResolver.getInstance().rawQuery(null,host,DnsResolver.CLASS_IN,type,flags,Runnable::run,cancel,new DnsResolver.Callback<byte[]>(){
    @Override public void onAnswer(byte[] bytes,int rcode){result.complete(KickPhoneDnsWait.wire(bytes,rcode,type));}
    @Override public void onError(DnsResolver.DnsException failure){result.complete(failure.code==DnsResolver.ERROR_PARSE?KickPhoneDnsWait.Status.PARSE:KickPhoneDnsWait.Status.ERROR);}
   });
  }catch(RuntimeException e){result.complete(KickPhoneDnsWait.Status.ERROR);}
  return result;
 }
 KickPhoneDnsWait.Pair resolve(String host,int timeoutMs){
  if(closed||!host.matches("[a-z0-9-]{3,120}\\.trycloudflare\\.com"))return new KickPhoneDnsWait.Pair(KickPhoneDnsWait.Status.ERROR,KickPhoneDnsWait.Status.ERROR);
  CancellationSignal a=new CancellationSignal(),b=new CancellationSignal();
  CompletableFuture<KickPhoneDnsWait.Status> f=query(host,1,a),g=query(host,28,b);
  try{CompletableFuture.allOf(f,g).get(timeoutMs,TimeUnit.MILLISECONDS);}
  catch(InterruptedException e){Thread.currentThread().interrupt();}
  catch(Exception ignored){}
  finally{a.cancel();b.cancel();active.remove(a);active.remove(b);}
  return new KickPhoneDnsWait.Pair(f.getNow(KickPhoneDnsWait.Status.TIMEOUT),g.getNow(KickPhoneDnsWait.Status.TIMEOUT));
 }
 @Override public void close(){closed=true;for(CancellationSignal c:active)c.cancel();active.clear();}
}