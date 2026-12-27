package jp.nicoreader;
import java.io.IOException;
import java.util.*;
final class TrustedArtificialStopSeam {
 interface Read { List<String> read(String source)throws IOException; }
 private static final String K="[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\u30fc]+";
 private static final String RAW="[\u3041-\u3096\u30a1-\u30fa\u30fc/+;'\u3002]+";
 private static boolean isKana(char c){return c>=0x3041&&c<=0x3096||c>=0x30a1&&c<=0x30fa||c==0x30fc;}
 private static String kana(String s){StringBuilder b=new StringBuilder();for(char c:s.toCharArray())if(isKana(c))b.append(c>=0x30a1&&c<=0x30f6?(char)(c-96):c);return b.toString();}
 private static String aligned(String s,Read read)throws IOException{StringBuilder b=new StringBuilder();List<String> list=read.read(s);if(list.isEmpty()||list.size()>4)return null;for(String x:list){if(!x.matches(RAW))return null;b.append(kana(x));}return b.toString();}
 static String join(String source,List<String> chunks,WordReadings words,Read read,int cap)throws IOException{
  if(source.length()>256||chunks.size()!=2||cap<=120||cap>200||!source.matches("(?:"+K+"\u3002){3}")||TrustedLiteralStop.BROAD_NUM.matcher(source).find())return null;
  for(int i=0;i<source.length();i++)if(words.find(source,i,true,"")!=null)return null;
  String a=chunks.get(0),b=chunks.get(1);if(!a.matches(RAW)||!b.matches(RAW)||!a.endsWith("\u3002")||!b.endsWith("\u3002")||
   a.getBytes(AquesPronunciation.CP932).length<118||a.getBytes(AquesPronunciation.CP932).length>120||b.getBytes(AquesPronunciation.CP932).length>120||
   b.indexOf('\u3002')!=b.length()-1||a.length()<2||b.length()<2||!isKana(a.charAt(a.length()-2))||!isKana(b.charAt(0)))return null;
  int p1=a.indexOf('\u3002'),p2=a.indexOf('\u3002',p1+1),p3=a.indexOf('\u3002',p2+1);
  if(p1<1||p2<=p1+1||p3!=a.length()-1||p3<=p2+1)return null;
  String[] sentences=source.split("\u3002",-1);
  if(!kana(a.substring(0,p1)).equals(aligned(sentences[0],read))||!kana(a.substring(p1+1,p2)).equals(aligned(sentences[1],read)))return null;
  String thirdFirst=kana(a.substring(p2+1,p3)),thirdLast=kana(b);
  if(thirdFirst.isEmpty()||thirdLast.isEmpty()||!(thirdFirst+thirdLast).equals(aligned(sentences[2],read)))return null;
  String result=a.substring(0,p3)+b;int n=result.getBytes(AquesPronunciation.CP932).length;return n>120&&n<=cap?result:null;
 }
 private TrustedArtificialStopSeam(){}
}