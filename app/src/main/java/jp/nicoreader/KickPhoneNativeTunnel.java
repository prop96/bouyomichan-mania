package jp.nicoreader;
import android.content.Context;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.regex.*;

/** Real native connector. No authentication or publication unless enabled and expressly started. */
final class KickPhoneNativeTunnel implements AutoCloseable {
 enum Signal { READY,DISCONNECTED,RECONNECTED,EXITED,START_ERROR }

 private final Context context;private final int port;private final BiConsumer<Signal,String> callback;private final java.util.function.Consumer<String> diagnostic;
 private final AtomicBoolean closed=new AtomicBoolean(false);
 private final ScheduledExecutorService timer=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"kick-native-timeout");t.setDaemon(true);return t;});
 private volatile AndroidDnsBridge dns;private volatile Process child;private volatile boolean ready,disconnect;
 private volatile String url="";
 private final Thread thread;
 KickPhoneNativeTunnel(Context context,int port,BiConsumer<Signal,String> callback,java.util.function.Consumer<String> diagnostic){
  if(BuildConfig.LOCAL_FIXTURE)throw new IllegalStateException("native public tunnel disabled");
  if(port<1024||port>65535)throw new IllegalArgumentException("invalid loopback port");
  this.context=context.getApplicationContext();this.port=port;this.callback=callback;this.diagnostic=diagnostic;
  thread=new Thread(this::run,"kick-native-tunnel");thread.setDaemon(true);
 }
 boolean connected(){return ready&&!disconnect&&!closed.get();}
 boolean childAlive(){Process p=child;return !closed.get()&&p!=null&&p.isAlive();}
 void start(){diagnostic.accept("NATIVE_START_REQUESTED");timer.schedule(()->{if(!ready&&!closed.get()){diagnostic.accept("NATIVE_START_TIMEOUT");close();callback.accept(Signal.START_ERROR,"公開URLまたは接続が確定しませんでした");}},60,TimeUnit.SECONDS);thread.start();}
 private void run(){
  try{
   if(closed.get())return;
   diagnostic.accept("DNS_BRIDGE_START");AndroidDnsBridge bridge=new AndroidDnsBridge();synchronized(this){if(closed.get()){bridge.close();return;}dns=bridge;}diagnostic.accept("DNS_BRIDGE_READY");
   File exe=new File(context.getApplicationInfo().nativeLibraryDir,"libcloudflared.so");
   if(!exe.isFile()||!exe.canExecute()){diagnostic.accept("NATIVE_FILE_UNAVAILABLE");throw new IOException("native file unavailable");}
   File home=new File(context.getNoBackupFilesDir(),"kick-tunnel-runtime");if(!home.isDirectory()&&!home.mkdirs())throw new IOException("runtime directory");
   ProcessBuilder pb=new ProcessBuilder(exe.getAbsolutePath(),"tunnel","--no-autoupdate","--protocol","http2","--metrics","127.0.0.1:0","--url","http://127.0.0.1:"+port);
   pb.directory(home);Map<String,String> env=pb.environment();env.keySet().removeIf(x->x.startsWith("TUNNEL_")||x.startsWith("CLOUDFLARED_"));
   env.put("HOME",home.getAbsolutePath());env.put("BOUYOMI_ANDROID_DNS_PORT",Integer.toString(bridge.port()));env.put("GOMAXPROCS","2");pb.redirectErrorStream(true);
   diagnostic.accept("PROCESS_BUILDER_START");Process p=pb.start();synchronized(this){if(closed.get()){p.destroyForcibly();return;}child=p;}diagnostic.accept("NATIVE_PROCESS_STARTED");
   boolean registered=false;Set<String> warned=new HashSet<>();
   try(BufferedReader in=new BufferedReader(new InputStreamReader(p.getInputStream(),StandardCharsets.UTF_8))){
    for(String line;!closed.get()&&(line=in.readLine())!=null;){
     // Never log or persist arbitrary native output; URL is delivered only to the session UI.
     if(url.isEmpty()){String candidate=KickPhoneTunnelLog.candidate(line);if(candidate!=null){url=candidate;diagnostic.accept("QUICK_URL_RECEIVED");}}
     String category=KickPhoneTunnelLog.category(line);if(category!=null&&warned.add(category))diagnostic.accept(category);
     if(line.contains("Registered tunnel connection")){if(!registered)diagnostic.accept("EDGE_REGISTERED_HTTP2");registered=true;
      if(ready&&disconnect){disconnect=false;callback.accept(Signal.RECONNECTED,"");}
     }
     if(ready&&!disconnect&&(line.contains("Retrying connection")||line.contains("Connection terminated"))){disconnect=true;callback.accept(Signal.DISCONNECTED,"");}
     if(!ready&&registered&&!url.isEmpty()){
      ready=true;diagnostic.accept("NATIVE_READY");timer.shutdownNow();callback.accept(Signal.READY,url+"/webhook/kick");
     }
    }
   }
  }catch(Exception e){
   if(!closed.get())diagnostic.accept(e instanceof java.io.IOException?"NATIVE_IO_FAILURE":e instanceof SecurityException?"NATIVE_PERMISSION_FAILURE":"NATIVE_OTHER_FAILURE");
  }finally{
   boolean wasClosed=closed.get();close();if(!wasClosed)callback.accept(ready?Signal.EXITED:Signal.START_ERROR,"中継プロセスが終了しました");
  }
 }
 @Override public synchronized void close(){
  if(!closed.compareAndSet(false,true))return;
  Process p=child;if(p!=null&&p.isAlive()){p.destroyForcibly();diagnostic.accept("NATIVE_DESTROY_REQUESTED");Thread cleanup=new Thread(()->{try{if(p.waitFor(4,TimeUnit.SECONDS))diagnostic.accept("NATIVE_CHILD_EXITED");else{p.destroyForcibly();diagnostic.accept("NATIVE_EXIT_DELAY");}}catch(InterruptedException ignored){Thread.currentThread().interrupt();}},"kick-native-cleanup");cleanup.setDaemon(true);cleanup.start();}else diagnostic.accept("NATIVE_CHILD_NOT_RUNNING");
  AndroidDnsBridge b=dns;if(b!=null)b.close();
  timer.shutdownNow();url="";
 }
}