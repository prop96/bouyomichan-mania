package jp.nicoreader;
import java.util.*;
import java.util.regex.*;
/** Literal one-person distribution count immediately before another Japanese count. */
final class TrustedDistributionCounter {
 private static final String NUM="〇零一二三四五六七八九十百千万億兆第";
 private static final Pattern AFTER=Pattern.compile("[一二三四五六七八九十百千]{1,6}[つ個枚杯本台冊回袋品匹日時票円言役歩度人]");
 private static final Pattern SOURCE=Pattern.compile("一人");
 private static final Pattern RAW=Pattern.compile("いち[+/]?にん|ひとり");
 static List<String> repair(String s,List<String> old,WordReadings words){
  if(s.length()>1024||old.isEmpty()||!s.contains("一人"))return old;
  Matcher m=SOURCE.matcher(s);List<Boolean> targets=new ArrayList<>();List<int[]> spans=new ArrayList<>();
  while(m.find()){
   int start=m.start(),end=m.end();boolean target=start==0||!Character.isDigit(s.charAt(start-1))&&NUM.indexOf(s.charAt(start-1))<0;
   Matcher after=AFTER.matcher(s);after.region(end,s.length());target=target&&after.lookingAt();
   targets.add(target);if(target)spans.add(new int[]{start,end});if(targets.size()>32)return old;
  }
  if(spans.isEmpty())return old;
  int last=spans.get(spans.size()-1)[1];for(int i=0;i<last;i++){
   WordReadings.Rule r=words.find(s,i,true,"");if(r==null)continue;int end=i+r.key.length();
   for(int[] span:spans)if(i<span[1]&&end>span[0])return old;
  }
  List<String> out=new ArrayList<>();int at=0;boolean changed=false;
  for(String raw:old){Matcher hit=RAW.matcher(raw);StringBuilder b=new StringBuilder();int start=0;
   while(hit.find()){
    if(at>=targets.size())return old;
    b.append(raw,start,hit.start());
    if(targets.get(at++)&&(hit.group().equals("いち+にん")||hit.group().equals("いちにん"))){b.append("ひとり");changed=true;}
    else b.append(hit.group());start=hit.end();
   }
   b.append(raw,start,raw.length());String v=b.toString();if(v.getBytes(AquesPronunciation.CP932).length>120)return old;out.add(v);
  }
  return changed&&at==targets.size()?out:old;
 }
}
