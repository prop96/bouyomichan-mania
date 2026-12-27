package jp.nicoreader;
import java.util.*;
import java.io.IOException;
/** Literal mixed-kana word runs with a small kana beginning a new script. */
final class TrustedCrossSmall {
 private static final String SH="ぁぃぅぇぉゃゅょゎ", SK="ァィゥェォャュョヮ", LH="あいうえおやゆよわ", LK="アイウエオヤユヨワ";
 interface Reader{List<String> read(String s)throws IOException;}
 private static int script(char c){return c>='ぁ'&&c<='ゖ'?1:c>='ァ'&&c<='ヺ'?2:0;}
 private static char large(char c){int x=SH.indexOf(c);if(x>=0)return LH.charAt(x);x=SK.indexOf(c);return x>=0?LK.charAt(x):c;}
 private static boolean small(char c){return SH.indexOf(c)>=0||SK.indexOf(c)>=0;}
 private static String kana(List<String> chunks){
  StringBuilder out=new StringBuilder();for(String t:chunks)for(int i=0;i<t.length();i++){
   char c=t.charAt(i);int sc=script(c);if(sc==2)c-=96;
   if(sc!=0||c=='ー')out.append(c);
  }return out.toString();
 }
 static List<String> repair(String s,List<String> old,WordReadings words,Reader reader)throws IOException{
  if(s.length()>128||!s.matches("[ぁ-ゖァ-ヺー/]+。?")||s.matches(".*[っッヴゔ].*")||s.startsWith("ー"))return old;
  List<String> runs=new ArrayList<>();StringBuilder current=new StringBuilder();int prev=0;boolean target=false;
  for(int i=0;i<s.length();i++){
   char c=s.charAt(i);if(c=='/'||c=='。')continue;
   int sc=script(c);if(sc==0){if(current.length()==0)return old;current.append(c);continue;}
   if(sc!=prev&&prev!=0){if(small(c))target=true;runs.add(current.toString());current.setLength(0);}
   current.append(c);prev=sc;
  }
  if(current.length()>0)runs.add(current.toString());
  if(!target||runs.size()>48)return old;
  for(int i=0;i<s.length();i++)if(words.find(s,i,true,"")!=null)return old;
  List<String> out=new ArrayList<>();for(String run:runs){
   if(run.length()>48)return old;
   String fragment=large(run.charAt(0))+run.substring(1);
   List<String> r=reader.read(fragment);if(r.size()!=1)return old;
   String v=r.get(0).replaceFirst("^/+","").replaceFirst("。$","");
   if(!v.matches("[ぁ-ゖァ-ヺー/+']+"))return old;
   // Use the literal script in this source run without changing side reading boundaries.
   StringBuilder b=new StringBuilder();int wanted=script(run.charAt(0));
   for(int i=0;i<v.length();i++){char c=v.charAt(i);int got=script(c);if(got==1&&wanted==2)c+=96;else if(got==2&&wanted==1)c-=96;b.append(c);}
   out.add(b.toString());
  }
  String merged=String.join("/",out)+"。";
  List<String> chunks=AquesPronunciation.render(Collections.singletonList(merged));
  if(chunks.isEmpty()||chunks.size()>16)return old;
  for(String t:chunks)if(t.getBytes(AquesPronunciation.CP932).length>120)return old;
  // Only change a literal small kana that the prior reading incorrectly combined across scripts.
  // Preserve every other kana (including small kana within a normal word).
  String a=kana(old),b=kana(chunks),src=kana(Collections.singletonList(s));
  if(a.length()!=src.length()||b.length()!=src.length())return old;
  boolean corrected=false;int previous=0,at=0;
  for(int i=0;i<s.length();i++){
   char c=s.charAt(i);if(c=='/'||c=='。')continue;
   int sc=script(c);char prior=a.charAt(at),next=b.charAt(at),expected=src.charAt(at++);
   if(large(prior)!=large(expected)||large(next)!=large(expected))return old;
   if(prior!=next){if(sc==0||previous==0||sc==previous||!small(c)||next!=large(prior)||!small(prior))return old;corrected=true;}
   if(sc!=0)previous=sc;
  }
  return corrected?chunks:old;
 }
}
