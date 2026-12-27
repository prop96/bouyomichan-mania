package jp.nicoreader;
import java.util.*;
import com.atilika.kuromoji.ipadic.Token;
import com.atilika.kuromoji.ipadic.Tokenizer;
/** Stock utterance-initial manner question; keep explicit source boundaries. */
final class TrustedHowBoundary {
 private static final String SOURCE="\u3069\u3046\u3084\u3063\u3066";
 private static final String OLD="\u3069'\u3046/\u3084\u3063\u3066";
 private static final String RAW="[\u3041-\u3096\u30a1-\u30fa\u30fc/+;'\u3001,\u3002\uff1f]+";
 private static boolean k(char c){return c>=0x3041&&c<=0x3096||c>=0x30a1&&c<=0x30fa||c==0x30fc;}
 private static String kana(String s){StringBuilder b=new StringBuilder();for(char c:s.toCharArray())if(k(c))b.append(c>=0x30a1&&c<=0x30f6?(char)(c-96):c);return b.toString();}
 private static boolean token(Token t,String surface,String pos,String sub,int offset){return t.isKnown()&&surface.equals(t.getSurface())&&pos.equals(t.getPartOfSpeechLevel1())&&sub.equals(t.getPartOfSpeechLevel2())&&t.getPosition()==offset;}
 static String restore(String source,String old,Tokenizer tz,WordReadings words){
  if(!source.startsWith(SOURCE)||source.indexOf(SOURCE,SOURCE.length())>=0||source.length()>256||
      !old.startsWith(OLD)||!old.matches(RAW)||old.getBytes(AquesPronunciation.CP932).length>120)return old;
  List<Token> ts=tz.tokenize(source);
  if(ts.size()<3||!token(ts.get(0),"\u3069\u3046","\u526f\u8a5e","\u52a9\u8a5e\u985e\u63a5\u7d9a",0)||
     !token(ts.get(1),"\u3084\u3063","\u52d5\u8a5e","\u81ea\u7acb",2)||
     !"\u3084\u308b".equals(ts.get(1).getBaseForm())||
     !token(ts.get(2),"\u3066","\u52a9\u8a5e","\u63a5\u7d9a\u52a9\u8a5e",4))return old;
  for(int i=0;i<SOURCE.length();i++)if(words.find(source,i,true,"")!=null)return old;
  // The source and emitted prefix are both anchored at zero; the untouched suffix need not align.
  String result=SOURCE+old.substring(OLD.length());
  List<String> validated=AquesPronunciation.render(Collections.singletonList(result));
  return validated.size()==1&&CleanBoundaryCnn.fold(validated.get(0)).equals(CleanBoundaryCnn.fold(result))?result:old;
 }
 private TrustedHowBoundary(){}
}
