package jp.nicoreader;
import java.io.IOException;import java.util.*;import java.util.regex.*;
import com.atilika.kuromoji.ipadic.Token;import com.atilika.kuromoji.ipadic.Tokenizer;
/** Written script on one short literal common noun; never infer a reading. */
final class TrustedLiteralNounScript {
 interface Read{List<String> read(String source)throws IOException;}
 private static final Pattern SOURCE=Pattern.compile("([\u30a1-\u30f6\u30fc]{2,8})([\u3041-\u3096]{1,12}[\u3002\uff1f]?)");
 private static final String RAW="[\u3041-\u3096\u30a1-\u30fa\u30fc/+;'\u3001\u3002\uff1f]+";
 private static String fold(String s){StringBuilder b=new StringBuilder();for(char c:s.toCharArray())if(c>=0x3041&&c<=0x3096||c>=0x30a1&&c<=0x30f6||c==0x30fc)b.append(c>=0x30a1&&c<=0x30f6?(char)(c-96):c);return b.toString();}
 static String restore(String source,String old,Tokenizer tz,WordReadings words,Read read)throws IOException{
  Matcher m=SOURCE.matcher(source);if(!m.matches()||!old.matches(RAW)||old.getBytes(AquesPronunciation.CP932).length>120)return old;
  String noun=m.group(1),tail=m.group(2),kana=fold(noun);List<Token> ts=tz.tokenize(source);if(ts.size()<2)return old;
  Token t=ts.get(0);if(!t.isKnown()||t.getPosition()!=0||!noun.equals(t.getSurface())||!noun.equals(t.getReading())||!"\u540d\u8a5e".equals(t.getPartOfSpeechLevel1())||!"\u4e00\u822c".equals(t.getPartOfSpeechLevel2())||ts.get(1).getPosition()!=noun.length())return old;
  for(int i=0;i<noun.length();i++)if(words.find(source,i,true,"")!=null)return old;
  if(!old.startsWith(kana))return old;List<String> r=read.read(tail);if(r.size()!=1||!r.get(0).matches(RAW)||!fold(r.get(0)).equals(fold(old.substring(kana.length()))))return old;
  return noun+old.substring(kana.length());
 }
 private TrustedLiteralNounScript(){}
}
