package jp.nicoreader;
import java.io.IOException;
import java.util.*;
import java.util.regex.*;
/** Keep original rh consonant-run pronunciation and written sokuon-question accents. */
final class TrustedRomanNasalQuestion {
 interface Reader{List<String> read(String s)throws IOException;}
 private static final Pattern SOURCE=Pattern.compile("([rRhH]{2,18})((?:[\\u3063\\u30c3]{1,2}[?\\uff1f]{1,4}){1,4})([\\u3001\\u3002]{0,4})(.*)");
 private static final Pattern Q=Pattern.compile("[\\u3063\\u30c3]{1,2}([?\\uff1f]{1,4})");
 static String fold(String s){StringBuilder b=new StringBuilder();for(int i=0;i<s.length();i++){char c=s.charAt(i);b.append(c>='\u30a1'&&c<='\u30f6'?(char)(c-96):c);}return b.toString();}
 static List<String> repair(String s,List<String> old,WordReadings words,Reader reader)throws IOException{
  if(old.size()!=1||s.length()>256)return old;
  Matcher m=SOURCE.matcher(s);if(!m.matches())return old;
  String burst=TrustedRomanText.consonantBurst(m.group(1));if(burst==null)return old;
  for(int i=0;i<m.end(3);i++)if(words.find(s,i,true,"")!=null)return old;
  String payload=old.get(0);int first=payload.indexOf('\uff1f');if(first<=0)return old;
  String pre=payload.substring(0,first),expected=fold(burst),seen=fold(pre).replaceFirst("^/","");
  if(!seen.equals(expected)&&!seen.equals(expected.replace("\u3063","")))return old;
  int end=first;while(end<payload.length()&&"\uff1f\u3001\u3002'".indexOf(payload.charAt(end))>=0)end++;
  String tail=payload.substring(end),sourceTail=m.group(4);
  if(!sourceTail.isEmpty()&&sourceTail.isBlank())return old;
  if(sourceTail.isEmpty()){if(!tail.isEmpty())return old;}
  else{
   List<String> side=reader.read(sourceTail);if(side.size()!=1||!fold(side.get(0)).equals(fold(tail)))return old;
  }
  Matcher qs=Q.matcher(m.group(2));StringBuilder out=new StringBuilder("/").append(burst).append('/');
  while(qs.find())out.append('\'').append("\uff1f".repeat(qs.group(1).length())).append('\u3002');
  out.append(m.group(3)).append(tail);String result=out.toString();
  return result.getBytes(AquesPronunciation.CP932).length<=120?Collections.singletonList(result):old;
 }
 private TrustedRomanNasalQuestion(){}
}
