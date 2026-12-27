package jp.nicoreader;
import java.util.*;
import java.util.regex.*;
import com.atilika.kuromoji.ipadic.Token;
import com.atilika.kuromoji.ipadic.Tokenizer;
/** A known literal case particle joins directly to a katakana long-vowel run; only a spurious slash is removed. */
final class TrustedLongKatakanaParticle {
 private static final Pattern SOURCE=Pattern.compile("\\u30fc(\\u306b|\\u3063\\u3066)");
 private static final Pattern RAW=Pattern.compile("\\u30fc([/]?)([\\u306b\\u30cb]|[\\u3063\\u30c3][\\u3066\\u30c6])");
 private static boolean kata(char c){return c>='\u30a1'&&c<='\u30fa';}
 static List<String> repair(Tokenizer tokenizer,String s,List<String> old,WordReadings words){
  if(s.length()>512||old.isEmpty()||old.size()>16||!SOURCE.matcher(s).find())return old;
  List<Token> tokens=tokenizer.tokenize(s);ArrayList<Boolean> targets=new ArrayList<>();ArrayList<String> types=new ArrayList<>();ArrayList<int[]> spans=new ArrayList<>();Matcher m=SOURCE.matcher(s);
  while(m.find()){
   int start=m.start(),a=start;boolean literal=false;while(a>0&&(kata(s.charAt(a-1))||s.charAt(a-1)=='\u30fc')){a--;literal|=kata(s.charAt(a));}
   String suffix=m.group(1);boolean target=false;if(literal)for(Token t:tokens)if(t.getPosition()==start+1&&t.getSurface().equals(suffix)&&t.isKnown()&&t.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")&&t.getPartOfSpeechLevel2().equals("\u683c\u52a9\u8a5e")&&t.getPartOfSpeechLevel3().equals(suffix.length()==1?"\u4e00\u822c":"\u9023\u8a9e")){target=true;break;}
   types.add(suffix);targets.add(target);if(target)spans.add(new int[]{a,m.end()});if(targets.size()>32)return old;
  }
  if(spans.isEmpty())return old;
  int last=spans.get(spans.size()-1)[1];for(int i=0;i<last;i++){WordReadings.Rule r=words.find(s,i,true,"");if(r!=null)for(int[] span:spans)if(i<span[1]&&i+r.key.length()>span[0])return old;}
  ArrayList<String> out=new ArrayList<>();int at=0;boolean changed=false;
  for(String raw:old){Matcher hit=RAW.matcher(raw);StringBuilder b=new StringBuilder();int begin=0;
   while(hit.find()){
    if(at>=targets.size()||hit.group(2).length()!=types.get(at).length())return old;
    b.append(raw,begin,hit.start(1));boolean target=targets.get(at++);String gap=hit.group(1);if(!target)b.append(gap);else if(!gap.isEmpty())changed=true;begin=hit.end(1);
   }
   b.append(raw,begin,raw.length());String result=b.toString();if(result.getBytes(AquesPronunciation.CP932).length>120)return old;out.add(result);
  }
  return changed&&at==targets.size()?out:old;
 }
}
