package jp.nicoreader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import okhttp3.*;
import com.google.gson.*;

/** A foreground-only, authenticated read-only relay status check. No subscription or playback. */
final class KickRelayReadiness {
 enum State { UNSAVED, CHECKING, DYNAMIC, FIXED, AUTH, NOT_READY, UNREACHABLE, INVALID, MISMATCH }
 static final class Result {
  final State state; final String channel;
  Result(State s,String c){state=s;channel=c;}
  State forTarget(String target){
   return state==State.FIXED&&target!=null&&!channel.equalsIgnoreCase(target)?State.MISMATCH:state;
  }
  boolean ready(String target){State s=forTarget(target);return s==State.DYNAMIC||s==State.FIXED;}
 }
 static final class UiGate {
  final boolean startAllowed,settingsVisible,retryVisible;
  UiGate(boolean selected,boolean phone,boolean phoneSaved,boolean phoneReady,boolean pcSaved,boolean pcReady,boolean pending){
   startAllowed=!selected||(phone?phoneSaved:pcReady);
   settingsVisible=selected&&!(phone?phoneReady:pcReady);
   retryVisible=selected&&!phone&&pcSaved&&!pcReady&&!pending;
  }
 }
 static boolean currentReply(Object expected,Object current,boolean resumed,boolean unavailable,boolean selected,boolean phone){
  return expected!=null&&expected==current&&resumed&&!unavailable&&selected&&!phone;
 }
 static Result result(State s){return new Result(s,"");}
 private static boolean string(JsonElement e){return e!=null&&e.isJsonPrimitive()&&e.getAsJsonPrimitive().isString();}
 private static boolean number(JsonElement e){return e!=null&&e.isJsonPrimitive()&&e.getAsJsonPrimitive().isNumber();}
 static Result classify(int http,String raw){
  if(http==401||http==403)return result(State.AUTH);
  if(http!=200)return result(State.UNREACHABLE);
  try{
   JsonObject o=JsonParser.parseString(raw).getAsJsonObject();
   JsonElement ok=o.get("ready"),protocol=o.get("protocol");
   if(ok==null||!ok.isJsonPrimitive()||!ok.getAsJsonPrimitive().isBoolean())return result(State.INVALID);
   if(!ok.getAsBoolean())return result(State.NOT_READY);
   if(number(protocol)&&"2".equals(protocol.getAsString())&&o.size()==2)return result(State.DYNAMIC);
   if(protocol!=null&&(!number(protocol)||!"1".equals(protocol.getAsString())))return result(State.INVALID);
   JsonElement ch=o.get("channel"),id=o.get("broadcaster_user_id");
   if(!string(ch)||!ch.getAsString().matches("[A-Za-z0-9_-]{1,64}")||!number(id)||!id.getAsString().matches("[1-9][0-9]{0,18}"))return result(State.INVALID);
   return new Result(State.FIXED,ch.getAsString().toLowerCase(Locale.ROOT));
  }catch(RuntimeException e){return result(State.INVALID);}
 }
 static OkHttpClient client(){return new OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
  .retryOnConnectionFailure(false).connectTimeout(4,TimeUnit.SECONDS).readTimeout(4,TimeUnit.SECONDS).callTimeout(7,TimeUnit.SECONDS).build();}
 static Request request(HttpUrl origin,String token){
  return new Request.Builder().url(origin.newBuilder().encodedPath("/v1/status").build())
   .get().header("Authorization","Bearer "+token).header("Accept","application/json").header("Cache-Control","no-cache").build();
 }
 static Result execute(Call call){
  try(Response r=call.execute()){
   if(r.code()!=200)return classify(r.code(),"");
   ResponseBody b=r.body();
   if(b==null||b.contentType()==null||!"json".equalsIgnoreCase(b.contentType().subtype())||b.contentLength()>4096)return result(State.INVALID);
   okio.BufferedSource src=b.source();if(src.request(4097))return result(State.INVALID);
   byte[] bytes=src.readByteArray();
   String body=StandardCharsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
    .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(bytes)).toString();
   return classify(200,body);
  }catch(IOException|RuntimeException e){return result(State.UNREACHABLE);}
 }
 static final class Probe implements AutoCloseable {
  private final Call call;private volatile boolean closed;
  Probe(OkHttpClient http,HttpUrl origin,String token){call=http.newCall(request(origin,token));}
  void start(Consumer<Result> done){
   Thread t=new Thread(()->{Result r=execute(call);if(!closed)done.accept(r);},"kick-relay-status");t.setDaemon(true);t.start();
  }
  @Override public void close(){closed=true;call.cancel();}
 }
}
