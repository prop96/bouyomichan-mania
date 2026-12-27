package jp.nicoreader;
import java.util.*;import java.util.regex.*;
/** A written initial elongated hiragana vowel immediately abutting Han script forms a continuous onset. */
final class TrustedLongInterjection{
 private static final Pattern START=Pattern.compile("^([あいうえお]ー{1,8})[\\p{IsHan}]");
 static List<String> repair(String s,List<String> old,WordReadings words){
  if(s.length()>384||old.isEmpty())return old;Matcher m=START.matcher(s);if(!m.find())return old;
  String prefix=m.group(1);String v=old.get(0);int at=prefix.length();
  if(!v.startsWith(prefix+"/")||v.length()<=at+1||"ぁあぃいぅうぇえぉおかがきぎくぐけげこごさざしじすずせぜそぞただちぢつづてでとどなにぬねのはばぱひびぴふぶぷへべぺほぼぽまみむめもやゆよらりるれろわをんヴ".indexOf(v.charAt(at+1))<0)return old;
  // Do not override any imported word replacement overlapping the literal onset.
  for(int i=0;i<=at;i++)if(words.find(s,i,true,"")!=null)return old;
  List<String> out=new ArrayList<>(old);out.set(0,v.substring(0,at)+v.substring(at+1));return out;
 }
}
