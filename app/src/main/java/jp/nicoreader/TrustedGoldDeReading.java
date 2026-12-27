package jp.nicoreader;
import java.util.*;
import com.atilika.kuromoji.ipadic.Token;
import com.atilika.kuromoji.ipadic.Tokenizer;

/** Stock isolated KIN+case particle DE on an existing short direct payload. */
final class TrustedGoldDeReading {
 private static final String RAW="[\u3041-\u3096\u30a1-\u30fa\u30fc/+;'\u3001,\u3002\uff1f]+";
 private static boolean k(char c){return c>=0x3041&&c<=0x3096||c>=0x30a1&&c<=0x30fa||c==0x30fc;}
 private static String kana(String s){StringBuilder b=new StringBuilder();for(char c:s.toCharArray())if(k(c))b.append(c>=0x30a1&&c<=0x30f6?(char)(c-96):c);return b.toString();}
 private static boolean token(Token t,String s,String r,String pos,String sub){return t.isKnown()&&s.equals(t.getSurface())&&r.equals(t.getReading())&&pos.equals(t.getPartOfSpeechLevel1())&&sub.equals(t.getPartOfSpeechLevel2());}
 static String restore(String source,String old,Tokenizer tz,WordReadings words){
  if(source.length()>256||!old.matches(RAW)||old.getBytes(AquesPronunciation.CP932).length>120)return old;
  List<Token> ts=tz.tokenize(source);int offset=-1;StringBuilder aligned=new StringBuilder();
  for(int i=0;i<ts.size();i++){
   Token t=ts.get(i);
   if(i+1<ts.size()&&token(t,"\u91d1","\u30ad\u30f3","\u540d\u8a5e","\u4e00\u822c")&&
      token(ts.get(i+1),"\u3067","\u30c7","\u52a9\u8a5e","\u683c\u52a9\u8a5e")){
    int st=t.getPosition(),end=st+1;
    if(st>=0&&end+1<=source.length()&&source.regionMatches(st,"\u91d1\u3067",0,2)&&ts.get(i+1).getPosition()==end&&
       (st==0||Character.UnicodeScript.of(source.codePointBefore(st))!=Character.UnicodeScript.HAN&&
       !(source.charAt(st-1)<128&&Character.isLetterOrDigit(source.charAt(st-1))))){
     for(int j=0;j<end;j++){WordReadings.Rule r=words.find(source,j,true,"");if(r!=null&&j+r.key.length()>st)return old;}
     if(offset>=0)return old;offset=aligned.length();
    }
   }
   String sur=t.getSurface(),p=t.getReading();if(p==null||p.equals("*"))p=t.getPronunciation();if(p==null||p.equals("*"))p=sur;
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
    if(i+2>old.length()||!folded.regionMatches(i,"\u304d\u3093",0,2))return old;
    char c=old.charAt(i),z=old.charAt(i+1);
    String fixed=c=='\u304d'&&z=='\u3093'?"\u304b\u306d":c=='\u30ad'&&z=='\u30f3'?"\u30ab\u30cd":null;
    if(fixed==null)return old;
    String result=old.substring(0,i)+fixed+old.substring(i+2);
    List<String> validated=AquesPronunciation.render(Collections.singletonList(result));
    return validated.size()==1&&CleanBoundaryCnn.fold(validated.get(0)).equals(CleanBoundaryCnn.fold(result))?result:old;
   }n++;
  }
  return old;
 }
 private TrustedGoldDeReading(){}
}