
package jp.nicoreader;
import java.util.*;
/** Source-proven old Windows voiced-v spelling. Only adjacent explicit kana pairs. */
final class TrustedVoicedV {
 private static final String SMALL_H="ぁぃぅぇぉゃゅょ", SMALL_K="ァィゥェォャュョ", LARGE_H="あいうえおやゆよ";
 private static final class Occurrence{
  final int index;final char v,small;final int vowel;
  Occurrence(int index,char v,char small,int vowel){this.index=index;this.v=v;this.small=small;this.vowel=vowel;}
 }
 static List<String> repair(String s,List<String> tokens,WordReadings words){
  ArrayList<Occurrence> source=new ArrayList<>();int pairs=0;
  for(int i=0;i<s.length();i++){
   char c=s.charAt(i);if(c!='ヴ'&&c!='ゔ')continue;
   char next=i+1<s.length()?s.charAt(i+1):'\0';
   int n=SMALL_H.indexOf(next);if(n<0)n=SMALL_K.indexOf(next);
   source.add(new Occurrence(i,c,next,n));if(n>=0)pairs++;
  }
  if(pairs==0)return tokens;
  // Imported pronunciation rules always take precedence over literal-source handling.
  for(int i=0;i<s.length();i++){
   WordReadings.Rule r=words.find(s,i,true,"");if(r==null)continue;
   int stop=i+r.key.length();
   for(Occurrence o:source)if(i<o.index+(o.vowel>=0?2:1)&&stop>o.index)return tokens;
  }
  ArrayList<String> changed=new ArrayList<>(tokens.size());int found=0,applied=0;
  for(String token:tokens){
   StringBuilder out=new StringBuilder();
   for(int i=0;i<token.length();i++){
    char c=token.charAt(i);
    if(c!='ゔ'&&c!='ヴ'){out.append(c);continue;}
    if(found>=source.size())return tokens;Occurrence o=source.get(found++);
    if(o.vowel<0){out.append(c);continue;}
    if(i+1>=token.length())return tokens;
    char next=token.charAt(i+1);int n=SMALL_H.indexOf(next);if(n<0)n=SMALL_K.indexOf(next);
    if(n!=o.vowel)return tokens;
    boolean cross=o.v=='ヴ'&&SMALL_H.indexOf(o.small)>=0||o.v=='ゔ'&&SMALL_K.indexOf(o.small)>=0;
    out.append('ぶ');if(cross&&!(o.v=='ヴ'&&o.small=='ぃ'))out.append('/');
    out.append(LARGE_H.charAt(n));i++;applied++;
   }
   changed.add(out.toString());
  }
  return found==source.size()&&applied==pairs?changed:tokens;
 }
}
