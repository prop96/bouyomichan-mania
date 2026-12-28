package jp.nicoreader;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import javax.net.ssl.HttpsURLConnection;
import java.io.*;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/** Read-only update metadata from the one official GitHub repository. Metadata check never downloads an APK. */
final class ReleaseUpdateCheck {
 static final String API="https://api.github.com/repos/prop96/bouyomichan-mania/releases/latest";
 private static final String RELEASE="https://github.com/prop96/bouyomichan-mania/releases/";
 static final int CONNECT_MS=2500, READ_MS=2500, MAX_BYTES=64*1024;
 private static final long DEADLINE_NS=6_000_000_000L;
 private static final Pattern VERSION=Pattern.compile("v?(?:0|[1-9][0-9]{0,8})\\.(?:0|[1-9][0-9]{0,8})(?:\\.(?:0|[1-9][0-9]{0,8}))?");
 private static final Pattern SIZE=Pattern.compile("[1-9][0-9]{0,8}");
 interface ConnectionFactory { HttpsURLConnection open(URL url)throws IOException; }
 static final class Release {
  final String version,page,apkUrl,apkName;
  final long apkSize;
  private Release(String version,String page,String apkUrl,String apkName,long apkSize){this.version=version;this.page=page;this.apkUrl=apkUrl;this.apkName=apkName;this.apkSize=apkSize;}
 }
 enum Outcome { UPDATE, LATEST, FAILED }
 static final class Check {
  final Outcome outcome;final Release release;
  private Check(Outcome outcome,Release release){this.outcome=outcome;this.release=release;}
 }
 private static Check failed(){return new Check(Outcome.FAILED,null);}
 private static int[] version(String text){
  if(text==null||!VERSION.matcher(text).matches())return null;
  String[] v=withoutV(text).split("\\.");int[] out=new int[3];
  for(int i=0;i<v.length;i++)out[i]=Integer.parseInt(v[i]);return out;
 }
 private static String withoutV(String s){return s.startsWith("v")?s.substring(1):s;}
 private static boolean newer(String remote,String current){
  int[] a=version(remote),b=version(current);if(a==null||b==null)return false;
  for(int i=0;i<3;i++){if(a[i]!=b[i])return a[i]>b[i];}return false;
 }
 private static String string(JsonReader r)throws IOException{if(r.peek()!=JsonToken.STRING)throw new IOException("type");return r.nextString();}
 private static boolean bool(JsonReader r)throws IOException{if(r.peek()!=JsonToken.BOOLEAN)throw new IOException("type");return r.nextBoolean();}
 private static void once(Set<String> used,String key)throws IOException{if(!used.add(key))throw new IOException("duplicate");}
 private static final class Asset {String name,state,url;long size;}
 private static Asset asset(JsonReader r)throws IOException{
  Asset a=new Asset();Set<String> used=new HashSet<>();r.beginObject();
  while(r.hasNext()){String k=r.nextName();switch(k){
   case "name":once(used,k);a.name=string(r);break;
   case "state":once(used,k);a.state=string(r);break;
   case "browser_download_url":once(used,k);a.url=string(r);break;
   case "size":once(used,k);if(r.peek()!=JsonToken.NUMBER)throw new IOException("size");String size=r.nextString();if(!SIZE.matcher(size).matches())throw new IOException("size");a.size=Long.parseLong(size);break;
   default:r.skipValue();
  }}r.endObject();return a;
 }
 static Release parse(String body,String current){return parseResult(body,current).release;}
 static Check parseResult(String body,String current){
  if(body==null||body.length()>MAX_BYTES||version(current)==null)return failed();
  try(JsonReader r=new JsonReader(new StringReader(body))){
   r.setLenient(false);Set<String> used=new HashSet<>();String tag=null,page=null;boolean draft=true,pre=true;
   List<Asset> assets=new ArrayList<>();r.beginObject();
   while(r.hasNext()){String k=r.nextName();switch(k){
    case "tag_name":once(used,k);tag=string(r);break;
    case "html_url":once(used,k);page=string(r);break;
    case "draft":once(used,k);draft=bool(r);break;
    case "prerelease":once(used,k);pre=bool(r);break;
    case "assets":once(used,k);r.beginArray();while(r.hasNext()){if(assets.size()>=100)return failed();assets.add(asset(r));}r.endArray();break;
    default:r.skipValue();
   }}r.endObject();if(r.peek()!=JsonToken.END_DOCUMENT)return failed();
   if(!used.containsAll(Arrays.asList("tag_name","html_url","draft","prerelease","assets"))||draft||pre||version(tag)==null)return failed();
   String officialPage=RELEASE+"tag/"+tag;
   if(!officialPage.equals(page))return failed();
   String target="BouyomichanMania-"+withoutV(tag)+".apk";
   String officialAsset=RELEASE+"download/"+tag+"/"+target;
   int matches=0;long apkSize=0;
   for(Asset a:assets)if(target.equals(a.name)){
    if(++matches!=1||!"uploaded".equals(a.state)||!officialAsset.equals(a.url)||a.size<=0||a.size>512L*1024*1024)return failed();
    apkSize=a.size;
   }
   if(matches!=1)return failed();
   return newer(tag,current)?new Check(Outcome.UPDATE,new Release(withoutV(tag),officialPage,officialAsset,target,apkSize)):new Check(Outcome.LATEST,null);
  }catch(IOException|RuntimeException invalid){return failed();}
 }
 static Release fetch(String current,BooleanSupplier cancelled){return fetchResult(current,cancelled).release;}
 static Check fetchResult(String current,BooleanSupplier cancelled){return fetchResult(current,cancelled,url->(HttpsURLConnection)url.openConnection());}
 static Release fetch(String current,BooleanSupplier cancelled,ConnectionFactory factory){return fetchResult(current,cancelled,factory).release;}
 static Check fetchResult(String current,BooleanSupplier cancelled,ConnectionFactory factory){
  if(version(current)==null||cancelled.getAsBoolean()||Thread.currentThread().isInterrupted())return failed();
  HttpsURLConnection c=null;long deadline=System.nanoTime()+DEADLINE_NS;
  try{
   c=factory.open(new URL(API));c.setInstanceFollowRedirects(false);c.setConnectTimeout(CONNECT_MS);c.setReadTimeout(READ_MS);c.setUseCaches(false);
   c.setRequestMethod("GET");c.setRequestProperty("Accept","application/vnd.github+json");c.setRequestProperty("User-Agent","BouyomichanMania-update-check");c.setRequestProperty("Accept-Encoding","identity");
   if(c.getResponseCode()!=200||cancelled.getAsBoolean()||Thread.currentThread().isInterrupted()||System.nanoTime()>deadline)return failed();
   String type=c.getContentType(),encoding=c.getContentEncoding();
   if(type==null||!type.toLowerCase(Locale.ROOT).split(";",2)[0].trim().matches("application/(json|vnd\\.github\\+json)"))return failed();
   if(encoding!=null&&!"identity".equalsIgnoreCase(encoding))return failed();
   long size=c.getContentLengthLong();if(size>MAX_BYTES)return failed();
   ByteArrayOutputStream body=new ByteArrayOutputStream();byte[] buffer=new byte[2048];
   try(InputStream in=c.getInputStream()){
    while(true){if(cancelled.getAsBoolean()||Thread.currentThread().isInterrupted()||System.nanoTime()>deadline)return failed();
     int n=in.read(buffer);if(n<0)break;if(n==0)continue;if(n>MAX_BYTES-body.size())return failed();body.write(buffer,0,n);
    }
   }
   if(cancelled.getAsBoolean()||Thread.currentThread().isInterrupted()||System.nanoTime()>deadline||size>=0&&size!=body.size())return failed();
   String json=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(body.toByteArray())).toString();
   return parseResult(json,current);
  }catch(IOException|RuntimeException ignored){return failed();}finally{if(c!=null)try{c.disconnect();}catch(RuntimeException ignored){}}
 }
 /** Per-fresh-Activity gate, used only on the main thread. Rotation/restoration
  * and a background transition never re-arm a dismissed startup notification. */
 static final class LaunchGate {
  private boolean started,foreground,terminal,touched;private Release pending;
  LaunchGate(boolean allowed){terminal=!allowed;}
  boolean resume(){foreground=true;if(terminal||started)return false;started=true;return true;}
  void touch(){touched=true;}
  void pause(){foreground=false;terminal=true;pending=null;}
  void receive(Release release){if(terminal||!foreground)return;if(release==null){terminal=true;return;}pending=release;}
  Release take(boolean focus,boolean idle,boolean editing){
   if(terminal||!foreground||pending==null)return null;
   if(!idle||touched&&(!focus||editing)){terminal=true;pending=null;return null;}
   if(!focus)return null;
   Release result=pending;pending=null;terminal=true;return result;
  }
 }
 private ReleaseUpdateCheck(){}
}