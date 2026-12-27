package jp.nicoreader;
import java.util.*;
import java.util.regex.*;
/** Restore literal internal nasal elongation in mixed scripts only after exact mora alignment. */
final class TrustedMixedNasalLong {
 private static final Pattern SOURCE=Pattern.compile("[\\p{IsHiragana}\\p{IsKatakana}\\p{IsHan}\\u30fc\\u3001\\u3002!?\\uFF01\\uFF1F \\u3000]{2,256}");
 private static final Pattern RAW=Pattern.compile("[\\u3041-\\u3096\\u30a1-\\u30fa\\u30fc'+/_\\u3001\\u3002\\uFF1F]+");
 private static final Pattern HAN=Pattern.compile("\\p{IsHan}");
 private static final Pattern MARKS=Pattern.compile("[\\u3093\\u30f3]\\u30fc+");
 private static boolean nasal(char c){return AquesPronunciation.folded(c)=='\u3093';}
 private static boolean adjacent(char c){return (Character.UnicodeScript.of(c)==Character.UnicodeScript.HAN||AquesPronunciation.isKana(c))&&c!='\u30fc'&&"\u3041\u3043\u3045\u3047\u3049\u3063\u3083\u3085\u3087\u308e\u30a1\u30a3\u30a5\u30a7\u30a9\u30c3\u30e3\u30e5\u30e7\u30ee".indexOf(c)<0;}
 private static final class Reading {
  final StringBuilder stem=new StringBuilder();final LinkedHashMap<Integer,Integer> marks=new LinkedHashMap<>();
  Reading(List<String> chunks){for(String chunk:chunks)for(int i=0;i<chunk.length();i++){
   char c=chunk.charAt(i);if(c=='\u30fc'){if(stem.length()>0&&nasal(stem.charAt(stem.length()-1)))marks.merge(stem.length(),1,Integer::sum);}
   else if(AquesPronunciation.isKana(c))stem.append(AquesPronunciation.folded(c));
  }}
 }
 static List<String> repair(String source,List<String> prior,List<String> tokens,WordReadings words){
  if(prior.isEmpty()||source.indexOf('\u30fc')<0||!SOURCE.matcher(source).matches()||!HAN.matcher(source).find())return prior;
  List<Integer> literal=new ArrayList<>();List<Boolean> literalJoin=new ArrayList<>();Matcher m=MARKS.matcher(source);
  while(m.find()){int count=m.end()-m.start()-1;if(count>24||m.end()>=source.length())return prior;
   boolean join=adjacent(source.charAt(m.end()));
   boolean exclaim=!join&&(source.charAt(m.end())=='!'||source.charAt(m.end())=='\uFF01')&&m.end()+1<source.length()&&adjacent(source.charAt(m.end()+1));
   if(!join&&!exclaim)return prior;literal.add(count);literalJoin.add(join);if(literal.size()>16)return prior;
  }
  if(literal.isEmpty())return prior;
  for(int i=0;i<source.length();i++)if(words.find(source,i,true,"")!=null)return prior;
  for(String c:prior)if(!RAW.matcher(c).matches()||c.getBytes(AquesPronunciation.CP932).length>120)return prior;
  List<String> alternate=AquesPronunciation.renderNasalLongMarks(tokens);if(alternate.isEmpty())return prior;
  for(String c:alternate)if(!RAW.matcher(c).matches()||c.getBytes(AquesPronunciation.CP932).length>120)return prior;
  Reading old=new Reading(prior),expanded=new Reading(alternate);if(!old.stem.toString().contentEquals(expanded.stem))return prior;
  List<Integer> observed=new ArrayList<>();Map<Integer,Integer> insert=new HashMap<>();Set<Integer> joinAt=new HashSet<>();
  for(Map.Entry<Integer,Integer> e:expanded.marks.entrySet()){
   int index=e.getKey(),count=e.getValue(),before=old.marks.getOrDefault(index,0);observed.add(count);
   if(index<=0||before>count||observed.size()>literalJoin.size())return prior;if(before<count){insert.put(index,count-before);if(literalJoin.get(observed.size()-1))joinAt.add(index);}
  }
  // Written source runs, and the expanded renderer's nasal-only runs, must agree exactly.
  if(!observed.equals(literal)||insert.isEmpty())return prior;
  List<String> chunks=new ArrayList<>();int mora=0,applied=0;
  for(String c:prior){StringBuilder b=new StringBuilder();
   for(int i=0;i<c.length();i++){
    char ch=c.charAt(i);if(ch=='\u30fc'||!AquesPronunciation.isKana(ch)){b.append(ch);continue;}
    int index=++mora;Integer add=insert.get(index);if(add==null){b.append(ch);continue;}
    if(!nasal(ch))return prior;int end=i+1,count=0;while(end<c.length()&&(c.charAt(end)=='\u30fc'||c.charAt(end)=='\'')){if(c.charAt(end)=='\u30fc')count++;end++;}
    if(count!=old.marks.getOrDefault(index,0))return prior;
    b.append(c,i,end).append("\u30fc".repeat(add));applied++;i=end-1;
    // Adjacent source text stays joined across one existing slash/plus after the elongated nasal.
    if(joinAt.contains(index)&&end<c.length()&&(c.charAt(end)=='/'||c.charAt(end)=='+'))i++;
   }
   String result=b.toString();
   if(result.getBytes(AquesPronunciation.CP932).length<=120)chunks.add(result);
   else{
    // A longer explicit nasal may exceed the existing 120-byte bound by a few bytes.
    // Repartition only at a complete stop already present in this exact chunk.
    List<String> pieces=splitAtStops(result);if(pieces==null)return prior;chunks.addAll(pieces);
   }
  }
  return applied==insert.size()?chunks:prior;
 }
 private static List<String> splitAtStops(String result){
  List<String> parts=new ArrayList<>();int start=0;
  while(start<result.length()){
   if(result.substring(start).getBytes(AquesPronunciation.CP932).length<=120){parts.add(result.substring(start));break;}
   int safe=-1;
   for(int end=start+1;end<result.length();end++){
    if(result.substring(start,end).getBytes(AquesPronunciation.CP932).length>120)break;
    if(result.charAt(end-1)=='\u3002'&&adjacent(result.charAt(end)))safe=end;
   }
   if(safe<=start)return null;parts.add(result.substring(start,safe));start=safe;if(parts.size()>8)return null;
  }
  if(!String.join("",parts).equals(result))return null;
  for(String part:parts){if(!RAW.matcher(part).matches()||part.getBytes(AquesPronunciation.CP932).length>120||new Reading(Collections.singletonList(part)).stem.length()==0)return null;}
  return parts;
 }
 private TrustedMixedNasalLong(){}
}
