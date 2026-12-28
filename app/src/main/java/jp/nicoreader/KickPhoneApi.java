package jp.nicoreader;

import com.google.gson.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.*;
import java.util.function.LongSupplier;
import javax.net.ssl.HttpsURLConnection;

/** Phone-only OAuth/subscribe protocol prototype. Not connected to live account. */
final class KickPhoneApi implements AutoCloseable {
 static final String API="https://api.kick.com/public/v1", OAUTH="https://id.kick.com/oauth/token";
 static final String EVENT="chat.message.sent", GIFT_EVENT="kicks.gifted",POINTS_EVENT="channel.reward.redemption.updated";
 static final int RESPONSE_MAX=512*1024;
 static final class Result{
  final int status;final byte[] body;final long retryAfterMs;Result(int s,byte[] b){this(s,b,0);}Result(int s,byte[] b,long retry){status=s;body=b;retryAfterMs=retry;}
 }
 interface Transport {Result call(String method,String url,Map<String,String> headers,byte[] body)throws IOException;}
 static final class Failure extends IOException{
  final int status;final long retryAfterMs;
  Failure(int code,long retry){super("Kick API HTTP "+code);status=code;retryAfterMs=retry;}
 }
 static final class Channel {
  final String slug,title;final long id,start;final boolean live;
  Channel(String s,long i,String t,long st,boolean l){slug=s;id=i;title=t;start=st;live=l;}
 }
 private final Transport transport;private final LongSupplier clock;
 private volatile String clientId,clientSecret,accessToken;
 private volatile long expiration;
 private volatile boolean closed;
 KickPhoneApi(String id,String secret,Transport t,LongSupplier clock){
  if(id==null||id.isBlank()||id.length()>512||secret==null||secret.isBlank()||secret.length()>1024)throw new IllegalArgumentException("Kick app credentials missing");
  this.transport=t;this.clock=clock;this.clientId=id;this.clientSecret=secret;
 }
 // Not invoked in this development pass; exact trusted provider endpoints only.
 static KickPhoneApi live(String id,String secret){
  if(BuildConfig.LOCAL_FIXTURE)throw new IllegalStateException("live transport disabled");
  return new KickPhoneApi(id,secret,new HttpTransport(),System::currentTimeMillis);
 }
 private static final class HttpTransport implements Transport,AutoCloseable {
  private final Set<HttpsURLConnection> activeConnections=java.util.concurrent.ConcurrentHashMap.newKeySet();
  private volatile boolean cancelled;
  @Override public Result call(String method,String addr,Map<String,String> headers,byte[] body)throws IOException{
  if(BuildConfig.LOCAL_FIXTURE)throw new IOException("live transport disabled");
  URI u=URI.create(addr);
  if(!"https".equals(u.getScheme())||u.getUserInfo()!=null||u.getFragment()!=null||u.getPort()!=-1||
    !(u.getHost().equals("api.kick.com")&&u.getPath().startsWith("/public/v1/")||
      u.getHost().equals("id.kick.com")&&u.getPath().equals("/oauth/token")))throw new IOException("unexpected provider endpoint");
  if(cancelled)throw new IOException("Kick API closed");
  HttpsURLConnection h=(HttpsURLConnection)u.toURL().openConnection();activeConnections.add(h);
  try{if(cancelled)throw new IOException("Kick API closed");
   h.setInstanceFollowRedirects(false);h.setUseCaches(false);h.setRequestProperty("Cache-Control","no-cache");h.setConnectTimeout(7000);h.setReadTimeout(7000);h.setRequestMethod(method);
   for(Map.Entry<String,String> e:headers.entrySet())h.setRequestProperty(e.getKey(),e.getValue());
   if(body!=null){h.setDoOutput(true);h.setFixedLengthStreamingMode(body.length);try(OutputStream out=h.getOutputStream()){out.write(body);}}
   int code=h.getResponseCode(); // Never log provider bodies, which can echo requested credentials.
   if(code<200||code>=300)return new Result(code,new byte[0],retryAfter(h.getHeaderField("Retry-After")));
   int known=h.getContentLength();if(known>RESPONSE_MAX)throw new IOException("Kick API response too large");
   try(InputStream in=h.getInputStream()){
    ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] data=new byte[8192];int n;
    while((n=in.read(data))>=0){if(n==0)continue;if(out.size()+n>RESPONSE_MAX)throw new IOException("Kick API response too large");out.write(data,0,n);}
    return new Result(code,out.toByteArray());
   }
  }finally{activeConnections.remove(h);h.disconnect();}
 }
  @Override public void close(){cancelled=true;for(HttpsURLConnection h:activeConnections)h.disconnect();activeConnections.clear();}
 }
 private static long retryAfter(String value){
  if(value==null)return 0;try{if(value.matches("[0-9]{1,8}"))return Math.min(3600000,Long.parseLong(value)*1000L);
   return Math.max(0,Math.min(3600000,java.time.ZonedDateTime.parse(value,java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()-System.currentTimeMillis()));
  }catch(RuntimeException e){return 0;}
 }
 private static String enc(String s){try{return URLEncoder.encode(s,"UTF-8");}catch(java.io.UnsupportedEncodingException impossible){throw new IllegalStateException(impossible);}}
 private static JsonObject json(Result r)throws IOException {
  if(r.status<200||r.status>=300)throw new Failure(r.status,r.retryAfterMs);
  if(r.body.length>RESPONSE_MAX)throw new IOException("Kick API response too large");
  try{
   if(r.status==204)return new JsonObject();
   return JsonParser.parseString(new String(r.body,StandardCharsets.UTF_8)).getAsJsonObject();
  }catch(RuntimeException e){throw new IOException("Invalid Kick API response");}
 }
 private static String str(JsonObject o,String k)throws IOException{
  JsonElement e=o.get(k);if(e==null||!e.isJsonPrimitive()||!e.getAsJsonPrimitive().isString())throw new IOException("Unexpected Kick API field");
  return e.getAsString();
 }
 private static long positiveId(JsonObject o,String k)throws IOException{
  JsonElement e=o.get(k);if(e==null||!e.isJsonPrimitive()||!e.getAsJsonPrimitive().isNumber()||!e.getAsString().matches("[1-9][0-9]{0,18}"))throw new IOException("Invalid numeric identifier");
  try{return Long.parseLong(e.getAsString());}catch(NumberFormatException ex){throw new IOException("Invalid numeric identifier");}
 }
 private static boolean goodId(String id){return id!=null&&id.matches("[A-Za-z0-9_-]{1,128}");}
 private void active()throws IOException{if(closed)throw new IOException("Kick API closed");}
 private synchronized String bearer()throws IOException {
  active();long now=clock.getAsLong();if(accessToken!=null&&now<expiration)return "Bearer "+accessToken;
  String form="grant_type=client_credentials&client_id="+enc(clientId)+"&client_secret="+enc(clientSecret);
  JsonObject o=json(transport.call("POST",OAUTH,Map.of("Content-Type","application/x-www-form-urlencoded","Accept","application/json"),form.getBytes(StandardCharsets.UTF_8)));
  active();String t=str(o,"access_token");long expires=positiveId(o,"expires_in");
  if(!t.matches("[A-Za-z0-9._~+/=-]{1,4096}")||expires>31_536_000L)throw new IOException("Invalid token response");
  accessToken=t;expiration=now+Math.max(1000,(expires-60L)*1000L);return "Bearer "+t;
 }
 private JsonObject request(String method,String path,byte[] body)throws IOException{
  active();Map<String,String> h=new HashMap<>();h.put("Accept","application/json");h.put("Authorization",bearer());
  if(body!=null)h.put("Content-Type","application/json");
  Result response=transport.call(method,API+path,h,body);
  if(response.status==401&&method.equals("GET")){
   synchronized(this){accessToken=null;expiration=0;}
   active();h.put("Authorization",bearer());response=transport.call(method,API+path,h,body);
  }
  active();return json(response);
 }
 Channel channel(String slug)throws IOException{
  if(slug==null||!slug.matches("[A-Za-z0-9_-]{1,25}"))throw new IllegalArgumentException("invalid channel slug");
  JsonObject r=request("GET","/channels?slug="+enc(slug),null);
  try{
   ArrayList<JsonObject> matches=new ArrayList<>();for(JsonElement e:r.getAsJsonArray("data"))if(e.isJsonObject()&&slug.equalsIgnoreCase(str(e.getAsJsonObject(),"slug")))matches.add(e.getAsJsonObject());
   if(matches.size()!=1)throw new IOException("Kick channel not found");
   JsonObject c=matches.get(0);String name=str(c,"slug");long id=positiveId(c,"broadcaster_user_id");
   String title=c.has("stream_title")&&c.get("stream_title").isJsonPrimitive()?c.get("stream_title").getAsString():"";
   if(title.length()>300)title=title.substring(0,300);
   boolean live=false;long start=0;
   if(c.has("stream")&&c.get("stream").isJsonObject()){
    JsonObject s=c.getAsJsonObject("stream");live=s.has("is_live")&&s.get("is_live").isJsonPrimitive()&&s.get("is_live").getAsBoolean();
    if(live)try{start=Instant.parse(str(s,"start_time")).getEpochSecond();}catch(Exception ignored){}
   }
   return new Channel(name,id,title,start,live);
  }catch(RuntimeException e){throw new IOException("Invalid channel response");}
 }
 static final class LiveInfo {
  final String id,title;final long start,startMillis;final boolean live;
  LiveInfo(String id,String title,long startMillis,boolean live){this.id=id;this.title=title;this.startMillis=startMillis;this.start=startMillis/1000;this.live=live;}
 }
 /** Official active-only query with exact broadcaster and channel verification. */
 LiveInfo livestream(Channel channel)throws IOException{
  if(channel==null||channel.id<=0)throw new IllegalArgumentException();
  JsonObject r=request("GET","/users/livestreams?user_id="+channel.id,null);
  try{
   JsonArray data=r.getAsJsonArray("data");
   if(data.size()==0)return new LiveInfo("","",0,false);
   if(data.size()!=1)throw new IOException("Ambiguous active stream");
   JsonObject x=data.get(0).getAsJsonObject(),owner=x.getAsJsonObject("broadcaster_user"),ch=x.getAsJsonObject("channel");
   if(positiveId(owner,"id")!=channel.id||!channel.slug.equalsIgnoreCase(str(ch,"slug")))throw new IOException("Wrong live identity");
   String id=str(x,"id");if(!KickStreamGuard.validId(id))throw new IOException("Invalid live ID");
   long started=Instant.parse(str(x,"started_at")).toEpochMilli();
   if(started<=0||started>253402300800000L)throw new IOException("Invalid start time");
   String title=x.has("title")&&x.get("title").isJsonPrimitive()?x.get("title").getAsString():"";
   title=title.replaceAll("[\\p{Cc}\\p{Cf}]"," ").strip();if(title.length()>300)title=title.substring(0,300);
   return new LiveInfo(id.toLowerCase(Locale.ROOT),title,started,true);
  }catch(RuntimeException e){throw new IOException("Invalid active stream response");}
 }
 Set<String> subscriptions(long id)throws IOException {return subscriptions(id,EVENT);}
 Set<String> subscriptions(long id,String event)throws IOException {
  if(id<=0||!(EVENT.equals(event)||GIFT_EVENT.equals(event)||POINTS_EVENT.equals(event)))throw new IllegalArgumentException();
  JsonObject r;
  try{r=request("GET","/events/subscriptions?broadcaster_user_id="+id,null);}
  catch(Failure e){if(e.status!=400)throw e;r=request("GET","/events/subscriptions",null);}
  try{
   Set<String> found=new HashSet<>();
   for(JsonElement e:r.getAsJsonArray("data")){
    if(!e.isJsonObject())continue;JsonObject o=e.getAsJsonObject();
    if(!o.has("event")||!o.has("version")||!o.has("method")||!o.has("broadcaster_user_id")||!o.has("id"))continue;
    if(event.equals(str(o,"event"))&&positiveId(o,"version")==1&&positiveId(o,"broadcaster_user_id")==id&&"webhook".equals(str(o,"method"))){
     String v=str(o,"id");if(goodId(v))found.add(v);
    }
   }
   return Collections.unmodifiableSet(found);
  }catch(RuntimeException e){throw new IOException("Invalid subscription response");}
 }
 /** Only explicit confirm action after user has set their webhook URL. No silent mutation. */
 Set<String> subscribeConfirmed(long id,boolean explicitApproval)throws IOException{return subscribeConfirmed(id,EVENT,explicitApproval);}
 Set<String> subscribeConfirmed(long id,String event,boolean explicitApproval)throws IOException{
  if(!explicitApproval)throw new IOException("Subscription not approved");
  Set<String> existing=subscriptions(id,event);if(!existing.isEmpty())return existing;
  String body="{\"broadcaster_user_id\":"+id+",\"events\":[{\"name\":\""+event+"\",\"version\":1}],\"method\":\"webhook\"}";
  try{request("POST","/events/subscriptions",body.getBytes(StandardCharsets.UTF_8));}
  catch(IOException e){ // An uncertain result is not blindly retried.
   Set<String> readback=subscriptions(id,event);if(!readback.isEmpty())return readback;throw e;
  }
  Set<String> confirmed=subscriptions(id,event);if(confirmed.isEmpty())throw new IOException("Subscription not confirmed");
  return confirmed;
 }
 PublicKey publicKey()throws IOException {
  active();JsonObject r=json(transport.call("GET",API+"/public-key",Map.of("Accept","application/json"),null));
  try{
   String pem=str(r.getAsJsonObject("data"),"public_key");
   if(pem.length()>8192||!pem.contains("-----BEGIN PUBLIC KEY-----")||!pem.contains("-----END PUBLIC KEY-----"))throw new IOException("Invalid Kick key");
   String base=pem.replace("-----BEGIN PUBLIC KEY-----","").replace("-----END PUBLIC KEY-----","").replaceAll("\\s+","");
   PublicKey key=KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(base)));
   if(!(key instanceof RSAPublicKey)||((RSAPublicKey)key).getModulus().bitLength()<2048)throw new IOException("Invalid Kick key");
   return key;
  }catch(GeneralSecurityException|RuntimeException e){throw new IOException("Invalid Kick key");}
 }
 @Override public void close(){closed=true;if(transport instanceof HttpTransport)((HttpTransport)transport).close();clientId=null;clientSecret=null;accessToken=null;expiration=0;}
}
