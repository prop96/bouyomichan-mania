package jp.nicoreader;
import java.util.List;

import android.app.*;
import android.content.*;
import android.os.*;
import android.util.Log;
import java.util.concurrent.*;

public final class SingleService extends Service {
 private final ThreadPoolExecutor worker=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(24));
 private final Handler main=new Handler(Looper.getMainLooper());
 private volatile int generation;
 private volatile int speechGeneration, manualReset;
 private int watchVersion;
 private volatile boolean receiving; 
 static final String CLEAR="jp.nicoreader.bouyomisingle.CLEAR";
 private LiveComments live;
 private TwitComments twit;
 private KickComments kick;
 private KickPhoneSession phone;
 private SingleVoice engine;
 private final SpeechLookahead<SpeechJob,PrefetchKey,PrefetchedAudio> lookahead=new SpeechLookahead<>();
 private String program="";
 private String terminal=null;
 // This is a timed CPU lease only. It cannot bypass Android Doze network restrictions.
 private final ReadingAwakeController awake=new ReadingAwakeController(()->{
  PowerManager pm=getSystemService(PowerManager.class);
  if(pm==null)throw new IllegalStateException("Power manager unavailable");
  PowerManager.WakeLock lock=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"BouyomichanMania:ActiveReading");
  lock.setReferenceCounted(false);
  return new ReadingAwakeController.Lease(){
   public void take(long ms){lock.acquire(ms);}
   public boolean held(){return lock.isHeld();}
   public void drop(){lock.release();}
  };
 },SystemClock::elapsedRealtime);
 private boolean awakeListening;
 private final SharedPreferences.OnSharedPreferenceChangeListener awakePref=(prefs,key)->{
  if(key!=null&&!key.equals(SpeechSettings.BACKGROUND_AWAKE_KEY))return;
  final int run=generation;main.post(()->{
   if(receiving&&run==generation){
    awake.enabled(run,prefs.getBoolean(SpeechSettings.BACKGROUND_AWAKE_KEY,true));
    scheduleAwake(run);
   }
  });
 };
 private final Runnable awakePulse=()->{
  int run=generation;
  if(!receiving)return;
  if(phone!=null&&!phone.readyForWake())awake.verified(run,false);
  else awake.pulse(run);
  scheduleAwake(run);
 };
 private void beginAwake(int run){
  SharedPreferences p=SpeechSettings.prefs(this);
  awake.begin(run,p.getBoolean(SpeechSettings.BACKGROUND_AWAKE_KEY,true));
  if(!awakeListening)try{p.registerOnSharedPreferenceChangeListener(awakePref);awakeListening=true;}
  catch(RuntimeException unavailable){awake.enabled(run,false);}
 }
 private void scheduleAwake(int run){
  main.removeCallbacks(awakePulse);
  if(receiving&&run==generation&&awake.shouldPulse(run))main.postDelayed(awakePulse,ReadingAwakeController.CHECK_MS);
 }
 private void wakeReady(int run,boolean ready){
  if(!receiving||run!=generation)return;
  awake.verified(run,ready);scheduleAwake(run);
 }
 private void endAwake(){
  main.removeCallbacks(awakePulse);awake.endAll();
  if(awakeListening){awakeListening=false;try{SpeechSettings.prefs(this).unregisterOnSharedPreferenceChangeListener(awakePref);}catch(RuntimeException ignored){}}
 }
 public IBinder onBind(Intent in){return null;}
 private void closeSources(){
  if(live!=null){live.close();live=null;}
  if(twit!=null){twit.close();twit=null;}
  if(kick!=null){kick.close();kick=null;}
  if(phone!=null){phone.close();phone=null;}
 }
 @Override public int onStartCommand(Intent intent,int flags,int id){
  if(intent==null){stopSelf();return START_NOT_STICKY;}
  if(CLEAR.equals(intent.getAction())){
   if(receiving){manualReset++;clearSpeech("読み上げ待ちをクリアしました。新しいコメントから再開します");}
   else stopSelf();
   return START_NOT_STICKY;
  }
  String action=intent.getAction();
  if(action!=null&&action.startsWith("PHONE_")){
   String token=intent.getStringExtra("phone_session");
   if(receiving&&phone!=null&&phone.matches(token)){
    switch(action){case "PHONE_TUNNEL":phone.tunnel(token);break;case "PHONE_WEBHOOK":phone.webhookSaved(token);break;
     case "PHONE_SUBSCRIBE":phone.subscribe(token);break;case "PHONE_SUBSCRIBE_CHAT_ONLY":phone.subscribe(token,false);break;case "PHONE_CHECK_SUBSCRIPTION":phone.checkSubscription(token);break;}
   }else if(!receiving)stopSelf(id);
   return START_NOT_STICKY;
  }
  if(!ReadingStartPermit.ACTION.equals(intent.getAction())){
   if(!receiving)stopSelf(id);return START_NOT_STICKY;
  }
  String tc=intent.getStringExtra("twit_channel");
  String pc=intent.getStringExtra("kick_phone_channel");
  String kc=intent.getStringExtra("kick_channel");
  boolean isPhone=KickComments.validChannel(pc);if(isPhone)kc=pc;
  String nico=intent.getStringExtra("program");
  String user=intent.getStringExtra("nico_user");
  final boolean fixture=BuildConfig.LOCAL_FIXTURE&&intent.getBooleanExtra("twit_fixture",false);
  if(fixture)tc="fixture_test";
  final boolean isKick=KickComments.validChannel(kc);
  final boolean isTwit=!isKick&&TwitComments.validChannel(tc);
  final boolean isUser=user!=null&&user.matches("[0-9]{1,14}");
  String verified=intent.getStringExtra("verified_program");
  String field=isKick?(isPhone?"kick_phone_channel":"kick_channel"):isTwit?"twit_channel":isUser?"nico_user":"program";
  String target=isKick?kc:isTwit?tc:isUser?user:nico;
  String bound=field.equals("nico_user")||field.equals("twit_channel")||field.equals("kick_channel")||field.equals("kick_phone_channel")?verified:"";
  boolean validTarget=isKick||isTwit||isUser&&verified!=null&&verified.matches("lv[0-9]{1,14}")||nico!=null&&nico.matches("lv[0-9]{1,14}");
  if(!validTarget||target==null||isUser&&(verified==null||!verified.matches("lv[0-9]{1,14}"))||isTwit&&(verified==null||!verified.matches("[0-9]{1,32}"))||isPhone&&(verified==null||!KickStreamGuard.validId(verified))||isKick&&verified!=null&&!verified.isEmpty()&&!KickStreamGuard.validId(verified)||
      !ReadingStartPermit.consume(intent.getStringExtra(ReadingStartPermit.EXTRA),ReadingStartPermit.key(field,target,bound),android.os.SystemClock.elapsedRealtime())){
   if(!receiving)stopSelf(id);return START_NOT_STICKY;
  }
  if(receiving)return START_NOT_STICKY;
  final int run=++generation;
  terminal=null;closeSources();clearSpeech("");
  program=isKick?"Kick "+kc:isTwit?"ツイキャス "+tc:isUser?"ニコ生 ユーザー "+user:nico;
  receiving=true;
  ReadingState.start(program);
  getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("reading","コメント読み上げ",NotificationManager.IMPORTANCE_LOW));
  startForeground(19,note("接続を開始しています"),android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
  if(SingleActivity.installed(this)==null){stopSelf();return START_NOT_STICKY;}
  beginAwake(run); // No acquisition until the corresponding live receive route is verified.
  if(isKick){
   if(isPhone){
    KickPhoneCredentials c=KickPhoneCredentials.get(this);if(c==null){finish("Kick：スマホ中継の連携情報がありません。");return START_NOT_STICKY;}
    phone=new KickPhoneSession(this,kc,verified,c,(kind,text)->submit(run,kind,text),
      meta->main.post(()->{if(run==generation&&receiving)ReadingState.kickInfo(meta);}),
      msg->main.post(()->{if(run==generation&&receiving){wakeReady(run,phone!=null&&phone.readyForWake());update(msg);}}),
      msg->main.post(()->{if(run==generation&&receiving)finish(msg);}),
      ()->main.post(()->{if(run==generation&&receiving){wakeReady(run,false);manualReset++;clearSpeech("");}}));
    phone.start();return START_NOT_STICKY;
   }
   KickRelayConfig config=KickRelayConfig.get(this);
   if(config==null){finish("Kick：中継設定がありません");return START_NOT_STICKY;}
   kick=new KickComments(this,kc,config,verified==null?"":verified,s->submit(run,"viewer",s),s->main.post(()->{
     if(run==generation)kickStatus(s);
   }),s->submit(run,"operator",s),s->submit(run,"gift",s),s->submit(run,"points",s),meta->main.post(()->{if(run==generation)ReadingState.kickInfo(meta);}));
   kick.start();
  }else if(isTwit){
   String token=fixture?"fixture-only":TwitAuth.token(this);
   if(token==null){finish("ツイキャス：連携情報がありません");return START_NOT_STICKY;}
   twit=new TwitComments(tc,token,verified,s->submit(run,"viewer",s),s->main.post(()->{
    if(run==generation)twitStatus(s);
   }),s->submit(run,"operator",s),meta->main.post(()->{if(run==generation)ReadingState.info(meta);}));
   twit.start();
  }else if(isUser)watch(run,verified,user);
  else watch(run,nico,null);
  return START_NOT_STICKY;
 }
 private void watch(int run,String id,String user){
  if(live!=null)live.close();
  ReadingState.program(id);
  update("ニコ生：番組に接続しています");
  final int watch=++watchVersion;
  live=new LiveComments(id,s->submit(run,watch,"viewer",s),s->main.post(()->{
   if(run!=generation||watch!=watchVersion)return;
   wakeReady(run,"NDGR接続済み".equals(s));
   if("番組終了".equals(s)||"配信未開始・読み上げ停止".equals(s)||"配信状態未確認・読み上げ停止".equals(s)||s.startsWith("匿名視聴不可")||s.startsWith("待機期限終了"))finish(s);
   else update(s);
  }),s->submit(run,watch,"operator",s),meta->main.post(()->{
   if(run==generation&&watch==watchVersion)ReadingState.info(meta);
  }));
  live.start();
 }
 private Notification note(String text){
  PendingIntent open=PendingIntent.getActivity(this,1,new Intent(this,SingleActivity.class),
   PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
  return new Notification.Builder(this,"reading").setSmallIcon(R.drawable.ic_notification_lips)
   .setContentTitle("棒読みちゃんマニア "+program).setContentText(text).setContentIntent(open).setOngoing(true).build();
 }
 private void finish(String message){
  terminal=message;
  endAwake();
  generation++;watchVersion++;receiving=false;closeSources();clearSpeech("");
  ReadingState.stop(message);
  Log.i("SingleBouyomi",message);
  stopSelf();
 }
 // Android 13+ uses the mandatory foreground-service notification; no POST_NOTIFICATIONS request is made.
 @android.annotation.SuppressLint("NotificationPermission")
 private void update(String message){
  ReadingState.phase(message);
  Log.i("SingleBouyomi",message);
  if(android.os.Build.VERSION.SDK_INT<android.os.Build.VERSION_CODES.TIRAMISU) getSystemService(NotificationManager.class).notify(19,note(message));
 }
 private void kickStatus(String state){
  wakeReady(generation,"Kick: receiving comments".equals(state)||"Kick: receiving comments without notifications".equals(state)||"Kick: cursor reset".equals(state));
  if(state.matches("Kick: dynamic start http [0-9]{3}")){
   finish("Kick：PC中継が開始できませんでした（HTTP "+state.substring(state.length()-3)+"）。PC中継の状態を確認して、もう一度手動で開始してください");return;
  }
  switch(state){
   case "Kick: verifying":update("Kick：中継サーバーに接続中");break;
   case "Kick: relay not ready":update("Kick：PC中継が準備中です");break;
   case "Kick: receiving comments":update("Kick：接続済み。新しいコメントを待っています");break;
   case "Kick: receiving comments without notifications":update("Kick：通常コメント受信中。一部の通知購読は未確認です（PC中継ツールの更新・権限を確認してください）。");break;
   case "Kick: live status unknown":clearSpeech("");update("Kick：配信状況が未確認です。同じ配信の確認まで新着コメントを保留します。");break;
   case "Kick: stream ended or changed":finish("Kick：配信終了・読み上げ停止");break;
   case "Kick: legacy relay reading":update("Kick：旧PC中継・終了の自動検出不可。停止は手動で行ってください。");break;
   case "Kick: cursor reset":update("Kick：中継が再起動しました。新しいコメントから再開");break;
   case "Kick: authorization required":finish("Kick：中継トークンが無効です。設定を確認してください");break;
   case "Kick: dynamic start timeout":finish("Kick：PC中継の開始応答が時間内に届きませんでした。PCと通信の状態を確認して、もう一度手動で開始してください");break;
   case "Kick: dynamic start transport":finish("Kick：PC中継との開始通信に失敗しました。接続状態を確認して、もう一度手動で開始してください");break;
   case "Kick: dynamic start storage failed":finish("Kick：開始情報を保存できませんでした。中継設定を確認して、もう一度手動で開始してください");break;
   case "Kick: dynamic start invalid ack":finish("Kick：PC中継から対象配信の正しい開始応答を確認できませんでした。もう一度手動で開始してください");break;
   case "Kick: dynamic start failed":finish("Kick：対象配信の読み上げ開始を確認できませんでした。もう一度手動で開始してください");break;
   case "Kick: dynamic start conflict":finish("Kick：配信は続いている可能性がありますが、中継の開始を確認できません。少し待ってからもう一度開始してください。");break;
   case "Kick: previous session cleanup failed":finish("Kick：前回の中継を終了できません。PC中継との通信を確認し、少し待ってから開始してください。");break;
   case "Kick: channel mismatch":finish("Kick：PC中継の対象と一致しません。新しい中継ツールへの更新を確認してください");break;
   default:update("Kick：中継サーバーに接続できません。再試行します");break;
  }
 }
 private void twitStatus(String progress){
  if(progress.startsWith("TwitCasting: snapshot ")){
   String[] n=progress.substring("TwitCasting: snapshot ".length()).split("[|]",-1);
   if(n.length==4)ReadingState.api("API応答 "+n[0]+"件 ／ 今回の新着 "+n[2]+"件"
    +(n[1].equals("-1")?"":" ／ 放送の累計 "+n[1]+"件")
    +(n[3].equals("0")?"":" ／ 対象外 "+n[3]+"件"));
   return;
  }
  Log.i("SingleBouyomi",progress);
  wakeReady(generation,"TwitCasting: receiving comments".equals(progress));
  if(progress.startsWith("TwitCasting: movie ")){
   clearSpeech("");ReadingState.api("");ReadingState.program(progress.substring("TwitCasting: movie ".length()));
   return;
  }
  switch(progress){
   case "TwitCasting: verifying":update("ツイキャス：公式APIで連携を確認中");break;
   case "TwitCasting: waiting for live":
   case "TwitCasting: broadcast ended":finish("ツイキャス：配信終了・読み上げ停止");break;
   case "TwitCasting: receiving comments":update("ツイキャス：接続済み。新しいコメントを待っています");break;
   case "TwitCasting: authorization required":finish("ツイキャス：連携が無効です。連携を削除してから連携し直してください");break;
   case "TwitCasting: access denied":update("ツイキャス：コメント取得権限がありません（HTTP 403）");break;
   case "TwitCasting: channel not found":finish("ツイキャス：配信者IDが見つかりません");break;
   case "TwitCasting: rate limited; retrying":update("ツイキャス：取得制限で待機中。後で再試行します");break;
   case "TwitCasting: connection interrupted; retrying":update("ツイキャス：接続できません。再試行します");break;
   default:update("ツイキャス：API応答エラー。再試行します");
  }
 }
 private void clearSpeech(String note){
  speechGeneration++;
  lookahead.cancel();
  worker.getQueue().clear();
  ReadingState.cleared(note);
 }
 private boolean valid(int run,int epoch){return receiving&&ReadingState.active()&&run==generation&&epoch==speechGeneration;}
 private final class SpeechJob implements Runnable {
  final int run, epoch;
  final String kind, text;
  SpeechJob(int run,int epoch,String kind,String text){
   this.run=run;this.epoch=epoch;this.kind=kind;this.text=text;
  }
  boolean enabled(SpeechSettings opts){return kind.equals("gift")?opts.kickGift:kind.equals("points")?opts.kickPoints:kind.equals("operator")?opts.operator:opts.viewer;}
  @Override public void run(){speak(this);}
 }
 private long pendingCharacters(int run,int epoch,SpeechSettings opts){return pendingCharacters(run,epoch,opts,null);}
 private long pendingCharacters(int run,int epoch,SpeechSettings opts,SpeechJob excluded){
  long total=0;
  // Snapshot the bounded queue. The job already taken by this worker is not in it.
  for(Object entry:worker.getQueue().toArray()){
   SpeechJob next=(SpeechJob)entry;
   if(next!=excluded&&next.run==run&&next.epoch==epoch&&next.enabled(opts))
    total+=SpeechRules.limitLines(next.text,opts.limit).length();
  }
  return total;
 }
 private void submit(int run,String kind,String s){submit(run,0,kind,s);}
 private void submit(int run,int watch,String kind,String s){
  if(run!=generation||s==null||s.isBlank())return;
  final int receivedEpoch=manualReset;
  main.post(()->{
   if(!receiving||!ReadingState.active()||run!=generation||(watch!=0&&watchVersion!=watch))return;
   ReadingState.incoming();
   // If a reset was processed before this callback, discard this pre-reset receipt.
   if(receivedEpoch!=manualReset)return;
   if(!SpeechSettings.notificationEnabled(this,kind))return;
   final int epoch=speechGeneration;
   try{
    worker.execute(new SpeechJob(run,epoch,kind,s));
    // If a newly accepted receipt changes the prospective speed, cancel stale generation now.
    // A dropped item never changes the pending-character curve. No prefs I/O or renderer wait here.
    try{if(lookahead.invalidateIf((job,key)->{
     if(worker.getQueue().peek()!=job||!key.opts.autoSpeed||!valid(job.run,job.epoch))return false;
     long count=pendingCharacters(job.run,job.epoch,key.opts,job);
     int nextBase=AutoSpeed.resolve(key.opts.values[0],true,count,key.opts.autoStart,key.opts.autoRate,key.opts.autoMax);
     return nextBase!=key.base&&worker.getQueue().peek()==job;
    })&&BuildConfig.LOCAL_FIXTURE)Log.i("SingleBouyomi","PREFETCH_STALE_SPEED");}
    catch(RuntimeException unavailable){if(BuildConfig.LOCAL_FIXTURE)Log.w("SingleBouyomi","PREFETCH_SKIP",unavailable);}
   }
   catch(RejectedExecutionException full){ReadingState.outcome(false,"読み上げが混雑しています。一部のコメントを省きました");}
   ReadingState.pending(worker.getQueue().size());
  });
 }
 private static final class PrefetchKey{
  final SpeechSettings opts;final int base;
  PrefetchKey(SpeechSettings opts,int base){this.opts=opts;this.base=base;}
  @Override public boolean equals(Object o){
   if(!(o instanceof PrefetchKey))return false;PrefetchKey k=(PrefetchKey)o;SpeechSettings a=opts,b=k.opts;
   return base==k.base&&a.tags==b.tags&&a.viewer==b.viewer&&a.operator==b.operator&&a.kickGift==b.kickGift&&a.kickPoints==b.kickPoints&&a.dictionary==b.dictionary&&
    a.autoSpeed==b.autoSpeed&&a.contextual==b.contextual&&a.autoStart==b.autoStart&&a.autoRate==b.autoRate&&a.autoMax==b.autoMax&&
    a.mask==b.mask&&a.voice==b.voice&&a.limit==b.limit&&a.allowed==b.allowed&&a.custom.equals(b.custom)&&java.util.Arrays.equals(a.values,b.values);
  }
  @Override public int hashCode(){return java.util.Objects.hash(base,opts.tags,opts.viewer,opts.operator,opts.kickGift,opts.kickPoints,opts.dictionary,opts.autoSpeed,opts.contextual,
   opts.autoStart,opts.autoRate,opts.autoMax,opts.mask,opts.voice,opts.limit,opts.allowed,opts.custom,java.util.Arrays.hashCode(opts.values));}
 }
 private static final class PrefetchedAudio{
  final SpeechRules.Part part;final String symbols;final byte[] wav;
  PrefetchedAudio(SpeechRules.Part p,String s,byte[] w){part=p;symbols=s;wav=w;}
 }
 private PrefetchedAudio prepareNext(SpeechJob job,SpeechSettings opts,int base,java.util.function.BooleanSupplier cancelled)throws Exception{
  SpeechPlaybackPlan.check(cancelled);
  String s=job.text;if(s.length()>128)return null;
  boolean contextual=opts.contextual&&opts.dictionary&&opts.custom.isEmpty()&&!SpeechRules.hasExplicitTag(s,opts.limit);
  List<SpeechRules.Part> parts=SpeechRules.split(s,SpeechSettings.notification(job.kind)?0:opts.activeMask(),opts.profile(opts.voice,base),opts.limit);
  if(parts.size()!=1)return null;
  SpeechRules.Part part=parts.get(0);
  if(part.reverb!=PcmReverb.NONE)return null;
  String literalSource=TrustedQuestionSpace.eligibleSource(s,parts,contextual);
  SingleVoice.ReadPlan plan=engine.plan(part.text,opts.dictionary,opts.custom,contextual,literalSource,opts.contextual,
    opts.contextual&&TrustedKatakanaText.safeSource(s),SpeechPlaybackPlan.capacity(part));
  SpeechPlaybackPlan.check(cancelled);
  List<String> baseline=TrustedTagBoundary.apply(part,plan.chunks,opts.dictionary&&opts.custom.isEmpty());
  // Exactly the ordinary single-native path; never duplicate a timeline, a deferred group or a long plan speculatively.
  if(baseline.size()!=1||plan.nasalRestored||plan.multiLongRestored)return null;
  String symbols=baseline.get(0);
  if(symbols.getBytes(AquesPronunciation.CP932).length>AquesPronunciation.MAX_CHUNK_BYTES)return null;
  // The optional primary uses exactly the same guarded path as normal playback.
  // A failed revised call falls through to the original symbols; cancellation propagates.
  SpeechPlaybackPlan.Prepared age=SpeechPlaybackPlan.tryAgePrimary(engine,part,plan,baseline,opts.dictionary&&opts.custom.isEmpty(),cancelled);
  if(age==null)age=SpeechPlaybackPlan.tryScriptPrimary(engine,part,plan,baseline,opts.dictionary&&opts.custom.isEmpty(),cancelled);
  byte[] wav;
  if(age!=null){symbols=age.calls.get(0);wav=age.wav;}
  else wav=PcmReverb.apply(engine.synth(part.voice,symbols,part.speed),part.reverb);
  SpeechPlaybackPlan.check(cancelled);
  if(wav.length>1024*1024)return null;
  return new PrefetchedAudio(part,symbols,wav);
 }
 private static final class PrefetchWindow{boolean open=true;}
 private void offerNext(SpeechJob current,PrefetchWindow window){
  if(!valid(current.run,current.epoch))return;
  Object head=worker.getQueue().peek();
  if(!(head instanceof SpeechJob))return;
  SpeechJob next=(SpeechJob)head;
  if(next.run!=current.run||next.epoch!=current.epoch||!valid(next.run,next.epoch)||next.text.length()>128)return;
  SpeechSettings opts=new SpeechSettings(this);
  if(!next.enabled(opts))return;
  long pending=opts.autoSpeed?pendingCharacters(next.run,next.epoch,opts,next):0;
  int base=AutoSpeed.resolve(opts.values[0],opts.autoSpeed,pending,opts.autoStart,opts.autoRate,opts.autoMax);
  PrefetchKey key=new PrefetchKey(opts,base);
  synchronized(window){
   if(!window.open||!valid(current.run,current.epoch)||worker.getQueue().peek()!=next)return;
   if(lookahead.offer(next,key,()->valid(next.run,next.epoch),cancelled->{
   long start=BuildConfig.LOCAL_FIXTURE?System.nanoTime():0;
   PrefetchedAudio prepared=prepareNext(next,opts,base,cancelled);
   if(BuildConfig.LOCAL_FIXTURE&&prepared!=null)Log.i("SingleBouyomi","PREFETCH_READY "+TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)+" "+prepared.wav.length);
   return prepared;
   })&&BuildConfig.LOCAL_FIXTURE)Log.i("SingleBouyomi","PREFETCH_OFFER");
  }
 }
 private void playAudio(SpeechJob job,byte[] wav,int pitch,int left,int right,boolean last,Runnable started)throws java.io.IOException,InterruptedException{
  long begin=BuildConfig.LOCAL_FIXTURE?System.nanoTime():0;PrefetchWindow window=new PrefetchWindow();
  try{
    if(!SpeechSettings.notificationEnabled(this,job.kind))throw new InterruptedException();
    SingleVoice.play(this,wav,pitch,left,right,()->!valid(job.run,job.epoch)||!SpeechSettings.notificationEnabled(this,job.kind),()->{
   if(BuildConfig.LOCAL_FIXTURE)Log.i("SingleBouyomi","PLAYER_START "+TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-begin)+" "+System.nanoTime());
   started.run();
   // Only launch after the final clip has started. All rendering of this comment is finished.
   if(last)try{offerNext(job,window);}catch(RuntimeException|LinkageError unavailable){
    if(BuildConfig.LOCAL_FIXTURE)Log.w("SingleBouyomi","PREFETCH_SKIP",unavailable);
   }
  });}finally{synchronized(window){window.open=false;}}
  if(BuildConfig.LOCAL_FIXTURE)Log.i("SingleBouyomi","PLAYER_END "+System.nanoTime());
 }
 private void speak(SpeechJob job){
  final int run=job.run, epoch=job.epoch;
  final String kind=job.kind, s=job.text;
  if(!valid(run,epoch))return;
  main.post(()->{if(valid(run,epoch))ReadingState.pending(worker.getQueue().size());});
  try{
   SpeechSettings opts=new SpeechSettings(this);
   if(!job.enabled(opts)){
    lookahead.cancel();
    outcome(run,epoch,false,"コメントを受信しましたが、棒読みちゃん設定で対象外です");
    Log.i("SingleBouyomi","FILTERED "+kind);return;
   }
   if(engine==null)engine=new SingleVoice(SingleActivity.installed(this),this,true);
   boolean played=false;
   Runnable started=()->main.post(()->{if(valid(run,epoch)){
    ReadingState.speaking(s);
    if(BuildConfig.LOCAL_FIXTURE)Log.i("SingleBouyomi","SPEAKING "+s);
   }});
   long pending=opts.autoSpeed?pendingCharacters(run,epoch,opts):0;
   int base=AutoSpeed.resolve(opts.values[0],opts.autoSpeed,pending,opts.autoStart,opts.autoRate,opts.autoMax);
   PrefetchedAudio ready=lookahead.take(job,new PrefetchKey(opts,base),()->valid(run,epoch));
   if(!valid(run,epoch))return;
   if(ready!=null){
    if(BuildConfig.LOCAL_FIXTURE){Log.i("SingleBouyomi","PREFETCH_HIT");Log.i("SingleBouyomi","PHONETIC "+ready.symbols);Log.i("SingleBouyomi","SPEED "+pending+" "+base+" "+ready.part.speed+" "+kind);}
    playAudio(job,ready.wav,ready.part.pitch,ready.part.left,ready.part.right,true,started);
    if(BuildConfig.LOCAL_FIXTURE)Log.i("SingleBouyomi","WAV_BYTES "+ready.wav.length);
    Log.i("SingleBouyomi","PLAYED "+kind+" "+SingleVoice.IDS[ready.part.voice]+" "+SingleVoice.sha(ready.wav));
    outcome(run,epoch,true,"直近のコメントを読み上げました");return;
   }
   boolean contextual=opts.contextual&&opts.dictionary&&opts.custom.isEmpty()&&!SpeechRules.hasExplicitTag(s,opts.limit);
   java.util.List<SpeechRules.Part> speechParts=SpeechRules.split(s,SpeechSettings.notification(kind)?0:opts.activeMask(),opts.profile(opts.voice,base),opts.limit);
   final String literalSource=TrustedQuestionSpace.eligibleSource(s,speechParts,contextual);
   for(int partAt=0;partAt<speechParts.size();){
    int end=Math.min(speechParts.size(),partAt+PcmTimeline.MAX_PIECES);SpeechTimeline.Prepared timeline=null;
    while(end-partAt>1){timeline=SpeechTimeline.prepare(engine,speechParts.subList(partAt,end),opts.dictionary,opts.custom,contextual,literalSource,opts.contextual,opts.contextual&&TrustedKatakanaText.safeSource(s),()->!valid(run,epoch));if(timeline!=null)break;end=partAt+(end-partAt)/2;}
    if(timeline!=null){
    if(BuildConfig.LOCAL_FIXTURE){
     Log.i("SingleBouyomi","TIMELINE_READY "+timeline.pieces.size()+" "+timeline.audio.rate+" "+timeline.audio.resampled);
     for(int i=0;i<timeline.pieces.size();i++){
      SpeechTimeline.Piece piece=timeline.pieces.get(i);SpeechRules.Part p=piece.part;
      Log.i("SingleBouyomi","TIMELINE_PART "+SingleVoice.IDS[p.voice]+" "+p.speed+" "+p.pitch+" "+p.left+" "+p.right+" "+piece.prepared.groups+" "+timeline.audio.boundaries[i]+" "+timeline.audio.boundaries[i+1]);
      for(String symbols:piece.prepared.calls){Log.i("SingleBouyomi","PHONETIC "+symbols);Log.i("SingleBouyomi","SPEED "+pending+" "+base+" "+p.speed+" "+kind);}
     }
    }
    playAudio(job,timeline.audio.wave,timeline.audio.pitch,timeline.audio.left,timeline.audio.right,end==speechParts.size(),started);
    if(BuildConfig.LOCAL_FIXTURE)Log.i("SingleBouyomi","TIMELINE_PLAYED "+timeline.audio.wave.length);
    for(SpeechTimeline.Piece piece:timeline.pieces)Log.i("SingleBouyomi","PLAYED "+kind+" "+SingleVoice.IDS[piece.part.voice]+" "+SingleVoice.sha(piece.prepared.wav));
    played=true;partAt=end;continue;
    }
    SpeechRules.Part part=speechParts.get(partAt++);
    if(!valid(run,epoch))return;
    try{
     boolean trustedTags=opts.dictionary&&opts.custom.isEmpty();
     SingleVoice.ReadPlan plan=engine.plan(part.text,opts.dictionary,opts.custom,contextual,literalSource,opts.contextual,opts.contextual&&TrustedKatakanaText.safeSource(s),SpeechPlaybackPlan.capacity(part));
     List<String> baseline=TrustedTagBoundary.apply(part,plan.chunks,trustedTags);
     SpeechPlaybackPlan.Prepared prepared=SpeechPlaybackPlan.prepare(engine,part,plan,baseline,trustedTags,()->!valid(run,epoch));
     if(prepared!=null&&prepared.deferred!=null){
      if(BuildConfig.LOCAL_FIXTURE)Log.i("SingleBouyomi","TIMELINE_BOUNDED_GROUPS "+prepared.groups);
      for(int gi=0;gi<prepared.deferred.size();gi++){
       String group=prepared.deferred.get(gi);
       if(!valid(run,epoch))return;
       SpeechPlaybackPlan.Prepared one=SpeechPlaybackPlan.renderGroup(engine,part,group,null,()->!valid(run,epoch));
       playAudio(job,one.wav,part.pitch,part.left,part.right,partAt==speechParts.size()&&gi+1==prepared.deferred.size(),started);
       if(BuildConfig.LOCAL_FIXTURE)Log.i("SingleBouyomi","WAV_BYTES "+one.wav.length);
       played=true;Log.i("SingleBouyomi","PLAYED "+kind+" "+SingleVoice.IDS[part.voice]+" "+SingleVoice.sha(one.wav));
      }
      continue;
     }
     if(prepared!=null){
      if(!valid(run,epoch))return;
      if(BuildConfig.LOCAL_FIXTURE){for(String symbols:prepared.calls){Log.i("SingleBouyomi","PHONETIC "+symbols);Log.i("SingleBouyomi","SPEED "+pending+" "+base+" "+part.speed+" "+kind);}Log.i("SingleBouyomi","PLAYBACK_PLAN "+prepared.mode+" "+prepared.calls.size());Log.i("SingleBouyomi","PLAYBACK_GROUPS "+prepared.groups);}
      playAudio(job,prepared.wav,part.pitch,part.left,part.right,partAt==speechParts.size(),started);
      if(BuildConfig.LOCAL_FIXTURE)Log.i("SingleBouyomi","WAV_BYTES "+prepared.wav.length);
      played=true;Log.i("SingleBouyomi","PLAYED "+kind+" "+SingleVoice.IDS[part.voice]+" "+SingleVoice.sha(prepared.wav));continue;
     }
     for(int bi=0;bi<baseline.size();bi++){
      String symbols=baseline.get(bi);
      if(!valid(run,epoch))return;
      if(BuildConfig.LOCAL_FIXTURE){
       Log.i("SingleBouyomi","PHONETIC "+symbols);
       Log.i("SingleBouyomi","SPEED "+pending+" "+base+" "+part.speed+" "+kind);
      }
      byte[] wav=PcmReverb.apply(engine.synth(part.voice,symbols,part.speed),part.reverb);
      playAudio(job,wav,part.pitch,part.left,part.right,partAt==speechParts.size()&&bi+1==baseline.size(),started);
      if(BuildConfig.LOCAL_FIXTURE)Log.i("SingleBouyomi","WAV_BYTES "+wav.length);
      played=true;
      Log.i("SingleBouyomi","PLAYED "+kind+" "+SingleVoice.IDS[part.voice]+" "+SingleVoice.sha(wav));
     }
    }catch(SingleVoice.Unreadable ignored){}
   }
   outcome(run,epoch,played,played?"直近のコメントを読み上げました":"直近のコメントは読み上げ可能な文字がありません");
  }catch(InterruptedException cancelled){}
   catch(Exception|LinkageError e){Log.w("SingleBouyomi","READ_ERROR "+kind,e);outcome(run,epoch,false,"音声の生成または再生に失敗しました");}
  finally{main.post(()->{if(valid(run,epoch))ReadingState.speaking("");});}
 }
 private void outcome(int run,int epoch,boolean played,String note){main.post(()->{if(valid(run,epoch))ReadingState.outcome(played,note);});}
 @Override public void onTaskRemoved(Intent rootIntent){endAwake();super.onTaskRemoved(rootIntent);}
 @Override public void onDestroy(){
  endAwake();generation++;receiving=false;closeSources();lookahead.close();worker.shutdownNow();ReadingState.stop(terminal==null?"停止中":terminal);super.onDestroy();
 }
}

