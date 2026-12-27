package jp.nicoreader;

import java.io.IOException;
import java.net.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import okhttp3.*;
import org.json.JSONObject;

final class KickPairProtocol {
 private static final Pattern PUBLIC=Pattern.compile("https://[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.trycloudflare\\.com");
 private static final Pattern CODE=Pattern.compile("[A-Za-z0-9_-]{43}");
 private static final MediaType JSON=MediaType.get("application/json; charset=utf-8");
 final HttpUrl origin;
 private final String code;
 private KickPairProtocol(HttpUrl o,String c){origin=o;code=c;}
 static KickPairProtocol parse(String raw){
  if(raw==null||raw.length()>220||!raw.startsWith("BMC1|"))return null;
  String[] p=raw.split("\\|",-1);
  if(p.length!=3||!CODE.matcher(p[2]).matches())return null;
  boolean fixture=BuildConfig.LOCAL_FIXTURE&&p[1].equals("http://127.0.0.1:18755");
  if(!fixture&&!PUBLIC.matcher(p[1]).matches())return null;
  HttpUrl origin=KickRelayConfig.parseOrigin(p[1]);
  if(origin==null||(!fixture&&(!origin.isHttps()||origin.port()!=443)))return null;
  return new KickPairProtocol(origin,p[2]);
 }
 private static boolean publicAddress(InetAddress ip){
  if(ip.isAnyLocalAddress()||ip.isLoopbackAddress()||ip.isLinkLocalAddress()||ip.isSiteLocalAddress()||ip.isMulticastAddress())return false;
  byte[] b=ip.getAddress();int a=b[0]&255,c=b[1]&255;
  if(b.length==4)return a>0&&a<224&&a!=10&&a!=127&&!(a==100&&c>=64&&c<=127)&&!(a==169&&c==254)&&!(a==172&&c>=16&&c<=31)&&!(a==192&&(c==168||c==0||c==2))&&!(a==198&&(c==18||c==19||c==51))&&!(a==203&&c==0&&(b[2]&255)==113);
  // Allow globally routable IPv6 unicast only, excluding documentation and unique-local.
  return b.length==16&&(a&0xe0)==0x20&&!(a==0x20&&c==1&&(b[2]&255)==0x0d&&(b[3]&255)==0xb8);
 }
 static OkHttpClient client(){
  return new OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
   .proxy(Proxy.NO_PROXY).connectTimeout(8,TimeUnit.SECONDS).readTimeout(8,TimeUnit.SECONDS).callTimeout(12,TimeUnit.SECONDS)
   .dns(host->{List<InetAddress> addresses=Dns.SYSTEM.lookup(host);if(BuildConfig.LOCAL_FIXTURE&&host.equals("127.0.0.1"))return addresses;
    if(addresses.isEmpty()||addresses.stream().anyMatch(x->!publicAddress(x)))throw new UnknownHostException("Relay address rejected");return addresses;}).build();
 }
 Request claim(){
  return new Request.Builder().url(origin.newBuilder().encodedPath("/v1/pair").build()).post(RequestBody.create("{\"version\":1,\"code\":\""+code+"\"}",JSON)).header("Accept","application/json").build();
 }
 Request status(String token){
  return new Request.Builder().url(origin.newBuilder().encodedPath("/v1/status").build()).header("Authorization","Bearer "+token).header("Accept","application/json").build();
 }
 static String json(Response r)throws Exception{
  if(r.code()!=200||r.body()==null||r.body().contentType()==null||!r.body().contentType().subtype().equalsIgnoreCase("json"))throw new IOException("Pairing failed");
  ResponseBody b=r.body();if(b.contentLength()>1024)throw new IOException("Pairing failed");
  byte[] out=new byte[1025];int n=0,k;try(java.io.InputStream in=b.byteStream()){while(n<out.length&&(k=in.read(out,n,out.length-n))>0)n+=k;}
  if(n==out.length)throw new IOException("Pairing failed");return java.nio.charset.StandardCharsets.UTF_8.newDecoder().onMalformedInput(java.nio.charset.CodingErrorAction.REPORT).onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT).decode(java.nio.ByteBuffer.wrap(out,0,n)).toString();
 }
 String token(String raw)throws Exception{
  JSONObject payload=new JSONObject(raw);
  Object ver=payload.get("version"),url=payload.get("origin"),t=payload.get("token");
  if(payload.length()!=3||!Integer.valueOf(1).equals(ver)||!origin.toString().equals(url)||!(t instanceof String)||!((String)t).matches("[A-Za-z0-9_-]{32,128}")||!KickRelayConfig.validToken((String)t)||!raw.equals("{\"version\":1,\"origin\":\""+origin+"\",\"token\":\""+t+"\"}"))throw new IOException("Pairing failed");
  return (String)t;
 }
 static boolean ready(String raw){return "{\"protocol\":2,\"ready\":true}".equals(raw);}
}
