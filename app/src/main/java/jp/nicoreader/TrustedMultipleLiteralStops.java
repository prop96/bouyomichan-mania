package jp.nicoreader;
import java.util.*;
import java.util.regex.*;
import com.atilika.kuromoji.ipadic.Tokenizer;
/** Only restore source-proven multiple single literal Japanese stops. */
final class TrustedMultipleLiteralStops {
 private static final String SIDE="[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\u30fc]+";
 private static final Pattern SOURCE=Pattern.compile(SIDE+"(?:\u3002"+SIDE+"){2,4}");
 static List<String> repair(Tokenizer tokenizer,String s,List<String> old,WordReadings words){
  if(s.length()>256||old.size()!=1)return old;
  String source=s.endsWith("\u3002")?s.substring(0,s.length()-1):s;
  if(!SOURCE.matcher(source).matches()||TrustedLiteralStop.BROAD_NUM.matcher(source).find())return old;
  for(int i=0;i<s.length();i++)if(words.find(s,i,true,"")!=null)return old;
  String raw=old.get(0);
  if(!TrustedLiteralStop.SYMBOLS.matcher(raw).matches()||!raw.endsWith("\u3002")||raw.indexOf('\u3002')!=raw.length()-1)return old;
  if(raw.getBytes(AquesPronunciation.CP932).length>AquesPronunciation.MAX_CHUNK_BYTES)return old;
  String[] sides=source.split("\u3002",-1);
  StringBuilder expected=new StringBuilder();
  ArrayList<Integer> cuts=new ArrayList<>();
  for(int i=0;i<sides.length;i++){
   String y=TrustedLiteralStop.readSide(tokenizer,sides[i]);
   if(y==null||y.isEmpty())return old;
   expected.append(y);
   if(i<sides.length-1)cuts.add(expected.length());
  }
  StringBuilder actual=new StringBuilder();
  ArrayList<Integer> offsets=new ArrayList<>();
  for(Matcher m=TrustedLiteralStop.KANA.matcher(raw);m.find();){actual.append(m.group());offsets.add(m.start());}
  if(!expected.toString().equals(actual.toString()))return old;
  StringBuilder changed=new StringBuilder(raw);
  for(int cut:cuts){
   int lo=offsets.get(cut-1)+1,hi=offsets.get(cut);
   if(hi-lo!=1||raw.charAt(lo)!='/')return old;
   changed.setCharAt(lo,'\u3002');
  }
  String desired=changed.toString();
  if(desired.getBytes(AquesPronunciation.CP932).length>AquesPronunciation.MAX_CHUNK_BYTES)return old;
  List<String> pieces=AquesPronunciation.render(Collections.singletonList(desired));
  if(pieces.size()!=sides.length||!String.join("",pieces).equals(desired))return old;
  for(String chunk:pieces)if(!chunk.endsWith("\u3002")||chunk.getBytes(AquesPronunciation.CP932).length>AquesPronunciation.MAX_CHUNK_BYTES)return old;
  return Collections.singletonList(desired);
 }
}
