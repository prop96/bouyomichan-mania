package jp.nicoreader;
import java.util.*;
import java.util.regex.*;
import com.atilika.kuromoji.ipadic.Token;
import com.atilika.kuromoji.ipadic.Tokenizer;
/** The independently recognized honorific suffix follows a literal long-vowel katakana run without an inserted boundary. */
final class TrustedLongHonorificBoundary {
 private static final Pattern SOURCE=Pattern.compile("\\u30fc\\u3055\\u3093");
 private static final Pattern RAW=Pattern.compile("\\u30fc([+/]?)[\\u3055\\u30b5][\\u3093\\u30f3]");
 private static boolean kata(char c){return c>='\u30a1'&&c<='\u30fa';}
 static List<String> repair(Tokenizer tokenizer,String s,List<String> old,WordReadings words){
  if(s.length()>512||old.isEmpty()||old.size()>16||!s.contains("\u30fc\u3055\u3093"))return old;
  List<Token> tokens=tokenizer.tokenize(s);ArrayList<Boolean> targets=new ArrayList<>();ArrayList<int[]> spans=new ArrayList<>();Matcher m=SOURCE.matcher(s);
  while(m.find()){
   int start=m.start(),a=start;boolean literal=false;while(a>0&&(kata(s.charAt(a-1))||s.charAt(a-1)=='\u30fc')){a--;literal|=kata(s.charAt(a));}
   boolean target=false;if(literal)for(Token t:tokens)if(t.getPosition()==start+1&&t.getSurface().equals("\u3055\u3093")&&t.isKnown()&&t.getPartOfSpeechLevel1().equals("\u540d\u8a5e")&&t.getPartOfSpeechLevel2().equals("\u63a5\u5c3e")&&t.getPartOfSpeechLevel3().equals("\u4eba\u540d")){target=true;break;}
   targets.add(target);if(target)spans.add(new int[]{a,m.end()});if(targets.size()>32)return old;
  }
  if(spans.isEmpty())return old;
  int last=spans.get(spans.size()-1)[1];for(int i=0;i<last;i++){WordReadings.Rule r=words.find(s,i,true,"");if(r!=null)for(int[] span:spans)if(i<span[1]&&i+r.key.length()>span[0])return old;}
  ArrayList<String> out=new ArrayList<>();int at=0;boolean changed=false;
  for(String raw:old){Matcher hit=RAW.matcher(raw);StringBuilder b=new StringBuilder();int begin=0;
   while(hit.find()){if(at>=targets.size())return old;b.append(raw,begin,hit.start(1));boolean target=targets.get(at++);String gap=hit.group(1);if(!target)b.append(gap);else if(!gap.isEmpty())changed=true;begin=hit.end(1);}
   b.append(raw,begin,raw.length());String result=b.toString();if(result.getBytes(AquesPronunciation.CP932).length>120)return old;out.add(result);
  }
  return changed&&at==targets.size()?out:old;
 }
}
