package jp.nicoreader;
import java.util.*;
/** Bounded ordinary lower-case loanword supplement. Imported and custom rules win. */
final class TrustedEnglishLoans {
 private static final Map<String,String> READINGS=Map.of(
 "test","\u30c6\u30b9\u30c8","step","\u30b9\u30c6\u30c3\u30d7",
 "stop","\u30b9\u30c8\u30c3\u30d7","reset","\u30ec\u30bb\u30c3\u30c8",
 "check","\u30c1\u30a7\u30c3\u30af","track","\u30c8\u30e9\u30c3\u30af",
 "map","\u30de\u30c3\u30d7","point","\u30dd\u30a4\u30f3\u30c8",
 "pack","\u30d1\u30c3\u30af","start","\u30b9\u30bf\u30a2\u30c8");
 private static final Map<String,WordReadings.Rule> RULES;
 static {Map<String,WordReadings.Rule> r=new HashMap<>();READINGS.forEach((k,v)->r.put(k,new WordReadings.Rule(k,v,true)));RULES=Collections.unmodifiableMap(r);}
 private TrustedEnglishLoans(){}
 private static boolean ident(char c){return c>='a'&&c<='z'||c>='A'&&c<='Z'||c>='0'&&c<='9'||c=='_';}
 static WordReadings.Rule find(String s,int i){
  if(i<0||i>=s.length()||s.charAt(i)<'a'||s.charAt(i)>'z'||i>0&&ident(s.charAt(i-1)))return null;
  int end=i;while(end<s.length()&&ident(s.charAt(end)))end++;
  if(end-i<3||end-i>5)return null;
  return RULES.get(s.substring(i,end));
 }
 static String exactStandalone(String s,WordReadings words){
  String key=s.endsWith("\u3002")?s.substring(0,s.length()-1):s;
  WordReadings.Rule r=RULES.get(key);
  if(r==null||words.find(key,0,true,"")!=r)return null;
  return "/"+r.kana+"\u3002";
 }
}
