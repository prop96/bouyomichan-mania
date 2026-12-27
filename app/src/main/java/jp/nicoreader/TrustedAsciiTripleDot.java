package jp.nicoreader;
import java.io.*;import java.util.*;import java.util.regex.*;
/** Source-proven literal ASCII triple-dot pauses, not general punctuation normalization. */
final class TrustedAsciiTripleDot {
 interface Read {List<String> read(String source)throws IOException;}
 private static final String LETTER="[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}ー]";
 private static final String SIDE=LETTER+"(?:[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}ー、]*"+LETTER+")?";
 private static final Pattern SOURCE=Pattern.compile(SIDE+"(?:\\.{3}"+SIDE+"){1,4}");
 private static final Pattern RAW=Pattern.compile("[ぁ-ゖァ-ヺー/+'、。]+");
 // Only parameters already parsed by SpeechRules are eligible. Never execute commands here.
 private static final String SAFE_TAG="(?:[abdghrty]\\)|(?:速度|音程|speed|pitch)\\([0-9]{1,3}\\)|エコー[)）]|echo\\))";
 private static final Pattern PREFIX=Pattern.compile("(?:"+SAFE_TAG+")*"),LAST_TAG=Pattern.compile(SAFE_TAG+"$");
 static String exactTrailingPart(String original,List<SpeechRules.Part> parts,boolean multi){
  if(original==null||original.length()>1024||parts.isEmpty()||parts.size()>16||!multi&&parts.size()!=1)return null;
  String part=parts.get(parts.size()-1).text;
  if(part.isEmpty()||!original.endsWith(part))return null;
  String prefix=original.substring(0,original.length()-part.length());
  if(parts.size()==1){if(!PREFIX.matcher(prefix).matches())return null;}
  else{
   if(!LAST_TAG.matcher(prefix).find())return null;
   for(int i=0;i<parts.size()-1;i++)if(parts.get(i).text.equals(part))return null;
  }
  return part;
 }
 static boolean eligibleLiteral(String source){
  return source!=null&&source.length()<=256&&SOURCE.matcher(source).matches()&&!TrustedLiteralStop.BROAD_NUM.matcher(source).find();
 }
 static String eligibleSource(String original,List<SpeechRules.Part> parts){
  String part=exactTrailingPart(original,parts,false);
  return eligibleLiteral(part)?part:null;
 }
 private static String kana(String text){
  StringBuilder b=new StringBuilder();
  for(int i=0;i<text.length();i++){char c=text.charAt(i);if(AquesPronunciation.isKana(c)||c=='ー')b.append(AquesPronunciation.folded(c));}
  return b.toString();
 }
 static List<String> repair(String source,List<String> old,WordReadings words,Read read)throws IOException{
  if(!eligibleLiteral(source)||old.size()!=1)return old;
  for(int i=0;i<source.length();i++)if(words.find(source,i,true,"")!=null)return old;
  String prior=old.get(0);if(!RAW.matcher(prior).matches()||!prior.endsWith("。")||prior.indexOf('。')!=prior.length()-1)return old;
  String[] sides=source.split("\\.{3}",-1);
  StringBuilder expected=new StringBuilder();List<Integer> cuts=new ArrayList<>();
  for(int i=0;i<sides.length;i++){
   List<String> isolated=read.read(sides[i]);if(isolated.size()!=1||!RAW.matcher(isolated.get(0)).matches())return old;
   String k=kana(isolated.get(0));if(k.isEmpty())return old;expected.append(k);
   if(i+1<sides.length)cuts.add(expected.length());
  }
  if(!expected.toString().equals(kana(prior)))return old;
  List<Integer> offsets=new ArrayList<>();
  for(int i=0;i<prior.length();i++){char c=prior.charAt(i);if(AquesPronunciation.isKana(c)||c=='ー')offsets.add(i);}
  StringBuilder out=new StringBuilder(prior);
  for(int n=cuts.size()-1;n>=0;n--){
   int cut=cuts.get(n);if(cut<=0||cut>=offsets.size())return old;
   int left=offsets.get(cut-1)+1,right=offsets.get(cut);
   String gap=prior.substring(left,right);
   if(gap.equals("/"))out.replace(left,right,"、、、");else if(!gap.equals("、、、"))return old;
  }
  String changed=out.toString();
  return changed.getBytes(AquesPronunciation.CP932).length<=120&&!changed.equals(prior)?Collections.singletonList(changed):old;
 }
 private TrustedAsciiTripleDot(){}
}
