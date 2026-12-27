package jp.nicoreader;
import java.io.*;
import java.util.*;
import java.util.regex.*;
/** An explicitly terminal sokuon across a script boundary, if both sides align. */
final class TrustedKatakanaHanStop {
 interface Read { List<String> read(String s)throws IOException; }
 private static final Pattern SOURCE=Pattern.compile("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\u30fc]+\\u3002?");
 private static final Pattern TARGET=Pattern.compile("(?:[\\u3041-\\u3096\\u30a1-\\u30fa&&[^\\u3063\\u30c3]]+\\u30c3{1,4}(?=\\p{IsHan})|[\\u3041-\\u3096&&[^\\u3063]]+\\u3063{1,4}(?=[\\u30a1-\\u30fa]))");
 private static final Pattern RAW=Pattern.compile("[\\u3041-\\u3096\\u30a1-\\u30fa\\u30fc/+'\\u3002]+");
 private static String kana(String s){StringBuilder b=new StringBuilder();for(int i=0;i<s.length();i++){char c=s.charAt(i);if(c>='\u30a1'&&c<='\u30f6')c-=96;if(c>='\u3041'&&c<='\u3096'||c=='\u30fc')b.append(c);}return b.toString();}
 private static String isolated(String s,Read side)throws IOException{if(s.isEmpty())return "";List<String> r=side.read(s);if(r.size()!=1||!RAW.matcher(r.get(0)).matches())return null;return kana(r.get(0));}
 static List<String> repair(String s,List<String> old,WordReadings words,Read side)throws IOException{
  List<String> extended=repairMultiple(s,old,words,side);if(!extended.equals(old))return extended;
  if(s.length()>128||old.size()!=1||!SOURCE.matcher(s).matches())return old;
  Matcher m=TARGET.matcher(s);if(!m.find())return old;int start=m.start(),end=m.end();if(m.find())return old;
  for(int i=0;i<s.length();i++)if(words.find(s,i,true,"")!=null)return old;
  String raw=old.get(0);if(!RAW.matcher(raw).matches())return old;
  int stopStart=end;while(stopStart>start&&(s.charAt(stopStart-1)=='\u3063'||s.charAt(stopStart-1)=='\u30c3'))stopStart--;
  String a=isolated(s.substring(0,start),side),b=isolated(s.substring(start,stopStart),side),c=isolated(s.substring(end),side);
  if(a==null||b==null||c==null||b.isEmpty()||c.isEmpty())return old;
  int at=a.length()+b.length();if(!(a+b+'\u3063'+c).equals(kana(raw)))return old;
  ArrayList<Integer> offsets=new ArrayList<>();for(int i=0;i<raw.length();i++)if(!kana(raw.substring(i,i+1)).isEmpty())offsets.add(i);
  if(at<1||at+1>=offsets.size())return old;
  int lo=offsets.get(at-1)+1,hi=offsets.get(at+1);String gap=raw.substring(lo,hi);
  if(!gap.matches("[/]*[\\u3063\\u30c3][/]*"))return old;
  String result=raw.substring(0,lo)+"/"+raw.substring(hi);
  if(result.getBytes(AquesPronunciation.CP932).length>120||!kana(result).equals(a+b+c))return old;
  return Collections.singletonList(result);
 }

 // A multiple-run repair requires exact kana agreement with every isolated source run.
 // Preserve all existing punctuation, and never move a native chunk boundary.
 private static final Pattern MULTI_SOURCE=Pattern.compile("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\u30fc\u3002]+");
 private static List<String> repairMultiple(String source,List<String> old,WordReadings words,Read side)throws IOException{
  if(source.length()>160||old.size()!=1||!MULTI_SOURCE.matcher(source).matches())return old;
  Matcher m=TARGET.matcher(source);List<int[]> spans=new ArrayList<>();
  while(m.find()){if(spans.size()>=8)return old;spans.add(new int[]{m.start(),m.end()});}
  if(spans.size()<2)return old;
  for(int i=0;i<source.length();i++)if(words.find(source,i,true,"")!=null)return old;
  String raw=old.get(0);if(!RAW.matcher(raw).matches())return old;
  StringBuilder expect=new StringBuilder();Set<Integer> seams=new LinkedHashSet<>();int cursor=0;
  for(int[] span:spans){
   int start=span[0],end=span[1],cut=end;while(cut>start&&(source.charAt(cut-1)=='\u3063'||source.charAt(cut-1)=='\u30c3'))cut--;
   String lead=isolated(source.substring(cursor,start),side),base=isolated(source.substring(start,cut),side);if(lead==null||base==null||base.isEmpty())return old;
   expect.append(lead).append(base);if(!seams.add(expect.length()))return old;cursor=end;
  }
  String tail=isolated(source.substring(cursor),side);if(tail==null||tail.isEmpty())return old;expect.append(tail);
  String actual=kana(raw);ArrayList<Integer> offsets=new ArrayList<>();for(int i=0;i<raw.length();i++)if(!kana(raw.substring(i,i+1)).isEmpty())offsets.add(i);
  List<int[]> edits=new ArrayList<>();int j=0;
  for(int i=0;i<expect.length();i++){
   if(seams.contains(i)){
    if(i==0||expect.charAt(i)=='\u3063'||j>=actual.length())return old;
    if(actual.charAt(j)=='\u3063'){
     if(j<1||j+1>=offsets.size())return old;int lo=offsets.get(j-1)+1,hi=offsets.get(j+1);
     String gap=raw.substring(lo,hi);if(!gap.matches("[/]*[\u3063\u30c3][/]*"))return old;
     edits.add(new int[]{lo,hi});j++;
    }
   }
   if(j>=actual.length()||actual.charAt(j++)!=expect.charAt(i))return old;
  }
  if(j!=actual.length()||edits.isEmpty())return old;
  StringBuilder out=new StringBuilder(raw);for(int i=edits.size()-1;i>=0;i--){int[] edit=edits.get(i);out.replace(edit[0],edit[1],"/");}
  String result=out.toString();return result.getBytes(AquesPronunciation.CP932).length<=120&&kana(result).contentEquals(expect)?Collections.singletonList(result):old;
 }
}
