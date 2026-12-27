package jp.nicoreader;
import java.util.*;
import com.atilika.kuromoji.ipadic.*;
/** Stock lexical orthography and a verified default surname reading, not a name-specific sentence rule. */
final class TrustedStockVariants{
 private TrustedStockVariants(){}
 static String normalize(String text,Tokenizer tokenizer){
  if(text.length()>1024||text.indexOf("\u9059\u304b")<0)return text;
  List<Integer> at=new ArrayList<>();StringBuilder copy=new StringBuilder(text);
  for(Token t:tokenizer.tokenize(text)){
   int i=t.getPosition();
   if(!t.isKnown()&&t.getSurface().equals("\u9059")&&i>=0&&i+2<=text.length()&&text.charAt(i+1)=='\u304b'&&
      (i==0||Character.UnicodeScript.of(text.charAt(i-1))!=Character.UnicodeScript.HAN)){
    at.add(i);copy.setCharAt(i,'\u9065');if(at.size()>32)return text;
   }
  }
  if(at.isEmpty())return text;
  // Accept only when the ordinary canonical adjective/adverb is actually recognized at each replaced offset.
  Set<Integer> confirmed=new HashSet<>();
  for(Token t:tokenizer.tokenize(copy.toString()))if(t.isKnown()&&t.getSurface().equals("\u9065\u304b")&&"\u30cf\u30eb\u30ab".equals(t.getReading())&&
    ("\u526f\u8a5e".equals(t.getPartOfSpeechLevel1())||"\u540d\u8a5e".equals(t.getPartOfSpeechLevel1())&&"\u5f62\u5bb9\u52d5\u8a5e\u8a9e\u5e79".equals(t.getPartOfSpeechLevel2())))confirmed.add(t.getPosition());
  return confirmed.containsAll(at)?copy.toString():text;
 }
 static String surname(Token t,String reading){
  if(t.isKnown()&&t.getSurface().equals("\u7d30\u6728")&&"\u30b5\u30a4\u30ad".equals(reading)&&
    "\u540d\u8a5e".equals(t.getPartOfSpeechLevel1())&&"\u56fa\u6709\u540d\u8a5e".equals(t.getPartOfSpeechLevel2())&&
    "\u4eba\u540d".equals(t.getPartOfSpeechLevel3())&&"\u59d3".equals(t.getPartOfSpeechLevel4()))return "\u30db\u30bd\u30ad";
  return reading;
 }
}
