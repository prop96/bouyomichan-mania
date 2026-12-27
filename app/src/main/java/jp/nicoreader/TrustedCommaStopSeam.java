package jp.nicoreader;
import java.io.IOException;
import java.util.*;
final class TrustedCommaStopSeam {
 interface Read { List<String> read(String source)throws IOException; }
 private static final String K="[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\u30fc]+";
 private static final String RAW="[\u3041-\u3096\u30a1-\u30fa\u30fc/+;'\u3001\u3002]+";
 private static boolean isKana(char c){return c>=0x3041&&c<=0x3096||c>=0x30a1&&c<=0x30fa||c==0x30fc;}
 private static String kana(String s){StringBuilder b=new StringBuilder();for(char c:s.toCharArray())if(isKana(c))b.append(c>=0x30a1&&c<=0x30f6?(char)(c-96):c);return b.toString();}
 private static String aligned(String s,Read read)throws IOException{StringBuilder b=new StringBuilder();List<String> list=read.read(s);if(list.isEmpty()||list.size()>4)return null;for(String x:list){if(!x.matches(RAW))return null;b.append(kana(x));}return b.toString();}
 static String join(String source,List<String> chunks,WordReadings words,Read read,int cap)throws IOException{
  if(chunks.size()!=2||source.length()>256||cap<=120||cap>200||!source.matches(K+"\u3001"+K+"\u3002"+K)||TrustedLiteralStop.BROAD_NUM.matcher(source).find())return null;
  for(int i=0;i<source.length();i++)if(words.find(source,i,true,"")!=null)return null;
  String a=chunks.get(0),b=chunks.get(1);
  if(!a.matches(RAW)||!b.matches(RAW)||!a.endsWith("\u3001")||a.indexOf('\u3001')!=a.length()-1||a.indexOf('\u3002')>=0||
   b.indexOf('\u3001')>=0||!b.endsWith("\u3002")||b.indexOf('\u3002')==b.length()-1||b.indexOf('\u3002',b.indexOf('\u3002')+1)!=b.length()-1||
   a.length()<2||!isKana(a.charAt(a.length()-2))||!isKana(b.charAt(0))||
   a.getBytes(AquesPronunciation.CP932).length>120||b.getBytes(AquesPronunciation.CP932).length>120)return null;
  int comma=source.indexOf('\u3001'),stop=source.indexOf('\u3002'),bp=b.indexOf('\u3002');
  if(!kana(a).equals(aligned(source.substring(0,comma),read))||!kana(b.substring(0,bp)).equals(aligned(source.substring(comma+1,stop),read))||!kana(b.substring(bp+1)).equals(aligned(source.substring(stop+1),read)))return null;
  String result=a+b;int n=result.getBytes(AquesPronunciation.CP932).length;
  if(n<=120||n>cap)return null;
  // Preserve the stock hearsay-clause pronunciation only at the already
  // aligned middle-clause stop. Keep both original shards for fallback.
  final String sourceTail="\u305f\u305d\u3046\u3067\u3059";
  final String oldTail="\u305f/\u305d'\u3046+\u3067'\u3059";
  final String newTail="\u305f+\u305d\u3046\u3067\u3059";
  String middle=source.substring(comma+1,stop);
  if(middle.endsWith(sourceTail)&&source.indexOf(sourceTail)==stop-sourceTail.length()&&source.lastIndexOf(sourceTail)==stop-sourceTail.length()&&
     b.substring(0,bp).endsWith(oldTail)&&result.indexOf(oldTail)==result.lastIndexOf(oldTail)){
   int end=a.length()+bp;
   String fixed=result.substring(0,end-oldTail.length())+newTail+result.substring(end);
   int m=fixed.getBytes(AquesPronunciation.CP932).length;
   if(m>120&&m<=cap&&kana(result).equals(kana(fixed))&&fixed.matches(RAW))return fixed;
  }
  return result;
 }
 private TrustedCommaStopSeam(){}
}