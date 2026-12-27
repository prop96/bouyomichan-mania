package jp.nicoreader;
import java.io.*;import java.util.*;import java.util.regex.*;
/** Preserve source script switches in literal mixed kana vowel runs. The original
 * converter distinguishes hiragana and katakana islands; no lexical inference. */
final class TrustedLiteralScriptVowel {
 private static final Pattern SOURCE=Pattern.compile("[\\u3041-\\u3096\\u30a1-\\u30f6\\u30fc\\uff5e\\u301c~ \\u3000]+\\u3002?");
 private static final Pattern RAW=Pattern.compile("[\\u3041-\\u3096\\u30a1-\\u30f6\\u30fc/+'\\u3001]+\\u3002");
 private static final String SMALL="\u3041\u3043\u3045\u3047\u3049\u30a1\u30a3\u30a5\u30a7\u30a9";
 private static int script(char c){return c>='\u3041'&&c<='\u3096'?1:c>='\u30a1'&&c<='\u30f6'?2:0;}
 private static char fold(char c){return script(c)==2?(char)(c-96):c;}
 static String repair(String source,String payload,WordReadings words){
  if(source.length()>128||!SOURCE.matcher(source).matches()||!RAW.matcher(payload).matches()||source.indexOf('\u3063')>=0||source.indexOf('\u30c3')>=0)return payload;
  if(source.endsWith("\u3002"))source=source.substring(0,source.length()-1);
  for(int i=0;i<source.length();i++){WordReadings.Rule rule=words.find(source,i,true,"");if(rule!=null&&!rule.key.equals("~"))return payload;}
  List<Character> written=new ArrayList<>();Map<Integer,Integer> spaces=new HashMap<>();
  for(int i=0;i<source.length();i++){
   char c=source.charAt(i);if(c=='~')continue;if(c==' '||c=='\u3000'){spaces.merge(written.size(),1,Integer::sum);continue;}
   written.add(c=='\uff5e'||c=='\u301c'?'\u30fc':c);
  }
  List<Character> spoken=new ArrayList<>();List<String> gaps=new ArrayList<>();StringBuilder gap=new StringBuilder();
  for(int i=0;i<payload.length()-1;i++){char c=payload.charAt(i);if(script(c)!=0||c=='\u30fc'){spoken.add(c);gaps.add(gap.toString());gap.setLength(0);}else gap.append(c);}
  gaps.add(gap.toString());if(written.size()!=spoken.size())return payload;
  for(int i=0;i<written.size();i++){char c=written.get(i),v=spoken.get(i);if(fold(c)!=fold(v)&&(SMALL.indexOf(c)<0||fold((char)(c+1))!=fold(v)))return payload;}
  List<Integer> trans=new ArrayList<>();int previous=0,smallTrans=0;
  for(int i=0;i<written.size();i++){char c=written.get(i);int sc=script(c);if(sc!=0&&previous!=0&&sc!=previous&&!spaces.containsKey(i)){trans.add(i);if(SMALL.indexOf(c)>=0||SMALL.indexOf(written.get(i-1))>=0)smallTrans++;}if(sc!=0)previous=sc;}
  if(trans.size()<4||smallTrans<2)return payload;
  for(int i=0;i<gaps.size();i++){int count=0;for(int j=0;j<gaps.get(i).length();j++)if(gaps.get(i).charAt(j)=='\u3001')count++;if(count!=spaces.getOrDefault(i,0))return payload;}
  boolean changed=false;for(int i:trans)if(gaps.get(i).isEmpty()){gaps.set(i,"/");changed=true;}
  for(int i=0;i<written.size();i++){
   int sc=script(written.get(i));char v=spoken.get(i);if(sc!=0&&script(v)!=sc){spoken.set(i,sc==2?(char)(fold(v)+96):fold(v));changed=true;}
  }
  if(!changed)return payload;StringBuilder out=new StringBuilder();for(int i=0;i<spoken.size();i++)out.append(gaps.get(i)).append(spoken.get(i));String result=out.append(gaps.get(spoken.size())).append('\u3002').toString();
  return result.getBytes(AquesPronunciation.CP932).length<=200?result:payload;
 }

 // Literal repeated vowel with a two-wave ending.  Preserve all preceding
 // source script changes; the only inferred marker is the boundary before
 // the last ordinary vowel in a bounded small/ordinary/small tail.
 static String restoreRepeatedVowelTail(String source,String payload,WordReadings words){
  if(source.length()>128||!source.matches("[\u3041-\u3096\u30a1-\u30f6\u30fc\uff5e\u301c~]+\u3002?")||!RAW.matcher(payload).matches())return payload;
  for(int i=0;i<source.length();i++){WordReadings.Rule rule=words.find(source,i,true,"");if(rule!=null&&!rule.key.equals("~"))return payload;}
  String s=source.endsWith("\u3002")?source.substring(0,source.length()-1):source;
  s=s.replaceFirst("~+$","");if(s.indexOf('~')>=0)return payload;
  s=s.replace('\uff5e','\u30fc').replace('\u301c','\u30fc');
  int n=s.length();if(n<11)return payload;
  char c=s.charAt(n-1);String vowels="\u3042\u3044\u3046\u3048\u304a";
  char full=SMALL.indexOf(c)>=0?(char)(c+1):c;
  if(vowels.indexOf(full)<0)return payload;char small=(char)(full-1);
  if(s.charAt(n-2)!='\u30fc'||s.charAt(n-3)!='\u30fc'||s.charAt(n-4)!=small||s.charAt(n-5)!=small||s.charAt(n-6)!=small)return payload;
  int target=n-7,at=target;while(at>=0&&s.charAt(at)==full)at--;
  int regular=target-at;if(regular<2||regular>3)return payload;
  int smallEnd=at;while(at>=0&&s.charAt(at)==small)at--;int smallCount=smallEnd-at;if(smallCount<3||smallCount>16)return payload;
  // Literal vowel islands only, apart from one leading consonant-bearing
  // kana. No context, dictionary, or unknown intervening lexical text.
  for(int i=0;i<n-3;i++){char x=s.charAt(i),f=fold(x);if(f==full||f==small)continue;if(i!=0||script(x)==0||SMALL.indexOf(x)>=0||vowels.indexOf(f)>=0)return payload;}
  List<Character> spoken=new ArrayList<>();List<String> gaps=new ArrayList<>();StringBuilder gap=new StringBuilder();
  for(int i=0;i<payload.length()-1;i++){char x=payload.charAt(i);if(script(x)!=0||x=='\u30fc'){spoken.add(x);gaps.add(gap.toString());gap.setLength(0);}else gap.append(x);}
  if(gap.length()!=0||spoken.size()!=n)return payload;
  int previous=0;
  for(int i=0;i<n;i++){
   char x=s.charAt(i),v=spoken.get(i);int sc=script(x);
   char expect=SMALL.indexOf(x)>=0?(char)(x+1):x;
   if(v!=expect&&v!=x)return payload;
   String expectedGap=(previous!=0&&sc!=0&&sc!=previous)?"/":"";
   if(!gaps.get(i).equals(expectedGap))return payload;
   if(sc!=0)previous=sc;
  }
  gaps.set(target,"/");StringBuilder out=new StringBuilder();for(int i=0;i<n;i++)out.append(gaps.get(i)).append(spoken.get(i));
  String result=out.append('\u3002').toString();
  return result.getBytes(AquesPronunciation.CP932).length<=200?result:payload;
 }
 private TrustedLiteralScriptVowel(){}
}
