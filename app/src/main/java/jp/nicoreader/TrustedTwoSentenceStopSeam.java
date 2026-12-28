package jp.nicoreader;
import java.io.IOException;import java.util.*;
final class TrustedTwoSentenceStopSeam {
 interface Read {List<String> read(String source)throws IOException;}
 private static final String K="[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\u30fc]+";
 private static final String RAW="[\u3041-\u3096\u30a1-\u30fa\u30fc/+;'\u3002]+";
 private static boolean isKana(char c){return c>=0x3041&&c<=0x3096||c>=0x30a1&&c<=0x30fa||c==0x30fc;}
 private static String kana(String s){StringBuilder b=new StringBuilder();for(char c:s.toCharArray())if(isKana(c))b.append(c>=0x30a1&&c<=0x30f6?(char)(c-96):c);return b.toString();}
 private static String aligned(String s,Read read)throws IOException{StringBuilder b=new StringBuilder();List<String> l=read.read(s);if(l.isEmpty()||l.size()>4)return null;for(String x:l){if(!x.matches(RAW))return null;b.append(kana(x));}return b.toString();}
 static String join(String source,List<String> chunks,WordReadings words,Read read,int cap)throws IOException{
  if(source.length()>256||chunks.size()!=2||cap<=120||cap>200||!source.matches("(?:"+K+"\u3002){2}")||TrustedLiteralStop.BROAD_NUM.matcher(source).find())return null;
  for(int i=0;i<source.length();i++)if(words.find(source,i,true,"")!=null)return null;
  String a=chunks.get(0),b=chunks.get(1);if(!a.matches(RAW)||!b.matches(RAW)||!a.endsWith("\u3002")||!b.endsWith("\u3002")||a.length()<2||b.length()<2||!isKana(a.charAt(a.length()-2))||!isKana(b.charAt(0)))return null;
  int size=a.getBytes(AquesPronunciation.CP932).length;if(size<118||size>120||b.getBytes(AquesPronunciation.CP932).length>120||b.indexOf('\u3002')!=b.length()-1)return null;
  int explicit=a.indexOf('\u3002'),seam=a.indexOf('\u3002',explicit+1);if(explicit<1||seam!=a.length()-1||seam<=explicit+1)return null;
  String[] parts=source.split("\u3002",-1);if(!kana(a.substring(0,explicit)).equals(aligned(parts[0],read)))return null;
  String left=kana(a.substring(explicit+1,seam)),right=kana(b);if(left.isEmpty()||right.isEmpty()||!(left+right).equals(aligned(parts[1],read)))return null;
  String result=a.substring(0,seam)+b;int n=result.getBytes(AquesPronunciation.CP932).length;return n>120&&n<=cap?result:null;
 }
 private TrustedTwoSentenceStopSeam(){}
}
