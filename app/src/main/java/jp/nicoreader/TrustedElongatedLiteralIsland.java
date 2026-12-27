package jp.nicoreader;
import java.util.*;
import java.util.regex.*;
/** Preserve later same-script continuation inside two or more explicitly written elongations, never merge the initial stem. */
final class TrustedElongatedLiteralIsland {
 private static final Pattern SOURCE=Pattern.compile("[\\u3041-\\u3096\\u30a1-\\u30f6\\u30fc/]+\\u3002?");
 private static final Pattern KATA=Pattern.compile("[\\u30a1-\\u30f6]");
 private static final Pattern SRC=Pattern.compile("(/*)([\\u3041-\\u3096\\u30a1-\\u30f6\\u30fc])");
 private static final Pattern OUT=Pattern.compile("([/+]*)([\\u3041-\\u3096\\u30a1-\\u30f6\\u30fc])");
 private static final Pattern STRETCH=Pattern.compile("[\\u3041\\u3043\\u3045\\u3047\\u3049]\\u30fc+");
 private static final String SMALL="\u3041\u3043\u3045\u3047\u3049\u30a1\u30a3\u30a5\u30a7\u30a9";
 private static int script(char c){return c>='\u3041'&&c<='\u3096'?1:c>='\u30a1'&&c<='\u30f6'?2:0;}
 private static char fold(char c){return script(c)==2?(char)(c-96):c;}
 private static final class Symbols{final List<Character> chars=new ArrayList<>();final List<String> gaps=new ArrayList<>();}
 private static Symbols parse(String s,Pattern p){Symbols r=new Symbols();Matcher m=p.matcher(s);int end=0;while(m.find()){if(m.start()!=end)return null;r.gaps.add(m.group(1));r.chars.add(m.group(2).charAt(0));end=m.end();}return end==s.length()?r:null;}
 static String repair(String source,String payload,WordReadings words,int cap){
  if(source.length()>128||source.indexOf('/')<0||!SOURCE.matcher(source).matches()||!KATA.matcher(source).find()||!payload.endsWith("\u3002")||payload.indexOf('|')>=0)return payload;
  if(source.endsWith("\u3002"))source=source.substring(0,source.length()-1);
  for(int i=0;i<source.length();i++)if(words.find(source,i,true,"")!=null)return payload;
  Symbols s=parse(source,SRC),a=parse(payload.substring(0,payload.length()-1),OUT);if(s==null||a==null||s.chars.size()!=a.chars.size())return payload;
  for(int i=0;i<s.chars.size();i++){char c=s.chars.get(i),v=a.chars.get(i);if(fold(c)!=fold(v)&&(SMALL.indexOf(c)<0||fold((char)(c+1))!=fold(v)))return payload;}
  boolean changed=false;for(int i=0;i<s.chars.size();){int sc=script(s.chars.get(i)),j=i+1;while(j<s.chars.size()&&(script(s.chars.get(j))==sc||s.chars.get(j)=='\u30fc'))j++;
   if(sc==1&&j-i>=5&&j-i<=20){
    StringBuilder run=new StringBuilder();boolean literal=true;for(int k=i;k<j;k++){if(k>i&&!s.gaps.get(k).isEmpty())literal=false;run.append(s.chars.get(k));}
    Matcher elong=STRETCH.matcher(run);if(literal&&elong.find()&&elong.find()){
     if(s.chars.get(j-1)=='\u30fc'){
      int first=run.indexOf("\u30fc");for(int k=i+first+1;k<j;k++)if(a.gaps.get(k).equals("/")||a.gaps.get(k).equals("+")){a.gaps.set(k,"");changed=true;}
     }else{
      // A non-terminal elongated island: don't move the lexical boundary by
      // guessing. Remove only the generated internal break immediately after
      // a literal small-vowel stretch, with at least two following hiragana.
      elong.reset();while(elong.find()){
       int k=i+elong.end();if(k+1<j&&script(s.chars.get(k))==1&&script(s.chars.get(k+1))==1&&(a.gaps.get(k).equals("/")||a.gaps.get(k).equals("+"))){a.gaps.set(k,"");changed=true;}
      }
     }
    }
   }i=j;
  }
  if(!changed)return payload;StringBuilder out=new StringBuilder();for(int i=0;i<a.chars.size();i++)out.append(a.gaps.get(i)).append(a.chars.get(i));String result=out.append('\u3002').toString();return result.getBytes(AquesPronunciation.CP932).length<=cap?result:payload;
 }
 private TrustedElongatedLiteralIsland(){}
}
