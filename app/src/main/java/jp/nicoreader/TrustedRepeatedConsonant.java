package jp.nicoreader;
import java.util.*;
import java.util.regex.*;
/** Literal repeated consonants in isolated kana syllable groups, following old Windows Roman reading. */
final class TrustedRepeatedConsonant {
 private static final Pattern GROUP=Pattern.compile("(?i)([bcdfghjklmnpqrstvxyz])\\1{1,31}([ぁ-ゖァ-ヺ])");
 private static String repeated(char c,int count){
  switch(c){
   case 'b':case 'v':return "ッブ";case 'c':case 'k':case 'q':return "ック";case 'd':return "ッド";
   case 'f':return "ッフ";case 'g':return "ッグ";case 'h':return "ッハ";case 'j':return "ッジ";case 'l':return "ッル";
   case 'm':return "ッム";case 'n':return "ン".repeat(count);case 'p':return "ップ";case 'r':return "ッア";case 's':return "ッス";
   case 't':return "ット";case 'x':return "ックス";case 'y':return "イー";case 'z':return "ッズ";default:return null;
  }
 }
 private static String literalKana(char c){
  if(c=='っ'||c=='ッ')return "'";
  if(c=='ヴ'||c=='ゔ'||c=='ヷ'||c=='ヸ'||c=='ヹ'||c=='ヺ'||c=='ゕ'||c=='ゖ'||c=='ヵ'||c=='ヶ')return null;
  String small="ぁぃぅぇぉゃゅょゎァィゥェォャュョヮ",large="あいうえおやゆよわアイウエオヤユヨワ";
  int at=small.indexOf(c);if(at>=0)c=large.charAt(at);
  switch(c){case 'は':return "わ";case 'へ':return "え";case 'ぢ':return "じ";case 'づ':return "ず";case 'ゐ':return "い";case 'ゑ':return "え";case 'ヂ':return "ジ";case 'ヅ':return "ズ";case 'ヰ':return "イ";case 'ヱ':return "エ";default:return String.valueOf(c);}
 }
 static List<String> render(String input,WordReadings words){
  if(input.length()>256||input.isEmpty())return null;
  String s=input.endsWith("。")?input.substring(0,input.length()-1):input;
  if(s.isEmpty())return null;
  List<String> groups=new ArrayList<>();int at=0;Matcher m=GROUP.matcher(s);
  while(at<s.length()){
   m.region(at,s.length());if(!m.lookingAt())return null;
   String a=repeated(Character.toLowerCase(m.group(1).charAt(0)),m.end()-m.start()-1),b=literalKana(m.group(2).charAt(0));if(a==null||b==null)return null;
   at=m.end();int end=at;while(end<s.length()&&(s.charAt(end)==' '||s.charAt(end)=='　'))end++;
   if(end-at>8||end==s.length()&&end>at)return null;
   if(end==at&&end<s.length())return null;
   groups.add("/"+a+"/"+b+(end==s.length()?"。":"、".repeat(end-at)));
   if(groups.size()>32)return null;at=end;
  }
  for(int i=0;i<input.length();i++)if(words.find(input,i,true,"")!=null)return null;
  List<String> chunks=new ArrayList<>();StringBuilder b=new StringBuilder();int bytes=0;
  for(String g:groups){int n=g.getBytes(AquesPronunciation.CP932).length;if(n>120)return null;
   if(bytes+n>120){chunks.add(b.toString());b.setLength(0);bytes=0;}b.append(g);bytes+=n;
  }
  if(b.length()>0)chunks.add(b.toString());return chunks.size()>16?null:chunks;
 }
}
