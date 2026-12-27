package jp.nicoreader;
import java.io.IOException;
import java.util.*;
/** Recover explicit question and sentence stops in a fully quoted long part. */
final class TrustedQuotedLongStops {
 interface Read {List<String> read(String s)throws IOException;}
 private static final String RAW="[\u3041-\u3096\u30a1-\u30fa\u30fc/+;'\u3001\u3002\uff1f]+";
 private static boolean spoken(char c){return c>='\u3041'&&c<='\u3096'||c>='\u30a1'&&c<='\u30fa'||c=='\u30fc';}
 private static char fold(char c){return c>='\u30a1'&&c<='\u30f6'?(char)(c-96):c;}
 private static String kana(String s){StringBuilder b=new StringBuilder();for(int i=0;i<s.length();i++)if(spoken(s.charAt(i)))b.append(fold(s.charAt(i)));return b.toString();}
 private static boolean stop(char c){return c=='\u3001'||c=='\u3002'||c=='\uff1f'||c=='?';}
 static String restore(String source,List<String> chunks,WordReadings words,Read read,int capacity)throws IOException{
  if(source.length()<24||source.length()>256||chunks.size()<2||chunks.size()>4||capacity<=120||capacity>200||
     !source.matches("\u300c[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\u30fc\u3001\u3002\uff1f?]+\u300d"))return null;
  for(int i=0;i<source.length();i++)if(words.find(source,i,true,"")!=null)return null;
  String inside=source.substring(1,source.length()-1);
  int question=0,period=0,comma=0,at=0;StringBuilder expected=new StringBuilder();Map<Integer,Character> marks=new TreeMap<>();
  for(int i=0;i<=inside.length();i++){
   if(i<inside.length()&&!stop(inside.charAt(i)))continue;
   if(i==at)return null;String fragment=inside.substring(at,i);
   List<String> local=read.read(fragment);if(local.isEmpty()||local.size()>4)return null;
   StringBuilder y=new StringBuilder();for(String p:local){if(!p.matches(RAW))return null;y.append(kana(p));}
   if(y.length()==0)return null;expected.append(y);
   if(i==inside.length())break;
   char mark=inside.charAt(i);
   if(mark=='?'||mark=='\uff1f'){question++;mark='\uff1f';}
   else if(mark=='\u3002'){if(question!=1)return null;period++;}
   else {if(++comma>3)return null;}
   if(marks.put(expected.length(),mark)!=null)return null;at=i+1;
  }
  if(question!=2||period!=1)return null;
  StringBuilder joined=new StringBuilder();int mora=0;
  for(int i=0;i<chunks.size();i++){
   String ch=chunks.get(i);if(!ch.matches(RAW)||ch.getBytes(AquesPronunciation.CP932).length>120)return null;
   joined.append(ch);mora+=kana(ch).length();
   if(i+1<chunks.size()){
    Character marked=marks.get(mora);char tail=ch.charAt(ch.length()-1);
    if(marked==null||tail!=marked&&!(marked=='\uff1f'&&tail=='\u3002'))return null;
   }
  }
  String old=joined.toString();if(!kana(old).equals(expected.toString()))return null;
  List<Character> letters=new ArrayList<>();List<String> gaps=new ArrayList<>();StringBuilder gap=new StringBuilder();
  for(int i=0;i<old.length();i++){char c=old.charAt(i);if(spoken(c)){letters.add(c);gaps.add(gap.toString());gap.setLength(0);}else gap.append(c);}gaps.add(gap.toString());
  if(gaps.size()!=expected.length()+1||!gaps.get(0).equals("\u3001"))return null;
  String end=gaps.get(gaps.size()-1);if(!end.equals("\u3001")&&!end.equals("\u3001\u3002"))return null;
  int repaired=0;for(Map.Entry<Integer,Character> m:marks.entrySet()){
   int pos=m.getKey();char c=m.getValue();String prior=gaps.get(pos);
   if(c=='\u3001'){if(!prior.equals("\u3001"))return null;continue;}
   if(c=='\uff1f'){
    if(prior.equals("\uff1f")||prior.equals("'\uff1f")){gaps.set(pos,prior+'\u3002');repaired++;}
    else if(!prior.equals("\uff1f\u3002")&&!prior.equals("'\uff1f\u3002"))return null;
   }else{
    if(prior.equals("/")||prior.equals("'/")){gaps.set(pos,prior.substring(0,prior.length()-1)+'\u3002');repaired++;}
    else if(!prior.equals("\u3002")&&!prior.equals("'\u3002"))return null;
   }
  }
  if(repaired==0)return null;
  gaps.set(gaps.size()-1,"\u3001\u3002");
  StringBuilder out=new StringBuilder();for(int i=0;i<letters.size();i++)out.append(gaps.get(i)).append(letters.get(i));
  String result=out.append(gaps.get(letters.size())).toString();
  int bytes=result.getBytes(AquesPronunciation.CP932).length;
  return result.matches(RAW)&&bytes>120&&bytes<=capacity?result:null;
 }
 private TrustedQuotedLongStops(){}
}