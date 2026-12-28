package jp.nicoreader;
import java.io.IOException;import java.util.*;import java.util.regex.*;
import com.atilika.kuromoji.ipadic.Token;import com.atilika.kuromoji.ipadic.Tokenizer;
final class TrustedTerminalLiteralBetween {
 interface Read{List<String> read(String source)throws IOException;}
 // Simple literal kana, deliberately excluding prolonged sound marks. Those
 // are independent phonetic units and require their own validated handling.
 private static final Pattern SOURCE=Pattern.compile("([\\u30a1-\\u30f6]{2,8})$");
 private static String fold(String s){StringBuilder b=new StringBuilder();for(char c:s.toCharArray())if(c>=0x3041&&c<=0x3096||c>=0x30a1&&c<=0x30f6||c==0x30fc)b.append(c>=0x30a1&&c<=0x30f6?(char)(c-96):c);return b.toString();}
 static String restore(String source,String old,Tokenizer tz,WordReadings words,Read read,int cap)throws IOException{
  Matcher m=SOURCE.matcher(source);int n=old.getBytes(AquesPronunciation.CP932).length;
  if(source.length()>256||!m.find()||m.start()==0||source.charAt(m.start()-1)=='\u30fc'||n<=120||n>cap||cap>200)return old;
  String noun=m.group(1),kana=fold(noun),suffix=kana+"\u3002";
  if(!old.endsWith(suffix))return old;
  List<Token> ts=tz.tokenize(source);if(ts.isEmpty())return old;Token t=ts.get(ts.size()-1);
  if(!t.isKnown()||t.getPosition()!=m.start()||!noun.equals(t.getSurface())||!noun.equals(t.getReading())||!"\u540d\u8a5e".equals(t.getPartOfSpeechLevel1())||!"\u4e00\u822c".equals(t.getPartOfSpeechLevel2()))return old;
  for(int i=0;i<source.length();i++){WordReadings.Rule q=words.find(source,i,true,"");if(q!=null&&i+q.key.length()>m.start())return old;}
  List<String> r=read.read(noun);if(r.size()!=1||!fold(r.get(0)).equals(kana))return old;
  String fixed=old.substring(0,old.length()-suffix.length())+noun+"\u3002";return fixed.getBytes(AquesPronunciation.CP932).length==n?fixed:old;
 }
 private TrustedTerminalLiteralBetween(){}
}
