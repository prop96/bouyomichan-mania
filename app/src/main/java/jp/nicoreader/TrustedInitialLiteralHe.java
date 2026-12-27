package jp.nicoreader;
import java.util.*;
import java.util.regex.*;
import com.atilika.kuromoji.ipadic.Token;
import com.atilika.kuromoji.ipadic.Tokenizer;
/** Preserve a literal initial hei when an isolated speech part has no preceding directional noun. */
final class TrustedInitialLiteralHe {
 private static final Pattern INITIAL=Pattern.compile("^([/+';]*)([\\u3048\\u30a8])([/+';]*)([\\u3044\\u30a4])");
 static List<String> repair(Tokenizer tokenizer,String s,List<String> old,WordReadings words){
  if(s.length()>512||old.isEmpty()||!s.startsWith("\u3078\u3044"))return old;
  for(int i=0;i<2;i++)if(words.find(s,i,true,"")!=null)return old;
  List<Token> tokens=tokenizer.tokenize(s);if(tokens.size()<2)return old;
  Token first=tokens.get(0);if(!first.isKnown()||first.getPosition()!=0||!first.getSurface().equals("\u3078")||!first.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")||tokens.get(1).getPosition()!=1)return old;
  String raw=old.get(0);Matcher m=INITIAL.matcher(raw);if(!m.find())return old;
  char replacement=m.group(2).charAt(0)=='\u30a8'?'\u30d8':'\u3078';String result=raw.substring(0,m.start(2))+replacement+raw.substring(m.end(2));
  if(result.getBytes(AquesPronunciation.CP932).length>120)return old;ArrayList<String> out=new ArrayList<>(old);out.set(0,result);return out;
 }
}
