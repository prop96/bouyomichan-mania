package jp.nicoreader;
import java.util.*;
import java.util.regex.*;
/** Recover only source-aligned explicit nonnasal elongations within the existing DLL byte bound. */
final class TrustedExplicitLongMark {
 private static final Pattern SOURCE=Pattern.compile("[\\p{IsHiragana}\\p{IsKatakana}\\p{IsHan}\\u30fc\\u3001\\u3002!?\\uFF01\\uFF1F \\u3000]{2,256}");
 private static final Pattern RAW=Pattern.compile("[\\u3041-\\u3096\\u30a1-\\u30fa\\u30fc'+/_\\u3001\\u3002\\uFF1F]+");
 private static final Pattern MARKS=Pattern.compile("\\u30fc+");
 private static final class Reading {
  final StringBuilder stem=new StringBuilder();final LinkedHashMap<Integer,Integer> marks=new LinkedHashMap<>();
  Reading(List<String> chunks){for(String chunk:chunks)for(int i=0;i<chunk.length();i++){
   char c=chunk.charAt(i);if(c=='\u30fc')marks.merge(stem.length(),1,Integer::sum);
   else if(AquesPronunciation.isKana(c))stem.append(AquesPronunciation.folded(c));
  }}
 }
 static List<String> repair(String source,List<String> prior,List<String> tokens,WordReadings words){
  if(prior.isEmpty()||!SOURCE.matcher(source).matches())return prior;
  List<Integer> literal=new ArrayList<>();Matcher m=MARKS.matcher(source);
  while(m.find()){int count=m.end()-m.start();if(count>24)return prior;if(count>=8){literal.add(count);if(literal.size()>16)return prior;}}
  if(literal.isEmpty())return prior;
  for(int i=0;i<source.length();i++)if(words.find(source,i,true,"")!=null)return prior;
  for(String c:prior)if(!RAW.matcher(c).matches()||c.getBytes(AquesPronunciation.CP932).length>120)return prior;
  List<String> alternate=AquesPronunciation.renderLongMarks(tokens);if(alternate.isEmpty())return prior;
  for(String c:alternate)if(!RAW.matcher(c).matches()||c.getBytes(AquesPronunciation.CP932).length>120)return prior;
  Reading old=new Reading(prior),expanded=new Reading(alternate);
  if(!old.stem.toString().contentEquals(expanded.stem))return prior;
  List<Integer> observed=new ArrayList<>();Map<Integer,Integer> insert=new HashMap<>();
  for(Map.Entry<Integer,Integer> e:expanded.marks.entrySet())if(e.getValue()>=8){
   int index=e.getKey(),count=e.getValue(),before=old.marks.getOrDefault(index,0);observed.add(count);
   if(index<=0||before>count||before<6)return prior;
   if(before<count)insert.put(index,count-before);
  }
  // The explicit runs from the original comment must match the expanded renderer one-for-one.
  if(!observed.equals(literal)||insert.isEmpty())return prior;
  List<String> chunks=new ArrayList<>();int mora=0,applied=0;
  for(String c:prior){StringBuilder b=new StringBuilder();int lastMark=-1,lastIndex=-1;
   for(int i=0;i<c.length();i++){
    char ch=c.charAt(i);
    if(ch=='\u30fc'){lastMark=b.length();lastIndex=mora;}
    else if(AquesPronunciation.isKana(ch)){
     if(lastMark>=0&&insert.containsKey(lastIndex)){b.insert(lastMark+1,"\u30fc".repeat(insert.get(lastIndex)));applied++;}
     lastMark=-1;lastIndex=-1;mora++;
    }
    b.append(ch);
   }
   if(lastMark>=0&&insert.containsKey(lastIndex)){b.insert(lastMark+1,"\u30fc".repeat(insert.get(lastIndex)));applied++;}
   String result=b.toString();if(result.getBytes(AquesPronunciation.CP932).length>120)return prior;chunks.add(result);
  }
  return applied==insert.size()?chunks:prior;
 }
 private TrustedExplicitLongMark(){}
}
