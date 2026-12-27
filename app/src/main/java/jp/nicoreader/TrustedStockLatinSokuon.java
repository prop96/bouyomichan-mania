package jp.nicoreader;
import java.io.*;import java.util.*;import java.util.regex.*;
/** The stock word dictionary can convert adjacent Latin directly to katakana.
 * Keep an explicitly written katakana sokuon at that same-script junction
 * only with a complete side-reading and raw-marker alignment. */
final class TrustedStockLatinSokuon {
 interface Reader {List<String> read(String s)throws IOException;}
 private static final Pattern SOURCE=Pattern.compile("([\\u3041-\\u3096\\u30a1-\\u30f6\\u30fc]+)\\u30c3([A-Za-z]{2,12})([\\p{IsHan}\\u3041-\\u3096\\u30a1-\\u30f6\\u30fc\\u3002\\u3001\\uff1f!?]*)");
 private static final Pattern RAW=Pattern.compile("[\\u3041-\\u3096\\u30a1-\\u30f6\\u30fc/+';\\u3002\\u3001\\uff1f]+");
 private static final Pattern DICT=Pattern.compile("[\\u3041-\\u3096\\u30a1-\\u30f6\\u30fc/+';]+");
 private static final String NON="\u30a2\u30a4\u30a6\u30a8\u30aa\u30ca\u30cb\u30cc\u30cd\u30ce\u30de\u30df\u30e0\u30e1\u30e2\u30e4\u30e6\u30e8\u30e9\u30ea\u30eb\u30ec\u30ed\u30ef\u30f2";
 private static boolean mora(char c){return c>='\u3041'&&c<='\u3096'||c>='\u30a1'&&c<='\u30f6'||c=='\u30fc';}
 private static String kana(String s){StringBuilder b=new StringBuilder();for(int i=0;i<s.length();i++){char c=s.charAt(i);if(mora(c))b.append(c>='\u30a1'&&c<='\u30f6'?(char)(c-96):c);}return b.toString();}
 private static String isolated(String s,Reader reader)throws IOException{List<String> r=reader.read(s);return r.size()==1&&RAW.matcher(r.get(0)).matches()?kana(r.get(0)):null;}
 static List<String> repair(String s,List<String> old,WordReadings words,Reader reader)throws IOException{
  if(s.length()>128||old.size()!=1||s.indexOf('\u30c3')<0||s.indexOf('\u30c3')!=s.lastIndexOf('\u30c3'))return old;
  Matcher m=SOURCE.matcher(s);if(!m.matches())return old;int at=m.end(1),latin=m.start(2),end=m.end(2);
  if(at<1||latin!=at+1)return old;char last=s.charAt(at-1);if(last=='\u30fc'||last=='\u3063'||last=='\u30c3')return old;
  WordReadings.Rule rule=words.find(s,latin,true,"");if(rule==null||!rule.english||!rule.stockKatakana||rule.key.length()!=end-latin||!DICT.matcher(rule.kana).matches()||NON.indexOf((char)(rule.kana.charAt(0)+96))<0)return old;
  for(int i=0;i<s.length();i++)if(i!=latin&&words.find(s,i,true,"")!=null)return old;
  String raw=old.get(0);if(!RAW.matcher(raw).matches())return old;
  String left=isolated(s.substring(0,at),reader),right=isolated(s.substring(latin),reader);if(left==null||left.isEmpty()||right==null||!right.startsWith(kana(rule.kana))||!(left+right).equals(kana(raw)))return old;
  ArrayList<Integer> offsets=new ArrayList<>();for(int i=0;i<raw.length();i++)if(mora(raw.charAt(i)))offsets.add(i);
  int n=left.length();if(n<1||n>=offsets.size())return old;int lo=offsets.get(n-1)+1,hi=offsets.get(n);if(lo!=hi)return old;
  String insert=last>='\u3041'&&last<='\u3096'?"/\u30c3":"\u30c3";String v=raw.substring(0,lo)+insert+raw.substring(hi);
  return v.getBytes(AquesPronunciation.CP932).length<=120&&kana(v).equals(left+'\u3063'+right)?Collections.singletonList(v):old;
 }
}
