package jp.nicoreader;
import java.io.IOException;import java.util.*;
import com.atilika.kuromoji.ipadic.Token;import com.atilika.kuromoji.ipadic.Tokenizer;
/** An optional primary only; original fallback plan is never edited. */
final class TrustedAgePrimary {
 interface Read {List<String> read(String source)throws IOException;}
 private static final String RAW="[\u3041-\u3096\u30a1-\u30fa\u30fc/+;'\u3001,\u3002\uff1f]+";
 private static boolean k(char c){return c>=0x3041&&c<=0x3096||c>=0x30a1&&c<=0x30fa||c==0x30fc;}
 private static String kana(String s){StringBuilder b=new StringBuilder();for(char c:s.toCharArray())if(k(c))b.append(c>=0x30a1&&c<=0x30f6?(char)(c-96):c);return b.toString();}
 private static String aligned(String s,Read r)throws IOException{if(s.isEmpty())return "";StringBuilder b=new StringBuilder();List<String> parts=r.read(s);if(parts.isEmpty()||parts.size()>8)return null;for(String p:parts){if(!p.matches(RAW))return null;b.append(kana(p));}return b.toString();}
 private static boolean shape(Token t,String surf,String reading,String pos,String sub){return t.isKnown()&&surf.equals(t.getSurface())&&reading.equals(t.getReading())&&pos.equals(t.getPartOfSpeechLevel1())&&sub.equals(t.getPartOfSpeechLevel2());}
 static String restore(String source,String old,Tokenizer tz,WordReadings words,Read read,int cap)throws IOException{
  if(source.length()>256||!old.matches(RAW)||old.getBytes(AquesPronunciation.CP932).length>cap)return old;
  List<Token> ts=tz.tokenize(source);int at=-1;String ending=null;
  for(int i=0;i+1<ts.size();i++){
   Token a=ts.get(i),b=ts.get(i+1);if(!shape(a,"\u4e2d","\u30c1\u30e5\u30a6","\u63a5\u982d\u8a5e","\u540d\u8a5e\u63a5\u7d9a"))continue;
   String e=shape(b,"\u5e74\u5973","\u30c8\u30b7\u30aa\u30f3\u30ca","\u540d\u8a5e","\u4e00\u822c")?"\u304a\u3093\u306a":shape(b,"\u5e74\u7537","\u30c8\u30b7\u30aa\u30c8\u30b3","\u540d\u8a5e","\u4e00\u822c")?"\u304a\u3068\u3053":null;
   int st=a.getPosition(),end=st+3;if(e==null||st<0||end>source.length()||b.getPosition()!=st+1)continue;
   if(!source.regionMatches(st,a.getSurface()+b.getSurface(),0,3)||st>0&&Character.UnicodeScript.of(source.codePointBefore(st))==Character.UnicodeScript.HAN||end<source.length()&&Character.UnicodeScript.of(source.codePointAt(end))==Character.UnicodeScript.HAN)continue;
   for(int j=0;j<end;j++){WordReadings.Rule z=words.find(source,j,true,"");if(z!=null&&j+z.key.length()>st)return old;}
   if(at>=0)return old;at=st;ending=e;
  }
  if(at<0)return old;
  String was="\u3061\u3085\u3046+\u3068\u3057"+ending,fix="\u3061\u3085\u3046\u306d\u3093"+ending;
  int hit=old.indexOf(was);if(hit<0||hit!=old.lastIndexOf(was))return old;
  String prefix=aligned(source.substring(0,at),read),suffix=aligned(source.substring(at+3),read);
  if(prefix==null||suffix==null||!prefix.equals(kana(old.substring(0,hit)))||!suffix.equals(kana(old.substring(hit+was.length()))))return old;
  return old.substring(0,hit)+fix+old.substring(hit+was.length());
 }
 private TrustedAgePrimary(){}
}
