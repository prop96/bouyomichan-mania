package jp.nicoreader;
import java.io.*;import java.util.*;import java.util.regex.*;
/** Continuous call only for a source-proven homogeneous repeated Roman-nasal unit. */
final class TrustedRepeatedRomanNasalPlan {
 private static final Pattern SOURCE=Pattern.compile("((?:rr|hh)[んン])(?: {1,3}\\1){1,19}");
 static boolean eligibleLiteral(String source){
  return source!=null&&source.length()<=128&&SOURCE.matcher(source).matches();
 }
 static String eligibleSource(String original,List<SpeechRules.Part> parts){
  String part=TrustedAsciiTripleDot.exactTrailingPart(original,parts,true);
  return eligibleLiteral(part)?part:null;
 }
 static String join(String source,List<String> fallback,WordReadings words,int capacity,TrustedAsciiTripleDot.Read read)throws IOException{
  if(!eligibleLiteral(source)||fallback.size()<2||(capacity!=180&&capacity!=200))return null;
  for(int i=0;i<source.length();i++)if(words.find(source,i,true,"")!=null)return null;
  Matcher m=SOURCE.matcher(source);if(!m.matches())return null;
  String unit=m.group(1);
  List<String> one=read.read(unit);
  if(one.size()!=1||!one.get(0).matches("/ッ[ァ-ヺ]/[んン]。")||one.get(0).charAt(one.get(0).length()-2)!=unit.charAt(unit.length()-1))return null;
  String stem=one.get(0).substring(0,one.get(0).length()-1);
  StringBuilder expected=new StringBuilder();int at=0;
  while(at<source.length()){
   if(!source.startsWith(unit,at))return null;expected.append(stem);at+=unit.length();
   if(at==source.length())break;
   int start=at;while(at<source.length()&&source.charAt(at)==' ')at++;
   if(at-start<1||at-start>3||at==source.length())return null;
   expected.append("、".repeat(at-start));
  }
  expected.append('。');
  for(String ch:fallback)if(ch.isEmpty()||ch.getBytes(AquesPronunciation.CP932).length>120)return null;
  String joined=String.join("",fallback);
  int bytes=joined.getBytes(AquesPronunciation.CP932).length;
  return bytes>120&&bytes<=capacity&&joined.equals(expected.toString())?joined:null;
 }
 private TrustedRepeatedRomanNasalPlan(){}
}
