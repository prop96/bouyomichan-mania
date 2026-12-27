package jp.nicoreader;
import java.io.*;
import java.util.*;
import java.util.regex.*;
/** Retain an explicit single full stop at a source-aligned position within a long clause. */
final class TrustedLongLiteralStop {
 interface Read { List<String> read(String s)throws IOException; }
 private static final Pattern SRC=Pattern.compile("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\u30fc\\u3001\\u3002!?\\uff01\\uff1f]+ ".trim());
 // A single explicit full stop between Japanese letters, with literal spaces
 // elsewhere in either clause. No space directly beside the stop or mixed
 // punctuation. The common repair still validates every source kana and gap.
 private static final String LETTER="[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\u30fc]+";
 private static final String SPACED_SIDE=LETTER+"(?:[ \\u3000]"+LETTER+"){0,8}";
 private static final Pattern SPACED=Pattern.compile(SPACED_SIDE+"\\u3002"+SPACED_SIDE+"\\u3002?");
 private static final Pattern RAW=Pattern.compile("[\\u3041-\\u3096\\u30a1-\\u30fa\\u30fc/+;'\\u3001\\u3002\\uff1f]+");
 private static String kana(String s){StringBuilder b=new StringBuilder();for(int i=0;i<s.length();i++){char c=s.charAt(i);if(c>='\u30a1'&&c<='\u30f6')c-=96;if(c>='\u3041'&&c<='\u3096'||c=='\u30fc')b.append(c);}return b.toString();}
 static List<String> repair(String s,List<String> old,WordReadings words,Read side)throws IOException{
  if(s.length()>512||old.size()<2||old.size()>16||s.indexOf('\u3002')<1||s.contains("\u3002\u3002")||(!SRC.matcher(s).matches()&&!SPACED.matcher(s).matches()))return old;
  if(TrustedLiteralStop.BROAD_NUM.matcher(s).find())return old;
  for(int i=0;i<s.length();i++)if(words.find(s,i,true,"")!=null)return old;
  String source=s.endsWith("\u3002")?s.substring(0,s.length()-1):s;String[] pieces=source.split("\u3002",-1);if(pieces.length<2||pieces.length>12)return old;
  StringBuilder expected=new StringBuilder();Set<Integer> cuts=new HashSet<>();
  for(int i=0;i<pieces.length;i++){
   if(pieces[i].isEmpty())return old;List<String> chunks=side.read(pieces[i]);if(chunks.isEmpty()||chunks.size()>16)return old;
   StringBuilder y=new StringBuilder();for(String chunk:chunks){if(!RAW.matcher(chunk).matches())return old;y.append(kana(chunk));}
   if(y.length()==0)return old;expected.append(y);if(i+1<pieces.length)cuts.add(expected.length());
  }
  StringBuilder original=new StringBuilder();for(String chunk:old){if(!RAW.matcher(chunk).matches()||chunk.getBytes(AquesPronunciation.CP932).length>120)return old;original.append(kana(chunk));}
  if(!original.toString().equals(expected.toString()))return old;
  List<String> result=new ArrayList<>();int count=0,changed=0;
  for(String raw:old){StringBuilder b=new StringBuilder(raw);int previous=-1;
   for(int i=0;i<raw.length();i++)if(!kana(raw.substring(i,i+1)).isEmpty()){
    if(cuts.contains(count)&&previous>=0&&i-previous==2&&raw.charAt(previous+1)=='/'&&b.toString().getBytes(AquesPronunciation.CP932).length<120){b.setCharAt(previous+1,'\u3002');changed++;}
    previous=i;count++;
   }
   String v=b.toString();if(v.getBytes(AquesPronunciation.CP932).length>120)return old;result.add(v);
  }
  return changed>0?result:old;
 }
}
