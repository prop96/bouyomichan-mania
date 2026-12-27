package jp.nicoreader;
import java.io.IOException;
import java.util.*;
final class TrustedLeadingSpace {
 interface Read { List<String> read(String source)throws IOException; }
 private static final String K="[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\u30fc]+";
 private static final String RAW="[\u3041-\u3096\u30a1-\u30fa\u30fc/+;'\u3001\u3002]+";
 private static boolean isKana(char c){return c>=0x3041&&c<=0x3096||c>=0x30a1&&c<=0x30fa||c==0x30fc;}
 private static String kana(String s){StringBuilder b=new StringBuilder();for(char c:s.toCharArray())if(isKana(c))b.append(c>=0x30a1&&c<=0x30f6?(char)(c-96):c);return b.toString();}
 private static String aligned(String s,Read read)throws IOException{StringBuilder b=new StringBuilder();List<String> list=read.read(s);if(list.isEmpty()||list.size()>4)return null;for(String x:list){if(!x.matches(RAW))return null;b.append(kana(x));}return b.toString();}
 static String restore(String source,String old,WordReadings words,Read read,int cap)throws IOException{
  if(source.length()>256||cap>200||cap<=0||!source.matches(" "+K+"(?:\u3000"+K+"){1,3}")||
   TrustedLiteralStop.BROAD_NUM.matcher(source).find()||!old.matches(RAW)||old.length()<2||!isKana(old.charAt(0))||
   !old.endsWith("\u3002")||old.indexOf('\u3002')!=old.length()-1||old.getBytes(AquesPronunciation.CP932).length>120)return null;
  for(int i=0;i<source.length();i++)if(words.find(source,i,true,"")!=null)return null;
  String[] fields=source.substring(1).split("\u3000",-1);StringBuilder expected=new StringBuilder();Set<Integer> positions=new HashSet<>();
  for(int i=0;i<fields.length;i++){String k=aligned(fields[i],read);if(k==null||k.isEmpty())return null;expected.append(k);if(i+1<fields.length)positions.add(expected.length());}
  if(!expected.toString().equals(kana(old)))return null;
  int k=0,seen=0;StringBuilder gap=new StringBuilder();
  for(int i=0;i<=old.length();i++){
   if(i<old.length()&&!isKana(old.charAt(i))){gap.append(old.charAt(i));continue;}
   String g=gap.toString();if(positions.contains(k)){if(!g.equals("\u3001/"))return null;seen++;}
   else if(g.indexOf('\u3001')>=0)return null;
   gap.setLength(0);if(i<old.length())k++;
  }
  if(seen!=positions.size())return null;
  String result="\u3001/"+old;return result.getBytes(AquesPronunciation.CP932).length<=cap?result:null;
 }
 private TrustedLeadingSpace(){}
}