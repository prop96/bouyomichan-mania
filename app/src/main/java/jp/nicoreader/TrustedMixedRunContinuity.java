package jp.nicoreader;
import java.io.IOException;
import java.util.*;
import java.util.regex.*;
/** Only remove a generated boundary inside an exactly aligned contiguous hiragana island when its independent literal reading agrees. */
final class TrustedMixedRunContinuity {
 interface Reader{List<String> read(String s)throws IOException;}
 private static final Pattern SOURCE=Pattern.compile("[\\u3041-\\u3096\\u30a1-\\u30fa\\u30fc/]+\\u3002?");
 private static final Pattern SOURCE_SYMBOL=Pattern.compile("(/*)([\\u3041-\\u3096\\u30a1-\\u30fa\\u30fc])");
 private static final Pattern SPEECH_SYMBOL=Pattern.compile("([/+]*)([\\u3041-\\u3096\\u30a1-\\u30fa\\u30fc])");
 private static final String SMALL="\u3041\u3043\u3045\u3047\u3049\u30a1\u30a3\u30a5\u30a7\u30a9";
 private static int script(char c){return c>='\u3041'&&c<='\u3096'?1:c>='\u30a1'&&c<='\u30fa'?2:0;}
 private static char fold(char c){return script(c)==2?(char)(c-96):c;}
 private static final class Symbols{final ArrayList<Character> chars=new ArrayList<>();final ArrayList<String> gaps=new ArrayList<>();}
 private static Symbols parse(String text,Pattern p){Symbols r=new Symbols();Matcher m=p.matcher(text);int at=0;while(m.find()){if(m.start()!=at)return null;r.gaps.add(m.group(1));r.chars.add(m.group(2).charAt(0));at=m.end();}return at==text.length()?r:null;}
 static String refine(String source,String payload,WordReadings words,int cap,Reader reader)throws IOException{
  if(source.length()>128||source.indexOf('/')<0||!SOURCE.matcher(source).matches()||!payload.endsWith("\u3002"))return payload;
  if(source.endsWith("\u3002"))source=source.substring(0,source.length()-1);
  for(int i=0;i<source.length();i++)if(words.find(source,i,true,"")!=null)return payload;
  Symbols s=parse(source,SOURCE_SYMBOL),a=parse(payload.substring(0,payload.length()-1),SPEECH_SYMBOL);if(s==null||a==null||s.chars.size()!=a.chars.size())return payload;
  boolean cross=false;int prev=0;for(int i=0;i<s.chars.size();i++){char c=s.chars.get(i),v=a.chars.get(i);if(fold(c)!=fold(v)&&(SMALL.indexOf(c)<0||fold((char)(c+1))!=fold(v)))return payload;int sc=script(c);if(sc!=0){if(prev!=0&&prev!=sc&&SMALL.indexOf(c)>=0)cross=true;prev=sc;}}if(!cross)return payload;
  boolean changed=false;for(int i=0;i<s.chars.size();){int sc=script(s.chars.get(i));int j=i+1;while(j<s.chars.size()&&(script(s.chars.get(j))==sc||s.chars.get(j)=='\u30fc'))j++;
   if(sc==1&&j-i>=2&&j-i<=12){StringBuilder fragment=new StringBuilder();boolean eligible=true;for(int k=i;k<j;k++){if(k>i&&!s.gaps.get(k).isEmpty())eligible=false;fragment.append(s.chars.get(k));}if(eligible){
    List<String> side;try{side=reader.read(fragment.toString());}catch(IOException|RuntimeException invalid){i=j;continue;}
    if(side.size()==1&&side.get(0).endsWith("\u3002")){String t=side.get(0);Symbols b=parse(t.substring(0,t.length()-1),SPEECH_SYMBOL);if(b!=null&&b.chars.size()==j-i){boolean align=true;for(int k=i;k<j;k++)if(fold(a.chars.get(k))!=fold(b.chars.get(k-i)))align=false;
     if(align)for(int k=i+1;k<j;k++)if(a.gaps.get(k).equals("+")&&b.gaps.get(k-i).isEmpty()){a.gaps.set(k,"");changed=true;}
    }}
   }}i=j;
  }
  if(!changed)return payload;StringBuilder out=new StringBuilder();for(int i=0;i<a.chars.size();i++)out.append(a.gaps.get(i)).append(a.chars.get(i));String result=out.append('\u3002').toString();return result.getBytes(AquesPronunciation.CP932).length<=cap?result:payload;
 }
 private TrustedMixedRunContinuity(){}
}
