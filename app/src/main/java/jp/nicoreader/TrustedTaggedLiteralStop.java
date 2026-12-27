package jp.nicoreader;
import java.util.*;import java.util.regex.*;
import com.atilika.kuromoji.ipadic.Tokenizer;
/** Recover one explicit interior Japanese stop from an already aligned tagged part. */
final class TrustedTaggedLiteralStop{
 private static final String LETTER="[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}ー]+";
 private static final String SIDE=LETTER+"(?:、"+LETTER+"){0,8}";
 private static final Pattern SOURCE=Pattern.compile(SIDE+"。"+SIDE);
 static List<String> repair(Tokenizer tokenizer,String s,List<String> old,WordReadings words){
  if(s.length()>256||old.size()!=1||s.indexOf('。')<1)return old;
  String source=s.endsWith("。")?s.substring(0,s.length()-1):s;
  if(!SOURCE.matcher(source).matches()||TrustedLiteralStop.BROAD_NUM.matcher(source).find())return old;
  for(int i=0;i<s.length();i++)if(words.find(s,i,true,"")!=null)return old;
  if(source.indexOf('、')<0){
   List<String> fixed=TrustedLiteralStop.preserve(tokenizer,source,old,true);
   return oneStop(old,fixed);
  }
  String a=old.get(0);
  if(!TrustedLiteralStop.SYMBOLS.matcher(a).matches()||!a.endsWith("。")||a.indexOf('。')!=a.length()-1)return old;
  int at=source.indexOf('。');
  String left=side(tokenizer,source.substring(0,at)),right=side(tokenizer,source.substring(at+1));
  if(left==null||right==null||left.isEmpty()||right.isEmpty())return old;
  StringBuilder content=new StringBuilder();ArrayList<Integer> offsets=new ArrayList<>();
  for(Matcher m=TrustedLiteralStop.KANA.matcher(a);m.find();){content.append(m.group());offsets.add(m.start());}
  if(!content.toString().equals(left+right))return old;
  int lo=offsets.get(left.length()-1)+1,hi=offsets.get(left.length());
  if(hi-lo!=1||a.charAt(lo)!='/')return old;
  String b=a.substring(0,lo)+"。"+a.substring(hi);
  if(b.getBytes(AquesPronunciation.CP932).length>AquesPronunciation.MAX_CHUNK_BYTES)return old;
  List<String> pieces=AquesPronunciation.render(Collections.singletonList(b));
  if(pieces.size()!=2||!String.join("",pieces).equals(b)||!pieces.get(0).equals(a.substring(0,lo)+"。")||!pieces.get(1).equals(a.substring(hi)))return old;
  return oneStop(old,Collections.singletonList(b));
 }
 private static String side(Tokenizer tokenizer,String s){
  StringBuilder b=new StringBuilder();for(String text:s.split("、",-1)){
   String p=TrustedLiteralStop.readSide(tokenizer,text);if(p==null||p.isEmpty())return null;b.append(p);
  }
  return b.toString();
 }
 private static List<String> oneStop(List<String> old,List<String> fixed){
  if(fixed.size()!=1)return old;
  String a=old.get(0),b=fixed.get(0);if(a.length()!=b.length())return old;
  int count=0;
  for(int i=0;i<a.length();i++)if(a.charAt(i)!=b.charAt(i)){
   if(++count>1||a.charAt(i)!='/'||b.charAt(i)!='。')return old;
  }
  return count==1?fixed:old;
 }
}
