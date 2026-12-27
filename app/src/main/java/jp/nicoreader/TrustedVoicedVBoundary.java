package jp.nicoreader;
import java.util.*;
/** Literal mixed-script voiced-v pairs. A source-proven repeated v island
 * with a following small hiragana vowel does not split the preceding vi pair. */
final class TrustedVoicedVBoundary {
 private static final String SMALL_H="\u3041\u3043\u3045\u3047\u3049",SMALL_K="\u30a1\u30a3\u30a5\u30a7\u30a9";
 private static boolean v(char c){return c=='\u30f4'||c=='\u3094';}
 private static boolean spoken(char c){return c>='\u3041'&&c<='\u3096'||c>='\u30a1'&&c<='\u30f6';}
 private static char fold(char c){return c>='\u30a1'&&c<='\u30f6'?(char)(c-96):c;}
 static String restore(String source,String payload,WordReadings words){
  if(source.length()>256||!source.matches("[\u30f4\u3094\u3041\u3043\u3045\u3047\u3049\u30a1\u30a3\u30a5\u30a7\u30a9 \u3000]+")||
     !payload.matches("[\u3041-\u3096\u30a1-\u30f6/+'\u3001]+\u3002"))return payload;
  for(int i=0;i<source.length();i++)if(words.find(source,i,true,"")!=null)return payload;
  List<Character> written=new ArrayList<>();Map<Integer,Integer> space=new HashMap<>();Map<Integer,Integer> position=new HashMap<>();
  for(int i=0;i<source.length();i++){
   char c=source.charAt(i);if(c==' '||c=='\u3000'){space.merge(written.size(),1,Integer::sum);continue;}
   if(!v(c)&&(i==0||!v(source.charAt(i-1))))return payload;
   position.put(i,written.size());written.add(c);
  }
  List<Character> letters=new ArrayList<>();List<String> gaps=new ArrayList<>();StringBuilder gap=new StringBuilder();
  for(int i=0;i<payload.length()-1;i++){char c=payload.charAt(i);if(spoken(c)){letters.add(c);gaps.add(gap.toString());gap.setLength(0);}else gap.append(c);}
  gaps.add(gap.toString());if(written.size()!=letters.size())return payload;
  for(int i=0;i<written.size();i++){
   char c=written.get(i),expect=v(c)?'\u3076':(char)(fold(c)+1);
   if(fold(letters.get(i))!=expect)return payload;
  }
  for(int i=0;i<gaps.size();i++){int commas=0;for(int j=0;j<gaps.get(i).length();j++)if(gaps.get(i).charAt(j)=='\u3001')commas++;if(commas!=space.getOrDefault(i,0))return payload;}
  boolean changed=false;
  for(int i=0;i+4<source.length();i++){
   if(source.charAt(i)!='\u30f4'||source.charAt(i+1)!='\u3043'||source.charAt(i+2)!='\u30f4'||source.charAt(i+3)!='\u30f4'||SMALL_H.indexOf(source.charAt(i+4))<0)continue;
   int at=position.get(i);
   if(!gaps.get(at+1).isEmpty()||!gaps.get(at+3).isEmpty())return payload;
   String following=source.charAt(i+4)=='\u3043'?"":"/";
   if(!gaps.get(at+4).equals(following))return payload;
   if(gaps.get(at+2).equals("/")){gaps.set(at+2,"");changed=true;}
   else if(!gaps.get(at+2).isEmpty())return payload;
  }
  if(!changed)return payload;
  // In this literal vowel-only family, one or two explicit leading
  // spaces preserve their commas and the following onset boundary.
  int leading=space.getOrDefault(0,0);
  if(leading>2)return payload;
  if(leading>0){
   String prefix="\u3001".repeat(leading);
   if(gaps.get(0).equals(prefix))gaps.set(0,prefix+"/");
   else if(!gaps.get(0).equals(prefix+"/"))return payload;
  }
  StringBuilder out=new StringBuilder();for(int i=0;i<letters.size();i++)out.append(gaps.get(i)).append(letters.get(i));
  return out.append(gaps.get(letters.size())).append('\u3002').toString();
 }
 private TrustedVoicedVBoundary(){}
}