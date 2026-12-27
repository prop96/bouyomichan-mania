package jp.nicoreader;
import java.util.*;
import java.util.regex.*;
/** Recover one explicit nasal prolongation when the source and expanded phonetic tokens agree. */
final class TrustedLexicalNasalLong {
 private static final Pattern SOURCE=Pattern.compile("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\u30fc\\u301c\\uFF5E\\u3001\\u3002!?\\uFF01\\uFF1F /\\u3000]{2,160}");
 private static final Pattern MARK=Pattern.compile("[\\u30fc\\u301c\\uFF5E]+");
 private static final Pattern RAW=Pattern.compile("[\\u3041-\\u3096\\u30a1-\\u30fa\\u30fc'+/_,\\u3001\\u3002\\uFF1F]+");
 private static boolean nasal(char c){return AquesPronunciation.folded(c)=='\u3093';}
 private static final class Read {
  final StringBuilder stem=new StringBuilder();final LinkedHashMap<Integer,Integer> marks=new LinkedHashMap<>();
  Read(List<String> chunks){for(String chunk:chunks)for(int i=0;i<chunk.length();i++){
   char c=chunk.charAt(i);if(c=='\u30fc')marks.merge(stem.length(),1,Integer::sum);
   else if(AquesPronunciation.isKana(c))stem.append(AquesPronunciation.folded(c));
  }}
 }
 static List<String> repair(String source,List<String> prior,List<String> tokens,WordReadings words){
  if(prior.size()!=1||!SOURCE.matcher(source).matches())return prior;
  Matcher m=MARK.matcher(source);if(!m.find())return prior;int start=m.start(),end=m.end(),count=end-start;char mark=source.charAt(start);
  if(start==0||count>24)return prior;if(m.find())return repairMultiple(source,prior,tokens,words);for(int j=start;j<end;j++)if(source.charAt(j)!=mark)return prior;
  char prev=source.charAt(start-1);if(!AquesPronunciation.isKana(prev)&&Character.UnicodeScript.of(prev)!=Character.UnicodeScript.HAN)return prior;
  for(int i=0;i<source.length();i++){WordReadings.Rule rule=words.find(source,i,true,"");if(rule!=null&&!(i>=start&&i<end&&rule.key.length()==1&&rule.key.charAt(0)==source.charAt(i)&&rule.kana.equals("\u30fc")))return prior;}
  String old=prior.get(0);if(!RAW.matcher(old).matches()||old.getBytes(AquesPronunciation.CP932).length>120)return prior;
  List<String> alternate=AquesPronunciation.renderNasalLongMarks(tokens);if(alternate.size()!=1||!RAW.matcher(alternate.get(0)).matches())return prior;
  Read x=new Read(prior),y=new Read(alternate);
  if(!x.stem.toString().contentEquals(y.stem)||y.marks.size()!=1)return prior;
  Map.Entry<Integer,Integer> target=y.marks.entrySet().iterator().next();int at=target.getKey(),want=target.getValue();if(at<1||at>y.stem.length()||!nasal(y.stem.charAt(at-1))||want!=count||!x.marks.isEmpty())return prior;
  boolean join=end<source.length()&&(AquesPronunciation.isKana(source.charAt(end))||Character.UnicodeScript.of(source.charAt(end))==Character.UnicodeScript.HAN);
  StringBuilder result=new StringBuilder();int mora=0,applied=0;
  for(int i=0;i<old.length();i++){
   char c=old.charAt(i);result.append(c);if(!AquesPronunciation.isKana(c)||c=='\u30fc')continue;
   if(++mora!=at)continue;if(!nasal(c))return prior;
   if(i+1<old.length()&&old.charAt(i+1)=='\'')result.append(old.charAt(++i));
   result.append("\u30fc".repeat(count));applied++;
   if(join&&i+1<old.length()&&(old.charAt(i+1)=='/'||old.charAt(i+1)=='+'))i++;
  }
  String out=result.toString();return applied==1&&RAW.matcher(out).matches()&&out.getBytes(AquesPronunciation.CP932).length<=120?Collections.singletonList(out):prior;
 }

 // Multiple runs are accepted only when every source run maps to exactly one expanded run.
 // Do not alter existing nonnasal runs, existing chunk seams, or unrelated lexical substitutions.
 private static List<String> repairMultiple(String source,List<String> prior,List<String> tokens,WordReadings words){
  List<Integer> counts=new ArrayList<>();List<Boolean> joins=new ArrayList<>();Set<Integer> literalPositions=new HashSet<>();Matcher m=MARK.matcher(source);
  while(m.find()){
   int first=m.start(),end=m.end(),count=end-first;if(first==0||count>24||counts.size()>=8)return prior;
   char kind=source.charAt(first),prev=source.charAt(first-1);if(!AquesPronunciation.isKana(prev)&&Character.UnicodeScript.of(prev)!=Character.UnicodeScript.HAN)return prior;
   for(int j=first;j<end;j++){if(source.charAt(j)!=kind)return prior;literalPositions.add(j);}
   counts.add(count);joins.add(end<source.length()&&(AquesPronunciation.isKana(source.charAt(end))||Character.UnicodeScript.of(source.charAt(end))==Character.UnicodeScript.HAN));
  }
  if(counts.size()<2)return prior;
  for(int i=0;i<source.length();i++){WordReadings.Rule rule=words.find(source,i,true,"");if(rule!=null&&!(literalPositions.contains(i)&&rule.key.length()==1&&rule.key.charAt(0)==source.charAt(i)&&rule.kana.equals("\u30fc")))return prior;}
  String old=prior.get(0);if(!RAW.matcher(old).matches()||old.getBytes(AquesPronunciation.CP932).length>120)return prior;
  List<String> alternate=AquesPronunciation.renderNasalLongMarks(tokens);if(alternate.size()!=1||!RAW.matcher(alternate.get(0)).matches())return prior;
  Read x=new Read(prior),y=new Read(alternate);if(!x.stem.toString().contentEquals(y.stem)||y.marks.size()!=counts.size())return prior;
  Map<Integer,Integer> add=new HashMap<>();Set<Integer> joinAt=new HashSet<>();int index=0;
  for(Map.Entry<Integer,Integer> run:y.marks.entrySet()){
   int at=run.getKey(),want=run.getValue(),before=x.marks.getOrDefault(at,0);if(at<1||at>y.stem.length()||want!=counts.get(index)||before>want)return prior;
   if(before<want){if(!nasal(y.stem.charAt(at-1)))return prior;add.put(at,want-before);if(joins.get(index))joinAt.add(at);}index++;
  }
  if(add.isEmpty()||!y.marks.keySet().containsAll(x.marks.keySet()))return prior;
  StringBuilder result=new StringBuilder();int mora=0,applied=0;
  for(int i=0;i<old.length();i++){
   char c=old.charAt(i);result.append(c);if(!AquesPronunciation.isKana(c)||c=='\u30fc')continue;
   int at=++mora;if(!add.containsKey(at))continue;if(!nasal(c))return prior;
   int existing=0;while(i+1<old.length()&&(old.charAt(i+1)=='\u30fc'||old.charAt(i+1)=='\'')){char next=old.charAt(++i);result.append(next);if(next=='\u30fc')existing++;}
   if(existing!=x.marks.getOrDefault(at,0))return prior;result.append("\u30fc".repeat(add.get(at)));applied++;
   if(joinAt.contains(at)&&i+1<old.length()&&(old.charAt(i+1)=='/'||old.charAt(i+1)=='+'))i++;
  }
  String out=result.toString();return applied==add.size()&&RAW.matcher(out).matches()&&out.getBytes(AquesPronunciation.CP932).length<=120?Collections.singletonList(out):prior;
 }
 private TrustedLexicalNasalLong(){}
}
