
package jp.nicoreader;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
/** Narrow regular Japanese roman syllables, separate from dictionaries and ordinary English. */
final class TrustedRomanText {
 private static final String VOWELS="aiueo", KANA="アイウエオ";
 private static final Pattern TOKEN=Pattern.compile("[A-Za-z]+");
 private static final Pattern WHOLE=Pattern.compile("[A-Za-z/ \\u3000]+(?:。)?");
 private TrustedRomanText(){}

 // Two entirely source-aligned repeated-onset syllables joined by one verified
 // separator. Never treat ordinary English, dictionary entries, URL/ID, or partial
 // strings as this construction; keep the pre-existing roman parsers first.
 private static final Pattern ELONGATED_PAIR=Pattern.compile("([a-z]{6,24})(、|[.]{2,8}|[ ]{1,4}/[ ]{1,4}|/|[!?！？])([a-z]{6,24})");
 private static final Pattern REPEATED_ONSET=Pattern.compile("([kstpbgchr])\\1{2,5}([aiueo]{3,18})");
 private static String repeatedOnset(String text){
  Matcher m=REPEATED_ONSET.matcher(text);
  if(!m.matches())return null;
  String tail=m.group(2);
  if(!Pattern.compile("([aiueo])\\1").matcher(tail).find())return null;
  String first=mixedSyllable(m.group(1)+tail.charAt(0));if(first==null)return null;
  StringBuilder out=new StringBuilder("ッ").append(first);
  for(int i=1;i<tail.length();i++)out.append(KANA.charAt(VOWELS.indexOf(tail.charAt(i))));
  return out.toString();
 }
 static boolean eligibleElongatedPair(String source){
  if(source==null||source.length()>64)return false;
  Matcher m=ELONGATED_PAIR.matcher(source);
  return m.matches()&&repeatedOnset(m.group(1))!=null&&repeatedOnset(m.group(3))!=null;
 }
 static String renderElongatedPair(String source,WordReadings words){
  if(!eligibleElongatedPair(source))return null;
  for(int i=0;i<source.length();i++)if(words.find(source,i,true,"")!=null)return null;
  String half=SingleVoice.halfSpeechParts(source);
  if(!half.equals(source))for(int i=0;i<half.length();i++)if(words.find(half,i,true,"")!=null)return null;
  Matcher m=ELONGATED_PAIR.matcher(source);if(!m.matches())return null;
  String left=repeatedOnset(m.group(1)),right=repeatedOnset(m.group(3)),gap=m.group(2);
  if(left==null||right==null)return null;
  String separator;
  if(gap.equals("/"))separator="";
  else if(gap.equals("?")||gap.equals("？"))separator="？。";
  else if(gap.equals("!")||gap.equals("！")||gap.equals("、"))separator="、";
  else if(gap.charAt(0)=='.')separator="、".repeat(gap.length());
  else separator="、".repeat(gap.length()-1);
  String result="/"+left+separator+"/"+right+"。";
  return result.getBytes(AquesPronunciation.CP932).length<=AquesPronunciation.MAX_CHUNK_BYTES?result:null;
 }

 static String render(String original,WordReadings words){
  if(original.length()>256||!WHOLE.matcher(original).matches())return null;
  // Never override an imported Word rule, even if its spelling looks phonetic.
  for(int i=0;i<original.length();i++)if(words.find(original,i,true,"")!=null)return null;
  String text=original.endsWith("。")?original.substring(0,original.length()-1):original;
  Matcher m=TOKEN.matcher(text);StringBuilder out=new StringBuilder();int at=0,count=0;
  while(m.find()){
   String gap=text.substring(at,m.start()), token=m.group().toLowerCase(Locale.ROOT);
   String kana=token(token);
   if(kana==null)kana=elongatedSequence(token);
   if(kana==null&&text.indexOf('/')<0)kana=boundedLoan(token);
   if(kana==null)return null;
   if(gap.isEmpty()){
    if(count!=0)return null;
    out.append('/');
   }else if(gap.matches("/+")){
    out.append('/');
   }else if(gap.matches("[ \\u3000]{1,16}")){
    out.append("、".repeat(gap.length())).append('/');
   }else return null;
   out.append(kana);count++;at=m.end();
  }
  if(count==0||!text.substring(at).matches("/*"))return null;
  out.append("。");String result=out.toString();
  if(result.getBytes(AquesPronunciation.CP932).length>120)return null;
  return result;
 }
 // Source-aligned punctuation runs: full-width and half-width bracket families
 // are literal short rests in the stock converter, not part of an English token.
 // No paired wrappers, identifiers, mixed text, or dictionary overrides.
 private static final String BRACKET_PAUSE="[]{}():\uff3b\uff3d\uff5b\uff5d\uff08\uff09\uff1a\u300c\u300d\u3010\u3011\uff62\uff63";
 private static int symbolType(char c){
  if(BRACKET_PAUSE.indexOf(c)>=0)return 1;
  if("<>/\\|@%_-=\uff1c\uff1e\uff0f\uff5c\uff20\uff05\uff3f\uff0d\uff1d\u00a5\uffe5\uff5e\u301c".indexOf(c)>=0)return 2;
  if(c=='+'||c=='\uff0b')return 3;
  if(c==';'||c=='\uff1b')return 4;
  if(c=='&'||c=='\uff06')return 5;
  return 0;
 }
 static String renderBracketPause(String original,WordReadings words){
  if(original.length()>128||original.length()<5)return null;
  for(int i=0;i<original.length();i++)if(words.find(original,i,true,"")!=null)return null;
  StringBuilder out=new StringBuilder("/");
  int at=0,count=0,separators=0,kind=0;
  while(at<original.length()){
   int start=at;
   while(at<original.length()&&((original.charAt(at)>='a'&&original.charAt(at)<='z')||(original.charAt(at)>='A'&&original.charAt(at)<='Z')))at++;
   if(at==start)return null;
   String word=original.substring(start,at).toLowerCase(Locale.ROOT),kana;
   if(word.length()==1&&VOWELS.indexOf(word.charAt(0))>=0)kana=token(word);
   else kana=mixedSyllable(word);
   if(kana==null)return null;
   out.append(kana);count++;
   if(at==original.length())break;
   start=at;int type=symbolType(original.charAt(at));
   if(type==0||kind!=0&&kind!=type)return null;
   kind=type;while(at<original.length()&&symbolType(original.charAt(at))==type)at++;
   int n=at-start;
   if(n==0||n>16||at==original.length()||count>32)return null;
   if(type==1)out.append("\u3001".repeat(n)).append('/');
   else if(type==2)out.append('/');
   else if(type==3)out.append('/').append("+".repeat(n)).append('/');
   else if(type==4)out.append('/').append(";".repeat(n)).append('/');
   else out.append('/').append("\u30a2\u30f3\u30c9".repeat(n)).append('/');
   separators++;
  }
  if(separators<2)return null;
  out.append('\u3002');String result=out.toString();
  return result.getBytes(AquesPronunciation.CP932).length<=AquesPronunciation.MAX_CHUNK_BYTES?result:null;
 }
 // A whole explicitly punctuated Latin part has a literal pronunciation and pause count.
 // All tokens must be valid; never partially reinterpret a domain, identifier, or URL.
 static String renderPause(String original,WordReadings words){
  if(original.length()>128||!original.matches("[A-Za-z.\\u3001 \\u3000]+\\u3002?"))return null;
  String text=original.endsWith("\u3002")?original.substring(0,original.length()-1):original;
  if(text.isEmpty()||!Character.isLetter(text.charAt(0)))return null;
  // Standalone/repeated w is the historical laughter rule, not a literal letter name.
  if(Pattern.compile("(?i)(?:^|[^A-Za-z])w(?:$|[^A-Za-z])|w{2,}").matcher(text).find())return null;
  int dots=0;for(int i=0;i<text.length();i++)if(text.charAt(i)=='.'){
   dots++;if(i>0&&i+1<text.length()&&Character.isLetter(text.charAt(i-1))&&Character.isLetter(text.charAt(i+1)))return null;
  }
  if(dots<2&&text.indexOf('\u3001')<0)return null;
  for(int i=0;i<text.length();i++)if(words.find(text,i,true,"")!=null)return null;
  Matcher m=TOKEN.matcher(text);StringBuilder out=new StringBuilder();int at=0,count=0;
  while(m.find()){
   String word=m.group(),gap=text.substring(at,m.start()),kana=word.length()==1?ReadingFrontend.literalRomanLetter(word.charAt(0)):mixedSyllable(word);
   if(kana==null)kana=token(word.toLowerCase(Locale.ROOT));
   if(kana==null||gap.length()>24||count>32)return null;
   if(count==0)out.append('/');else out.append("\u3001".repeat(gap.length())).append('/');
   out.append(kana);at=m.end();count++;
  }
  String tail=text.substring(at);if(count==0||tail.length()>24)return null;
  out.append("\u3001".repeat(tail.length())).append('\u3002');String result=out.toString();
  return result.getBytes(AquesPronunciation.CP932).length<=AquesPronunciation.MAX_CHUNK_BYTES?result:null;
 }

 // Strong elongation signal only: complete roman syllables, repeated vowels and
 // a consonant run. Keep the established raw limit; never reinterpret partial text.
 private static String elongatedSequence(String low){
  if(low.length()<5||low.length()>128||!low.matches("[a-z]+")||
    !Pattern.compile("([aiueo])\\1{2,}").matcher(low).find()||
    !Pattern.compile("([kstpbcdghmr])\\1").matcher(low).find())return null;
  StringBuilder b=new StringBuilder();int units=0;
  for(int i=0;i<low.length();){
   char c=low.charAt(i);int n=VOWELS.indexOf(c);
   if(n>=0){b.append(KANA.charAt(n));i++;continue;}
   if(c=='n'&&(i+1==low.length()||VOWELS.indexOf(low.charAt(i+1))<0&&low.charAt(i+1)!='y')){b.append('\u30f3');i++;continue;}
   int j=i+1;while(j<low.length()&&low.charAt(j)==c)j++;
   int start=j-1;String value=null;int used=0;
   for(int sz=Math.min(3,low.length()-start);sz>=2;sz--){
    value=mixedSyllable(low.substring(start,start+sz));if(value!=null){used=sz;break;}
   }
   if(value==null)return null;
   if(j-i>1)b.append('\u30c3');b.append(value);i=start+used;units++;
  }
  return units>=2?b.toString():null;
 }
 // Fully parse a bounded spelling using the existing syllable table with only
 // the separately verified vi and final-r-as-a phonetic fallback.
 private static String boundedLoan(String low){
  if(low.length()<3||low.length()>18||!(low.endsWith("ar")||low.contains("vi")))return null;
  StringBuilder b=new StringBuilder();int i=0;boolean used=false;
  while(i<low.length()){
   if(i==low.length()-1&&low.charAt(i)=='r'&&low.charAt(i-1)=='a'){b.append('\u30a2');used=true;i++;continue;}
   if(low.startsWith("vi",i)){b.append('\u30d3');used=true;i+=2;continue;}
   String syll=null;int n=0;
   for(int z=Math.min(3,low.length()-i);z>=2;z--){syll=mixedSyllable(low.substring(i,i+z));if(syll!=null){n=z;break;}}
   if(syll!=null){b.append(syll);i+=n;continue;}
   int v=VOWELS.indexOf(low.charAt(i));if(v>=0){b.append(KANA.charAt(v));i++;continue;}return null;
  }
  return used?b.toString():null;
 }
 private static String token(String low){
  if(low.isEmpty())return null;
  if(low.length()==1){
   switch(low.charAt(0)){
    case 'a':return "エ'ー"; case 'e':return "イ'ー";case 'i':return "ア'イ";
    case 'o':return "オ'ー";case 'u':return "ユ'ー";case 'n':return "エ'ヌ";
    case 'x':return "エ'ックス";case 'y':return "ワ'イ";case 'z':return "ゼ'ット";
    default:return null;
   }
  }
  int v=VOWELS.indexOf(low.charAt(0));
  if(v>=0&&low.chars().allMatch(ch->ch==low.charAt(0))){
   if(low.equals("aa"))return null;
   return String.valueOf(KANA.charAt(v)).repeat(low.length());
  }
  char tail=low.charAt(low.length()-1);int endV=VOWELS.indexOf(tail);
  if(endV<0){String burst=consonantBurst(low);return burst!=null?burst:openSequence(low);}
  int end=low.length();while(end>1&&low.charAt(end-2)==tail)end--;
  String stem=low.substring(0,end),one=syllable(stem);
  if(one==null)return openSequence(low);
  return one+String.valueOf(KANA.charAt(endV)).repeat(low.length()-end);
 }
 // The historical fallback for an isolated run of r/h without vowels.
 // A repeated consonant run contributes a single small tsu, then a syllable.
 // Limit it to these independently verified consonants, not arbitrary abbreviations.
 static String consonantBurst(String word){
  if(word.length()<2||word.length()>18||!word.matches("[rRhH]+"))return null;
  String low=word.toLowerCase(Locale.ROOT);StringBuilder out=new StringBuilder();
  for(int i=0;i<low.length();){int end=i+1;char c=low.charAt(i);while(end<low.length()&&low.charAt(end)==c)end++;
   if(end-i>=2)out.append('\u30c3');out.append(c=='r'?'\u30a2':'\u30cf');i=end;
  }
  return out.toString();
 }
 // Complete bounded orthographic sequence. Refuse any unparsed consonant or opaque identifier.
 static String openSequence(String word){
  if(word.length()<3||word.length()>18||!word.matches("[A-Za-z]{3,18}"))return null;
  String low=word.toLowerCase(Locale.ROOT);StringBuilder out=new StringBuilder();int units=0,syllableUnits=0;
  for(int i=0;i<low.length();){
   char c=low.charAt(i);String syllable=null;int used=0;
   for(int size=Math.min(3,low.length()-i);size>=2;size--){
    syllable=mixedSyllable(low.substring(i,i+size));if(syllable!=null){used=size;break;}
   }
   if(used>0){out.append(syllable);i+=used;units++;syllableUnits++;continue;}
   int v=VOWELS.indexOf(c);
   if(v>=0){out.append(KANA.charAt(v));i++;units++;continue;}
   if(c=='n'&&(i+1==low.length()||VOWELS.indexOf(low.charAt(i+1))<0&&low.charAt(i+1)!='y')){out.append('\u30f3');i++;units++;continue;}
   if(i>0&&i+2<low.length()&&c==low.charAt(i+1)&&"kstpbcdg".indexOf(c)>=0&&VOWELS.indexOf(low.charAt(i+2))>=0){out.append('\u30c3');i++;units++;continue;}
   return null;
  }
  return syllableUnits>=2&&units<=9?out.toString():null;
 }
 // A regular complete syllable may also occur as an independently tokenized Latin word in Japanese text.
 static String mixedSyllable(String word){
  if(word.length()<2||word.length()>3||!word.matches("[A-Za-z]{2,3}"))return null;
  String low=word.toLowerCase(Locale.ROOT);
  if(low.length()==2){
   int v=VOWELS.indexOf(low.charAt(1));if(v<0)return null;
   if(low.charAt(0)=='d')return new String[]{"ダ","ディ","ドゥ","デ","ド"}[v];
   if(low.charAt(0)=='w')return new String[]{"ワ","ウィ","ウ","ウェ","ヲ"}[v];
  }
  return syllable(low);
 }
 private static String syllable(String s){
  if(s.length()==2){
   int i=VOWELS.indexOf(s.charAt(1));if(i<0)return null;
   String row=null;
   switch(s.charAt(0)){
    case 'k':row="カキクケコ";break;case 's':row="サシスセソ";break;
    case 't':row="タチツテト";break;case 'n':row="ナニヌネノ";break;
    case 'h':row="ハヒフヘホ";break;case 'm':row="マミムメモ";break;
    case 'r':case 'l':row="ラリルレロ";break;
    case 'g':row="ガギグゲゴ";break;case 'z':row="ザジズゼゾ";break;
    case 'b':row="バビブベボ";break;case 'p':row="パピプペポ";break;
    case 'c':row="カシクセコ";break;
    case 'd':return s.equals("di")?"ディ":null;
    case 'f':return new String[]{"ファ","フィ","フ","フェ","フォ"}[i];
    case 'j':return new String[]{"ジャ","ジ","ジュ","ジェ","ジョ"}[i];
    case 'w':return s.equals("wa")?"ワ":s.equals("wo")?"ヲ":null;
    case 'y':return s.equals("ya")?"ヤ":s.equals("yu")?"ユ":s.equals("yo")?"ヨ":null;
    default:return null;
   }
   return String.valueOf(row.charAt(i));
  }
  if(s.length()==3){
   if(s.equals("shi"))return "シ";if(s.equals("chi"))return "チ";if(s.equals("tsu"))return "ツ";
   if(s.equals("thi"))return "ティ";
   int v=VOWELS.indexOf(s.charAt(2));if(v<0)return null;
   String head=s.substring(0,2);
   if(head.equals("ch"))return new String[]{"チャ","チ","チュ","チェ","チョ"}[v];
   if(head.equals("sh"))return new String[]{"シャ","シ","シュ","シェ","ショ"}[v];
   if(head.charAt(1)=='y'&&(v==0||v==2||v==4)){
    int j="kgmnrbp".indexOf(head.charAt(0));
    if(j>=0)return String.valueOf("キギミニリビピ".charAt(j)) + (v==0?"ャ":v==2?"ュ":"ョ");
   }
  }
  return null;
 }
}

