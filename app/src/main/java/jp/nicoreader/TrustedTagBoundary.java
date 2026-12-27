package jp.nicoreader;
import java.util.*;
/** Preserve the original Windows implicit comma before an enabled mid-comment control. */
final class TrustedTagBoundary{
 static List<String> apply(SpeechRules.Part part,List<String> old){return apply(part,old,true);}
 static List<String> apply(SpeechRules.Part part,List<String> old,boolean enabled){
  if(!enabled)return old;
  if(!part.beforeEnabledTag||old.isEmpty()||part.text.isEmpty())return old;
  int ch=part.text.codePointBefore(part.text.length());
  // Restore explicit boundaries and a full-vowel script transition only in a
  // short literal kana chain ending in one ASCII space before an enabled tag.
  // Exact folded alignment and a simple unaccented single payload are required.
  if(ch==' '&&old.size()==1){
   String source=part.text;
   if(source.matches("(?:[\\u3041-\\u3093]/){2,6}[\\u3041-\\u3093][\\u30a2\\u30a4\\u30a6\\u30a8\\u30aa] ")){
    String prior=old.get(0),body=source.substring(0,source.length()-1);
    String foldedSource=foldedLiteralKana(body);
    if(!body.matches(".*[\\u3041\\u3043\\u3045\\u3047\\u3049\\u3063\\u3083\\u3085\\u3087\\u308e\\u3093].*")
        &&prior.matches("[/\\u3041-\\u3096\\u30a1-\\u30f6]+\\u3001")
        &&foldedSource.equals(foldedLiteralKana(prior))){
     String result=body.substring(0,body.length()-1)+"/"+body.charAt(body.length()-1)+"\u3001";
     if(result.getBytes(AquesPronunciation.CP932).length<=AquesPronunciation.MAX_CHUNK_BYTES)return Collections.singletonList(result);
    }
   }
  }
  // Numeric rendering may consume one explicit wide space before an enabled tag.
  if(ch=='\u3000' && part.text.length()>1 && old.size()==1){
   int prev=part.text.codePointBefore(part.text.length()-1);
   Character.UnicodeScript ps=Character.UnicodeScript.of(prev);
   String prior=old.get(0);
   if((ps==Character.UnicodeScript.HAN||ps==Character.UnicodeScript.HIRAGANA||ps==Character.UnicodeScript.KATAKANA)
       &&prev!='\u3063'&&prev!='\u30c3'&&prior.contains("<NUMK VAL=")&&prior.endsWith("\u3002")&&prior.length()>1
       &&(AquesPronunciation.isKana(prior.charAt(prior.length()-2))||prior.charAt(prior.length()-2)=='>'||prior.charAt(prior.length()-2)=='\u30fc')){
     String result=prior.substring(0,prior.length()-1)+"\u3001\u3001";
     if(result.getBytes(AquesPronunciation.CP932).length<=AquesPronunciation.MAX_CHUNK_BYTES)return Collections.singletonList(result);
   }
  }
  Character.UnicodeScript script=Character.UnicodeScript.of(ch);
  boolean allowed=script==Character.UnicodeScript.HAN||script==Character.UnicodeScript.HIRAGANA||script==Character.UnicodeScript.KATAKANA||ch=='ー'||ch>='A'&&ch<='Z'||ch>='a'&&ch<='z'||ch>='0'&&ch<='9';
  if(!allowed&&script==Character.UnicodeScript.HANGUL&&old.size()==1&&TrustedHangul.isGenerated(part.text,old.get(0)))allowed=true;
  if(ch=='ッ'||ch=='っ'||!allowed)return old;
  String last=old.get(old.size()-1);
  if(last.length()<2||!last.endsWith("。"))return old;
  // Never touch explicit punctuation or a generated question/ellipsis ending.
  char c=last.charAt(last.length()-2);
  if("、。？！?!,+/".indexOf(c)>=0)return old;
  ArrayList<String> next=new ArrayList<>(old);next.set(next.size()-1,last.substring(0,last.length()-1)+"、");return next;
 }
 private static String foldedLiteralKana(String source){
  StringBuilder out=new StringBuilder();
  for(int i=0;i<source.length();i++){
   char c=source.charAt(i);
   if(c>='\u30a1'&&c<='\u30f6')out.append((char)(c-96));
   else if(c>='\u3041'&&c<='\u3096')out.append(c);
  }
  return out.toString();
 }
}
