package jp.nicoreader;
import java.io.*;
import java.util.*;
import java.util.regex.*;
/** Recover only explicitly repeated Japanese full stops aligned against the existing reading. */
final class TrustedRepeatedStop {
 interface Read {List<String> read(String side)throws IOException;}
 private static final Pattern SOURCE=Pattern.compile("[\\p{IsHiragana}\\p{IsKatakana}\\p{IsHan}ー。]+");
 private static final Pattern STOPS=Pattern.compile("。+");
 private static final Pattern RAW=Pattern.compile("[ぁ-ゖァ-ヺー/+'。、]+");
 private static String kana(String s){
  StringBuilder b=new StringBuilder();for(int i=0;i<s.length();i++){
   char c=s.charAt(i);
   if(c>='ァ'&&c<='ヶ')c-=96;
   if(c=='ー'||c>='ぁ'&&c<='ゖ')b.append(c);
  }return b.toString();
 }
 static List<String> repair(String s,List<String> old,WordReadings words,Read side)throws IOException {
  if(s.indexOf('\u3063')>=0||s.indexOf('\u30c3')>=0){
   List<String> extended=repairImpl(s,old,words,side,true,null);
   if(extended!=old&&!extended.equals(old))return extended;
  }
  return repairImpl(s,old,words,side,false,null);
 }
 static final class LongRepair {
  String logical; List<String> fallback;
 }
 /** Recover only a formerly rejected <=200-byte single source group, and split
  * the fallback exclusively at source-proven repeated stop runs. */
 static LongRepair repairLong(String s,List<String> old,WordReadings words,Read side)throws IOException {
  if(old.size()!=1||s.indexOf('\u3063')<0&&s.indexOf('\u30c3')<0)return null;
  LongRepair result=new LongRepair();repairImpl(s,old,words,side,true,result);
  return result.logical!=null?result:null;
 }
 private static List<String> repairImpl(String s,List<String> old,WordReadings words,Read side,boolean singleSokuon,LongRepair longRepair)throws IOException {
  if(old.isEmpty()||s.length()>256||!s.contains("\u3002\u3002")||!SOURCE.matcher(s).matches())return old;
  boolean multi=old.size()>1;
  String payload;
  if(!multi)payload=old.get(0);
  else{
   // Existing renderer adds a terminal stop at every chunk seam. Recover a
   // comparison stream, but only repartition after source-aligned repeated stops.
   StringBuilder flat=new StringBuilder();
   for(int i=0;i<old.size();i++){
    String chunk=old.get(i);if(!RAW.matcher(chunk).matches()||!chunk.endsWith("\u3002"))return old;
    if(i+1<old.size())flat.append(chunk,0,chunk.length()-1).append('/');else flat.append(chunk);
   }
   payload=flat.toString();
  }
  if(!RAW.matcher(payload).matches())return old;
  Matcher budget=STOPS.matcher(s);int runCount=0;
  while(budget.find())if(++runCount>16||budget.end()-budget.start()>16)return old;
  for(int i=0;i<s.length();i++)if(words.find(s,i,true,"")!=null)return old;
  // Literal source, not tokenizer output, determines the repeated pause and optional terminal sokuon.
  TreeMap<Integer,String> targets=new TreeMap<>();
  StringBuilder expected=new StringBuilder();int at=0;Matcher runs=STOPS.matcher(s);
  while(runs.find()){
   String fragment=s.substring(at,runs.start());
   if(!fragment.isEmpty()){
    List<String> result=side.read(fragment);
    if(result.size()!=1||!RAW.matcher(result.get(0)).matches())return old;
    String y=kana(result.get(0));
    if(y.isEmpty())return old;expected.append(y);
   }
   int count=runs.end()-runs.start();if(count>16)return old;
   // Initial punctuation and plain isolated one-stop punctuation stay untouched. A literal sokuon-ending fragment within repeated stops retains its single explicit stop.
   if(!fragment.isEmpty()&&(count>=2||singleSokuon&&count==1&&(fragment.endsWith("\u3063")||fragment.endsWith("\u30c3")))){
    int end=fragment.length()-1;char c=fragment.charAt(end);boolean accent=c=='っ'||c=='ッ';
    if(accent){
     while(end>=0&&fragment.charAt(end)==c)end--;
     if(end<0)return old;char prior=fragment.charAt(end);
     if(c=='っ'&&!(prior>='ぁ'&&prior<='ゖ')||c=='ッ'&&!(prior>='ァ'&&prior<='ヺ'))return old;
    }
    if(targets.containsKey(expected.length()))return old;
    targets.put(expected.length(),(accent?"'":"")+"。".repeat(count));
   }
   at=runs.end();
  }
  if(at<s.length()){
   List<String> result=side.read(s.substring(at));
   if(result.size()!=1||!RAW.matcher(result.get(0)).matches())return old;
   String y=kana(result.get(0));if(y.isEmpty())return old;expected.append(y);
  }
  if(targets.isEmpty()||!expected.toString().equals(kana(payload)))return old;
  // Preserve all non-targeted moras and boundaries. At a target, only a literal stop
  // can replace the prior slash/plus/stop, and preserve an existing accent if present.
  StringBuilder b=new StringBuilder(),gap=new StringBuilder();List<Integer> safeSeams=new ArrayList<>();int k=0,applied=0;
  for(int i=0;i<=payload.length();i++){
   char c=i<payload.length()?payload.charAt(i):0;
   if(i<payload.length()&&kana(String.valueOf(c)).isEmpty()){gap.append(c);continue;}
   if(targets.containsKey(k)){
    String g=gap.toString(),want=targets.get(k);
    if(!g.matches("[/+'。]*"))return old;
    if(g.indexOf('\'')>=0&&!want.startsWith("'"))want="'"+want;
    b.append(want);if(multi||longRepair!=null)safeSeams.add(b.length());applied++;
   }else b.append(gap);
   gap.setLength(0);if(i<payload.length()){b.append(c);k++;}
  }
  String r=b.toString();
  if(applied!=targets.size())return old;
  if(!multi){
   int bytes=r.getBytes(AquesPronunciation.CP932).length;
   if(longRepair==null)return bytes<=120?Collections.singletonList(r):old;
   int repeatedSokuon=0;for(String x:targets.values())if(x.startsWith("'")&&x.length()>=3)repeatedSokuon++;
   if(bytes<=120||bytes>200||repeatedSokuon<2||!r.endsWith("\u3002"))return old;
  }
  // Pack at literal pause runs only. Never split moras or add a pause to fit
  // the historical 120-byte bound. If no safe seam exists, keep the prior result.
  List<String> chunks=new ArrayList<>();int start=0;
  while(start<r.length()){
   if(r.substring(start).getBytes(AquesPronunciation.CP932).length<=120){chunks.add(r.substring(start));break;}
   int fit=-1;
   for(int seam:safeSeams)if(seam>start){
    if(r.substring(start,seam).getBytes(AquesPronunciation.CP932).length<=120)fit=seam;else break;
   }
   if(fit<=start)return old;
   chunks.add(r.substring(start,fit));start=fit;
  }
  if(chunks.isEmpty()||chunks.size()>16)return old;
  for(String ch:chunks)if(!RAW.matcher(ch).matches()||kana(ch).isEmpty()||!ch.endsWith("\u3002")||ch.getBytes(AquesPronunciation.CP932).length>120)return old;
  if(longRepair!=null){if(chunks.size()<2||!String.join("",chunks).equals(r))return old;longRepair.logical=r;longRepair.fallback=chunks;}
  return chunks;
 }
}
