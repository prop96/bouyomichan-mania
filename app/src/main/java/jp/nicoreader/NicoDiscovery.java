package jp.nicoreader;

import okhttp3.*;
import org.json.*;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

final class NicoDiscovery implements AutoCloseable {
 static String input(String value){
  String s=value.strip();
  if(s.matches("lv[0-9]{1,14}|[0-9]{1,14}"))return s;
  HttpUrl u=HttpUrl.parse(s);
  if(u==null||u.port()!=(u.isHttps()?443:80)||!u.username().isEmpty()||!u.password().isEmpty())return null;
  java.util.List<String> path=u.pathSegments();
  if(path.size()==2&&u.host().equals("live.nicovideo.jp")&&path.get(0).equals("watch")&&path.get(1).matches("lv[0-9]{1,14}"))return path.get(1);
  if((path.size()==2||path.size()==3&&(path.get(2).isEmpty()||path.get(2).equals("live_programs")))
     &&u.host().equals("www.nicovideo.jp")&&path.get(0).equals("user")&&path.get(1).matches("[0-9]{1,14}"))return path.get(1);
  return null;
 }
 static String liveOnly(JSONObject value,String skip)throws JSONException{
  JSONArray list=value.getJSONObject("data").getJSONArray("programsList");
  for(int i=0;i<list.length();i++){
   JSONObject row=list.getJSONObject(i);
   JSONObject schedule=row.getJSONObject("program").getJSONObject("schedule");
   String id=row.getJSONObject("id").getString("value");
   if(id.matches("lv[0-9]{1,14}")&&!id.equals(skip)&&"ON_AIR".equals(schedule.optString("status")))return id;
  }
  return null;
 }
 private final OkHttpClient http=new OkHttpClient.Builder().callTimeout(12,TimeUnit.SECONDS).followRedirects(false).build();
 private final String user,skip;
 private final Consumer<String> found,status;
 private final Thread thread;
 private volatile boolean stopped;
 private volatile Call current;
 NicoDiscovery(String user,String skip,Consumer<String> found,Consumer<String> status){
  this.user=user;this.skip=skip;this.found=found;this.status=status;
  thread=new Thread(this::poll,"nico-public-live-discovery");
 }
 void start(){thread.start();}
 @Override public void close(){stopped=true;Call c=current;if(c!=null)c.cancel();thread.interrupt();}
 private void poll(){
  HttpUrl callUrl=HttpUrl.get(BuildConfig.LOCAL_FIXTURE?"http://127.0.0.1:18753/front/api/v2/user-broadcast-history":
   "https://live.nicovideo.jp/front/api/v2/user-broadcast-history").newBuilder()
   .addQueryParameter("providerId",user).addQueryParameter("providerType","user")
   .addQueryParameter("isIncludeNonPublic","false").addQueryParameter("offset","0")
   .addQueryParameter("limit","10").addQueryParameter("withTotalCount","true").build();
  long deadline=android.os.SystemClock.elapsedRealtime()+TimeUnit.MINUTES.toMillis(30);
  while(!stopped&&android.os.SystemClock.elapsedRealtime()<deadline){
   long pause=BuildConfig.LOCAL_FIXTURE?1600:15000;
   current=http.newCall(new Request.Builder().url(callUrl).header("Accept","application/json").build());
   try{
    if(stopped)return;
    try(Response r=current.execute()){
     if(r.code()==403||r.code()==401){status.accept("ニコ生：公開放送一覧を取得できません（HTTP "+r.code()+"）");return;}
     if(r.code()==429){pause=60000;status.accept("ニコ生：取得制限で待機中（HTTP 429）");}
     else {
      if(!r.isSuccessful()||r.body()==null)throw new IOException("lookup failed");
      String live=liveOnly(new JSONObject(r.body().string()),skip);
      if(live!=null){if(!stopped)found.accept(live);return;}
      status.accept("ニコ生：公開配信なし・配信開始待ち");
     }
    }
   }catch(IOException|JSONException e){if(!stopped)status.accept("ニコ生：放送一覧の取得に失敗。再試行します");}
   finally{current=null;}
   try{Thread.sleep(pause);}catch(InterruptedException e){return;}
  }
  if(!stopped)status.accept("ニコ生：配信開始待ちが30分を超えました。再度開始してください");
 }
}
