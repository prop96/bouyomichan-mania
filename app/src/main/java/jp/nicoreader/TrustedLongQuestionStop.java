package jp.nicoreader;
import java.io.*;
import java.util.*;
import java.util.regex.*;
/** A single literal interior question gets a stop in a source-aligned multi-chunk part. */
final class TrustedLongQuestionStop {
 interface Read { List<String> read(String s)throws IOException; }
 private static final Pattern SRC=Pattern.compile("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\u30fc\\u3001\\u3002!?\\uff01\\uff1f]+");
 private static final Pattern RAW=Pattern.compile("[\\u3041-\\u3096\\u30a1-\\u30fa\\u30fc/+;'\\u3001\\u3002\\uff1f]+");
 private static boolean jp(char c){Character.UnicodeScript sc=Character.UnicodeScript.of(c);return Character.isLetter(c)&&(sc==Character.UnicodeScript.HAN||sc==Character.UnicodeScript.HIRAGANA||sc==Character.UnicodeScript.KATAKANA);}
 private static String kana(String s){StringBuilder b=new StringBuilder();for(int i=0;i<s.length();i++){char c=s.charAt(i);if(c>='\u30a1'&&c<='\u30f6')c-=96;if(c>='\u3041'&&c<='\u3096'||c=='\u30fc')b.append(c);}return b.toString();}
 private static String aligned(String s,Read read)throws IOException{List<String> v=read.read(s);if(v.isEmpty()||v.size()>16)return null;StringBuilder b=new StringBuilder();for(String x:v){if(!RAW.matcher(x).matches())return null;b.append(kana(x));}return b.toString();}
 static List<String> repair(String s,List<String> old,WordReadings words,Read read)throws IOException {
  if(s.length()>512||old.size()<2||old.size()>16||!SRC.matcher(s).matches()||TrustedLiteralStop.BROAD_NUM.matcher(s).find())return old;
  try{List<String> runs=multiple(s,old,words,read);if(runs!=old)return runs;}catch(IOException|RuntimeException invalid){return old;}
  int mark=-1;for(int i=0;i<s.length();i++)if(s.charAt(i)=='?'||s.charAt(i)=='\uff1f'){if(mark!=-1)return old;mark=i;}
  if(mark<1||mark>=s.length()-1||!jp(s.charAt(mark-1))||!jp(s.charAt(mark+1)))return old;
  if(s.charAt(mark-1)=='\u3063'||s.charAt(mark-1)=='\u30c3')return old;
  for(int i=0;i<s.length();i++)if(words.find(s,i,true,"")!=null)return old;
  String left=aligned(s.substring(0,mark),read),right=aligned(s.substring(mark+1),read);if(left==null||right==null||left.isEmpty()||right.isEmpty())return old;
  StringBuilder existing=new StringBuilder();int questions=0;
  for(String ch:old){if(!RAW.matcher(ch).matches()||ch.getBytes(AquesPronunciation.CP932).length>120)return old;existing.append(kana(ch));for(int j=0;j<ch.length();j++)if(ch.charAt(j)=='\uff1f')questions++;}
  if(questions!=1||!existing.toString().equals(left+right))return old;
  int at=0;for(int j=0;j<old.size();j++){
   String ch=old.get(j);int i=ch.indexOf('\uff1f');if(i>=0){
    if(i==0||kana(ch.substring(i-1,i)).isEmpty()||at+kana(ch.substring(0,i)).length()!=left.length())return old;
    boolean follows=i+1<ch.length()? !kana(ch.substring(i+1,i+2)).isEmpty():j+1<old.size()&&!old.get(j+1).isEmpty()&&!kana(old.get(j+1).substring(0,1)).isEmpty();
    if(!follows)return old;
    String result=ch.substring(0,i+1)+'\u3002'+ch.substring(i+1);if(result.getBytes(AquesPronunciation.CP932).length>120)return old;
    List<String> out=new ArrayList<>(old);out.set(j,result);return out;
   }
   at+=kana(ch).length();
  }
  return old;
 }
 // Multiple source question runs previously fell through both the short single-chunk
 // repair and the single-question long repair. Require exact source/read profile
 // alignment and only change the explicit question gap, never adjacent kana.
 private static List<String> multiple(String s,List<String> old,WordReadings words,Read read)throws IOException {
  Matcher marks=Pattern.compile("[?\uff1f]+").matcher(s);
  int totalRuns=0;
  while(marks.find())if(++totalRuns>8||marks.end()-marks.start()>8||marks.start()==0||marks.end()>=s.length()
     ||!jp(s.charAt(marks.start()-1))||!jp(s.charAt(marks.end()))||s.charAt(marks.start()-1)=='\u3063'||s.charAt(marks.start()-1)=='\u30c3')return old;
  if(totalRuns<2)return old;marks.reset();
  for(int i=0;i<s.length();i++)if(words.find(s,i,true,"")!=null)return old;
  TreeMap<Integer,Integer> targets=new TreeMap<>();StringBuilder expected=new StringBuilder();int end=0;
  int runs=0;
  while(marks.find()){
   runs++;if(marks.start()<=end)return old;
   String side=aligned(s.substring(end,marks.start()),read);if(side==null||side.isEmpty())return old;
   expected.append(side);targets.put(expected.length(),marks.end()-marks.start());end=marks.end();
  }
  String last=aligned(s.substring(end),read);if(last==null||last.isEmpty())return old;expected.append(last);
  StringBuilder existing=new StringBuilder();int q=0;
  for(String ch:old){if(!RAW.matcher(ch).matches()||ch.getBytes(AquesPronunciation.CP932).length>120)return old;existing.append(kana(ch));for(int i=0;i<ch.length();i++)if(ch.charAt(i)=='\uff1f')q++;}
  if(q<runs||q>targets.values().stream().mapToInt(Integer::intValue).sum()||!existing.toString().equals(expected.toString()))return old;
  List<String> out=new ArrayList<>(old);int at=0,applied=0;
  for(int j=0;j<old.size();j++){
   String ch=old.get(j);StringBuilder next=new StringBuilder();
   for(int i=0;i<ch.length();i++){
    char c=ch.charAt(i);
    if(c!='\uff1f'){next.append(c);at+=kana(String.valueOf(c)).length();continue;}
    int e=i+1;while(e<ch.length()&&ch.charAt(e)=='\uff1f')e++;
    Integer want=targets.get(at);if(want==null||e-i>want||i==0||kana(ch.substring(i-1,i)).isEmpty())return old;
    boolean hasStop=e<ch.length()&&ch.charAt(e)=='\u3002';
    int after=hasStop?e+1:e;
    boolean follows=after<ch.length()?!kana(ch.substring(after,after+1)).isEmpty():j+1<old.size()&&!old.get(j+1).isEmpty()&&!kana(old.get(j+1).substring(0,1)).isEmpty();
    if(!follows)return old;
    next.append("\uff1f".repeat(want)).append('\u3002');applied++;i=after-1;
   }
   String result=next.toString();if(result.getBytes(AquesPronunciation.CP932).length>120)return old;out.set(j,result);
  }
  return applied==runs&&!out.equals(old)?out:old;
 }

 // A single explicitly written question at an existing two-chunk seam can lose its
 // sentence stop when a later literal space prevents the prior narrow repair.
 // Preserve all kana and prior boundaries. The caller retains the original fallback.
 static String restoreSpacedSeam(String s,List<String> old,WordReadings words,Read read,int capacity)throws IOException{
  if(s.length()>256||old.size()!=2||capacity<=120||capacity>200||
     !s.matches("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\u30fcaiueo?\uff1f \u3000]+")||
     TrustedLiteralStop.BROAD_NUM.matcher(s).find())return null;
  int question=-1,spaces=0,roman=0,spaceAt=-1;
  for(int i=0;i<s.length();i++){
   char c=s.charAt(i);
   if(c=='?'||c=='\uff1f'){if(question>=0)return null;question=i;}
   if(c==' '||c=='\u3000'){spaceAt=i;if(++spaces>1||i==0||i==s.length()-1||!jp(s.charAt(i-1))||!jp(s.charAt(i+1)))return null;}
   if(c>='a'&&c<='z'){if(++roman>1||i==0||i==s.length()-1||!jp(s.charAt(i-1))||!jp(s.charAt(i+1)))return null;}
   if(words.find(s,i,true,"")!=null)return null;
  }
  if(spaces!=1||spaceAt<=question||question<=0||question>=s.length()-1||!jp(s.charAt(question-1))||!jp(s.charAt(question+1))||
     s.charAt(question-1)=='\u3063'||s.charAt(question-1)=='\u30c3')return null;
  String a=old.get(0),b=old.get(1);
  if(!RAW.matcher(a).matches()||!RAW.matcher(b).matches()||a.length()<2||b.length()<2||
     !a.endsWith("\uff1f")||a.indexOf('\uff1f')!=a.length()-1||a.indexOf('\u3002')>=0||
     b.indexOf('\uff1f')>=0||!b.endsWith("\u3002")||b.indexOf('\u3002')!=b.length()-1||
     kana(a.substring(a.length()-2,a.length()-1)).isEmpty()||kana(b.substring(0,1)).isEmpty()||
     a.getBytes(AquesPronunciation.CP932).length>120||b.getBytes(AquesPronunciation.CP932).length>120)return null;
  String left=aligned(s.substring(0,question),read),right=aligned(s.substring(question+1),read);
  if(left==null||right==null||!left.equals(kana(a))||!right.equals(kana(b)))return null;
  String result=a+"\u3002"+b;
  int bytes=result.getBytes(AquesPronunciation.CP932).length;
  return bytes>120&&bytes<=capacity?result:null;
 }

 // The already source-aligned two-shard question fix uses a single bounded payload.
 // For a contiguous known nasal-final sahen noun + negative potential, the short
 // contextual reading independently establishes the missing connection.
 static String connectNegativePotential(String source,String payload,com.atilika.kuromoji.ipadic.Tokenizer tz,Read read){
  try{
   int question=source.indexOf('?');if(question<0)question=source.indexOf('\uff1f');
   int seam=payload.indexOf("\uff1f\u3002");
   if(question<0||seam<0||!RAW.matcher(payload).matches())return payload;
   String right=source.substring(question+1),spoken=payload.substring(seam+2);
   List<com.atilika.kuromoji.ipadic.Token> tokens=tz.tokenize(right);
   int hit=-1,nounAt=-1,wordEnd=-1;String nounKana=null;
   for(int i=0;i+2<tokens.size();i++){
    com.atilika.kuromoji.ipadic.Token a=tokens.get(i),b=tokens.get(i+1),c=tokens.get(i+2);
    String surface=a.getSurface(),reading=a.getReading();
    if(!a.isKnown()||!surface.matches("[\\p{IsHan}]{2,4}")||!reading.matches("[\\u30a1-\\u30f6]+\\u30f3")||
       !a.getPartOfSpeechLevel1().equals("\u540d\u8a5e")||!a.getPartOfSpeechLevel2().equals("\u30b5\u5909\u63a5\u7d9a")||
       !b.isKnown()||!b.getSurface().equals("\u3067\u304d")||!b.getReading().equals("\u30c7\u30ad")||!b.getBaseForm().equals("\u3067\u304d\u308b")||
       !b.getPartOfSpeechLevel1().equals("\u52d5\u8a5e")||!b.getPartOfSpeechLevel2().equals("\u81ea\u7acb")||
       !b.getConjugationType().equals("\u4e00\u6bb5")||!b.getConjugationForm().equals("\u672a\u7136\u5f62")||
       !c.isKnown()||!c.getSurface().equals("\u306a\u3044")||!c.getReading().equals("\u30ca\u30a4")||
       !c.getPartOfSpeechLevel1().equals("\u52a9\u52d5\u8a5e")||!c.getBaseForm().equals("\u306a\u3044")||
       a.getPosition()+surface.length()!=b.getPosition()||b.getPosition()+2!=c.getPosition())continue;
    if(hit>=0)return payload;
    hit=i;nounAt=a.getPosition();wordEnd=c.getPosition()+2;nounKana=kana(reading);
   }
   if(hit<0||wordEnd>right.length())return payload;
   String prefix=nounAt==0?"":aligned(right.substring(0,nounAt),read);
   String stem=nounKana+"\u3067\u304d\u306a\u3044",prior=nounKana+"/\u3067\u304d'\u306a\u3044";
   if(prefix==null||!kana(spoken).startsWith(prefix+stem))return payload;
   int pos=spoken.indexOf(prior);if(pos<0||pos!=spoken.lastIndexOf(prior)||!kana(spoken.substring(0,pos)).equals(prefix))return payload;
   List<String> sample=read.read(right.substring(nounAt,wordEnd));
   if(sample.size()!=1||!sample.get(0).equals(nounKana+"+\u3067\u304d'\u306a\u3044\u3002"))return payload;
   int replace=seam+2+pos+nounKana.length();
   String proposal=payload.substring(0,replace)+"+"+payload.substring(replace+1);
   // Whole clause re-reads must independently give this complete proposal.
   // Otherwise the scope is not a single isolated connection; keep the prior plan.
   List<String> l=read.read(source.substring(0,question)),r=read.read(right);
   if(l.size()!=1||r.size()!=1||!l.get(0).endsWith("\u3002")||
      !l.get(0).substring(0,l.get(0).length()-1).equals(proposal.substring(0,seam))||
      !r.get(0).equals(proposal.substring(seam+2)))return payload;
   // A distinct observed negative-te boundary remains immediately before this
   // target in some inputs. Abstain only on the exact aligned token sequence.
   if(hit>=2&&spoken.substring(0,pos).endsWith("\u306a'\u304f+\u3066/")){
    com.atilika.kuromoji.ipadic.Token n=tokens.get(hit-2),t=tokens.get(hit-1);
    if(n.isKnown()&&n.getSurface().equals("\u306a\u304f")&&n.getBaseForm().equals("\u306a\u3044")&&
       n.getPartOfSpeechLevel1().equals("\u52a9\u52d5\u8a5e")&&n.getConjugationType().equals("\u7279\u6b8a\u30fb\u30ca\u30a4")&&
       n.getConjugationForm().equals("\u9023\u7528\u30c6\u63a5\u7d9a")&&t.isKnown()&&t.getSurface().equals("\u3066")&&
       t.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")&&t.getPartOfSpeechLevel2().equals("\u63a5\u7d9a\u52a9\u8a5e")&&
       n.getPosition()+2==t.getPosition()&&t.getPosition()+1==nounAt)return payload;
   }
   return proposal;
  }catch(IOException|RuntimeException invalid){return payload;}
 }

}
