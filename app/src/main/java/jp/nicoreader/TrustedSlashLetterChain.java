package jp.nicoreader;
import java.util.*;
/** A short literal slash chain of single letter names; preserve explicit source script and accent. */
final class TrustedSlashLetterChain {
 private static final String[] NAMES={"エ'ー","ビ'ー","シ'ー","ディ'ー","イ'ー","エ'フ","ジ'ー","エ'ッチ","ア'イ","ジェ'ー","ケ'ー","エ'ル","エ'ム","エ'ヌ","オ'ー","ピ'ー","キュ'ー","ア'ール","エ'ス","ティ'ー","ユ'ー","ブ'イ","ダ'ブル","エ'ックス","ワ'イ","ゼ'ット"};
 static String render(String s,WordReadings words){
  if(s.length()>128||!s.matches("[A-Za-z](?:/+[A-Za-z])+/*。?")||s.matches(".*[/][wW]。?"))return null;
  for(int i=0;i<s.length();i++)if(words.find(s,i,true,"")!=null)return null;
  StringBuilder b=new StringBuilder();int count=0;for(int i=0;i<s.length();i++){
   char c=Character.toLowerCase(s.charAt(i));if(c<'a'||c>'z')continue;
   b.append('/').append(NAMES[c-'a']);if(++count>64)return null;
  }
  b.append('。');String v=b.toString();return v.getBytes(AquesPronunciation.CP932).length<=120?v:null;
 }
}
