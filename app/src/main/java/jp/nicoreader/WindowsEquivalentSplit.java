package jp.nicoreader;
import java.util.*;import java.io.IOException;
/** Split a phonetic source part like the original converter. Tags are already separate parts.
 * Logical character limits are not the native execution byte limits. */
final class WindowsEquivalentSplit {
 private static final String SOFT=",/?\u3001\u3002\uff1f";
 private static final String SMALL="\u3041\u3043\u3045\u3047\u3049\u3083\u3085\u3087\u30a1\u30a3\u30a5\u30a7\u30a9\u30e3\u30e5\u30e7";
 static List<String> groups(String symbols)throws IOException{
  if(symbols.length()==0||symbols.length()>8192)throw new IOException("logical plan length");
  List<String> out=new ArrayList<>();int from=0;
  for(int i=0;i<symbols.length();i++){
   char ch=symbols.charAt(i);int n=i+1-from;
   if(n>200&&SMALL.indexOf(ch)<0||n>150&&SOFT.indexOf(ch)>=0){
    out.add(symbols.substring(from,i+1));from=i+1;
   }
  }
  if(from<symbols.length())out.add(symbols.substring(from));
  if(out.size()>64)throw new IOException("source group budget");return out;
 }
 private static int bytes(String s){return s.getBytes(AquesPronunciation.CP932).length;}
 static List<String> nativeShards(String symbols)throws IOException{
  return nativeShards(symbols,false);
 }
 static List<String> nativeShards(String symbols,boolean preserveSpaces)throws IOException{
  if(symbols.indexOf('<')>=0||symbols.indexOf('>')>=0)throw new IOException("numeric atom");
  List<String> out=new ArrayList<>();int from=0;
  while(from<symbols.length()){
   if(bytes(symbols.substring(from))<=120){out.add(symbols.substring(from));break;}
   int fit=-1,soft=-1;
   for(int i=from+1;i<symbols.length();i++){
    if(bytes(symbols.substring(from,i))>120)break;
    char prev=symbols.charAt(i-1),next=symbols.charAt(i);
    // Numeric atoms and non-kana syntax are never bisected.
    if(SOFT.indexOf(prev)>=0&&(!preserveSpaces||i-from<2||prev!='/'||symbols.charAt(i-2)!='、')&&AquesPronunciation.isKana(next)&&SMALL.indexOf(next)<0&&next!='\u3063'&&next!='\u30c3'&&next!='\u30fc')soft=i;
    if(AquesPronunciation.isKana(prev)&&AquesPronunciation.isKana(next)&&SMALL.indexOf(next)<0&&next!='\u3063'&&next!='\u30c3'&&next!='\u30fc'&&prev!='\u3063'&&prev!='\u30c3')fit=i;
   }
   int end=soft>from?soft:fit;if(end<=from)throw new IOException("no safe native seam");
   out.add(symbols.substring(from,end));from=end;if(out.size()>=16)throw new IOException("native shard budget");
  }
  if(out.isEmpty())throw new IOException("no native shard");return out;
 }
 private WindowsEquivalentSplit(){}
}
