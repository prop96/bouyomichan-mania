package jp.nicoreader;
import java.io.*;
import java.util.*;
import java.util.regex.*;
/** Explicit question runs. Preserve the existing kana and all unrelated boundaries. */
final class TrustedQuestionRun {
 interface Read {List<String> read(String side)throws IOException;}
 private static final Pattern SOURCE=Pattern.compile("[\\p{IsHiragana}\\p{IsKatakana}\\p{IsHan}ー?？ 　]+");
 private static final Pattern QUESTIONS=Pattern.compile("[?？]+");
 private static final Pattern RAW=Pattern.compile("[ぁ-ゖァ-ヺー/+'_;。、,？]+");
 private static String kana(String s){
  StringBuilder b=new StringBuilder();for(int i=0;i<s.length();i++){
   char c=s.charAt(i);if(c>='ァ'&&c<='ヶ')c-=96;
   if(c=='ー'||c>='ぁ'&&c<='ゖ')b.append(c);
  }return b.toString();
 }
 private static final class Target {
  final int count;final boolean accent;
  Target(int count,boolean accent){this.count=count;this.accent=accent;}
 }
 static List<String> repair(String s,List<String> old,WordReadings words,Read side)throws IOException {
  if(old.size()!=1||s.length()>256||s.indexOf('?')<0&&s.indexOf('？')<0||!SOURCE.matcher(s).matches())return old;
  String payload=old.get(0);if(!RAW.matcher(payload).matches())return old;
  Matcher budget=QUESTIONS.matcher(s);int runs=0;
  while(budget.find())if(++runs>16||budget.end()-budget.start()>16)return old;
  for(int i=0;i<s.length();i++)if(words.find(s,i,true,"")!=null)return old;
  TreeMap<Integer,Target> targets=new TreeMap<>();StringBuilder expected=new StringBuilder();int at=0;Matcher questions=QUESTIONS.matcher(s);
  while(questions.find()){
   String fragment=s.substring(at,questions.start());boolean accent=false;
   if(!fragment.isEmpty()){
    List<String> sideResult=side.read(fragment);if(sideResult.size()!=1||!RAW.matcher(sideResult.get(0)).matches())return old;
    String y=kana(sideResult.get(0));if(y.isEmpty())return old;expected.append(y);
    int end=fragment.length()-1;char c=fragment.charAt(end);
    if(c=='っ'||c=='ッ'){
     while(end>=0&&fragment.charAt(end)==c)end--;
     if(end>=0){char prev=fragment.charAt(end);accent=c=='っ'&&prev>='ぁ'&&prev<='ゖ'||c=='ッ'&&prev>='ァ'&&prev<='ヺ';}
    }
   }
   if(targets.containsKey(expected.length()))return old;
   targets.put(expected.length(),new Target(questions.end()-questions.start(),accent));at=questions.end();
  }
  if(at<s.length()){
   List<String> sideResult=side.read(s.substring(at));if(sideResult.size()!=1||!RAW.matcher(sideResult.get(0)).matches())return old;
   String y=kana(sideResult.get(0));if(y.isEmpty())return old;expected.append(y);
  }
  if(targets.isEmpty()||!expected.toString().equals(kana(payload)))return old;
  StringBuilder b=new StringBuilder(),gap=new StringBuilder();int k=0,applied=0;
  for(int i=0;i<=payload.length();i++){
   char c=i<payload.length()?payload.charAt(i):0;
   if(i<payload.length()&&kana(String.valueOf(c)).isEmpty()){gap.append(c);continue;}
   Target t=targets.get(k);
   if(t!=null){
    String g=gap.toString();Matcher q=Pattern.compile("？+").matcher(g);
    if(!q.find())return old;int lo=q.start(),hi=q.end();if(q.find())return old;
    String before=g.substring(0,lo),after=g.substring(hi);
    if(t.accent&&before.isEmpty())before="'";
    if(!after.startsWith("。"))after="。"+after;
    b.append(before).append("？".repeat(t.count)).append(after);applied++;
   }else b.append(gap);
   gap.setLength(0);if(i<payload.length()){b.append(c);k++;}
  }
  String z=b.toString();
  return applied==targets.size()&&z.getBytes(AquesPronunciation.CP932).length<=120?Collections.singletonList(z):old;
 }
}
