package jp.nicoreader;

import java.io.IOException;
import java.net.ProtocolException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import okhttp3.*;
import org.json.*;

/** Explicit foreground read-only identity lookup. No persistent account cache or raw response logging. */
final class ChannelLookup implements AutoCloseable {
 enum Site { NICO("ニコ生"),TWIT("ツイキャス"),KICK("Kick");final String label;Site(String v){label=v;} }
 enum State { LIVE, OFFLINE, UNKNOWN, NOT_FOUND, ERROR, NOT_CONFIGURED }
 static final class Result {
  final Site site;final String id,name,message,program;final State state;
  Result(Site site,String id,String name,State state,String message,String program){
   this.site=site;this.id=id;this.name=name;this.state=state;this.message=message;this.program=program;
  }
  String display(){
   return "配信サイト："+site.label+"\n"+(name.isEmpty()?"配信者名：未取得":"配信者："+name)
    +"\nユーザーID："+id+"\n"+message;
  }
  boolean canStart(){return state==State.LIVE||state==State.UNKNOWN;}
 }
 private final android.content.Context context;private final Site site;private final String id,token;private final KickRelayConfig config;private final KickPhoneCredentials phoneCredentials;
 private volatile KickPhoneApi phoneApi;
 private final Consumer<Result> callback;private final Thread thread;
 private final OkHttpClient http=new OkHttpClient.Builder().connectTimeout(6,TimeUnit.SECONDS).callTimeout(10,TimeUnit.SECONDS)
  .followRedirects(false).followSslRedirects(false).build();
 private volatile boolean stopped;private volatile Call call;
 ChannelLookup(android.content.Context context,Site site,String id,String token,KickRelayConfig config,KickPhoneCredentials phoneCredentials,Consumer<Result> callback){
  this.context=context.getApplicationContext();this.site=site;this.id=id;this.token=token;this.config=config;this.phoneCredentials=phoneCredentials;this.callback=callback;
  thread=new Thread(this::run,"read-only-channel-lookup");
 }
 void start(){thread.start();}
 @Override public void close(){stopped=true;Call current=call;if(current!=null)current.cancel();KickPhoneApi a=phoneApi;if(a!=null)a.close();thread.interrupt();}
 private Result result(String name,State state,String message,String program){return new Result(site,id,name,state,message,program);}
 private static String name(JSONObject value,String key){
  if(value.isNull(key))return "";
  String n=value.optString(key,"").replaceAll("[\\p{Cc}\\p{Cf}]"," ").strip();
  int count=n.codePointCount(0,n.length());return count>128?n.substring(0,n.offsetByCodePoints(0,128)):n;
 }
 private static final class HttpError extends IOException {
  final int status;HttpError(int status){super("lookup HTTP");this.status=status;}
 }
 private JSONObject get(HttpUrl url,boolean nico,String auth)throws IOException,JSONException{
  if(stopped)throw new IOException("cancelled");
  Request.Builder req=new Request.Builder().url(url).header("Accept","application/json");
  if(nico)req.header("X-Frontend-Id","6").header("X-Frontend-Version","0");
  if(auth!=null){req.header("Authorization","Bearer "+auth);if(site==Site.TWIT)req.header("X-Api-Version","2.0");}
  Call active=http.newCall(req.build());call=active;
  try(Response response=active.execute()){
   if(!response.isSuccessful())throw new HttpError(response.code());
   ResponseBody body=response.body();if(body==null||body.contentLength()>1048576)throw new ProtocolException("invalid response");
   okio.BufferedSource source=body.source();
   if(source.request(1048577))throw new ProtocolException("response too large");
   return new JSONObject(source.readUtf8());
  }finally{if(call==active)call=null;}
 }
 private Result nico()throws IOException,JSONException{
  HttpUrl origin=HttpUrl.get(BuildConfig.LOCAL_FIXTURE?"http://127.0.0.1:18753":"https://nvapi.nicovideo.jp");
  JSONObject user;
  try{user=get(origin.newBuilder().addPathSegment("v1").addPathSegment("users").addPathSegment(id).build(),true,null)
   .getJSONObject("data").getJSONObject("user");}
  catch(HttpError e){if(e.status==404)return result("",State.NOT_FOUND,"配信者が見つかりません。","");throw e;}
  String returned=user.optString("id","");
  // Niconico may canonicalize leading zeros; numeric identity must still be equal.
  if(!returned.matches("[0-9]{1,14}")||Long.parseLong(returned)!=Long.parseLong(id))throw new ProtocolException("different user");
  String display=name(user,"nickname");
  HttpUrl history=HttpUrl.get(BuildConfig.LOCAL_FIXTURE?"http://127.0.0.1:18753/front/api/v2/user-broadcast-history":
      "https://live.nicovideo.jp/front/api/v2/user-broadcast-history").newBuilder()
   .addQueryParameter("providerId",id).addQueryParameter("providerType","user")
   .addQueryParameter("isIncludeNonPublic","false").addQueryParameter("offset","0")
   .addQueryParameter("limit","10").addQueryParameter("withTotalCount","true").build();
  try{
   String live=NicoDiscovery.liveOnly(get(history,false,null),"");
   return live==null?result(display,State.OFFLINE,"現在公開配信をしていません。",""):
    result(display,State.LIVE,"現在配信中です。",live);
  }catch(IOException|JSONException e){return result(display,State.ERROR,"配信状況を取得できません。通信を確認して再試行してください。","");}
 }
 private Result twit()throws IOException,JSONException{
  if(token==null)return result("",State.NOT_CONFIGURED,"先にツイキャスと連携してください。","");
  HttpUrl origin=HttpUrl.get(BuildConfig.LOCAL_FIXTURE?"http://127.0.0.1:18754":TwitComments.API);
  JSONObject user;
  try{user=get(origin.newBuilder().addPathSegment("users").addPathSegment(id).build(),false,token).getJSONObject("user");}
  catch(HttpError e){if(e.status==404)return result("",State.NOT_FOUND,"配信者が見つかりません。","");throw e;}
  String returned=user.optString("id",""),screen=user.optString("screen_id","");
  if(returned.isEmpty()||!id.equals(returned)&&!id.equalsIgnoreCase(screen))throw new ProtocolException("different user");
  String display=name(user,"name");Object live=user.opt("is_live");
  if(live instanceof Boolean&&!(Boolean)live)return result(display,State.OFFLINE,"現在配信していません。","");
  // Official current_live lookup when older responses omit is_live; do not confuse network failure with offline.
  try{
   JSONObject movie=get(origin.newBuilder().addPathSegment("users").addPathSegment(id).addPathSegment("current_live").build(),false,token).getJSONObject("movie");
   if(!movie.getBoolean("is_live"))return result(display,State.OFFLINE,"現在配信していません。","");
   String actual=movie.getString("id");if(!actual.matches("[0-9]{1,32}"))throw new ProtocolException("invalid live id");
   return result(display,State.LIVE,"現在配信中です。",actual);
  }catch(HttpError e){if(e.status==404)return result(display,State.OFFLINE,"現在配信していません。","");return result(display,State.ERROR,"配信状況の取得に失敗しました。","");}
  catch(IOException|JSONException e){return result(display,State.ERROR,"配信状況の取得に失敗しました。","");}
 }
 private Result kickPhone(){
  KickPhoneApi a=null;
  try{
   a=new KickPhonePlatform(context).open(phoneCredentials);phoneApi=a;if(stopped)return result("",State.ERROR,"確認を中止しました。","");
   KickPhoneApi.Channel c=a.channel(id);KickPhoneApi.LiveInfo live=a.livestream(c);
   return live.live?result(c.slug,State.LIVE,"現在配信中です。終了すると読み上げを停止します。",live.id):result(c.slug,State.OFFLINE,"現在配信していません。","");
  }catch(KickPhoneApi.Failure e){return result("",State.ERROR,"Kick公式API HTTP "+e.status+"：連携情報・権限・通信を確認してください。","");}
   catch(Exception e){return result("",State.ERROR,"配信状況を確認できません。配信者ID・連携情報・通信を確認してください。","");}
  finally{if(a!=null)a.close();phoneApi=null;}
 }
 private Result kick()throws IOException,JSONException{
  if(phoneCredentials!=null)return kickPhone();
  if(config==null)return result("",State.NOT_CONFIGURED,"先にKick中継設定を入力してください。","");
  JSONObject meta;
  try{meta=get(config.origin.newBuilder().addPathSegment("v1").addPathSegment("status").addQueryParameter("channel",id).addQueryParameter("protocol","2").build(),false,config.token);}
  catch(HttpError e){if(e.status==409)return result("",State.NOT_FOUND,"PC中継で対象が一致しません。配信者をAndroidで切り替えるにはKickRelaySetup 0.1.4以降へ更新してください。","");throw e;}
  if(!id.equalsIgnoreCase(meta.optString("channel","")))return result("",State.NOT_FOUND,"中継器に設定されているチャンネルと一致しません。","");
  String display=name(meta,"display_name");
  if(!meta.optBoolean("ready",false))return result(display,State.ERROR,"中継器の準備ができていません。","");
  Object live=meta.opt("is_live");
  KickStreamGuard.Snapshot current=KickComments.lifecycle(meta);
  if(current.state==KickStreamGuard.State.LIVE)return result(display,State.LIVE,"現在配信中です。終了を検知すると停止します。",current.id);
  if(current.state==KickStreamGuard.State.OFFLINE)return result(display,State.OFFLINE,"現在配信していません。","");
  if(current.state==KickStreamGuard.State.UNKNOWN)return result(display,State.ERROR,"中継で現在の配信状況を確認できません。少し待って再確認してください。","");
  // Legacy relay only exposes stale metadata from setup; never infer its current status.
  String note=live instanceof Boolean?((Boolean)live?"中継取得時点では配信中（現在の状況は未確認）。":"中継取得時点では配信なし（現在の状況は未確認）。"):"中継に接続できます。配信状況は未取得です。";
  return result(display,State.UNKNOWN,note+" 旧中継のため配信終了の自動検出はできません。","");
 }
 private void run(){
  Result out;
  try{out=site==Site.NICO?nico():site==Site.TWIT?twit():kick();}
  catch(HttpError e){out=result("",State.ERROR,e.status==401||e.status==403?"情報取得の権限を確認してください。":"情報を取得できません（HTTP "+e.status+"）。","");}
  catch(IOException|JSONException|RuntimeException e){out=result("",State.ERROR,"情報を取得できません。通信を確認して再試行してください。","");}
  if(!stopped)callback.accept(out);
 }
}
