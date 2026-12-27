package jp.nicoreader;
import java.io.IOException;
import java.util.*;
final class TrustedPeriodSpaceSeam {
 interface Read {List<String> read(String source)throws IOException;}
 private static final String K="[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\u30fc]+";
 private static final String RAW="[\u3041-\u3096\u30a1-\u30fa\u30fc/+;'\u3001\u3002]+";
 private static boolean isKana(char c){return c>='\u3041'&&c<='\u3096'||c>='\u30a1'&&c<='\u30fa'||c=='\u30fc';}
 private static String kana(String s){StringBuilder b=new StringBuilder();for(int i=0;i<s.length();i++){char c=s.charAt(i);if(!isKana(c))continue;b.append(c>='\u30a1'&&c<='\u30f6'?(char)(c-96):c);}return b.toString();}
 private static String aligned(String source,Read read)throws IOException{
  List<String> chunks=read.read(source);if(chunks.isEmpty()||chunks.size()>4)return null;
  StringBuilder b=new StringBuilder();for(String x:chunks){if(!x.matches(RAW))return null;String k=kana(x);if(k.isEmpty())return null;b.append(k);}return b.toString();
 }
 static String restore(String source,List<String> chunks,WordReadings words,Read read,int capacity)throws IOException{
  if(source.length()>256||chunks.size()!=2||capacity<=120||capacity>200||
     !source.matches(K+"\u3002[ \u3000]"+K+"(?:[ \u3000]"+K+"){1,3}")||
     TrustedLiteralStop.BROAD_NUM.matcher(source).find())return null;
  for(int i=0;i<source.length();i++)if(words.find(source,i,true,"")!=null)return null;
  int at=source.indexOf('\u3002');String left=source.substring(0,at),right=source.substring(at+2);
  String first=chunks.get(0),second=chunks.get(1);
  if(!first.matches(RAW)||!second.matches(RAW)||!first.endsWith("\u3001")||first.indexOf('\u3001')!=first.length()-1||first.indexOf('\u3002')>=0||
     !second.endsWith("\u3002")||second.indexOf('\u3002')!=second.length()-1||
     first.length()<2||second.length()<2||!isKana(first.charAt(first.length()-2))||!isKana(second.charAt(0))||
     first.getBytes(AquesPronunciation.CP932).length>120||second.getBytes(AquesPronunciation.CP932).length>120)return null;
  String a=aligned(left,read);if(a==null||!a.equals(kana(first)))return null;
  String[] tails=right.split("[ \u3000]",-1);StringBuilder expected=new StringBuilder();Set<Integer> positions=new HashSet<>();
  for(int i=0;i<tails.length;i++){String k=aligned(tails[i],read);if(k==null)return null;expected.append(k);if(i+1<tails.length)positions.add(expected.length());}
  if(!expected.toString().equals(kana(second)))return null;
  int k=0,seen=0;StringBuilder gap=new StringBuilder();
  for(int i=0;i<=second.length();i++){
   if(i<second.length()&&!isKana(second.charAt(i))){gap.append(second.charAt(i));continue;}
   String g=gap.toString();
   if(positions.contains(k)){if(!g.equals("\u3001/"))return null;seen++;}
   else if(g.indexOf('\u3001')>=0)return null;
   gap.setLength(0);if(i<second.length())k++;
  }
  if(seen!=positions.size())return null;
  String result=first.substring(0,first.length()-1)+"\u3002\u3001/"+second;
  int size=result.getBytes(AquesPronunciation.CP932).length;return size>120&&size<=capacity?result:null;
 }
 static String restoreLogical(String source,String old,WordReadings words,Read read,int capacity)throws IOException{
  if(source.length()>256||capacity<=120||capacity>200||
     !source.matches(K+"\u3002[ \u3000]"+K+"(?:[ \u3000]"+K+"){1,3}")||TrustedLiteralStop.BROAD_NUM.matcher(source).find()||
     !old.matches(RAW)||!old.endsWith("\u3002")||old.indexOf('\u3002')!=old.length()-1)return null;
  for(int i=0;i<source.length();i++)if(words.find(source,i,true,"")!=null)return null;
  int at=source.indexOf('\u3002');String a=aligned(source.substring(0,at),read);if(a==null)return null;
  String[] tails=source.substring(at+2).split("[ \u3000]",-1);StringBuilder expected=new StringBuilder(a);
  int seam=a.length();Set<Integer> positions=new HashSet<>();positions.add(seam);
  for(int i=0;i<tails.length;i++){String k=aligned(tails[i],read);if(k==null)return null;expected.append(k);if(i+1<tails.length)positions.add(expected.length());}
  if(!expected.toString().equals(kana(old)))return null;
  int k=0,seen=0;StringBuilder gap=new StringBuilder(),out=new StringBuilder();
  for(int i=0;i<=old.length();i++){
   if(i<old.length()&&!isKana(old.charAt(i))){gap.append(old.charAt(i));continue;}
   String g=gap.toString();
   if(positions.contains(k)){if(!g.equals("\u3001/"))return null;if(k==seam)out.append('\u3002');seen++;}
   else if(g.indexOf('\u3001')>=0)return null;
   out.append(g);gap.setLength(0);if(i<old.length()){out.append(old.charAt(i));k++;}
  }
  if(seen!=positions.size())return null;
  String result=out.toString();int size=result.getBytes(AquesPronunciation.CP932).length;
  return size>120&&size<=capacity?result:null;
 }
 private TrustedPeriodSpaceSeam(){}
}