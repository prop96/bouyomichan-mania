package jp.nicoreader;
import java.util.*;
/** Preserve an explicit literal sokuon before non-obstruent morae, only under exact whole-clause kana alignment. */
final class TrustedSokuon {
 private static final String BEFORE="あいうえおなにぬねのんまみむめもやゆよらりるれろわを";
 static List<String> repair(String s,List<String> old,WordReadings words){
  if(old.size()!=1||s.length()>60||!s.matches("[あ-ん]+。?")||s.matches(".*[ぁぃぅぇぉゃゅょゎぢづ].*"))return old;
  if(s.endsWith("。"))s=s.substring(0,s.length()-1);
  if(s.isEmpty()||s.startsWith("っ")||s.endsWith("っ"))return old;
  if(!s.matches(".*っ["+BEFORE+"].*"))return old;
  for(int i=0;i<s.length();i++)if(words.find(s,i,true,"")!=null)return old;
  String plain=s.replace("っ","");
  String payload=old.get(0);
  if(!payload.matches("[あ-ん/+'。]+")||!payload.replaceAll("[っ/+'。]","").equals(plain))return old;
  ArrayList<Boolean> target=new ArrayList<>();
  boolean run=false;
  for(int i=0;i<s.length();i++){
   char c=s.charAt(i);
   if(c=='っ'){run=true;continue;}
   target.add(run&&BEFORE.indexOf(c)>=0);run=false;
  }
  StringBuilder b=new StringBuilder();StringBuilder gap=new StringBuilder();
  int k=0;boolean changed=false;
  for(int i=0;i<payload.length();i++){
   char c=payload.charAt(i);
   if(c=='っ'||c=='/'||c=='+'||c=='\''||c=='。'){gap.append(c);continue;}
   if(k>=target.size())return old;
   if(target.get(k)){
    String g=gap.toString();
    if(!g.matches("[/っ]*"))return old;
    if(!g.equals("っ"))changed=true;
    b.append('っ');
   }else b.append(gap);
   gap.setLength(0);b.append(c);k++;
  }
  b.append(gap);
  String r=b.toString();
  return changed&&k==target.size()&&r.getBytes(AquesPronunciation.CP932).length<=120?Collections.singletonList(r):old;
 }
}
