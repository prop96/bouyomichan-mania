
package jp.nicoreader;
import java.io.*;
import java.util.*;
import java.util.regex.*;
/** Restrict literal emoji names and question pauses to individually verified source sequences.
 * These are Unicode text, not platform-stamp events. No standalone or generic emoji handling. */
final class TrustedPunctuationEmoji{
 interface Read {List<String> read(String side)throws IOException;}
 private static final Pattern EVENT=Pattern.compile("([!?\uFF01\uFF1F])(?:("+new String(Character.toChars(0x1f914))+"|"+new String(Character.toChars(0x1f970))+")|("+ "\u2600\ufe0f|"+new String(Character.toChars(0x1f469))+"\u200d"+new String(Character.toChars(0x1f33e))+"))");
 private static final Pattern SIDE=Pattern.compile("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\u30fc!?\uFF01\uFF1F]+");
 private static String kana(String s){return CleanBoundaryCnn.fold(s).replaceAll("[^\u3041-\u3096\u30fc]","");}
 private static String unpunctuated(String s){return CleanBoundaryCnn.fold(s).replaceAll("[\uFF1F\u3001\u3002]","");}
 static List<String> repair(String s,List<String> baseline,WordReadings words,Read read)throws IOException{
  if(s.length()>256||baseline.size()!=1||TrustedLiteralStop.BROAD_NUM.matcher(s).find())return baseline;
  for(int i=0;i<s.length();i++)if(words.find(s,i,true,"")!=null)return baseline;
  Matcher m=EVENT.matcher(s);
  int prev=0,count=0;StringBuilder out=new StringBuilder(),base=new StringBuilder(),untouched=new StringBuilder();
  while(m.find()){
   if(++count>4)return baseline;
   String side=s.substring(prev,m.start());boolean question=m.group(1).equals("?")||m.group(1).equals("\uFF1F");
   if(side.isEmpty()||!SIDE.matcher(side).matches()||"!?!\uFF01\uFF1F".indexOf(side.charAt(side.length()-1))>=0)return baseline;
   if(m.group(3)!=null&&!question)return baseline;
   if(m.group(3)!=null&&m.end()==s.length())return baseline; // unknown terminal is not the proven interior-pause case.
   List<String> before=read.read(side+m.group(1));
   if(before.size()!=1)return baseline;
   String b=before.get(0);
   String expected=question?"\uFF1F":"\u3002";
   if(question){if(b.endsWith("\uFF1F\u3002"))b=b.substring(0,b.length()-1);if(!b.endsWith(expected))return baseline;}
   else{if(!b.endsWith(expected)&&!b.endsWith("\u3001"))return baseline;b=b.substring(0,b.length()-1);}
   base.append(kana(b));untouched.append(b);out.append(b);
   if(question)out.append('\u3002');else out.append("\u3001/");
   if(m.group(2)!=null){
    int cp=m.group(2).codePointAt(0);
    out.append(cp==0x1f914?"\u304b\u3093\u304c\u3048\u308b":"\u306f\u30fc\u3068");
    if(m.end()!=s.length())out.append('/');
   }
   prev=m.end();
  }
  if(count==0)return baseline;
  String tail=s.substring(prev);
  if(!tail.isEmpty()){
   if(!SIDE.matcher(tail).matches())return baseline;
   List<String> after=read.read(tail);if(after.size()!=1)return baseline;
   base.append(kana(after.get(0)));untouched.append(after.get(0));out.append(after.get(0));
  }else out.append('\u3002');
  String candidate=out.toString(),original=baseline.get(0);
  if(!base.toString().equals(kana(original))||!unpunctuated(untouched.toString()).equals(unpunctuated(original))||candidate.getBytes(AquesPronunciation.CP932).length>120||
     !candidate.matches("[\u3041-\u3096\u30a1-\u30fa\u30fc/+';\u3001\u3002\uFF1F]+"))return baseline;
  return Collections.singletonList(candidate);
 }
}
