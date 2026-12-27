package jp.nicoreader;
import java.io.IOException;
import java.util.*;
final class TrustedGroupedExclamation {
 interface Read { List<String> read(String source)throws IOException; }
 private static final String K="[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\u30fc]+";
 private static final String RAW="[\u3041-\u3096\u30a1-\u30fa\u30fc/+;'\u3001\u3002\uff1f]+";
 private static boolean isKana(char c){return c>=0x3041&&c<=0x3096||c>=0x30a1&&c<=0x30fa||c==0x30fc;}
 private static String kana(String s){StringBuilder b=new StringBuilder();for(char c:s.toCharArray())if(isKana(c))b.append(c>=0x30a1&&c<=0x30f6?(char)(c-96):c);return b.toString();}
 private static String aligned(String s,Read read)throws IOException{StringBuilder b=new StringBuilder();List<String> list=read.read(s);if(list.isEmpty()||list.size()>4)return null;for(String x:list){if(!x.matches(RAW))return null;b.append(kana(x));}return b.toString();}
 static String restore(String source,List<String> chunks,WordReadings words,Read read,int cap)throws IOException{
  if(source.length()>256||chunks.size()<=PcmJoin.MAX_CHUNKS||chunks.size()>8||cap<=120||cap>200||
   !source.matches(K+"(?:[!\uff01?\uff1f]"+K+"){3,7}[!\uff01]")||TrustedLiteralStop.BROAD_NUM.matcher(source).find())return null;
  for(int i=0;i<source.length();i++)if(words.find(source,i,true,"")!=null)return null;
  String joined=String.join("",chunks);for(String x:chunks)if(!x.matches(RAW)||x.getBytes(AquesPronunciation.CP932).length>120)return null;
  if(!joined.matches(RAW)||WindowsEquivalentSplit.groups(joined).size()!=1||joined.getBytes(AquesPronunciation.CP932).length<=120||joined.getBytes(AquesPronunciation.CP932).length>cap)return null;
  Map<Integer,Character> punct=new HashMap<>();StringBuilder expected=new StringBuilder();int start=0,bang=0,question=0;
  for(int i=0;i<source.length();i++){char p=source.charAt(i);if("!\uff01?\uff1f".indexOf(p)<0)continue;
   String k=aligned(source.substring(start,i),read);if(k==null||k.isEmpty())return null;expected.append(k);
   boolean q=p=='?'||p=='\uff1f';if(i<source.length()-1){if(q)question++;else bang++;}
   punct.put(expected.length(),q?'?':'!');start=i+1;
  }
  if(bang<2||question<1||!expected.toString().equals(kana(joined)))return null;
  int pos=0,seen=0,changed=0;StringBuilder out=new StringBuilder(),gap=new StringBuilder();
  for(int i=0;i<=joined.length();i++){
   if(i<joined.length()&&!isKana(joined.charAt(i))){gap.append(joined.charAt(i));continue;}
   String g=gap.toString();Character p=punct.get(pos);
   if(p!=null){seen++;
    if(p=='?'){if(!g.equals("\uff1f\u3002"))return null;}
    else if(pos==expected.length()){if(!g.equals("\u3001")&&!g.equals("\u3001\u3002"))return null;}
    else if(g.equals("\u3001")){g+="/";changed++;}
    else if(!g.equals("\u3001/"))return null;
   }else if(g.indexOf('\u3001')>=0||g.indexOf('\u3002')>=0||g.indexOf('\uff1f')>=0)return null;
   out.append(g);gap.setLength(0);if(i<joined.length()){out.append(joined.charAt(i));pos++;}
  }
  if(seen!=punct.size()||changed==0)return null;
  String result=out.toString();return result.getBytes(AquesPronunciation.CP932).length+changed<=cap&&WindowsEquivalentSplit.groups(result).size()==1?result:null;
 }
 private TrustedGroupedExclamation(){}
}