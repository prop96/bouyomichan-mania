package jp.nicoreader;
import java.util.*;import java.util.regex.*;
import com.atilika.kuromoji.ipadic.*;
/** An explanatory copula after an independent one-mora written noun keeps its two grammatical boundaries. */
final class TrustedExplanatoryCopula{
 private static final Pattern END=Pattern.compile("(?<![\\p{IsHan}])([\\p{IsHan}])なんだ([よね]?)。?$");
 static List<String> repair(Tokenizer tokenizer,String s,List<String> old,WordReadings words){
  if(s.length()>512||old.isEmpty())return old;Matcher m=END.matcher(s);
  if(!m.find())return old;
  Token noun=null;for(Token t:tokenizer.tokenize(s))if(t.getPosition()==m.start()&&t.getSurface().equals(m.group(1))){noun=t;break;}
  if(noun==null||!noun.isKnown()||!noun.getPartOfSpeechLevel1().equals("名詞")||!noun.getPartOfSpeechLevel2().equals("一般"))return old;
  String y=noun.getReading();if(y==null||!y.matches("[ア-ン]"))return old;
  String kana=String.valueOf((char)(y.charAt(0)-96));
  for(int i=0;i<s.length();i++){WordReadings.Rule r=words.find(s,i,true,"");if(r!=null&&i+r.key.length()>m.start())return old;}
  int last=old.size()-1;String value=old.get(last);
  Pattern raw=Pattern.compile("(^|[+/。、])"+kana+"\\+?なん\\+?だ"+m.group(2)+"。$");
  Matcher match=raw.matcher(value);if(!match.find())return old;
  String changed=value.substring(0,match.start())+match.group(1)+kana+"+なん+だ"+m.group(2)+"。";
  if(changed.equals(value)||changed.getBytes(AquesPronunciation.CP932).length>120)return old;
  List<String> out=new ArrayList<>(old);out.set(last,changed);return out;
 }
}
