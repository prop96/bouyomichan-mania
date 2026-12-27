package jp.nicoreader;
import java.util.regex.*;
final class TrustedKatakanaText {
 static boolean safeSource(String raw){
  if(raw.length()>1024)return false;
  for(int i=0;i<raw.length();){
   int c=raw.codePointAt(i);i+=Character.charCount(c);
   if(c<128||c==0x3000||(c>=0xff01&&c<=0xff9f))continue;
   String s=new String(Character.toChars(c));
   if(!java.text.Normalizer.normalize(s,java.text.Normalizer.Form.NFKC).equals(s))return false;
  }
  return true;
 }

 static String render(String s,WordReadings words){
  if(!s.matches(".*[ァ-ヺ].*")||!s.matches("[ァ-ヺー 　/!、。？]+")||s.length()>256||s.startsWith("ー")||s.contains("!!")||s.contains("ッッ")||s.contains("ッヂ")||s.contains("ッヅ")||s.matches(".*[ッ、。？! /　]ー.*"))return null;
  for(int i=0;i<s.length();i++)if(words.find(s,i,true,"")!=null)return null;
  StringBuilder b=new StringBuilder();
  for(int i=0;i<s.length();i++){
   char c=s.charAt(i),prev=i==0?'\0':s.charAt(i-1),next=i+1>=s.length()?'\0':s.charAt(i+1);
   if(c=='ッ'&&(next=='\0'||next=='。')) {b.append("'");continue;}
   if(c=='ッ'&&"!、　 /？".indexOf(next)>=0) continue;
   if(c=='ヂ')c='ジ';if(c=='ヅ')c='ズ';
   if(c==' '||c=='　'){b.append("、/");continue;}
   if(c=='!'){b.append('、');continue;}
   if(c=='ヴ'){b.append('ブ');continue;}
   if("ァィゥェォャュョ".indexOf(c)>=0){
    if("キャキュキョギャギュギョシャシュショジャジュジョチャチュチョニャニュニョヒャヒュヒョビャビュビョピャピュピョミャミュミョリャリュリョティディスィズィウィウェウォファフィフェフォツァツィツェツォシェジェチェ".contains(""+prev+c)){b.append(c);continue;}
    c=(char)(c+1);
   }
   b.append(c);
  }
  if(!b.toString().endsWith("。"))b.append("。");
  String r=b.toString();
  return r.getBytes(AquesPronunciation.CP932).length<=120?r:null;
 }
}
