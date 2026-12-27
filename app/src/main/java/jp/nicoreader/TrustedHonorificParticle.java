package jp.nicoreader;
import java.util.*;
import java.util.regex.*;
/** Recover the topic particle after a literal diminutive honorific before a non-hiragana word. */
final class TrustedHonorificParticle {
 private static final Pattern SOURCE=Pattern.compile("ちゃん[はわ]");
 private static final Pattern RAW=Pattern.compile("[ちチ][ゃャ][んン]([/+]?)([はハわワ])");
 static List<String> repair(String text,List<String> old,WordReadings words){
  if(text.length()>1024||old.isEmpty()||!text.contains("ちゃんは"))return old;
  ArrayList<Boolean> targets=new ArrayList<>();ArrayList<int[]> spans=new ArrayList<>();Matcher source=SOURCE.matcher(text);int count=0;
  while(source.find()){
   int end=source.end();boolean target=source.group().endsWith("は")&&end<text.length()&&((text.charAt(end)>='一'&&text.charAt(end)<='龯')||(text.charAt(end)>='ァ'&&text.charAt(end)<='ヺ'));
   if(target){
    spans.add(new int[]{source.start(),end});count++;
   }
   targets.add(target);if(targets.size()>32)return old;
  }
  if(count==0)return old;
  // One dictionary scan, even for repeated honorific occurrences in a longer comment.
  int last=spans.get(spans.size()-1)[1];
  for(int i=0;i<last;i++){
   WordReadings.Rule rule=words.find(text,i,true,"");if(rule==null)continue;
   int end=i+rule.key.length();for(int[] span:spans)if(i<span[1]&&end>span[0])return old;
  }

  ArrayList<String> result=new ArrayList<>();int at=0;boolean changed=false;
  for(String s:old){Matcher m=RAW.matcher(s);StringBuilder b=new StringBuilder();int start=0;
   while(m.find()){
    if(at>=targets.size())return old;
    b.append(s,start,m.start());
    if(targets.get(at++)&&(m.group(2).equals("は")||m.group(2).equals("ハ"))){b.append(s,m.start(),m.start(1)).append("+わ");changed=true;}
    else b.append(m.group());
    start=m.end();
   }
   b.append(s,start,s.length());String v=b.toString();if(v.getBytes(AquesPronunciation.CP932).length>120)return old;result.add(v);
  }
  return changed&&at==targets.size()?result:old;
 }
}
