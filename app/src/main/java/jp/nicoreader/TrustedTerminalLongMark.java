package jp.nicoreader;
import java.util.*;
import java.util.regex.*;
/** Preserve a bounded literal terminal prolongation when the phonetic stem matches exactly. */
final class TrustedTerminalLongMark {
 private static final Pattern SOURCE=Pattern.compile("([\\p{IsHiragana}\\u30fc]{1,80}?)(\\u30fc{1,24})([\\u3002!?\\uFF01\\uFF1F]?)");
 private static final Pattern OUTPUT=Pattern.compile("([\\p{IsHiragana}\\p{IsKatakana}\\u30fc'+/]+?)(\\u30fc*)([\\u3002\\uFF1F])");
 static List<String> repair(String source,List<String> prior,WordReadings words){
  if(prior.size()!=1)return prior;
  Matcher in=SOURCE.matcher(source),out=OUTPUT.matcher(prior.get(0));
  if(!in.matches()||!out.matches())return prior;
  String stem=in.group(1),base=out.group(1),marks=in.group(2),existing=out.group(2);
  char last=stem.charAt(stem.length()-1);
  if(last=='\u30fc'||last=='\u3063'||!AquesPronunciation.isKana(last)||marks.length()<=existing.length()||
     (last!='\u3093'&&marks.length()<=7))return prior;
  if(base.isEmpty()||AquesPronunciation.folded(base.charAt(base.length()-1))!=last)return prior;
  StringBuilder fold=new StringBuilder();
  for(int i=0;i<base.length();i++){char c=base.charAt(i);if(c!='\''&&c!='+'&&c!='/')fold.append(AquesPronunciation.folded(c));}
  if(!fold.toString().equals(stem))return prior;
  for(int i=0;i<source.length();i++)if(words.find(source,i,true,"")!=null)return prior;
  String repaired=base+marks+out.group(3);
  return repaired.getBytes(AquesPronunciation.CP932).length<=AquesPronunciation.MAX_CHUNK_BYTES?Collections.singletonList(repaired):prior;
 }
 private TrustedTerminalLongMark(){}
}