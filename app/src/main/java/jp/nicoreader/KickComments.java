package jp.nicoreader;
import java.io.IOException;
import java.net.ProtocolException;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import okhttp3.*;
import org.json.*;

final class KickComments implements AutoCloseable {
 static boolean validChannel(String s){return s!=null&&s.matches("[A-Za-z0-9_-]{1,64}");}
 static String channelFrom(String raw){
  String s=raw.strip();if(!s.contains("://"))return validChannel(s)?s.toLowerCase(Locale.ROOT):null;
  HttpUrl u=HttpUrl.parse(s);
  if(u==null||!u.isHttps()||!(u.host().equals("kick.com")||u.host().equals("www.kick.com"))||
   u.port()!=443||!u.username().isEmpty()||!u.password().isEmpty()||u.pathSize()<1||u.pathSize()>2||
   u.pathSize()==2&&!u.pathSegments().get(1).isEmpty())return null;
  String v=u.pathSegments().get(0);return validChannel(v)?v.toLowerCase(Locale.ROOT):null;
 }
 private final android.content.Context context;private final String channel;private final KickRelayConfig config;private final KickStreamGuard guard;
 private final Consumer<String> viewer,operator,gift,points,status;private final Consumer<ProgramInfo> program;
 private final OkHttpClient http=new OkHttpClient.Builder().connectTimeout(7,TimeUnit.SECONDS).callTimeout(15,TimeUnit.SECONDS)
  .followRedirects(false).followSslRedirects(false).build();
 private final Thread thread;private volatile boolean stopped;private volatile Call active;
 private final LinkedHashSet<String> seen=new LinkedHashSet<>();
 private String cursor=null,lastState="";private volatile String dynamicSession;private boolean dynamicStarted,giftReady,pointsReady;private final String expectedLiveId;
 KickComments(android.content.Context context,String channel,KickRelayConfig config,String expectedLiveId,Consumer<String> viewer,Consumer<String> status,Consumer<String> operator,Consumer<String> gift,Consumer<String> points,Consumer<ProgramInfo> program){
  this.context=context.getApplicationContext();this.channel=channel;this.config=config;this.expectedLiveId=expectedLiveId;this.guard=new KickStreamGuard(expectedLiveId);this.viewer=viewer;this.operator=operator;this.gift=gift;this.points=points;this.status=status;this.program=program;
  thread=new Thread(this::run,"kick-relay-comments");
 }
 void start(){thread.start();}
 @Override public synchronized void close(){if(stopped)return;stopped=true;Call c=active;if(c!=null)c.cancel();thread.interrupt();http.dispatcher().cancelAll();
  final String session=dynamicSession;if(session!=null)new Thread(()->{try{
   OkHttpClient stop=new OkHttpClient.Builder().connectTimeout(4,TimeUnit.SECONDS).callTimeout(6,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build();
   try(Response response=stop.newCall(new Request.Builder().url(endpoint("stop").build()).header("Authorization","Bearer "+config.token).post(RequestBody.create(new JSONObject().put("session",session).toString(),MediaType.get("application/json"))).build()).execute()){
    // Retain the nonce if Stop is lost; the next explicit Start can release it.
    if(response.isSuccessful())KickRelayConfig.forgetSession(context,config,session);
   }
  }catch(Exception ignored){}},"kick-relay-stop").start();
 }
 private void report(String s){if(!stopped&&!lastState.equals(s)){lastState=s;status.accept(s);}}
 private static class HttpError extends IOException{final int code;HttpError(int c){super("relay error");code=c;}}
 private JSONObject get(HttpUrl url)throws IOException,JSONException{return request(url,null);}
 private JSONObject request(HttpUrl url,JSONObject post)throws IOException,JSONException{return request(url,post,65);}
 private JSONObject request(HttpUrl url,JSONObject post,int postTimeout)throws IOException,JSONException{
  if(stopped)throw new IOException("stopped");
  Request.Builder b=new Request.Builder().url(url).header("Authorization","Bearer "+config.token).header("Accept","application/json");
  if(post!=null){
   // A Start nonce may already have been accepted even if its response was lost.
   // Do not let OkHttp replay this body on a transport error or Retry-After.
   RequestBody delegate=RequestBody.create(post.toString(),MediaType.get("application/json"));
   b.post(new RequestBody(){
    @Override public MediaType contentType(){return delegate.contentType();}
    @Override public long contentLength()throws IOException{return delegate.contentLength();}
    @Override public boolean isOneShot(){return true;}
    @Override public void writeTo(okio.BufferedSink sink)throws IOException{delegate.writeTo(sink);}
   });
  }else b.get();
  Call c=(post==null?http:http.newBuilder().retryOnConnectionFailure(false).callTimeout(postTimeout,TimeUnit.SECONDS).readTimeout(postTimeout,TimeUnit.SECONDS).build()).newCall(b.build());active=c;
  if(stopped){c.cancel();throw new IOException("stopped");}
  try(Response response=c.execute()){
   if(!response.isSuccessful())throw new HttpError(response.code());
   ResponseBody body=response.body();if(body==null||body.contentLength()>1048576)throw new ProtocolException("invalid relay response");
   okio.BufferedSource source=body.source();if(source.request(1048577))throw new ProtocolException("relay response too large");
   return new JSONObject(source.readUtf8());
  }finally{if(active==c)active=null;}
 }
 static KickStreamGuard.Snapshot lifecycle(JSONObject o){
  Object version=o.opt("live_state_version"),age=o.opt("live_state_age_ms");
  int v=version instanceof Number&&((Number)version).doubleValue()==1.0?1:0;
  long a=age instanceof Number&&((Number)age).doubleValue()==((Number)age).longValue()?((Number)age).longValue():-1;
  return KickStreamGuard.snapshot(o.has("live_state_version"),v,o.optString("live_state",""),o.optString("livestream_id",""),a);
 }
 private HttpUrl.Builder endpoint(String tail){return config.origin.newBuilder().addPathSegment("v1").addPathSegment(tail);}
 private HttpUrl statusEndpoint(){return endpoint("status").addQueryParameter("channel",channel).addQueryParameter("protocol","2").build();}
 private synchronized boolean ownNewSession()throws IOException{
  if(stopped)return false;
  String next=UUID.randomUUID().toString();
  // Persist before transmitting Start, even if the process dies before its response.
  if(!KickRelayConfig.rememberSession(context,config,next))throw new IOException("session persistence failed");
  dynamicSession=next;
  return true;
 }
 private void releasePreviousSession()throws Exception{
  String previous=KickRelayConfig.previousSession(context,config);
  if(previous==null)return;
  // A lost Stop (task removal/force-stop) can leave our lease active for 30s.
  // Stop only the persisted nonce, never enumerate or revoke other clients.
  // Two bounded attempts on network/5xx failure; idempotent old-session Stop.
  for(int attempt=0;;attempt++){
   try{
    JSONObject ack=request(endpoint("stop").build(),new JSONObject().put("session",previous),4);
    if(!ack.optBoolean("ok",false))throw new ProtocolException("unknown stop result");
    // Keep it until ownNewSession replaces it; if we die in between, repeating Stop is safe.
    return;
   }catch(HttpError e){if(attempt!=0||e.code<500||e.code>599||stopped)throw e;}
   catch(IOException e){if(attempt!=0||stopped)throw e;}
   Thread.sleep(300);
  }
 }
 private boolean freshlyEnded(){
  // HTTP409 during Start is ambiguous: another/pending session, or stream changed.
  // Only a subsequent fresh read-only snapshot proves the latter.
  try{
   JSONObject info=get(statusEndpoint());if(!channel.equalsIgnoreCase(info.optString("channel","")))return false;
   KickStreamGuard.Snapshot life=lifecycle(info);
   return life.state==KickStreamGuard.State.OFFLINE||life.state==KickStreamGuard.State.LIVE&&KickStreamGuard.validId(expectedLiveId)&&!expectedLiveId.equalsIgnoreCase(life.id);
  }catch(IOException|JSONException|RuntimeException e){return false;}
 }
 private void run(){
  report("Kick: verifying");
  boolean verified=false;long wait=1000;
  while(!stopped){
   try{
    if(!verified&&!dynamicStarted){
     JSONObject info=get(statusEndpoint());String actual=info.optString("channel","");
     if(!channel.equalsIgnoreCase(actual)){report("Kick: channel mismatch");return;}
     if(!info.optBoolean("ready",false)){report("Kick: relay not ready");wait=3000;}
     else{
      KickStreamGuard.Snapshot life=lifecycle(info);
      KickStreamGuard.Decision decision=guard.check(life);
      if(decision==KickStreamGuard.Decision.STOP){report("Kick: stream ended or changed");return;}
      if(decision==KickStreamGuard.Decision.WAIT){cursor=null;report("Kick: live status unknown");wait=3000;}
      else{
      if(info.optInt("protocol",1)==2){
       if(!KickStreamGuard.validId(expectedLiveId)||!expectedLiveId.equalsIgnoreCase(life.id)){report("Kick: stream ended or changed");return;}
       if(!dynamicStarted){
        if(dynamicSession!=null){report("Kick: dynamic start failed");return;} // no replay after unknown result
        try{releasePreviousSession();}
        catch(HttpError e){report(e.code==401||e.code==403?"Kick: authorization required":"Kick: previous session cleanup failed");return;}
        catch(Exception e){report("Kick: previous session cleanup failed");return;}
        try{if(!ownNewSession())return;}
        catch(IOException e){report("Kick: dynamic start storage failed");return;}
        if(stopped)return;
        JSONObject ack=request(endpoint("start").build(),new JSONObject().put("session",dynamicSession).put("channel",channel).put("live_uuid",expectedLiveId).put("gift_notifications",SpeechSettings.prefs(context).getBoolean(SpeechSettings.KICK_GIFT_KEY,true)).put("point_notifications",SpeechSettings.prefs(context).getBoolean(SpeechSettings.KICK_POINTS_KEY,true)));
        if(!dynamicSession.equals(ack.optString("session"))||!channel.equalsIgnoreCase(ack.optString("channel"))||ack.optInt("protocol")!=2||
           guard.check(lifecycle(ack))!=KickStreamGuard.Decision.READ){report("Kick: dynamic start invalid ack");return;}
        dynamicStarted=true;giftReady=ack.optBoolean("gift_notifications",false);pointsReady=ack.optBoolean("point_notifications",false);
       }
      }
      verified=true;String id=life.state==KickStreamGuard.State.LIVE?life.id:info.optString("broadcaster_user_id","");
      long started=info.optLong("started_at",0);
      if(started<=0)try{started=java.time.Instant.parse(info.optString("started_at","")).getEpochSecond();}catch(java.time.DateTimeException ignored){}
      if(!stopped)program.accept(new ProgramInfo(id,info.optString("title",""),info.isNull("display_name")?"":info.optString("display_name",""),started));
      }
     }
    }
    if(verified||dynamicStarted){
     HttpUrl.Builder u=endpoint("comments").addQueryParameter("channel",channel);if(dynamicStarted)u.addQueryParameter("session",dynamicSession);
     boolean first=cursor==null;if(cursor!=null)u.addQueryParameter("cursor",cursor);
     JSONObject payload=get(u.build());
     if(!channel.equalsIgnoreCase(payload.optString("channel",""))){report("Kick: channel mismatch");return;}if(dynamicStarted&&(!dynamicSession.equals(payload.optString("session"))||payload.optInt("protocol")!=2)){report("Kick: stream ended or changed");return;}
     KickStreamGuard.Decision decision=guard.check(lifecycle(payload));
     if(decision==KickStreamGuard.Decision.STOP){report("Kick: stream ended or changed");return;}
     if(decision==KickStreamGuard.Decision.WAIT){
      cursor=null;verified=false;report("Kick: live status unknown");wait=3000;
     }else{
     String next=payload.optString("cursor","");
     if(next.isEmpty()||next.length()>256||!next.matches("[A-Za-z0-9._~:-]+"))throw new ProtocolException("invalid cursor");
     JSONArray rows=payload.getJSONArray("comments");if(rows.length()>500)throw new ProtocolException("too many relay comments");
     boolean reset=payload.optBoolean("reset",false);
     report(guard.legacy()?"Kick: legacy relay reading":reset&&!first?"Kick: cursor reset":(!giftReady&&SpeechSettings.notificationEnabled(context,"gift")||!pointsReady&&SpeechSettings.notificationEnabled(context,"points"))?"Kick: receiving comments without notifications":"Kick: receiving comments");
     if(!first&&!reset){
      for(int i=0;i<rows.length()&&!stopped;i++){
       JSONObject row=rows.optJSONObject(i);if(row==null||!guard.rowMatches(row.optString("livestream_id","")))continue;
       String id=row.optString("id",""),text=row.optString("text","");
       if(id.isEmpty()||id.length()>256||text.length()>8192)continue;
       text=KickEmotes.strip(text);
       if(text.isBlank()||!seen.add(id))continue;
       while(seen.size()>2048)seen.remove(seen.iterator().next());
       if(row.optString("kind").equals("gift")){
        if(dynamicStarted&&giftReady&&SpeechSettings.notificationEnabled(context,"gift"))gift.accept(text);
       }else if(row.optString("kind").equals("points")){
        if(dynamicStarted&&pointsReady&&SpeechSettings.notificationEnabled(context,"points"))points.accept(text);
       }else if(row.optString("kind").equals("operator")||row.optString("kind").equals("broadcaster"))operator.accept(text);else viewer.accept(text);
      }
     }
     cursor=next;wait=1000;
     }
    }
   }catch(HttpError e){
    if(e.code==401||e.code==403){report("Kick: authorization required");return;}
    if(e.code==409){
     if(dynamicStarted)report("Kick: stream ended or changed");
     else if(dynamicSession!=null)report(freshlyEnded()?"Kick: stream ended or changed":"Kick: dynamic start conflict");
     else report("Kick: channel mismatch");
     return;
    }if(dynamicSession!=null&&!dynamicStarted){report("Kick: dynamic start http "+e.code);return;}
    wait=e.code==429?10000:4000;verified=false;if(!guard.legacy()){cursor=null;report("Kick: live status unknown");}else report("Kick: relay unavailable");
   }catch(IOException|JSONException|RuntimeException e){if(dynamicSession!=null&&!dynamicStarted){report(e instanceof java.io.InterruptedIOException?"Kick: dynamic start timeout":e instanceof IOException?"Kick: dynamic start transport":"Kick: dynamic start invalid ack");return;}wait=4000;verified=false;if(!guard.legacy()){cursor=null;report("Kick: live status unknown");}else report("Kick: relay unavailable");}
   try{Thread.sleep(wait);}catch(InterruptedException e){return;}
  }
 }
}


