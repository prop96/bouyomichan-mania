package jp.nicoreader;

import java.io.IOException;
import java.net.ProtocolException;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import okhttp3.*;
import org.json.*;

final class TwitComments implements AutoCloseable {
 static final String API="https://apiv2.twitcasting.tv";
 static boolean validChannel(String value){return value!=null&&value.matches("(?:[a-zA-Z0-9_]+:)?[a-zA-Z0-9_.-]{1,64}")&&!value.equals(".")&&!value.equals("..");}
 static String channelFrom(String input){
  String inputText=input.strip();
  if(!inputText.contains("://"))return validChannel(inputText)?inputText:null;
  HttpUrl url=HttpUrl.parse(inputText);
  if(url==null||!url.isHttps()||!url.host().equals("twitcasting.tv")||url.port()!=443
     ||!url.username().isEmpty()||!url.password().isEmpty()||url.pathSize()<1)return null;
  String id=url.pathSegments().get(0);
  if(url.pathSize()>1&&!(url.pathSize()==2&&url.pathSegments().get(1).isEmpty())
     &&!(url.pathSize()==3&&url.pathSegments().get(1).equals("movie")&&url.pathSegments().get(2).matches("[0-9]{1,32}")))return null;
  return validChannel(id)?id:null;
 }
 private final String channel, token, expectedMovie;
 private final HttpUrl origin;
 private final Consumer<String> viewer, operator, report;
 private final OkHttpClient http=new OkHttpClient.Builder()
  .connectTimeout(8,TimeUnit.SECONDS).callTimeout(12,TimeUnit.SECONDS)
  .followRedirects(false).followSslRedirects(false).build();
 private final Thread thread;
 private volatile boolean stopped;
 private volatile Call active;
 private String movie, owner, state, displayName="";
 private final Consumer<ProgramInfo> onProgram;
 private final LinkedHashSet<String> seen=new LinkedHashSet<>();
 private long baselineCutoff;
 private long delay;
 private boolean initialized, verified, knownUser;
 TwitComments(String channel,String token,String expectedMovie,Consumer<String> viewer,Consumer<String> report,Consumer<String> operator,Consumer<ProgramInfo> onProgram){
  this.channel=channel;
  if(expectedMovie==null||!expectedMovie.matches("[0-9]{1,32}"))throw new IllegalArgumentException("live id required");
  this.expectedMovie=expectedMovie;this.token=token;
  this.viewer=viewer;this.report=report;this.operator=operator;this.onProgram=onProgram;
  origin=HttpUrl.get(BuildConfig.LOCAL_FIXTURE?"http://127.0.0.1:18754":API);
  thread=new Thread(this::run,"twitcasting-comments");
 }
 void start(){thread.start();}
 @Override public void close(){stopped=true;Call call=active;if(call!=null)call.cancel();thread.interrupt();}
 private void state(String value){if(!stopped&&!value.equals(state)){state=value;report.accept(value);}}
 private void run(){
  state("TwitCasting: verifying");
  while(!stopped){
   delay=2500;
   try{
    if(!verified){
     get(origin.newBuilder().addPathSegment("verify_credentials").build()).getJSONObject("user").getString("id");
     verified=true;
    }
    if(!knownUser){
     try{JSONObject user=get(origin.newBuilder().addPathSegment("users").addPathSegment(channel).build()).getJSONObject("user");
      user.getString("id");displayName=user.isNull("name")?"":user.optString("name","");}
     catch(ApiError e){if(e.status==404){state("TwitCasting: channel not found");return;}throw e;}
     knownUser=true;
    }
    cycle();
   }catch(ApiError e){
    if(e.status==401||e.code==1000){state("TwitCasting: authorization required");return;}
    if(e.status==403){delay=15000;state("TwitCasting: access denied");}else
    if(e.status==429||e.code==2000){
     delay=e.waitMillis;state("TwitCasting: rate limited; retrying");
    }else{delay=8000;state("TwitCasting: API unavailable; retrying");}
   }catch(IOException|JSONException e){
    delay=8000;state("TwitCasting: connection interrupted; retrying");
   }
   try{Thread.sleep(delay);}catch(InterruptedException e){return;}
  }
 }
 private void cycle() throws IOException,JSONException{
  JSONObject live;
  try{live=get(origin.newBuilder().addPathSegment("users").addPathSegment(channel).addPathSegment("current_live").build()).getJSONObject("movie");}
  catch(ApiError e){
   if(e.status!=404)throw e;
   state(movie==null?"TwitCasting: waiting for live":"TwitCasting: broadcast ended");close();return;
  }
  if(!live.getBoolean("is_live")){state(movie==null?"TwitCasting: waiting for live":"TwitCasting: broadcast ended");close();return;}
  String id=live.getString("id");
  if(!id.matches("[0-9]{1,32}"))throw new ProtocolException("invalid live id");
  if(!expectedMovie.equals(id)||movie!=null&&!id.equals(movie)){state("TwitCasting: broadcast ended");close();return;}
  if(!id.equals(movie)){movie=id;owner=live.getString("user_id");seen.clear();baselineCutoff=0;initialized=false;
   report.accept("TwitCasting: movie "+id);
  }
  if(!stopped)onProgram.accept(ProgramInfo.twit(id,live,displayName,channel));
  // Read the latest window, not a cursor slice. Seen IDs are opaque, not a time ordering.
  JSONObject payload=get(origin.newBuilder().addPathSegment("movies").addPathSegment(id)
   .addPathSegment("comments").addQueryParameter("limit","50").build());
  JSONArray data=payload.getJSONArray("comments");
  boolean baseline=!initialized;
  state("TwitCasting: receiving comments");
  int fresh=0, skipped=0;
  if(baseline){
   for(int i=0;i<data.length();i++){
    JSONObject item=data.optJSONObject(i);
    if(item!=null)baselineCutoff=Math.max(baselineCutoff,item.optLong("created",0));
   }
  }
  for(int i=data.length()-1;i>=0;i--){
   if(stopped)return;
   JSONObject item=data.optJSONObject(i);
   if(item==null){skipped++;continue;}
   String key=item.optString("id","");
   if(key.isEmpty()||key.length()>100){skipped++;continue;}
   if(!seen.add(key))continue;
   while(seen.size()>2048){Iterator<String> it=seen.iterator();it.next();it.remove();}
   long created=item.optLong("created",0);
   if(baseline||(created>0&&created<baselineCutoff))continue;
   String message=item.optString("message","");
   if(message.isBlank()){skipped++;continue;}
   fresh++;
   JSONObject from=item.optJSONObject("from_user");
   (from!=null&&owner.equals(from.optString("id"))?operator:viewer).accept(message);
  }
  initialized=true;
  report.accept("TwitCasting: snapshot "+data.length()+"|"+Math.max(-1,payload.optLong("all_count",-1))+"|"+fresh+"|"+skipped);
 }

 private JSONObject get(HttpUrl url) throws IOException,JSONException{
  Request request=new Request.Builder().url(url).header("Authorization","Bearer "+token)
   .header("Accept","application/json").header("X-Api-Version","2.0").build();
  Call call=http.newCall(request);active=call;
  try{
   if(stopped)throw new IOException("stopped");
   try(Response response=call.execute()){
    ResponseBody body=response.body();
    if(!response.isSuccessful()){
     int code=0;
     if(body!=null)try{JSONObject error=new JSONObject(body.string()).optJSONObject("error");if(error!=null)code=error.optInt("code");}catch(JSONException ignored){}
     long wait=60;
     try{wait=Math.max(wait,Long.parseLong(response.header("Retry-After","0")));}catch(NumberFormatException ignored){}
     try{wait=Math.max(wait,Long.parseLong(response.header("X-RateLimit-Reset","0"))-System.currentTimeMillis()/1000);}catch(NumberFormatException ignored){}
     throw new ApiError(response.code(),code,Math.min(wait,3600)*1000);
    }
    if(body==null)throw new ProtocolException("empty body");
    return new JSONObject(body.string());
   }
  }finally{active=null;}
 }
 private static final class ApiError extends IOException{
  final int status,code;final long waitMillis;
  ApiError(int status,int code,long waitMillis){this.status=status;this.code=code;this.waitMillis=waitMillis;}
 }
}
