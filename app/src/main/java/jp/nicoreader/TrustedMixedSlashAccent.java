package jp.nicoreader;
import java.util.*;
import java.util.regex.*;
/** Recover literal script and slash boundaries only in exact aligned mixed-kana small-vowel runs. */
final class TrustedMixedSlashAccent {
 private static final Pattern SOURCE=Pattern.compile("[\\u3041-\\u3096\\u30a1-\\u30fa\\u30fc/]+\\u3002?");
 private static final Pattern SYMBOLS=Pattern.compile("[/+\\u3041-\\u3096\\u30a1-\\u30fa\\u30fc]+\\u3002");
 private static final String SMALL="\u3041\u3043\u3045\u3047\u3049\u30a1\u30a3\u30a5\u30a7\u30a9";
 private static int script(char c){return c>='\u3041'&&c<='\u3096'?1:c>='\u30a1'&&c<='\u30fa'?2:0;}
 private static boolean small(char c){return SMALL.indexOf(c)>=0;}
 private static char hira(char c){return script(c)==2?(char)(c-96):c;}
 private static char expanded(char c){return small(c)?(char)(c+1):c;}
 static List<String> repair(String s,List<String> old,WordReadings words){return repair(s,old,words,120);}
 static List<String> repair(String s,List<String> old,WordReadings words,int cap){
  if(s.length()>128||old.size()!=1||s.indexOf('/')<0||!SOURCE.matcher(s).matches()||s.startsWith("/")||s.endsWith("/")||s.indexOf('\u3063')>=0||s.indexOf('\u30c3')>=0)return old;
  String payload=old.get(0);if(!SYMBOLS.matcher(payload).matches())return old;
  if(s.endsWith("\u3002"))s=s.substring(0,s.length()-1);
  for(int i=0;i<s.length();i++)if(words.find(s,i,true,"")!=null)return old;
  int prev=0,sw=0;boolean smallCross=false;for(int i=0;i<s.length();i++){
   int sc=script(s.charAt(i));if(sc==0)continue;if(prev!=0&&sc!=prev){sw++;if(small(s.charAt(i)))smallCross=true;}prev=sc;
  }
  if(sw<1||!smallCross)return old;
  Matcher src=Pattern.compile("(/*)([\\u3041-\\u3096\\u30a1-\\u30fa\\u30fc])").matcher(s),raw=Pattern.compile("([/+]*)([\\u3041-\\u3096\\u30a1-\\u30fa\\u30fc])").matcher(payload);
  StringBuilder out=new StringBuilder();int priorScript=0,sourceEnd=0,rawEnd=0;
  while(src.find()){
   if(!raw.find()||src.start()!=sourceEnd||raw.start()!=rawEnd)return old;
   char c=src.group(2).charAt(0),v=raw.group(2).charAt(0);int sc=script(c);String gap=src.group(1),g=raw.group(1);
   if(hira(c)!=hira(v)&&(!small(c)||hira(expanded(c))!=hira(v)))return old;
   if(sc!=0){
    if(small(c)&&hira(c)!=hira(v))v=expanded(c);else if(script(v)!=sc)v=sc==2?(char)(hira(v)+96):hira(v);
    if(priorScript!=0&&priorScript!=sc){if(small(c)&&v==c)return old;g="/";}
    else if(gap.length()>=2)g="/";
    else if(gap.length()==1){if(small(c)&&v==expanded(c)&&g.equals("/"))g="";else if(!small(c))g="/";}
    priorScript=sc;
   }
   else if(c!='\u30fc'||v!=c||!gap.isEmpty())return old;
   out.append(g).append(v);sourceEnd=src.end();rawEnd=raw.end();
  }
  if(raw.find()||sourceEnd!=s.length()||!payload.substring(rawEnd).equals("\u3002"))return old;
  String result=out.append('\u3002').toString();return result.getBytes(AquesPronunciation.CP932).length<=cap?Collections.singletonList(result):old;
 }
 private TrustedMixedSlashAccent(){}
}
