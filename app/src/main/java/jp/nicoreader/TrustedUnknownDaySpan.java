package jp.nicoreader;
import java.util.*;
import com.atilika.kuromoji.ipadic.Token;
import com.atilika.kuromoji.ipadic.Tokenizer;
/** Existing source-proven literal span, not a general pronunciation rewrite. */
final class TrustedUnknownDaySpan {
 private static final String RAW="[\\u3041-\\u3096\\u30a1-\\u30fa\\u30fc/+;'\\u3001,\\u3002\\uff1f]+";
 private static final String END="\u304c\u3042\u308b", DAY="\u65e5", NOUN="\u540d\u8a5e", WAS="\u304c\u3042\u308b+\u3073", FIXED="\u304c/\u3042\u308b\u3072", FOLDED="\u304c\u3042\u308b\u3073";
 private static boolean k(char c){return c>=0x3041&&c<=0x3096||c>=0x30a1&&c<=0x30fa||c==0x30fc;}
 private static String kana(String s){StringBuilder b=new StringBuilder();for(char c:s.toCharArray())if(k(c))b.append(c>=0x30a1&&c<=0x30f6?(char)(c-96):c);return b.toString();}
 private static String reading(Token t){
  String sur=t.getSurface(),p=t.getReading();if(p==null||p.equals("*"))p=t.getPronunciation();if(p==null||p.equals("*"))p=sur;
  String y=WordReadings.kana(p,false);if("\u52a9\u8a5e".equals(t.getPartOfSpeechLevel1())){if(sur.equals("\u306f"))y="\u308f";else if(sur.equals("\u3078"))y="\u3048";}
  else if(sur.equals("\u3053\u3093\u306b\u3061\u306f")||sur.equals("\u3053\u3093\u3070\u3093\u306f")){if(!y.isEmpty())y=y.substring(0,y.length()-1)+"\u308f";}
  return kana(y);
 }
 private static boolean unique(String s,String p){return !p.isEmpty()&&s.indexOf(p)>=0&&s.indexOf(p)==s.lastIndexOf(p);}
 static List<String> restore(String source,List<String> old,Tokenizer tz,WordReadings words){
  if(source.length()>256||old.size()<2||old.size()>PcmJoin.MAX_CHUNKS||!unique(source,END+DAY))return old;
  for(String x:old)if(!x.matches(RAW)||x.getBytes(AquesPronunciation.CP932).length>120)return old;
  String full=String.join("",old),rawKana=kana(full);if(!unique(full,WAS))return old;
  List<Token> ts=tz.tokenize(source);StringBuilder text=new StringBuilder(),all=new StringBuilder();
  int offset=-1,dayIndex=-1,spanStart=-1,spanEnd=-1;String left=null,right=null;
  for(int i=0;i<ts.size();i++){
   Token t=ts.get(i);if(t.getPosition()!=text.length()||!source.regionMatches(t.getPosition(),t.getSurface(),0,t.getSurface().length()))return old;
   if(i>0&&t.isKnown()&&DAY.equals(t.getSurface())&&"\u30d3".equals(t.getReading())&&NOUN.equals(t.getPartOfSpeechLevel1())&&"\u63a5\u5c3e".equals(t.getPartOfSpeechLevel2())){
    Token u=ts.get(i-1);String us=u.getSurface();int st=u.getPosition(),at=t.getPosition(),end=at+1;
    if(!u.isKnown()&&NOUN.equals(u.getPartOfSpeechLevel1())&&"\u4e00\u822c".equals(u.getPartOfSpeechLevel2())&&us.length()>=4&&us.length()<=11&&us.endsWith(END)&&us.matches("[\\u3041-\\u3096]+")){
     if(offset>=0||st<0||at!=st+us.length()||end>source.length()||!source.regionMatches(st,us+DAY,0,us.length()+1)||
         (end<source.length()&&Character.UnicodeScript.of(source.codePointAt(end))==Character.UnicodeScript.HAN))return old;
     int start=at-END.length();int a=start;while(a>0&&source.charAt(a-1)>=0x3041&&source.charAt(a-1)<=0x3096)a--;
     if(start-a<2||start-a>8)return old;
     left=source.substring(a,start);if(!left.endsWith(us.substring(0,us.length()-END.length())))return old;
     if(a>0&&(Character.UnicodeScript.of(source.codePointBefore(a))==Character.UnicodeScript.HAN||source.charAt(a-1)<128&&Character.isLetterOrDigit(source.charAt(a-1))))return old;
     offset=all.length()-END.length();spanStart=a;dayIndex=i;spanEnd=end;
    }
   }
   text.append(t.getSurface());all.append(reading(t));
  }
  if(offset<0||!text.toString().equals(source)||left==null||all.toString().equals(rawKana))return old;
  StringBuilder next=new StringBuilder();
  for(int j=dayIndex+1;j<ts.size()&&next.length()<2;j++){
   Token t=ts.get(j);String y=reading(t);
   if(!y.isEmpty()&&!t.isKnown()&&(!t.getSurface().matches("[\\u3041-\\u3096\\u30a1-\\u30f6\\u30fc]+")||!kana(t.getSurface()).equals(y)))return old;
   next.append(y);spanEnd=t.getPosition()+t.getSurface().length();
  }
  if(next.length()<2||next.length()>8)return old;right=next.toString();
  for(int j=0;j<spanEnd;j++){WordReadings.Rule r=words.find(source,j,true,"");if(r!=null&&j+r.key.length()>spanStart)return old;}
  String anchor=left+FOLDED+right,aligned=all.toString();
  if(!unique(aligned,anchor)||!unique(rawKana,anchor))return old;
  int ta=aligned.indexOf(anchor),ra=rawKana.indexOf(anchor);
  // The entire suffix must agree, and displacement must lie earlier.
  if(ta+left.length()!=offset||ra==ta||!aligned.substring(ta).equals(rawKana.substring(ra)))return old;
  int target=ra+left.length(),n=0;
  for(int j=0;j<old.size();j++){
   String shard=old.get(j);
   for(int i=0;i<shard.length();i++)if(k(shard.charAt(i))){
    if(n==target){
     if(!shard.regionMatches(i,WAS,0,WAS.length()))return old;
     String result=shard.substring(0,i)+FIXED+shard.substring(i+WAS.length());
     if(!result.matches(RAW)||result.getBytes(AquesPronunciation.CP932).length!=shard.getBytes(AquesPronunciation.CP932).length)return old;
     ArrayList<String> out=new ArrayList<>(old);out.set(j,result);return out;
    }
    n++;
   }
  }
  return old;
 }
 private TrustedUnknownDaySpan(){}
}