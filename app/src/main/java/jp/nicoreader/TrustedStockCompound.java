package jp.nicoreader;
import com.atilika.kuromoji.ipadic.Token;
/** Ordinary lexical items missing from the stock tokenizer's whole-word entries.
 * Require contiguous surface/source agreement and the actual independently verified token readings. */
final class TrustedStockCompound {
 static String reading(String text,Token first,Token second){
  String medical=medical(text,first,second);if(medical!=null)return medical;
  int placeAt=first.getPosition();
  if(first.getSurface().equals("\u6f2b")&&!first.isKnown()&&"*".equals(first.getReading())&&"\u540d\u8a5e".equals(first.getPartOfSpeechLevel1())&&
     second.getSurface().equals("\u6e56")&&ordinary(second,"\u30df\u30ba\u30a6\u30df","\u540d\u8a5e","\u4e00\u822c")&&
     placeAt>=0&&placeAt+2<=text.length()&&second.getPosition()==placeAt+1&&text.regionMatches(placeAt,"\u6f2b\u6e56",0,2)&&
     (placeAt==0||!han(text.codePointBefore(placeAt))))return "\u307e\u3093\u3053";

  int at=first.getPosition();String a=first.getSurface(),b=second.getSurface();
  int end=at+a.length()+b.length();
  if(at<0||a.isEmpty()||b.length()!=1||second.getPosition()!=at+a.length()||end>text.length()||!text.regionMatches(at,a+b,0,a.length()+b.length()))return null;
  if(b.equals("\u4e73")&&ordinary(second,"\u30c1\u30c1","\u540d\u8a5e","\u4e00\u822c")&&
     (at==0||!han(text.codePointBefore(at)))&&(end==text.length()||!han(text.codePointAt(end)))){
   if(a.equals("\u8ca7")&&ordinary(first,"\u30d2\u30f3","\u540d\u8a5e","\u30b5\u5909\u63a5\u7d9a"))return "\u3072\u3093/\u306b\u3085\u3046";
   if(a.equals("\u521d")&&ordinary(first,"\u30cf\u30c4","\u63a5\u982d\u8a5e","\u540d\u8a5e\u63a5\u7d9a"))return "\u3057\u3087\u306b\u3085\u3046";
   if(a.equals("\u8131\u8102")&&ordinary(first,"\u30c0\u30c3\u30b7","\u540d\u8a5e","\u30b5\u5909\u63a5\u7d9a"))return "\u3060\u3063\u3057\u306b\u3085\u3046";
  }
  if(a.length()!=1)return null;
  if(a.equals("\u5de8")&&!first.isKnown()&&b.equals("\u4e73")&&second.isKnown()&&"\u30c1\u30c1".equals(second.getReading()))return "\u304d\u3087\u306b\u3085\u3046";
  if(a.equals("\u5199")&&first.isKnown()&&"\u30a6\u30c4\u30b7".equals(first.getReading())&&
     (b.equals("\u30e1")&&!second.isKnown()||b.equals("\u3081")&&second.isKnown()&&"\u30e1".equals(second.getReading())))return "\u3057\u3083\u3081";
  return null;
 }
 // The abbreviated word ending in script-mixed メ is a noun, not a standalone kana token.
 static Token anchor(Token first,Token second){return first.getSurface().equals("\u5199")?first:second;}
 private static boolean han(int cp){return Character.UnicodeScript.of(cp)==Character.UnicodeScript.HAN;}
 private static boolean ordinary(Token t,String reading,String pos,String sub){
  return t.isKnown()&&reading.equals(t.getReading())&&pos.equals(t.getPartOfSpeechLevel1())&&sub.equals(t.getPartOfSpeechLevel2());
 }
 private static String medical(String text,Token first,Token second){
  String a=first.getSurface(),b=second.getSurface();int at=first.getPosition(),end=at+a.length()+b.length();
  if(at<0||second.getPosition()!=at+a.length()||end>text.length()||!text.regionMatches(at,a+b,0,a.length()+b.length()))return null;
  if(at>0&&Character.UnicodeScript.of(text.codePointBefore(at))==Character.UnicodeScript.HAN&&!(a.equals("\u9020")&&text.substring(0,at).endsWith("\u80c3\u763b")))return null;
  if(!"\u540d\u8a5e".equals(first.getPartOfSpeechLevel1())||!"\u540d\u8a5e".equals(second.getPartOfSpeechLevel1()))return null;
  if(a.equals("\u80c3")&&b.equals("\u763b")&&valid(first,"\u30a4")&&valid(second,"*"))return "\u3044\u308d\u3046";
  if(a.equals("\u80c3")&&b.equals("\u308d\u3046")&&valid(first,"\u30a4")&&valid(second,"\u30ed\u30a6"))return "\u3044\u308d\u3046";
  if(a.equals("\u8178")&&b.equals("\u763b")&&valid(first,"\u30c1\u30e7\u30a6")&&valid(second,"*"))return "\u3061\u3087\u3046\u308d\u3046";
  if(a.equals("\u763b")&&b.equals("\u5b54")&&valid(first,"*")&&valid(second,"\u30a2\u30ca"))return "\u308d\u3046\u3053\u3046";
  if(a.equals("\u763b")&&b.equals("\u7ba1")&&valid(first,"*")&&valid(second,"\u30ab\u30f3"))return "\u308d\u3046\u304b\u3093";
  if(a.equals("\u8180\u80f1")&&b.equals("\u763b")&&valid(first,"\u30dc\u30a6\u30b3\u30a6")&&valid(second,"*"))return "\u307c\u3046\u3053\u3046\u308d\u3046";
  if(a.equals("\u9020")&&b.equals("\u8a2d")&&valid(first,"\u30df\u30e4\u30c4\u30b3")&&valid(second,"*"))return "\u305e\u3046\u305b\u3064";
  return null;
 }
 private static boolean valid(Token t,String reading){return reading.equals(t.getReading())&&(reading.equals("*")?!t.isKnown():t.isKnown());}
 private TrustedStockCompound(){}
}
