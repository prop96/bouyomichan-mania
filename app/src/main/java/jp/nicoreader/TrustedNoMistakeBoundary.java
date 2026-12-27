package jp.nicoreader;
import java.util.*;
import com.atilika.kuromoji.ipadic.Token;
import com.atilika.kuromoji.ipadic.Tokenizer;
/** Stock initial explanatory form of a common negative adjective expression. */
final class TrustedNoMistakeBoundary {
 private static final String SOURCE="\u9593\u9055\u3044\u306a\u3044\u3093\u3060";
 private static final String OLD="\u307e\u3061\u304c\u3044+\u306a'\u3044/\u3093";
 private static final String NEW="\u307e\u3061\u304c\u3044/\u306a'\u3044+\u3093";
 private static final String RAW="[\u3041-\u3096\u30a1-\u30fa\u30fc/+;'\u3001,\u3002\uff1f]+";
 private static boolean token(Token t,String surface,String pos,int at){return t.isKnown()&&surface.equals(t.getSurface())&&pos.equals(t.getPartOfSpeechLevel1())&&t.getPosition()==at;}
 static String restore(String source,String old,Tokenizer tz,WordReadings words){
  if(!source.startsWith(SOURCE)||source.indexOf(SOURCE,1)>=0||source.length()>256||
     !old.startsWith(OLD)||old.indexOf(OLD,1)>=0||!old.matches(RAW)||old.getBytes(AquesPronunciation.CP932).length>120)return old;
  List<Token> ts=tz.tokenize(source);
  if(ts.size()<4||!token(ts.get(0),"\u9593\u9055\u3044","\u540d\u8a5e",0)||
     !"\u30ca\u30a4\u5f62\u5bb9\u8a5e\u8a9e\u5e79".equals(ts.get(0).getPartOfSpeechLevel2())||
     !token(ts.get(1),"\u306a\u3044","\u52a9\u52d5\u8a5e",3)||!"\u7279\u6b8a\u30fb\u30ca\u30a4".equals(ts.get(1).getConjugationType())||
     !token(ts.get(2),"\u3093","\u540d\u8a5e",5)||!"\u975e\u81ea\u7acb".equals(ts.get(2).getPartOfSpeechLevel2())||
     !ts.get(3).isKnown()||ts.get(3).getPosition()!=6||!"\u52a9\u52d5\u8a5e".equals(ts.get(3).getPartOfSpeechLevel1())||
     !"\u7279\u6b8a\u30fb\u30c0".equals(ts.get(3).getConjugationType()))return old;
  for(int i=0;i<SOURCE.length();i++)if(words.find(source,i,true,"")!=null)return old;
  String result=NEW+old.substring(OLD.length());
  List<String> validated=AquesPronunciation.render(Collections.singletonList(result));
  return validated.size()==1&&CleanBoundaryCnn.fold(validated.get(0)).equals(CleanBoundaryCnn.fold(result))?result:old;
 }
 private TrustedNoMistakeBoundary(){}
}
