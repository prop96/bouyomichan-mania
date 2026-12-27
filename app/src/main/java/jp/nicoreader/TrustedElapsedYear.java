package jp.nicoreader;
import java.io.IOException;
import java.util.*;
import com.atilika.kuromoji.ipadic.Token;
import com.atilika.kuromoji.ipadic.Tokenizer;
final class TrustedElapsedYear {
 interface Read { List<String> read(String source)throws IOException; }
 private static final String RAW="[\u3041-\u3096\u30a1-\u30fa\u30fc/+;'\u3001\u3002\uff1f]+";
 private static boolean isKana(char c){return c>=0x3041&&c<=0x3096||c>=0x30a1&&c<=0x30fa||c==0x30fc;}
 private static String kana(String s){StringBuilder b=new StringBuilder();for(char c:s.toCharArray())if(isKana(c))b.append(c>=0x30a1&&c<=0x30f6?(char)(c-96):c);return b.toString();}
 private static String aligned(String s,Read read)throws IOException{StringBuilder b=new StringBuilder();List<String> list=read.read(s);if(list.isEmpty()||list.size()>6)return null;for(String x:list){if(!x.matches(RAW))return null;b.append(kana(x));}return b.toString();}
 private static boolean token(Token t,String s,String r,String p,String sub){return t.isKnown()&&s.equals(t.getSurface())&&r.equals(t.getReading())&&p.equals(t.getPartOfSpeechLevel1())&&sub.equals(t.getPartOfSpeechLevel2());}
 static String restore(String source,String old,Tokenizer tokenizer,WordReadings words,Read read)throws IOException{
  if(source.length()>256||!old.matches(RAW)||old.getBytes(AquesPronunciation.CP932).length>120)return old;
  List<Token> ts=tokenizer.tokenize(source);int at=-1;
  for(int i=2;i+2<ts.size();i++){
   Token verb=ts.get(i-2),join=ts.get(i-1),one=ts.get(i),year=ts.get(i+1),de=ts.get(i+2);
   if(!verb.isKnown()||!verb.getPartOfSpeechLevel1().equals("\u52d5\u8a5e")||
     !(token(join,"\u3066","\u30c6","\u52a9\u8a5e","\u63a5\u7d9a\u52a9\u8a5e")||token(join,"\u3067","\u30c7","\u52a9\u8a5e","\u63a5\u7d9a\u52a9\u8a5e"))||
     !token(one,"\u4e00","\u30a4\u30c1","\u540d\u8a5e","\u6570")||!token(year,"\u5e74","\u30cd\u30f3","\u540d\u8a5e","\u63a5\u5c3e")||
     !token(de,"\u3067","\u30c7","\u52a9\u8a5e","\u683c\u52a9\u8a5e")||
     verb.getPosition()+verb.getSurface().length()!=join.getPosition()||join.getPosition()+1!=one.getPosition()||
     year.getPosition()!=one.getPosition()+1||de.getPosition()!=year.getPosition()+1)continue;
   if(words.find(source,one.getPosition(),true,"")!=null||words.find(source,year.getPosition(),true,"")!=null)continue;
   if(at>=0)return old;at=one.getPosition();
  }
  if(at<0||at+2>=source.length())return old;
  String prefix=aligned(source.substring(0,at),read),suffix=aligned(source.substring(at+2),read);
  if(prefix==null||suffix==null||!suffix.startsWith("\u3067")||!(prefix+"\u3044\u3061\u306d\u3093"+suffix).equals(kana(old)))return old;
  int k=0;
  for(int i=0;i<old.length();i++)if(isKana(old.charAt(i))){
   if(k==prefix.length()){
    String was="\u3044\u3061+\u306d\u3093";
    if(i+was.length()>old.length()||!old.regionMatches(i,was,0,was.length()))return old;
    return old.substring(0,i)+"\u3072\u3068/\u306d\u3093"+old.substring(i+was.length());
   }k++;
  }
  return old;
 }
 private TrustedElapsedYear(){}
}