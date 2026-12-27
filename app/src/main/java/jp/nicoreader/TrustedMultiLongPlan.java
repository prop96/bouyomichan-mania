package jp.nicoreader;
import java.util.*;
/** The usual 120-byte packed rendering can decline several literal vowel extensions at once.
 * Restore only a fully source-aligned pure-kana single packed part, with identical non-length symbols.
 * The larger logical form remains under the actual native 200-byte proven bound. */
final class TrustedMultiLongPlan {
 private static final class Reading {
  final StringBuilder stem=new StringBuilder();final Map<Integer,Integer> marks=new LinkedHashMap<>();
  Reading(String text){for(int i=0;i<text.length();i++){char c=text.charAt(i);if(c=='\u30fc')marks.merge(stem.length(),1,Integer::sum);else if(AquesPronunciation.isKana(c))stem.append(AquesPronunciation.folded(c));}}
 }
 static String restore(String source,List<String> prior,List<String> tokens,WordReadings words){
  if(prior.size()!=1||!source.matches("[\u3041-\u3096\u30a1-\u30fa\u30fc]{8,120}\u3002?"))return null;
  Reading literal=new Reading(source);int longRuns=0;for(Map.Entry<Integer,Integer> e:literal.marks.entrySet()){
   int at=e.getKey(),n=e.getValue();if(at==0||at>literal.stem.length()||literal.stem.charAt(at-1)=='\u3093'||n>24)return null;if(n>=8)longRuns++;}
  if(longRuns<2||literal.marks.size()>16)return null;
  for(int i=0;i<source.length();i++){WordReadings.Rule rule=words.find(source,i,true,"");if(rule!=null&&!(source.charAt(i)=='\u30fc'&&rule.key.equals("\u30fc")&&rule.kana.equals("\u30fc")))return null;}
  String old=prior.get(0);if(!old.matches("[\u3041-\u3096\u30a1-\u30fa\u30fc'/+]+\u3002"))return null;
  String expanded=AquesPronunciation.renderMultiLongCandidate(tokens);if(expanded==null||!expanded.matches("[\u3041-\u3096\u30a1-\u30fa\u30fc'/+]+\u3002"))return null;
  int bytes=expanded.getBytes(AquesPronunciation.CP932).length;if(bytes<=120||bytes>200)return null;
  Reading before=new Reading(old),after=new Reading(expanded);
  if(!literal.stem.toString().contentEquals(before.stem)||!literal.stem.toString().contentEquals(after.stem)||!literal.marks.equals(after.marks))return null;
  if(!old.replace("\u30fc","").equals(expanded.replace("\u30fc","")))return null;
  int added=0;for(Map.Entry<Integer,Integer> e:after.marks.entrySet()){int priorCount=before.marks.getOrDefault(e.getKey(),0),n=e.getValue();if(priorCount>n||priorCount<Math.min(6,n))return null;added+=n-priorCount;}
  return added>0?expanded:null;
 }
 private TrustedMultiLongPlan(){}
}
