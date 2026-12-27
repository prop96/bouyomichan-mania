package jp.nicoreader;
import java.util.*;
import java.util.regex.*;
/** Remove a spurious accent boundary in a literal hiragana nasal/sokuon question. */
final class TrustedNasalQuestion {
 private static final Pattern SOURCE=Pattern.compile("[\\u3041-\\u3096\\u30a1-\\u30fa\\u30fc\\u0020\\u3000?\\uff1f]+");
 private static final Pattern Q=Pattern.compile("[?\\uff1f]+");
 private static final Pattern AQ=Pattern.compile("\\uff1f+\\u3002");
 private static final Pattern RUN=Pattern.compile("\\u3093(?:\\u3063{1,2}\\u3093){1,8}");
 private static final char SEP='\u0001';
 static List<String> repair(String source,List<String> old,WordReadings words){
  if(source.length()>256||old.isEmpty()||source.indexOf('\u3063')<0||!SOURCE.matcher(source).matches())return old;
  for(String c:old)if(c.indexOf(SEP)>=0)return old;
  String flat=String.join(String.valueOf(SEP),old);Matcher a=Q.matcher(source),b=AQ.matcher(flat);
  StringBuilder out=new StringBuilder();int si=0,ai=0,n=0;boolean changed=false;
  while(a.find()){
   if(++n>32||!b.find()||a.end()-a.start()!=b.end()-b.start()-1)return old;
   String fragment=source.substring(si,a.start()),actual=flat.substring(ai,b.start());
   String prefix=actual.startsWith(String.valueOf(SEP))?String.valueOf(SEP):"";
   String body=actual.substring(prefix.length());
   if(RUN.matcher(fragment).matches()){
    String collapsed=fragment.replaceAll("\\u3063+","\u3063");
    String expected=collapsed.replace("\u3063","/\u3063");
    if(body.equals(expected)){
     for(int i=si;i<a.start();i++)if(words.find(source,i,true,"")!=null)return old;
     body=collapsed;changed=true;
    }
   }
   out.append(prefix).append(body).append(flat,b.start(),b.end());ai=b.end();si=a.end();
  }
  if(b.find()||!changed)return old;
  out.append(flat.substring(ai));List<String> result=Arrays.asList(out.toString().split(String.valueOf(SEP),-1));
  if(result.size()!=old.size())return old;
  for(String c:result)if(c.isEmpty()||c.getBytes(AquesPronunciation.CP932).length>120)return old;
  return result;
 }
 static String continuous(List<String> newChunks,int capacity){
  if(newChunks.size()<2)return null;
  for(int i=0;i<newChunks.size()-1;i++)if(!newChunks.get(i).endsWith("\uff1f\u3002"))return null;
  String whole=String.join("",newChunks);int bytes=whole.getBytes(AquesPronunciation.CP932).length;
  return bytes>120&&bytes<=capacity?whole:null;
 }
 private TrustedNasalQuestion(){}
}
