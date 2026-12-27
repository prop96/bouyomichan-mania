package jp.nicoreader;
import java.util.*;
/** Literal final hiragana sokuon immediately before one written stop/comma. */
final class TrustedTerminalSokuon {
 private static char fold(char c){return c>='ァ'&&c<='ヶ'?(char)(c-96):c;}
 private static char large(char c){int i="ぁぃぅぇぉゃゅょゎ".indexOf(c);return i<0?c:"あいうえおやゆよわ".charAt(i);}
 private static char normalized(char c){c=large(fold(c));switch(c){case 'ぢ':return 'じ';case 'づ':return 'ず';case 'ゐ':return 'い';case 'ゑ':return 'え';default:return c;}}
 static List<String> repair(String s,List<String> old,WordReadings words){
  if(s.length()<3||s.length()>256||old.isEmpty())return old;
  char stop=s.charAt(s.length()-1);if(stop!='。'&&stop!='、')return old;
  int start=s.length()-1;while(start>0&&s.charAt(start-1)=='っ')start--;
  int n=s.length()-1-start;if(n<1||n>8||start<1)return old;
  char last=s.charAt(start-1);if(!(last>='ぁ'&&last<='ゖ'||last=='ー')||last=='ゔ')return old;
  for(int i=0;i<s.length();i++){
   WordReadings.Rule rule=words.find(s,i,true,"");if(rule!=null&&i+rule.key.length()>start-1)return old;
  }
  String raw=old.get(old.size()-1);if(raw.length()<2||raw.charAt(raw.length()-1)!=stop)return old;
  char prior=raw.charAt(raw.length()-2);if(prior==0x27||prior=='っ'||prior=='ッ'||normalized(prior)!=normalized(last))return old;
  if(!(prior>='ぁ'&&prior<='ゖ'||prior>='ァ'&&prior<='ヶ'||prior=='ー'))return old;
  String changed=raw.substring(0,raw.length()-1)+"'"+stop;if(changed.getBytes(AquesPronunciation.CP932).length>120)return old;
  List<String> result=new ArrayList<>(old);result.set(result.size()-1,changed);return result;
 }
}
