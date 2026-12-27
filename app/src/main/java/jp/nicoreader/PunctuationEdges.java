package jp.nicoreader;
import java.util.*;
final class PunctuationEdges {
 private static String mark(char c){
  switch(c){
   case ' ':case '\u3000':case '、':case '!':case '！':case ':':case '：':case '・':
   case '(':case ')':case '（':case '）':case '「':case '」':case '【':case '】':case '[':case ']':
    return "、";
   case '…':return "、、、";
   case '‥':return "、、";
   case '。':return "。";
   case '?':case '？':return "？";
   default:return "";
  }
 }
 private static boolean end(char c){return "、。？,/+".indexOf(c)>=0;}
 private static boolean japaneseLetter(char c){
  Character.UnicodeScript sc=Character.UnicodeScript.of(c);
  return Character.isLetter(c)&&(sc==Character.UnicodeScript.HAN||sc==Character.UnicodeScript.HIRAGANA||sc==Character.UnicodeScript.KATAKANA);
 }
 static List<String> apply(String text,List<String> result){
  if(result.isEmpty()||text.isEmpty())return result;
  // A standalone question mark between Japanese letters gets an interior stop.
  int qmark=text.indexOf('?');
  if(qmark>0&&qmark<text.length()-1&&text.indexOf('?',qmark+1)<0&&result.size()==1
      &&japaneseLetter(text.charAt(qmark-1))&&japaneseLetter(text.charAt(qmark+1))){
   String body=result.get(0);int m=body.indexOf('？');
   if(m>0&&m<body.length()-1&&body.indexOf('？',m+1)<0&&body.indexOf('<')<0
       &&japaneseLetter(body.charAt(m-1))&&japaneseLetter(body.charAt(m+1))
       &&body.getBytes(AquesPronunciation.CP932).length+2<=AquesPronunciation.MAX_CHUNK_BYTES)
    result=Collections.singletonList(body.substring(0,m+1)+"。"+body.substring(m+1));
  }
  int a=0,b=text.length();
  StringBuilder prefix=new StringBuilder(),suffix=new StringBuilder();
  while(a<text.length()){String m=mark(text.charAt(a));if(m.isEmpty())break;if(prefix.length()<16)prefix.append(m);a++;}
  while(b>a){String m=mark(text.charAt(b-1));if(m.isEmpty())break;if(suffix.length()<16)suffix.insert(0,m);b--;}
  // Windows stock WW substitution inserts a space before the laughter token.
  // Only preserve the implied pause when the stock substitution actually ran.
  String first=result.get(0);
  if(a+1<b&&text.regionMatches(true,a,"ww",0,2)
      &&(first.startsWith("わらわら")||first.startsWith("ワラワラ")))prefix.append("、/");
  if(a==b||prefix.length()==0&&suffix.length()==0)return result;
  ArrayList<String> out=new ArrayList<>(result);
  if(prefix.length()>0){
   String s=out.get(0);
   if(!s.contains("<")&&s.getBytes(AquesPronunciation.CP932).length+prefix.length()*2<=AquesPronunciation.MAX_CHUNK_BYTES)
    out.set(0,prefix+s);
  }
  if(suffix.length()>0){
   int i=out.size()-1;String s=out.get(i);int j=s.length();
   while(j>0&&end(s.charAt(j-1)))j--;
   if(j>0&&!s.contains("<")){
    String changed=s.substring(0,j)+suffix;
    if(changed.getBytes(AquesPronunciation.CP932).length<=AquesPronunciation.MAX_CHUNK_BYTES)out.set(i,changed);
   }
  }
  return out;
 }
}

