package jp.nicoreader;
import java.util.*;
import java.util.regex.*;
/** Recover literal nasal script boundaries without re-running lexical/accent models. */
final class TrustedNasalSwitch {
 private static final Pattern SOURCE=Pattern.compile("[んン]{4,}");
 private static final char SEP='\u0001';
 private static final Pattern RAW=Pattern.compile("[んン](?:[/+\u0001]*[んン]){3,}");
 private static final class Run {
  final int start,end;final String source;final boolean change;
  Run(int start,int end,String source){
   this.start=start;this.end=end;this.source=source;
   int changes=0,group=1,max=1;
   for(int i=1;i<source.length();i++){
    if(source.charAt(i)!=source.charAt(i-1)){changes++;group=1;}
    else{group++;max=Math.max(max,group);}
   }
   change=changes>=3&&max<=2;
  }
  String render(){
   StringBuilder b=new StringBuilder();
   for(int i=0;i<source.length();){
    int end=i+1;char c=source.charAt(i);
    while(end<source.length()&&source.charAt(end)==c)end++;
    if(i>0&&end-i==1)b.append('/');
    b.append("ん".repeat(end-i));i=end;
   }return b.toString();
  }
 }
 // Plan-only continuation for a pure written, alternating nasal run. Never erase
 // any literal interior punctuation or a different source phrase.
 static String continuous(String source,List<String> chunks,WordReadings words){
  if(source.length()<4||source.length()>129||!source.matches("[\u3093\u30f3]{4,128}\u3002?"))return null;
  String runText=source.endsWith("\u3002")?source.substring(0,source.length()-1):source;
  Run run=new Run(0,runText.length(),runText);if(!run.change)return null;
  for(int i=0;i<source.length();i++)if(words.find(source,i,true,"")!=null)return null;
  int count=0;
  for(String chunk:chunks){if(!chunk.matches("[\u3093\u30f3/+]+\u3002")||chunk.getBytes(AquesPronunciation.CP932).length>120)return null;
   for(int i=0;i<chunk.length();i++)if(chunk.charAt(i)=='\u3093'||chunk.charAt(i)=='\u30f3')count++;}
  if(count!=runText.length())return null;
  String logical=run.render()+"\u3002";
  if(logical.getBytes(AquesPronunciation.CP932).length<=120||logical.equals(String.join("",chunks)))return null;
  return logical;
 }
 static List<String> repair(String s,List<String> old,WordReadings words){
  if(old.isEmpty()||s.length()>256||!s.contains("ん")||!s.contains("ン"))return old;
  List<Run> source=new ArrayList<>();Matcher sr=SOURCE.matcher(s);int targets=0;
  while(sr.find()){
   Run r=new Run(sr.start(),sr.end(),sr.group());source.add(r);if(r.change)targets++;
   if(r.source.length()>128||source.size()>16)return old;
  }
  if(targets==0)return old;
  for(int i=0;i<s.length();i++){
   WordReadings.Rule r=words.find(s,i,true,"");if(r==null)continue;
   for(Run run:source)if(run.change&&i<run.end&&i+r.key.length()>run.start)return old;
  }
  // A long literal-only nasal part may already have renderer-inserted terminal stops
  // at its chunk seams. Count the exact literal moras, then reuse the same bounded renderer.
  if(source.size()==1&&source.get(0).change&&s.matches("[んン]+。?")&&old.size()>1){
   int count=0;
   for(String ch:old){
    if(!ch.matches("[んン/+]+。"))return old;
    for(int i=0;i<ch.length();i++)if(ch.charAt(i)=='ん'||ch.charAt(i)=='ン')count++;
   }
   Run run=source.get(0);
   if(count!=run.source.length())return old;
   List<String> chunks=AquesPronunciation.render(Collections.singletonList(run.render()+"。"));
   int now=0;
   for(String ch:chunks){
    if(ch.getBytes(AquesPronunciation.CP932).length>120||!ch.matches("[ん/。]+"))return old;
    for(int i=0;i<ch.length();i++)if(ch.charAt(i)=='ん')now++;
   }
   return now==count?chunks:old;
  }
  for(String t:old)if(t.indexOf(SEP)>=0)return old;
  String flat=String.join(String.valueOf(SEP),old);
  Matcher rr=RAW.matcher(flat);StringBuilder out=new StringBuilder();int prior=0,index=0;
  while(rr.find()){
   if(index>=source.size())return old;
   Run r=source.get(index++);String actual=rr.group();
   int n=0;for(int i=0;i<actual.length();i++)if(actual.charAt(i)=='ん'||actual.charAt(i)=='ン')n++;
   if(n!=r.source.length())return old;
   out.append(flat,prior,rr.start());
   if(!r.change)out.append(actual);
   else{
    if(actual.indexOf(SEP)>=0){
     // Repartition only a completely literal nasal-only part, never unrelated speech.
     if(source.size()!=1||!s.matches("[んン]+。?")||rr.start()!=0||!flat.substring(rr.end()).matches("。"))return old;
     List<String> chunks=AquesPronunciation.render(Collections.singletonList(r.render()+"。"));
     int count=0;
     for(String ch:chunks){
      if(ch.getBytes(AquesPronunciation.CP932).length>120||!ch.matches("[ん/。]+"))return old;
      for(int i=0;i<ch.length();i++)if(ch.charAt(i)=='ん')count++;
     }
     return count==n?chunks:old;
    }
    out.append(r.render());
   }
   prior=rr.end();
  }
  if(index!=source.size())return old;
  out.append(flat.substring(prior));
  List<String> chunks=Arrays.asList(out.toString().split(String.valueOf(SEP),-1));
  for(String ch:chunks)if(ch.isEmpty()||ch.getBytes(AquesPronunciation.CP932).length>120)return old;
  return chunks;
 }
}
