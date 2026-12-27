package jp.nicoreader;
import java.util.*;
import java.util.regex.*;
/** Parse only fixed native status and one generated Quick Tunnel URL; never return arbitrary logs. */
final class KickPhoneTunnelLog{
 private static final Pattern URL=Pattern.compile("https://([a-z0-9-]{3,120})\\.trycloudflare\\.com\\b");
 static String candidate(String line){
  Matcher m=URL.matcher(line);
  while(m.find()){
   String sub=m.group(1);
   if(!Set.of("api","www","status","docs","cdn","support").contains(sub)&&(sub.contains("-")||line.contains("|")))return m.group();
  }
  return null;
 }
 static String category(String line){
  String text=line.toLowerCase(Locale.ROOT);
  if(text.contains("failed to resolve")||text.contains("dns")&&(text.contains("error")||text.contains("failed"))||text.contains("lookup")&&(text.contains("timeout")||text.contains("no such host")))return "NATIVE_DNS_WARNING";
  if(text.contains("certificate")||text.contains("x509")||text.contains("tls handshake"))return "NATIVE_TLS_WARNING";
  if(text.contains("7844")&&(text.contains("timeout")||text.contains("refused")||text.contains("failed")||text.contains("error")))return "NATIVE_EDGE_7844_WARNING";
  if(text.contains("quick tunnel")&&(text.contains("failed")||text.contains("error")))return "NATIVE_BOOTSTRAP_WARNING";
  if(text.contains("retrying connection")||text.contains("connection terminated"))return "NATIVE_EDGE_RETRY";
  return null;
 }
}