package jp.nicoreader;
import java.util.*;import java.util.regex.*;
/** Recover a single explicit extended vowel run only when the entire existing native part
 * fits the proven 120 CP932-byte bound. Expanded text never bypasses native caps. */
final class TrustedBoundedLongRun {
 private static final Pattern SOURCE=Pattern.compile("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\u30fc\\u3001\\u3002!?\\uFF01\\uFF1F /\\u3000]{2,160}");
 private static final Pattern MARK=Pattern.compile("\\u30fc+");
 private static final Pattern RAW=Pattern.compile("[\\u3041-\\u3096\\u30a1-\\u30fa\\u30fc/+';_,\\u3001\\u3002\\uFF1F]+");
 private static final class Reading{
  final StringBuilder stem=new StringBuilder();final LinkedHashMap<Integer,Integer> marks=new LinkedHashMap<>();
  Reading(String s){for(int i=0;i<s.length();i++){char c=s.charAt(i);if(c=='\u30fc')marks.merge(stem.length(),1,Integer::sum);else if(AquesPronunciation.isKana(c))stem.append(AquesPronunciation.folded(c));}}
 }
 static List<String> repair(String source,List<String> prior,List<String> tokens,WordReadings words){
  if(prior.size()!=1||!SOURCE.matcher(source).matches())return prior;
  Matcher m=MARK.matcher(source);if(!m.find())return prior;int start=m.start(),end=m.end(),count=end-start;if(start==0||count<25||count>57||m.find())return prior;
  char prev=source.charAt(start-1);if(!AquesPronunciation.isKana(prev)&&Character.UnicodeScript.of(prev)!=Character.UnicodeScript.HAN)return prior;
  for(int i=0;i<source.length();i++){WordReadings.Rule rule=words.find(source,i,true,"");if(rule!=null&&!(i>=start&&i<end&&rule.key.length()==1&&rule.key.charAt(0)=='\u30fc'&&rule.kana.equals("\u30fc")))return prior;}
  String raw=prior.get(0);if(!RAW.matcher(raw).matches()||raw.getBytes(AquesPronunciation.CP932).length>120)return prior;
  List<String> alternate=AquesPronunciation.renderBoundedLongRun(tokens);if(alternate.size()!=1||!RAW.matcher(alternate.get(0)).matches())return prior;
  Reading old=new Reading(raw),expanded=new Reading(alternate.get(0));if(!old.stem.toString().contentEquals(expanded.stem)||expanded.marks.size()!=1||old.marks.size()>1)return prior;
  Map.Entry<Integer,Integer> run=expanded.marks.entrySet().iterator().next();int at=run.getKey(),want=run.getValue();if(at<1||at>expanded.stem.length()||want!=count)return prior;int before=old.marks.getOrDefault(at,0);if(before>=want||!old.marks.isEmpty()&&!old.marks.containsKey(at))return prior;
  boolean nasal=expanded.stem.charAt(at-1)=='\u3093';
  if(!nasal&&before<6||nasal&&before!=0)return prior;
  boolean join=end<source.length()&&(AquesPronunciation.isKana(source.charAt(end))||Character.UnicodeScript.of(source.charAt(end))==Character.UnicodeScript.HAN);
  StringBuilder out=new StringBuilder();int mora=0,applied=0;
  for(int i=0;i<raw.length();i++){char c=raw.charAt(i);out.append(c);if(!AquesPronunciation.isKana(c)||c=='\u30fc')continue;if(++mora!=at)continue;
   int existing=0;while(i+1<raw.length()&&(raw.charAt(i+1)=='\u30fc'||raw.charAt(i+1)=='\'')){char z=raw.charAt(++i);out.append(z);if(z=='\u30fc')existing++;}
   if(existing!=before)return prior;out.append("\u30fc".repeat(want-before));applied++;
   if(nasal&&join&&i+1<raw.length()&&(raw.charAt(i+1)=='/'||raw.charAt(i+1)=='+'))i++;
  }
  String result=out.toString();return applied==1&&RAW.matcher(result).matches()&&result.getBytes(AquesPronunciation.CP932).length<=120?Collections.singletonList(result):prior;
 }
 private TrustedBoundedLongRun(){}
}
