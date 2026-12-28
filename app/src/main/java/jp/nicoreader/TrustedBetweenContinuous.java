package jp.nicoreader;
import java.io.IOException;
import java.util.*;
import com.atilika.kuromoji.ipadic.Token;
import com.atilika.kuromoji.ipadic.Tokenizer;

/** Only a previously validated period+space continuous candidate may be refined. */
final class TrustedBetweenContinuous {
 interface Read{List<String> read(String s)throws IOException;}
 private static final String RAW="[\u3041-\u3096\u30a1-\u30fa\u30fc/+;'\u3001\u3002]+";
 private static boolean k(char c){return c>=0x3041&&c<=0x3096||c>=0x30a1&&c<=0x30fa||c==0x30fc;}
 private static String kana(String s){StringBuilder b=new StringBuilder();for(char c:s.toCharArray())if(k(c))b.append(c>=0x30a1&&c<=0x30f6?(char)(c-96):c);return b.toString();}
 private static boolean token(Token t,String s,String r,String pos,String sub){return t.isKnown()&&s.equals(t.getSurface())&&r.equals(t.getReading())&&pos.equals(t.getPartOfSpeechLevel1())&&sub.equals(t.getPartOfSpeechLevel2());}
 private static String aligned(String s,Read read)throws IOException{
  if(s.isEmpty())return "";List<String> cs=read.read(s);if(cs.isEmpty()||cs.size()>6)return null;
  StringBuilder b=new StringBuilder();for(String x:cs){if(!x.matches(RAW))return null;b.append(kana(x));}return b.toString();
 }
 static String restore(String source,String old,Tokenizer tz,WordReadings words,Read read,int capacity)throws IOException{
  if(source.length()>256||capacity<=120||capacity>200||!old.matches(RAW)||old.getBytes(AquesPronunciation.CP932).length<=120||old.getBytes(AquesPronunciation.CP932).length>capacity)return old;
  List<Token> ts=tz.tokenize(source);int at=-1;
  for(int i=2;i+1<ts.size();i++){
   Token noun=ts.get(i-2),no=ts.get(i-1),gap=ts.get(i),ni=ts.get(i+1);
   if(!token(gap,"\u9593","\u30de","\u540d\u8a5e","\u4e00\u822c")||
      !token(no,"\u306e","\u30ce","\u52a9\u8a5e","\u9023\u4f53\u5316")||
      !token(ni,"\u306b","\u30cb","\u52a9\u8a5e","\u683c\u52a9\u8a5e")||
      !noun.isKnown()||!noun.getPartOfSpeechLevel1().equals("\u540d\u8a5e")||
      !(noun.getPartOfSpeechLevel2().equals("\u4e00\u822c")||noun.getPartOfSpeechLevel2().equals("\u30b5\u5909\u63a5\u7d9a")))continue;
   int p=gap.getPosition();if(p<1||p+2>source.length()||!source.regionMatches(p-1,"\u306e\u9593\u306b",0,3)||
      noun.getPosition()+noun.getSurface().length()!=no.getPosition()||no.getPosition()!=p-1||ni.getPosition()!=p+1)continue;
   for(int j=0;j<p+2;j++){WordReadings.Rule r=words.find(source,j,true,"");if(r!=null&&j+r.key.length()>p)return old;}
   if(at>=0)return old;at=p;
  }
  if(at<0)return old;
  String left=aligned(source.substring(0,at),read),right=aligned(source.substring(at+2),read);
  if(left==null||right==null||!(left+"\u307e\u306b"+right).equals(kana(old)))return old;
  String folded=CleanBoundaryCnn.fold(old);if(folded.length()!=old.length())return old;
  int n=0;for(int i=0;i<old.length();i++)if(k(old.charAt(i))){
   if(n==left.length()){
    if(i+2>old.length()||!old.regionMatches(i,"\u307e\u306b",0,2))return old;
    String result=old.substring(0,i)+"\u3042\u3044\u3060+\u306b"+old.substring(i+2);
    return result.getBytes(AquesPronunciation.CP932).length<=capacity?result:old;
   }n++;
  }
  return old;
 }
 private TrustedBetweenContinuous(){}
}