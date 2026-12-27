package jp.nicoreader;
import java.util.*;
import java.util.regex.*;
import com.atilika.kuromoji.ipadic.Token;
import com.atilika.kuromoji.ipadic.Tokenizer;
/** Join an independently known continuative adjective or verb-negative auxiliary to literal naru. */
final class TrustedAdjectiveNaru {
 private static final Pattern SOURCE=Pattern.compile("\\u304f\\u306a");
 private static final Pattern RAW=Pattern.compile("[\\u304f\\u30af]([+/]?)[\\u306a\\u30ca]");
 static List<String> repair(Tokenizer tokenizer,String s,List<String> old,WordReadings words){
  if(s.length()>512||old.isEmpty()||old.size()>16||!s.contains("\u304f\u306a"))return old;
  List<Token> tokens=tokenizer.tokenize(s);ArrayList<Boolean> targets=new ArrayList<>();ArrayList<int[]> spans=new ArrayList<>();Matcher m=SOURCE.matcher(s);
  while(m.find()){
   int start=m.start(),at=start+1;boolean target=false;int spanStart=start,spanEnd=m.end();
   for(int i=1;i<tokens.size();i++){
    Token now=tokens.get(i),prev=tokens.get(i-1);if(now.getPosition()!=at||prev.getPosition()+prev.getSurface().length()!=at||!now.isKnown()||!prev.isKnown()||!now.getBaseForm().equals("\u306a\u308b")||!now.getPartOfSpeechLevel1().equals("\u52d5\u8a5e"))continue;
    if(now.getSurface().equals("\u306a\u3063")){if(i+1>=tokens.size())break;Token next=tokens.get(i+1);String x=next.getSurface();if(!next.isKnown()||next.getPosition()!=now.getPosition()+now.getSurface().length()||!(x.equals("\u305f")&&next.getPartOfSpeechLevel1().equals("\u52a9\u52d5\u8a5e")||x.equals("\u3066")&&next.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")))break;}
    if(prev.getPartOfSpeechLevel1().equals("\u5f62\u5bb9\u8a5e")&&prev.getSurface().endsWith("\u3057\u304f")&&prev.getReading().endsWith("\u30b7\u30af")){target=true;spanStart=prev.getPosition();}
    if(i>=2&&prev.getPartOfSpeechLevel1().equals("\u52a9\u52d5\u8a5e")&&prev.getBaseForm().equals("\u306a\u3044")&&prev.getSurface().equals("\u306a\u304f")){
     Token verb=tokens.get(i-2);if(verb.isKnown()&&verb.getPartOfSpeechLevel1().equals("\u52d5\u8a5e")&&verb.getPosition()+verb.getSurface().length()==prev.getPosition()){target=true;spanStart=verb.getPosition();}
    }
    spanEnd=now.getPosition()+now.getSurface().length();break;
   }
   targets.add(target);if(target)spans.add(new int[]{spanStart,spanEnd});if(targets.size()>32)return old;
  }
  if(spans.isEmpty())return old;
  int last=spans.get(spans.size()-1)[1];for(int i=0;i<last;i++){WordReadings.Rule r=words.find(s,i,true,"");if(r!=null)for(int[] span:spans)if(i<span[1]&&i+r.key.length()>span[0])return old;}
  ArrayList<String> out=new ArrayList<>();int at=0;boolean changed=false;
  for(String raw:old){Matcher hit=RAW.matcher(raw);StringBuilder b=new StringBuilder();int begin=0;
   while(hit.find()){if(at>=targets.size())return old;b.append(raw,begin,hit.start(1));boolean target=targets.get(at++);String gap=hit.group(1);if(target&&gap.equals("/")){b.append('+');changed=true;}else b.append(gap);begin=hit.end(1);}
   b.append(raw,begin,raw.length());String result=b.toString();if(result.getBytes(AquesPronunciation.CP932).length>120)return old;out.add(result);
  }
  return changed&&at==targets.size()?out:old;
 }
}
