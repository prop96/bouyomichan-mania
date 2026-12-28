package jp.nicoreader;

import com.google.gson.*;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.security.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BiConsumer;
import java.util.function.LongSupplier;

/**
 * Isolated smartphone-relay feasibility experiment. Only accepts verified
 * Kick chat events, never executes tags, shell commands or fetches a URL.
 * Local transport is loopback-only. No public tunnel or credentials here.
 */
final class KickPhoneWebhook implements AutoCloseable {
 static final int BODY_MAX=24*1024, HEADER_MAX=8192, SEEN_MAX=60000;
 static final long TTL=600_000, FUTURE=60_000;
 static final String PATH="/webhook/kick", EVENT="chat.message.sent", GIFT_EVENT="kicks.gifted",POINTS_EVENT="channel.reward.redemption.updated";
 static final byte[] OK="{\"ok\":true}".getBytes(StandardCharsets.US_ASCII);
 static final byte[] REJECT="{\"error\":\"request_rejected\"}".getBytes(StandardCharsets.US_ASCII);
 static final String PROBE_HEADER="X-Bouyomi-Probe";
 private final String routeProbeTag=UUID.randomUUID().toString();
 private final long broadcaster,earliestPost;
 private final String expectedSlug;
 private int wrongBroadcaster,wrongSlug,oldPost,badPostTime,otherRejected;
 private long httpPost,ingested,headerInvalid,subMismatch,eventMismatch,sigTimestampInvalid,sigBeforeActivation,sigExpired,sigInvalid,createdMissing,createdParse,createdFuture;
 private long lastPostAge=-1,maxPostAge=-1;
 private long observedSigned=0,lastProviderMs=-1,maxProviderMs=-1,lastTransportMs=-1,maxTransportMs=-1,lastStaleAgeMs=-1,maxStaleAgeMs=-1;
 private volatile Set<String> subscriptions;
 private volatile Set<String> giftSubscriptions=Collections.emptySet(),pointSubscriptions=Collections.emptySet();
 private volatile PublicKey key;
 private final LongSupplier clock;
 private final BiConsumer<String,String> sink;
 private final LinkedHashMap<String,Long> seen=new LinkedHashMap<>();
 private final Set<String> pointRedemptions=new java.util.HashSet<>();
 private final Set<Socket> connections=ConcurrentHashMap.newKeySet();
 private final ExecutorService workers=new ThreadPoolExecutor(4,4,0L,TimeUnit.MILLISECONDS,
  new ArrayBlockingQueue<Runnable>(8),r->{Thread t=new Thread(r,"kick-phone-http");t.setDaemon(true);return t;});
 private final ServerSocket listener;
 private final Thread acceptor;
 private volatile boolean stopped; private volatile long activatedAt=Long.MIN_VALUE;
 private int accepted,duplicates,emoteOnly;
 KickPhoneWebhook(int port,long broadcaster,String slug,long earliestPost,Set<String> subscriptions,PublicKey key,BiConsumer<String,String> sink,LongSupplier clock)throws IOException {
  if(slug==null||!slug.matches("[A-Za-z0-9_-]{1,25}"))throw new IllegalArgumentException();
  expectedSlug=slug;this.earliestPost=earliestPost;if(earliestPost<=0)throw new IllegalArgumentException();
  if(broadcaster<=0||!subscriptions.stream().allMatch(KickPhoneWebhook::goodId)||!"RSA".equals(key.getAlgorithm()))throw new IllegalArgumentException();
  this.broadcaster=broadcaster;this.subscriptions=Set.copyOf(subscriptions);this.key=key;this.sink=sink;this.clock=clock;
  listener=new ServerSocket();listener.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),port),16);
  acceptor=new Thread(this::accept,"kick-phone-accept");acceptor.setDaemon(true);
 }
 void rotateKey(PublicKey next){if(!stopped&&next!=null&&"RSA".equals(next.getAlgorithm()))key=next;}
 synchronized void activate(Set<String> ids){activate(ids,Collections.emptySet());}
 synchronized void activate(Set<String> ids,Set<String> gifts){activate(ids,gifts,Set.of());}
 synchronized void activate(Set<String> ids,Set<String> gifts,Set<String> points){if(stopped||ids.isEmpty()||!subscriptions.isEmpty()||!ids.stream().allMatch(KickPhoneWebhook::goodId)||!gifts.stream().allMatch(KickPhoneWebhook::goodId)||!points.stream().allMatch(KickPhoneWebhook::goodId)||!Collections.disjoint(ids,gifts)||!Collections.disjoint(ids,points)||!Collections.disjoint(gifts,points))throw new IllegalStateException("activation denied");activatedAt=clock.getAsLong();pointSubscriptions=Set.copyOf(points);giftSubscriptions=Set.copyOf(gifts);subscriptions=Set.copyOf(ids); }
 String probeTag(){return routeProbeTag;}
 int port(){return listener.getLocalPort();}
 void start(){acceptor.start();}
 private void accept(){
  while(!stopped){
   Socket sock=null;
   try{
    sock=listener.accept();if(stopped){sock.close();break;}
    connections.add(sock);Socket x=sock;
    x.setSoTimeout(2000);workers.execute(()->handle(x));
   }catch(RejectedExecutionException e){if(sock!=null){connections.remove(sock);try{sock.close();}catch(IOException ignored){}}}
   catch(IOException e){if(sock!=null){connections.remove(sock);try{sock.close();}catch(IOException ignored){}}if(stopped)break;}
  }
 }
 private static final class Rejected extends Exception {final int code;Rejected(int n){code=n;}}
 private static void require(boolean b,int code)throws Rejected{if(!b)throw new Rejected(code);}
 private static boolean goodId(String s){return s!=null&&s.matches("[A-Za-z0-9_-]{1,128}");}
 private static String line(InputStream in,int max,long deadline)throws IOException,Rejected {
  ByteArrayOutputStream out=new ByteArrayOutputStream();
  for(;;){require(System.nanoTime()<deadline,408);int c=in.read();
   require(c>=0,400);if(c=='\r'){require(in.read()=='\n',400);return out.toString("US-ASCII");}
   require(c>=0x20&&c<=0x7e||c=='\t',400);require(out.size()<max,431);out.write(c);}
 }
 private static byte[] readBytes(InputStream in,int length,long deadline)throws IOException,Rejected{
  byte[] b=new byte[length];int n=0;
  while(n<length){require(System.nanoTime()<deadline,408);int r=in.read(b,n,length-n);require(r>0,400);n+=r;}
  return b;
 }
 private static byte[] readBody(InputStream in,Map<String,String> h,long deadline)throws Exception {
  String len=h.get("content-length"), te=h.get("transfer-encoding");
  require(!(len!=null&&te!=null),400);
  if(te!=null){
   require(te.equalsIgnoreCase("chunked"),400);ByteArrayOutputStream out=new ByteArrayOutputStream();
   int count=0;for(;;){require(++count<=1024,413);String chunk=line(in,64,deadline);
    require(chunk.matches("[0-9A-Fa-f]{1,8}"),400);long n=Long.parseLong(chunk,16);
    require(n<=BODY_MAX-out.size(),413);
    if(n==0){require(line(in,256,deadline).isEmpty(),400);break;}
    out.write(readBytes(in,(int)n,deadline));require(in.read()=='\r'&&in.read()=='\n',400);
   }return out.toByteArray();
  }
  require(len!=null&&len.matches("[0-9]{1,8}"),411);long n=Long.parseLong(len);
  require(n<=BODY_MAX,413);return readBytes(in,(int)n,deadline);
 }
 private void handle(Socket s){
  try(Socket x=s){
   int code=500;boolean originGet=false;
   try{
    BufferedInputStream in=new BufferedInputStream(x.getInputStream());
    long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(6);
    String request=line(in,256,deadline);
    boolean post=request.equals("POST "+PATH+" HTTP/1.1")||request.equals("POST "+PATH+" HTTP/1.0");
    boolean probe=request.equals("GET "+PATH+" HTTP/1.1")||request.equals("GET "+PATH+" HTTP/1.0");
    Map<String,String> headers=new HashMap<>();int total=0;
    while(true){String l=line(in,HEADER_MAX,deadline);total+=l.length()+2;require(total<=HEADER_MAX&&headers.size()<64,431);
     if(l.isEmpty())break;
     int sep=l.indexOf(':');require(sep>0,400);String name=l.substring(0,sep).toLowerCase(Locale.ROOT);
     require(name.matches("[a-z0-9!#$%&'*+.^_~\u0060|\\-]+"),400);
     require(headers.putIfAbsent(name,l.substring(sep+1).trim())==null,400);
    }
    // Drain the bounded request headers before replying, avoiding TCP resets through proxies.
    if(!post){originGet=probe&&!headers.containsKey("transfer-encoding")&&(!headers.containsKey("content-length")||"0".equals(headers.get("content-length")));throw new Rejected(404);}
    synchronized(this){httpPost++;}
    require(headers.getOrDefault("content-type","").matches("(?i)application/json(?:\\s*;.*)?"),415);
    byte[] body=readBody(in,headers,deadline);
    code=ingest(headers,body);
   }catch(Rejected e){code=e.code;}
   catch(SocketTimeoutException e){code=408;}
   catch(Exception e){code=400;}
   byte[] bytes=code==200?OK:REJECT;
   OutputStream out=x.getOutputStream();
   out.write(("HTTP/1.1 "+code+" "+(code==200?"OK":"Rejected")+"\r\nContent-Type: application/json\r\nConnection: close\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\n"+(originGet?PROBE_HEADER+": "+routeProbeTag+"\r\n":"")+"Content-Length: "+bytes.length+"\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
   out.write(bytes);out.flush();
  }catch(IOException ignored){}finally{connections.remove(s);}
 }
 private static String stringField(JsonObject obj,String name)throws Rejected{
  JsonElement e=obj.get(name);require(e!=null&&e.isJsonPrimitive()&&e.getAsJsonPrimitive().isString(),400);return e.getAsString();
 }
 private static JsonObject objectField(JsonObject obj,String name)throws Rejected{
  JsonElement e=obj.get(name);require(e!=null&&e.isJsonObject(),400);return e.getAsJsonObject();
 }
 private static long numericId(JsonObject obj)throws Rejected{
  JsonElement e=obj.get("user_id");
  require(e!=null&&e.isJsonPrimitive()&&e.getAsJsonPrimitive().isNumber()&&e.getAsString().matches("[1-9][0-9]{0,18}"),400);
  try{return Long.parseLong(e.getAsString());}catch(NumberFormatException ex){throw new Rejected(400);}
 }
 // Gson streaming parser rejects malformed syntax and duplicate keys, limits recursion.
 private static JsonElement readJson(JsonReader in,int depth)throws IOException,Rejected{
  require(depth<=32,400);
  switch(in.peek()){
   case BEGIN_OBJECT: JsonObject o=new JsonObject();in.beginObject();while(in.hasNext()){String n=in.nextName();require(!o.has(n),400);o.add(n,readJson(in,depth+1));}in.endObject();return o;
   case BEGIN_ARRAY: JsonArray a=new JsonArray();in.beginArray();while(in.hasNext())a.add(readJson(in,depth+1));in.endArray();return a;
   case STRING:return new JsonPrimitive(in.nextString());
   case NUMBER:return new JsonPrimitive(new java.math.BigDecimal(in.nextString()));
   case BOOLEAN:return new JsonPrimitive(in.nextBoolean());
   case NULL:in.nextNull();return JsonNull.INSTANCE;
   default:throw new Rejected(400);
  }
 }
 private static JsonObject strictJson(byte[] data)throws Exception{
  String txt=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(data)).toString();
  JsonReader reader=new JsonReader(new StringReader(txt));reader.setLenient(false);
  JsonElement e=readJson(reader,0);require(reader.peek()==JsonToken.END_DOCUMENT&&e.isJsonObject(),400);return e.getAsJsonObject();
 }
 int ingest(Map<String,String> h,byte[] bytes){
  try{
    synchronized(this){ingested++;}
    require(!stopped,503);require(bytes.length<=BODY_MAX,413);
    String id=h.get("kick-event-message-id"),sub=h.get("kick-event-subscription-id"),sig=h.get("kick-event-signature"),ts=h.get("kick-event-message-timestamp");
    if(!goodId(id)){synchronized(this){headerInvalid++;}return 401;}
    String type=h.get("kick-event-type"); boolean gift=GIFT_EVENT.equals(type),points=POINTS_EVENT.equals(type);
    if(!(gift||points||EVENT.equals(type))||!"1".equals(h.get("kick-event-version"))){synchronized(this){eventMismatch++;}return 401;}
    if(sub==null||!(gift?giftSubscriptions:points?pointSubscriptions:subscriptions).contains(sub)){synchronized(this){subMismatch++;}return 401;}
    try{require(ts!=null&&ts.matches("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\d(?:\\.\\d{1,9})?(?:Z|[+-]\\d\\d:\\d\\d)"),401);}catch(Rejected invalid){synchronized(this){sigTimestampInvalid++;}return 401;}
    long t;
    try{t=OffsetDateTime.parse(ts).toInstant().toEpochMilli();}catch(DateTimeException e){synchronized(this){sigTimestampInvalid++;}return 401;}
    long now=clock.getAsLong();
    if(t<now-TTL||t>now+FUTURE){synchronized(this){sigExpired++;}return 401;}
    if(t<activatedAt){synchronized(this){sigBeforeActivation++;}return 401;}
    if(sig==null||!sig.matches("[A-Za-z0-9+/]{256,1024}={0,2}")){synchronized(this){sigInvalid++;}return 401;}
    try{
     Signature check=Signature.getInstance("SHA256withRSA");check.initVerify(key);check.update((id+"."+ts+".").getBytes(StandardCharsets.UTF_8));check.update(bytes);
     if(!check.verify(Base64.getDecoder().decode(sig))){synchronized(this){sigInvalid++;}return 401;}
    }catch(GeneralSecurityException|IllegalArgumentException e){synchronized(this){sigInvalid++;}return 401;}
    JsonObject event=strictJson(bytes);
    JsonObject origin=objectField(event,"broadcaster");
    if(numericId(origin)!=broadcaster){synchronized(this){wrongBroadcaster++;}return 400;}
    long postAge=-1;
    if(!expectedSlug.isEmpty()){
      String actualSlug;
      try{actualSlug=stringField(origin,"channel_slug");}catch(Rejected e){synchronized(this){wrongSlug++;}return 400;}
      if(!expectedSlug.equalsIgnoreCase(actualSlug)){synchronized(this){wrongSlug++;}return 400;}
      long created;String timeField=points?"redeemed_at":"created_at";
      if(!event.has(timeField)||event.get(timeField).isJsonNull()){synchronized(this){createdMissing++;badPostTime++;}return 400;}
      try{created=OffsetDateTime.parse(stringField(event,timeField)).toInstant().toEpochMilli();}
      catch(Rejected|DateTimeException|ArithmeticException e){synchronized(this){createdParse++;badPostTime++;}return 400;}
      if(created<0){synchronized(this){createdParse++;badPostTime++;}return 400;}
      if(created>t+FUTURE||created>now+FUTURE){synchronized(this){createdFuture++;badPostTime++;}return 400;}
      // Measure even signed stale posts; provider queueing and transport delay
      // are distinct. Never retain event payload or identifiers.
      synchronized(this){
       observedSigned++;
       lastProviderMs=Math.max(0,t-created);maxProviderMs=Math.max(maxProviderMs,lastProviderMs);
       lastTransportMs=Math.max(0,now-t);maxTransportMs=Math.max(maxTransportMs,lastTransportMs);
      }
      // Payload creation time is signed, unlike client-local clock. Allow only
      // one second of rounding of provider timestamps, not a replay backlog.
      if(created<earliestPost||created<t-TTL||created<activatedAt-1000||created<now-TTL){synchronized(this){oldPost++;lastStaleAgeMs=Math.max(0,now-created);maxStaleAgeMs=Math.max(maxStaleAgeMs,lastStaleAgeMs);}return 200;}
      postAge=Math.max(0,now-created);
    }
    String msgId=gift?id:stringField(event,points?"id":"message_id");
    require(goodId(msgId),400);
    JsonObject sender=objectField(event,points?"redeemer":"sender");
    String clean;
    boolean owner=false,rejectedPoint=false;
    if(gift){
     JsonObject item=objectField(event,"gift");
     String user=stringField(sender,"username"),name=stringField(item,"name");
     require(goodId(user)&&!name.isBlank()&&name.length()<=128&&!name.matches("(?s).*[\\p{Cc}\\p{Cf}].*"),400);
     numericId(sender);clean=user+"さんがギフト"+name.strip()+"を贈りました";
    }else if(points){
     String state=stringField(event,"status");require(Set.of("pending","accepted","rejected").contains(state),400);rejectedPoint=state.equals("rejected");
     JsonObject reward=objectField(event,"reward");String user=stringField(sender,"username"),name=stringField(reward,"title");
     require(goodId(user)&&!name.isBlank()&&name.length()<=128&&!name.matches("(?s).*[\\p{Cc}\\p{Cf}].*"),400);
     JsonElement cost=reward.get("cost");require(cost!=null&&cost.isJsonPrimitive()&&cost.getAsJsonPrimitive().isNumber()&&cost.getAsString().matches("[1-9][0-9]{0,9}"),400);
     numericId(sender);clean=user+"さんがチャンネルポイント"+cost.getAsString()+"で"+name.strip()+"を贈りました";
    }else{
     String text=stringField(event,"content");require(goodId(msgId)&&!text.isBlank()&&text.length()<=4000,400);
     owner=numericId(sender)==broadcaster;clean=KickEmotes.strip(text);
    }
    synchronized(this){
     require(!stopped,503);
     // TTL insertion order is based on local receipt (not attacker timestamp).
     Iterator<Map.Entry<String,Long>> it=seen.entrySet().iterator();
     while(it.hasNext()){if(it.next().getValue()<=now)it.remove();else break;}
     String a="event:"+id,b=(gift?"gift:":points?"points:":"chat:")+msgId;
     if(points&&pointRedemptions.contains(msgId)){duplicates++;return 200;}
     if(points)require(pointRedemptions.size()<8192,503);
     if(seen.containsKey(a)||seen.containsKey(b)){duplicates++;return 200;}
     require(seen.size()<=SEEN_MAX-2,503); // fail closed rather than evict a still-replayable ID
     seen.put(a,now+TTL+FUTURE);seen.put(b,now+TTL+FUTURE);
     // One redemption for the whole session, even if approval arrives later. A valid
     // rejection is terminal and silent. Do not evict to permit a later replay.
     if(points){pointRedemptions.add(msgId);if(rejectedPoint)return 200;}
     if(clean.isBlank()){emoteOnly++;return 200;}
     sink.accept(gift?"gift":points?"points":owner?"operator":"viewer",clean);
     if(postAge>=0){lastPostAge=postAge;maxPostAge=Math.max(maxPostAge,postAge);}
     accepted++;return 200;
    }
  }catch(Rejected e){synchronized(this){otherRejected++;}return e.code;}
  catch(Exception e){synchronized(this){otherRejected++;}return 400;}
 }
 synchronized String publicStatus(){
  String delay=lastProviderMs<0?"未計測":String.format(java.util.Locale.JAPAN,"%.1f秒",lastProviderMs/1000.0);
  return "受理 "+accepted+"件 / 過去投稿除外 "+oldPost+"件\nKick側配送待ち（直近）："+delay;
 }
 @Override public void close(){
  synchronized(this){stopped=true;seen.clear();pointRedemptions.clear();}
  try{listener.close();}catch(IOException ignored){}
  for(Socket s:connections)try{s.close();}catch(IOException ignored){}
  workers.shutdownNow();
 }
}
