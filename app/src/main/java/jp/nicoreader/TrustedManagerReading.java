package jp.nicoreader;
import java.util.*;
import com.atilika.kuromoji.ipadic.Token;
import com.atilika.kuromoji.ipadic.Tokenizer;

/** Isolated common-noun reading only on an already valid single payload. */
final class TrustedManagerReading {
 private static final String WORD="\u7ba1\u7406\u4eba", WAS="\u304b\u3093\u308a\u3058\u3093";
 private static final String RAW="[\u3041-\u3096\u30a1-\u30fa\u30fc/+;'\u3001,\u3002\uff1f]+";
 private static boolean k(char c){return c>=0x3041&&c<=0x3096||c>=0x30a1&&c<=0x30fa||c==0x30fc;}
 private static String kana(String s){StringBuilder b=new StringBuilder();for(char c:s.toCharArray())if(k(c))b.append(c>=0x30a1&&c<=0x30f6?(char)(c-96):c);return b.toString();}
 private static boolean token(Token t,String s,String r,String sub){return t.isKnown()&&s.equals(t.getSurface())&&r.equals(t.getReading())&&"\u540d\u8a5e".equals(t.getPartOfSpeechLevel1())&&sub.equals(t.getPartOfSpeechLevel2());}
 static String restore(String source,String old,Tokenizer tz,WordReadings words){
  if(source.length()>256||!old.matches(RAW)||old.getBytes(AquesPronunciation.CP932).length>120)return old;
  List<Token> ts=tz.tokenize(source);int at=-1,offset=-1;StringBuilder aligned=new StringBuilder();
  for(int i=0;i<ts.size();i++){
   Token t=ts.get(i);
   if(i+1<ts.size()&&token(t,"\u7ba1\u7406","\u30ab\u30f3\u30ea","\u30b5\u5909\u63a5\u7d9a")&&token(ts.get(i+1),"\u4eba","\u30b8\u30f3","\u63a5\u5c3e")){
    int st=t.getPosition(),end=st+WORD.length();
    if(st>=0&&end<=source.length()&&source.regionMatches(st,WORD,0,WORD.length())&&ts.get(i+1).getPosition()==st+2&&
       (st==0||Character.UnicodeScript.of(source.codePointBefore(st))!=Character.UnicodeScript.HAN)&&
       (end==source.length()||Character.UnicodeScript.of(source.codePointAt(end))!=Character.UnicodeScript.HAN)){
     for(int j=0;j<end;j++){WordReadings.Rule r=words.find(source,j,true,"");if(r!=null&&j+r.key.length()>st)return old;}
     if(at>=0)return old;at=st;offset=aligned.length();
    }
   }
   String sur=t.getSurface(),p=t.getReading();
   if(p==null||p.equals("*"))p=t.getPronunciation();if(p==null||p.equals("*"))p=sur;
   String y=WordReadings.kana(p,false);
   if("\u52a9\u8a5e".equals(t.getPartOfSpeechLevel1())){if(sur.equals("\u306f"))y="\u308f";else if(sur.equals("\u3078"))y="\u3048";}
   else if(sur.equals("\u3053\u3093\u306b\u3061\u306f")||sur.equals("\u3053\u3093\u3070\u3093\u306f")){if(!y.isEmpty())y=y.substring(0,y.length()-1)+"\u308f";}
   aligned.append(kana(y));
  }
  if(offset<0||!aligned.toString().equals(kana(old)))return old;
  String folded=CleanBoundaryCnn.fold(old);if(folded.length()!=old.length())return old;
  int n=0;
  for(int i=0;i<old.length();i++)if(k(old.charAt(i))){
   if(n==offset){
    if(i+WAS.length()>old.length()||!folded.regionMatches(i,WAS,0,WAS.length()))return old;
    int hit=i+3;char c=old.charAt(hit);char fixed=c=='\u3058'?'\u306b':c=='\u30b8'?'\u30cb':0;
    if(fixed==0)return old;
    String result=old.substring(0,hit)+fixed+old.substring(hit+1);
    List<String> validated=AquesPronunciation.render(Collections.singletonList(result));
    return validated.size()==1&&CleanBoundaryCnn.fold(validated.get(0)).equals(CleanBoundaryCnn.fold(result))?result:old;
   }n++;
  }
  return old;
 }
 private TrustedManagerReading(){}
}