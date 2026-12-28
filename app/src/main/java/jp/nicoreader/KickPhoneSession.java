package jp.nicoreader;

import java.io.*;
import java.net.*;
import java.security.PublicKey;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/** Explicit phone-only session, bound to one verified live UUID; no background enrollment. */
final class KickPhoneSession implements AutoCloseable {
 enum Phase {IDLE,CHECKING,VERIFIED,STARTING,WEBHOOK,LOOKUP,CONFIRM,SUBSCRIBING,READY,RECONNECTING,EXPIRED,ERROR,STOPPED}
 static final class State {
  final String id,message,url;final Phase phase;
  State(String id,Phase phase,String message,String url){this.id=id;this.phase=phase;this.message=message;this.url=url;}
 }
 private static volatile State last=new State("",Phase.IDLE,"","");
 private static volatile KickPhoneSession current;
 static State state(){return last;}
 static boolean relayReady(){KickPhoneSession s=current;return s!=null&&s.expected(Phase.READY)&&s.connected()&&s.webhook!=null&&!s.readyIds.isEmpty()&&s.url.startsWith("https://");}
 static String chatIndicator(){KickPhoneSession s=current;KickPhoneWebhook h=s==null?null:s.webhook;return h==null?"":h.publicStatus();}
 private final String id=UUID.randomUUID().toString(),slug,expectedLiveId;
 private final android.content.Context context;
 private final KickPhonePlatform platform;
 private volatile KickPhoneCredentials credentials;
 private volatile javax.net.ssl.HttpsURLConnection publicProbe;
 private volatile KickPhoneSystemDns systemDns;
 private volatile KickPhoneWebhook webhook;
 private volatile KickPhoneApi api;
 private volatile KickPhoneTunnelHandle tunnel;
 private volatile boolean stopped,liveConfirmed;
 private volatile long lastLiveCheck;
 private volatile Phase phase=Phase.IDLE;
 private Phase resumePhase;
 private ScheduledFuture<?> keyRefresh,liveRefresh;
 private final BiConsumer<String,String> sink;
 private final Consumer<ProgramInfo> info;
 private final Consumer<String> status,terminal;
 private final Runnable pauseSpeech;
 private final ExecutorService worker=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"kick-phone-session");t.setDaemon(true);return t;});
 private final ScheduledExecutorService timers=Executors.newScheduledThreadPool(2,r->{Thread t=new Thread(r,"kick-phone-timer");t.setDaemon(true);return t;});
 private KickPhoneApi.Channel channel;private PublicKey key;private volatile long streamStartMillis;
 private volatile String url="";
 private volatile int publication;
 private boolean checkingSubscription;
 private Set<String> readyIds=Set.of(),readyGiftIds=Set.of(),readyPointIds=Set.of();
 private final boolean wantGift,wantPoints;
 static boolean wantsGift(){KickPhoneSession s=current;return s!=null&&s.wantGift;}
 static boolean wantsPoints(){KickPhoneSession s=current;return s!=null&&s.wantPoints;}
 private long liveDelay;
 KickPhoneSession(android.content.Context context,String slug,String expectedLiveId,KickPhoneCredentials credentials,BiConsumer<String,String> sink,Consumer<ProgramInfo> info,Consumer<String> status,Consumer<String> terminal,Runnable pauseSpeech){
  if(!KickStreamGuard.validId(expectedLiveId))throw new IllegalArgumentException("live ID required");
  this.context=context.getApplicationContext();this.wantGift=SpeechSettings.notificationEnabled(this.context,"gift");this.wantPoints=SpeechSettings.notificationEnabled(this.context,"points");this.platform=new KickPhonePlatform(this.context);this.liveDelay=platform.pollMs();this.slug=slug;this.expectedLiveId=expectedLiveId.toLowerCase(Locale.ROOT);this.credentials=credentials;
  this.sink=sink;this.info=info;this.status=status;this.terminal=terminal;this.pauseSpeech=pauseSpeech;current=this;
 }
 private synchronized void state(Phase p,String message){if(stopped)return;phase=p;last=new State(id,p,message,url);status.accept(message);}
 boolean matches(String token){return !stopped&&id.equals(token);}
 private boolean expected(Phase p){return !stopped&&phase==p;}
 private boolean freshLive(){return !stopped&&liveConfirmed&&android.os.SystemClock.elapsedRealtime()-lastLiveCheck<=30000;}
 private boolean connected(){KickPhoneTunnelHandle t=tunnel;return t!=null&&t.connected();}
 boolean readyForWake(){return expected(Phase.READY)&&freshLive()&&connected();}
 private void run(Runnable r){if(stopped)return;try{worker.execute(()->{if(!stopped)r.run();});}catch(RejectedExecutionException ignored){}}
 void start(){state(Phase.CHECKING,"Kick：公式APIで配信と連携を確認しています");run(()->{
  try{
   KickPhoneCredentials c=credentials;if(c==null)throw new IOException("missing credentials");
   KickPhoneApi a=platform.open(c);synchronized(this){if(stopped){a.close();return;}api=a;credentials=null;}
   channel=a.channel(slug);KickPhoneApi.LiveInfo live=a.livestream(channel);
   if(!live.live||!expectedLiveId.equals(live.id)){endBroadcast();return;}
   streamStartMillis=live.startMillis;key=a.publicKey();if(stopped)return;
   liveConfirmed=true;lastLiveCheck=android.os.SystemClock.elapsedRealtime();
   info.accept(new ProgramInfo(live.id,live.title,channel.slug,live.start));
   state(Phase.VERIFIED,"配信を確認しました。公開中継を開始してください。");
   scheduleLive(platform.pollMs());
  }catch(KickPhoneApi.Failure e){fail("Kick公式API HTTP "+e.status+"：連携情報・権限・通信状況をご確認ください。");}
   catch(Exception e){fail("配信または連携情報を確認できませんでした。配信者ID・連携設定・通信を確認してください。");}
 });}
 private synchronized void scheduleLive(long delay){if(!stopped&&api!=null)try{liveRefresh=timers.schedule(this::pollLive,delay,TimeUnit.MILLISECONDS);}catch(RejectedExecutionException ignored){}}
 private void pollLive(){
  KickPhoneApi a=api;KickPhoneApi.Channel c=channel;if(stopped||a==null||c==null)return;
  long next=platform.pollMs();
  try{
   KickPhoneApi.LiveInfo live=a.livestream(c);
   synchronized(this){
    if(stopped||api!=a)return;
    if(!live.live||!expectedLiveId.equals(live.id)){endBroadcast();return;}
    boolean restored=!freshLive();liveConfirmed=true;lastLiveCheck=android.os.SystemClock.elapsedRealtime();liveDelay=platform.pollMs();
    if(restored&&phase==Phase.READY)state(Phase.READY,"同じ配信を再確認しました。新着コメント待ち。");
   }
  }catch(Exception e){
   synchronized(this){if(stopped||api!=a)return;boolean wasLive=liveConfirmed;liveConfirmed=false;if(wasLive)pauseSpeech.run();
    if(phase==Phase.READY)state(Phase.READY,"配信状況を確認できません。同じ配信を確認するまで読み上げを保留します。");
    liveDelay=Math.min(60000,Math.max(platform.pollMs(),liveDelay*2));
    next=e instanceof KickPhoneApi.Failure?Math.max(liveDelay,((KickPhoneApi.Failure)e).retryAfterMs):liveDelay;
   }
  }
  scheduleLive(next);
 }
 private synchronized void endBroadcast(){if(stopped)return;close();terminal.accept("Kick：配信終了・読み上げ停止");}
 private synchronized void fail(String message){
  if(stopped)return;liveConfirmed=false;pauseSpeech.run();closeEndpoint();closeNative();closeApi();url="";credentials=null;state(Phase.ERROR,message);
 }
 private synchronized void closeApi(){
  if(liveRefresh!=null){liveRefresh.cancel(true);liveRefresh=null;}KickPhoneApi a=api;api=null;if(a!=null)a.close();
 }
 private synchronized void closeEndpoint(){
  KickPhoneWebhook h=webhook;webhook=null;if(h!=null)h.close();
  if(keyRefresh!=null){keyRefresh.cancel(false);keyRefresh=null;}
  javax.net.ssl.HttpsURLConnection p=publicProbe;if(p!=null)p.disconnect();
  KickPhoneSystemDns r=systemDns;systemDns=null;if(r!=null)r.close();
 }
 private synchronized void closeNative(){KickPhoneTunnelHandle t=tunnel;tunnel=null;if(t!=null)t.close();}
 private int getStatus(int port)throws IOException{
  // Probe only our numeric localhost socket. Do not relax Android cleartext network policy.
  try(Socket socket=new Socket()){
   socket.connect(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),port),2000);socket.setSoTimeout(2000);
   OutputStream out=socket.getOutputStream();out.write(("GET "+KickPhoneWebhook.PATH+" HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII));out.flush();
   byte[] line=new byte[96];int n=0;InputStream in=socket.getInputStream();while(n<line.length){int c=in.read();if(c<0||c=='\r'||c=='\n')break;line[n++]=(byte)c;}
   String status=new String(line,0,n,java.nio.charset.StandardCharsets.US_ASCII);if(!status.matches("HTTP/1.1 [0-9]{3} .*"))throw new IOException("local HTTP probe failed");return Integer.parseInt(status.substring(9,12));
  }
 }

 synchronized void tunnel(String token){
  if(!matches(token)||!(phase==Phase.VERIFIED||phase==Phase.EXPIRED))return;
  if(!freshLive()){state(phase,"配信状況を再確認しています。同じ配信が確認できてから公開してください。");return;}
  state(Phase.STARTING,"公開中継を開始しています");run(()->{
   try{
    KickPhoneWebhook h=new KickPhoneWebhook(0,channel.id,channel.slug,streamStartMillis,Collections.emptySet(),key,(kind,text)->{
     if(expected(Phase.READY)&&freshLive()&&connected()&&SpeechSettings.notificationEnabled(context,kind))sink.accept(kind,text);
    },System::currentTimeMillis);
    synchronized(this){if(stopped){h.close();return;}webhook=h;}
    h.start();if(getStatus(h.port())!=404)throw new IOException("listener verification");
    synchronized(this){if(stopped)return;int attempt=++publication;tunnel=platform.tunnel(context,h.port(),(sign,value)->nativeSignal(attempt,sign,value));tunnel.start();}
   }catch(Exception e){fail("公開中継の準備に失敗しました。");}
  });
 }
 private void nativeSignal(int attempt,KickPhoneNativeTunnel.Signal signal,String value){
  // A child exiting during long DNS wait must cancel promptly, not wait for queued callback.
  if(signal==KickPhoneNativeTunnel.Signal.EXITED)synchronized(this){
   if(expected(Phase.STARTING)&&attempt==publication&&tunnel!=null){closeEndpoint();closeNative();url="";state(Phase.EXPIRED,"公開中継が終了しました。必要なら再度開始してください。");return;}
  }
  run(()->{
   if(stopped||attempt!=publication||tunnel==null)return;
   switch(signal){
   case READY:
    if(!expected(Phase.STARTING))return;
    try{
     if(!platform.validUrl(value)){fail("公開URLを確認できませんでした。");return;}
     KickPhoneWebhook h=webhook;if(h==null){fail("公開待受が終了しました。");return;}
     KickPhoneDnsWait.End result=platform.proof(()->verifyPublic(value,h.probeTag(),attempt));
     if(!expected(Phase.STARTING)||attempt!=publication)return;
     if(result.cancelled&&tunnel!=null&&!tunnel.childAlive()){closeEndpoint();closeNative();url="";state(Phase.EXPIRED,"公開中継が終了しました。必要なら再度開始してください。");return;}
     if(!result.ok()){fail("公開URLに接続できませんでした。DNS登録の遅延やネットワーク障害が考えられます。時間をおいて再試行してください。");return;}
     synchronized(this){if(!expected(Phase.STARTING)||attempt!=publication)return;url=value;}
     state(Phase.WEBHOOK,"公開URLを取得しました。Kick開発者設定のWebhookへ保存してください。");
    }catch(Exception e){if(expected(Phase.STARTING)&&attempt==publication)fail("公開接続を確認できませんでした。");}
    break;
   case DISCONNECTED:
    if(expected(Phase.READY)||expected(Phase.WEBHOOK)||expected(Phase.CONFIRM)){resumePhase=phase;pauseSpeech.run();state(Phase.RECONNECTING,"接続が切断されました。同じURLの復帰を待っています。");}break;
   case RECONNECTED:
    if(expected(Phase.RECONNECTING)&&resumePhase!=null){Phase p=resumePhase;resumePhase=null;state(p,p==Phase.READY?"同じURLで接続を復帰しました。":"接続を復帰しました。設定を続けてください。");}break;
   case START_ERROR:fail("公開中継を開始できませんでした。通信環境を確認してください。");break;
   case EXITED:pauseSpeech.run();closeEndpoint();closeNative();url="";state(Phase.EXPIRED,"公開URLが終了しました。新しいURLの発行・Webhook設定が必要です。");break;
   }
  });
 }
 private KickPhoneDnsWait.End verifyPublic(String address,String tag,int attempt)throws Exception{
  String host=new URL(address).getHost();
  if(!host.matches("[a-z0-9-]{3,120}\\.trycloudflare\\.com"))throw new IOException("invalid host");
  KickPhoneSystemDns resolver=new KickPhoneSystemDns();
  synchronized(this){if(!expected(Phase.STARTING)){resolver.close();return new KickPhoneDnsWait.End(null,null,true);}systemDns=resolver;}
  ScheduledFuture<?> watchdog=timers.schedule(()->{synchronized(this){if(expected(Phase.STARTING)&&attempt==publication)fail("公開DNS登録待ちが時間切れになりました。");}},905,TimeUnit.SECONDS);
  try{return KickPhoneDnsWait.run(900000,android.os.SystemClock::elapsedRealtime,Thread::sleep,
    ()->expected(Phase.STARTING)&&attempt==publication&&tunnel!=null&&tunnel.childAlive(),
    timeout->resolver.resolve(host,timeout),timeout->publicAttempt(address,tag,timeout),o->{if(expected(Phase.STARTING)){
      long sec=o.elapsed/1000;state(Phase.STARTING,o.http!=null?"公開URLの接続を確認中（"+sec+"秒）":"CloudflareのDNS登録待ち（"+sec+"秒 / 最大15分）。いつでも停止できます。");
    }});
  }finally{watchdog.cancel(false);resolver.close();synchronized(this){if(systemDns==resolver)systemDns=null;}}
 }
 private KickPhonePublicProbe.Result publicAttempt(String address,String tag,int timeout){
  javax.net.ssl.HttpsURLConnection h=null;
  try{
   if(stopped)return new KickPhonePublicProbe.Result(KickPhonePublicProbe.Kind.CANCELLED,0);
   h=(javax.net.ssl.HttpsURLConnection)new URL(address).openConnection();publicProbe=h;if(stopped)return new KickPhonePublicProbe.Result(KickPhonePublicProbe.Kind.CANCELLED,0);
   h.setInstanceFollowRedirects(false);h.setUseCaches(false);h.setConnectTimeout(timeout);h.setReadTimeout(timeout);h.setRequestProperty("Cache-Control","no-cache");h.setRequestProperty("Accept","application/json");h.setRequestProperty("Accept-Encoding","identity");
   int code=h.getResponseCode();
   if(code>=300&&code<400)return new KickPhonePublicProbe.Result(KickPhonePublicProbe.Kind.REDIRECT,code);
   if(code!=404)return new KickPhonePublicProbe.Result(KickPhonePublicProbe.Kind.HTTP,code);
   String returned=h.getHeaderField(KickPhoneWebhook.PROBE_HEADER);
   if(tag.equals(returned))return new KickPhonePublicProbe.Result(KickPhonePublicProbe.Kind.OK_HEADER,404);
   if(returned!=null)return new KickPhonePublicProbe.Result(KickPhonePublicProbe.Kind.ORIGIN_MISMATCH,404);
   try(InputStream in=h.getErrorStream()){
    if(in!=null){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] bytes=new byte[256];
     for(int n;(n=in.read(bytes))>=0;){if(out.size()+n>256)return new KickPhonePublicProbe.Result(KickPhonePublicProbe.Kind.ORIGIN_MISMATCH,404);out.write(bytes,0,n);}
     if(java.util.Arrays.equals(out.toByteArray(),KickPhoneWebhook.REJECT))return new KickPhonePublicProbe.Result(KickPhonePublicProbe.Kind.OK_BODY,404);
    }
   }
   return new KickPhonePublicProbe.Result(KickPhonePublicProbe.Kind.ORIGIN_MISMATCH,404);
  }catch(java.net.UnknownHostException e){return new KickPhonePublicProbe.Result(KickPhonePublicProbe.Kind.DNS,0);}
   catch(javax.net.ssl.SSLException e){return new KickPhonePublicProbe.Result(KickPhonePublicProbe.Kind.TLS,0);}
   catch(java.net.SocketTimeoutException e){return new KickPhonePublicProbe.Result(KickPhonePublicProbe.Kind.TIMEOUT,0);}
   catch(java.net.ConnectException|java.net.NoRouteToHostException e){return new KickPhonePublicProbe.Result(KickPhonePublicProbe.Kind.CONNECT,0);}
   catch(IOException|SecurityException e){return new KickPhonePublicProbe.Result(KickPhonePublicProbe.Kind.IO,0);}
  finally{if(h!=null){h.disconnect();if(publicProbe==h)publicProbe=null;}}
 }

 synchronized void webhookSaved(String token){
  if(!matches(token)||!expected(Phase.WEBHOOK)||!connected())return;
  if(!freshLive()){state(Phase.WEBHOOK,"同じ配信の確認ができてから設定を続けてください。");return;}
  state(Phase.LOOKUP,"購読登録状況を確認しています");run(()->{
   try{Set<String> existing=api.subscriptions(channel.id);if(stopped)return;
    Set<String> gifts=Set.of();if(wantGift)try{gifts=api.subscriptions(channel.id,KickPhoneApi.GIFT_EVENT);}catch(IOException ignored){}
    Set<String> points=Set.of();if(wantPoints)try{points=api.subscriptions(channel.id,KickPhoneApi.POINTS_EVENT);}catch(IOException ignored){}
    if(stopped)return;
    if(existing.isEmpty()||wantGift&&gifts.isEmpty()||wantPoints&&points.isEmpty())state(Phase.CONFIRM,"未登録の購読があります。登録を確認してください。");
    else ready(existing,gifts,points,"登録済み購読を再利用しました。");
   }catch(Exception e){fail("購読状況を確認できませんでした。");}
  });
 }
 synchronized void subscribe(String token){subscribe(token,wantGift||wantPoints);}
 synchronized void subscribe(String token,boolean includeNotifications){
  if(!matches(token)||!expected(Phase.CONFIRM)||!connected())return;
  if(!freshLive()){state(Phase.CONFIRM,"同じ配信の確認ができてから登録してください。");return;}
  state(Phase.SUBSCRIBING,"コメント購読を登録しています");run(()->{
   try{Set<String> ids=api.subscribeConfirmed(channel.id,true);if(stopped)return;
    Set<String> gifts=Set.of(),points=Set.of();boolean giftRequested=wantGift&&includeNotifications,pointsRequested=wantPoints&&includeNotifications;
    if(giftRequested)try{gifts=api.subscribeConfirmed(channel.id,KickPhoneApi.GIFT_EVENT,true);}catch(IOException ignored){}
    if(!stopped&&pointsRequested)try{points=api.subscribeConfirmed(channel.id,KickPhoneApi.POINTS_EVENT,true);}catch(IOException ignored){}
    if(!stopped)ready(ids,gifts,points,giftRequested&&gifts.isEmpty()||pointsRequested&&points.isEmpty()?"コメント購読を確認しました。一部の通知購読は未確認です。":"コメント購読を確認しました。");}
   catch(KickPhoneApi.Failure e){fail("購読登録 HTTP "+e.status+"：Webhook設定とイベント権限を確認してください。");}
   catch(Exception e){fail("購読登録を確認できませんでした。Kick側の登録状況を確認してください。");}
  });
 }
 private synchronized void ready(Set<String> ids,Set<String> gifts,Set<String> points,String msg)throws Exception{
  if(stopped)return;KickPhoneWebhook h=webhook;if(h==null)throw new IllegalStateException("listener gone");
  if(!Collections.disjoint(ids,gifts)||gifts.size()>16){gifts=Set.of();msg="ギフト購読は未確認です。";}
  if(!Collections.disjoint(ids,points)||points.size()>16){points=Set.of();msg="チャンネルポイント購読は未確認です。";}
  if(!Collections.disjoint(gifts,points)){gifts=Set.of();points=Set.of();msg="通知購読は未確認です。";}
  h.activate(ids,gifts,points);readyIds=Set.copyOf(ids);readyGiftIds=Set.copyOf(gifts);readyPointIds=Set.copyOf(points);state(Phase.READY,msg+" 新着コメント待ち。");
  keyRefresh=timers.scheduleWithFixedDelay(()->run(()->{if(!stopped&&api!=null&&webhook==h)try{PublicKey k=api.publicKey();if(!stopped&&webhook==h)h.rotateKey(k);}catch(Exception ignored){} }),1,1,TimeUnit.HOURS);
  platform.afterReady(h.port());
 }
 synchronized void checkSubscription(String token){
  if(!matches(token)||!expected(Phase.READY)||checkingSubscription)return;
  checkingSubscription=true;KickPhoneWebhook endpoint=webhook;Set<String> ids=readyIds,gifts=readyGiftIds,points=readyPointIds;
  state(Phase.READY,"購読状況を確認中（設定変更なし）");run(()->{
   String msg;try{Set<String> actual=api.subscriptions(channel.id);
    if(actual.isEmpty())msg="購読が見つかりません。停止してWebhook設定を確認してください。";
    else if(!actual.equals(ids))msg="購読が変更されました。停止して接続手順をやり直してください。";
    else if(!gifts.isEmpty()&&!api.subscriptions(channel.id,KickPhoneApi.GIFT_EVENT).equals(gifts))msg="通常コメント購読は確認済みです。ギフト購読の状況を確認してください。";
    else if(wantGift&&gifts.isEmpty())msg="通常コメント購読は確認済みです。ギフト購読は未確認です。";
    else if(!points.isEmpty()&&!api.subscriptions(channel.id,KickPhoneApi.POINTS_EVENT).equals(points)||wantPoints&&points.isEmpty())msg="通常コメント購読は確認済みです。チャンネルポイント購読は未確認です。";
    else msg="購読を確認しました。新着が届かない場合はKick側の配送遅延も考えられます。";
   }catch(Exception e){msg="購読状況を確認できませんでした。";}
   synchronized(this){checkingSubscription=false;if(expected(Phase.READY)&&webhook==endpoint)state(Phase.READY,msg);}
  });
 }
 @Override public synchronized void close(){
  if(stopped)return;stopped=true;phase=Phase.STOPPED;liveConfirmed=false;credentials=null;
  closeEndpoint();closeNative();closeApi();timers.shutdownNow();worker.shutdownNow();url="";
  if(current==this){current=null;last=new State(id,Phase.STOPPED,"停止しました。","");}
 }
}
