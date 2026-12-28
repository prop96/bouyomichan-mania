package jp.nicoreader;
import java.io.IOException;import java.util.*;import java.util.regex.*;
import com.atilika.kuromoji.ipadic.Token;import com.atilika.kuromoji.ipadic.Tokenizer;
final class TrustedGroupedLiteralWa {
 interface Read{List<String> read(String source)throws IOException;}
 private static final String K="[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\u30fc\\u3001]+";
 private static final Pattern SOURCE=Pattern.compile("([\\u30a1-\\u30f6\\u30fc]{2,8})(\\u308f"+K+" "+K+" "+K+")");
 private static String fold(String s){StringBuilder b=new StringBuilder();for(char c:s.toCharArray())if(c>=0x3041&&c<=0x3096||c>=0x30a1&&c<=0x30f6||c==0x30fc)b.append(c>=0x30a1&&c<=0x30f6?(char)(c-96):c);return b.toString();}
 static String restore(String source,String old,Tokenizer tz,WordReadings words,Read read,int cap)throws IOException{
  Matcher m=SOURCE.matcher(source);int n=old.getBytes(AquesPronunciation.CP932).length;
  if(source.length()>256||!m.matches()||TrustedLiteralStop.BROAD_NUM.matcher(source).find()||n<=120||n>cap||cap>200||WindowsEquivalentSplit.groups(old).size()!=1)return old;
  String noun=m.group(1),tail=m.group(2),kana=fold(noun);
  if(!old.startsWith(kana))return old;
  List<Token> ts=tz.tokenize(source);if(ts.size()<2)return old;Token t=ts.get(0);
  if(!t.isKnown()||t.getPosition()!=0||!noun.equals(t.getSurface())||!noun.equals(t.getReading())||!"\u540d\u8a5e".equals(t.getPartOfSpeechLevel1())||!"\u4e00\u822c".equals(t.getPartOfSpeechLevel2())||ts.get(1).getPosition()!=noun.length())return old;
  for(int i=0;i<source.length();i++)if(words.find(source,i,true,"")!=null)return old;
  StringBuilder k=new StringBuilder();for(String raw:read.read(tail))k.append(fold(raw));
  if(!k.toString().equals(fold(old.substring(kana.length()))))return old;
  String fixed=noun+old.substring(kana.length());return fixed.getBytes(AquesPronunciation.CP932).length==n?fixed:old;
 }
 private TrustedGroupedLiteralWa(){}
}