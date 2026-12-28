package jp.nicoreader;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.regex.*;
import com.atilika.kuromoji.ipadic.Token;
import com.atilika.kuromoji.ipadic.Tokenizer;

/** Independent approximation of phrase grouping; local imported pronunciation rules are optional. */
final class ReadingFrontend {
 private final Tokenizer tokenizer=new Tokenizer();
 Tokenizer tokenizer(){return tokenizer;}
 private final WordReadings words;
 private final List<String[]> talk=new ArrayList<>();
 ReadingFrontend(File root,WordReadings words){
  this.words=words;
  for(String name:new String[]{"ReplaceTalk.dic","Default_ReplaceTalk.dic"}){
   File f=new File(root,name);
   if(!f.isFile()||f.length()>1024*1024)continue;
   try{
    for(String line:Files.readAllLines(f.toPath(),StandardCharsets.UTF_8)){
     String[] a=line.replace("\uFEFF","").split("\t",-1);
     if(a.length==4&&a[1].equals("N")&&!a[2].isEmpty()&&a[2].length()<=200&&a[3].length()<=200&&talk.size()<1500)
      talk.add(new String[]{a[2].replace('’','\''),a[3].replace('’','\'')});
    }
    break;
   }catch(IOException e){talk.clear();}
  }
  talk.sort(Comparator.comparingInt((String[] a)->a[0].length()).reversed());
 }
 private static final class Group {
  final List<String> segments=new ArrayList<>();
  void add(String value){if(!value.isEmpty())segments.add(value);}
  void join(String value){if(segments.isEmpty())add(value);else segments.set(segments.size()-1,last()+value);}
  String last(){return segments.isEmpty()?"":segments.get(segments.size()-1);}
  String raw(){return String.join("+",segments);}
 }
 // Fixed CP932 arrows with a stable Windows Japanese reading. Ambiguous equivalence and other arrows are excluded.
 private static boolean literalArrowSource(String s){
  if(s.length()>1024)return false;
  int count=0;
  for(int i=0;i<s.length();i++)if("←↑→↓⇒".indexOf(s.charAt(i))>=0&&++count>64)return false;
  return count>0;
 }
 private static final Pattern REPEATED_ASCII_VOWEL=Pattern.compile("(?i)(?<![A-Za-z0-9_])(?:([aeiou])\\1{2,}|([eiou])\\2)(?![A-Za-z0-9_])");
 List<String> tokens(String s,boolean dictionary,String custom){return tokens(s,dictionary,custom,false);}
 List<String> tokens(String s,boolean dictionary,String custom,boolean enableLiteralLatinToken){
  return tokens(s,dictionary,custom,enableLiteralLatinToken,null);
 }
 // Optional provenance for actual written ASCII/U+3000 spaces, not generated dictionary punctuation.
 List<String> tokens(String s,boolean dictionary,String custom,boolean enableLiteralLatinToken,List<Integer> literalSpaceTokens){
  return tokens(s,dictionary,custom,enableLiteralLatinToken,literalSpaceTokens,false);
 }
 List<String> tokens(String s,boolean dictionary,String custom,boolean enableLiteralLatinToken,List<Integer> literalSpaceTokens,boolean edgeUrgencyTopLevel){
  boolean additionalCounters=enableLiteralLatinToken&&dictionary&&custom.isEmpty();
  String original=s;
  boolean directionRightAllowed=original.codePoints().noneMatch(cp->Character.isDigit(cp)||Character.UnicodeScript.of(cp)==Character.UnicodeScript.LATIN);
  boolean edgeUrgencyAllowed=edgeUrgencyTopLevel&&directionRightAllowed&&original.codePoints().noneMatch(cp->Character.getType(cp)==Character.OTHER_PUNCTUATION||Character.getType(cp)==Character.START_PUNCTUATION||Character.getType(cp)==Character.END_PUNCTUATION||Character.getType(cp)==Character.DASH_PUNCTUATION||Character.getType(cp)==Character.MATH_SYMBOL||Character.isWhitespace(cp));
  boolean ageTenAllowed=original.codePoints().noneMatch(cp->Character.isDigit(cp)||Character.UnicodeScript.of(cp)==Character.UnicodeScript.LATIN||"一二三四五六七八九百千万億兆零〇".indexOf(cp)>=0)&&original.indexOf(0x5341)==original.lastIndexOf(0x5341);
  boolean arrow=enableLiteralLatinToken&&dictionary&&custom.isEmpty()&&literalArrowSource(s);
  List<String> output=new ArrayList<>();
  if(dictionary&&custom.isEmpty()){
   s=s.replaceAll("(?<=\\d),(?=\\d{3}(?:\\D|$))","")
      .replaceAll("(?i)h?ttps?://[A-Za-z0-9+./%&?#$!_'()=:;~-]+","URL省略")
      .replaceAll("(?:＞＞|>>)([0-9]+)[－-]([0-9]+)","$1から$2へのレス。")
      .replaceAll("(?:＞＞|>>)([0-9]+)","$1へのレス。")
      .replaceAll("[￥¥]([0-9]+)","$1円");
  }
  if(dictionary){
   s=expandScales(s);
   s=s.replaceAll("(?i)([^A-Za-z\\s\\u3000])w([!。|\\s\\u3000])","$1、ワラ$2");
   s=s.replaceAll("(?i)w{2,}"," ワラワラ").replaceAll("(?i)([^a-z])w$","$1、ワラ");
   s=s.replaceAll("8{4,}","パチパチパチ");
  }
  boolean spaceProvenance=literalSpaceTokens!=null&&s.equals(original);
  boolean repeatVowels=enableLiteralLatinToken&&dictionary&&custom.isEmpty()&&s.equals(original)&&REPEATED_ASCII_VOWEL.matcher(s).find()&&s.matches(".*[ぁ-ゖァ-ヺ一-龯].*");
  if(repeatVowels){for(int i=0;i<s.length();i++)if(words.find(s,i,true,"")!=null){repeatVowels=false;break;}}
  boolean literalParticle=enableLiteralLatinToken&&dictionary&&custom.isEmpty()&&(s.equals(original)||sameIsolatedParticleSignature(original,s))&&s.length()<=1024;
  boolean isolatedBySlash=enableLiteralLatinToken&&dictionary&&custom.isEmpty()&&s.equals(original)&&slashLatinSource(s);
  boolean isolatedBySpace=enableLiteralLatinToken&&dictionary&&custom.isEmpty()&&s.equals(original)&&spacedLatinSource(s);
  enableLiteralLatinToken=enableLiteralLatinToken&&dictionary&&custom.isEmpty()&&s.equals(original)&&!s.matches(".*[A-Za-z]{2,}.*")&&s.indexOf('/')<0&&s.indexOf('\\')<0&&s.matches(".*[ぁ-ゖァ-ヺ一-龯].*");
  isolatedBySpace=isolatedBySpace&&!enableLiteralLatinToken;
  boolean plainHasRawRule=false;
  StringBuilder plain=new StringBuilder();
  for(int i=0;i<s.length();){
   if(repeatVowels&&!plainHasRawRule&&(i==0||!asciiIdentifier(s.charAt(i-1)))){
    char c=Character.toLowerCase(s.charAt(i));int vowel="aiueo".indexOf(c);
    if(vowel>=0&&s.charAt(i)<128){
     int end=i+1;while(end<s.length()&&s.charAt(end)<128&&Character.toLowerCase(s.charAt(end))==c)end++;
     if((end-i>=3||end-i==2&&vowel!=0)&&(end==s.length()||!asciiIdentifier(s.charAt(end)))){
      append(slashPlain(plain.toString(),isolatedBySlash),output,dictionary,enableLiteralLatinToken,arrow,additionalCounters&&!plainHasRawRule,spaceProvenance&&!plainHasRawRule?literalSpaceTokens:null,ageTenAllowed,directionRightAllowed,edgeUrgencyAllowed);plain.setLength(0);
      output.add(String.valueOf("アイウエオ".charAt(vowel)).repeat(end-i));i=end;continue;
     }
    }
   }
   // A pause-delimited written は/へ is a literal kana name, not a grammatical particle.
   if(literalParticle&&!plainHasRawRule&&(s.charAt(i)=='は'||s.charAt(i)=='へ')&&
      (i==0||particleBoundary(s.charAt(i-1)))&&(i+1==s.length()||particleBoundary(s.charAt(i+1)))&&words.find(s,i,true,"")==null){
    append(slashPlain(plain.toString(),isolatedBySlash),output,dictionary,enableLiteralLatinToken,arrow,additionalCounters&&!plainHasRawRule,spaceProvenance&&!plainHasRawRule?literalSpaceTokens:null,ageTenAllowed,directionRightAllowed,edgeUrgencyAllowed);plain.setLength(0);
    output.add(String.valueOf(s.charAt(i)));i++;continue;
   }
   // A one-letter whitespace token remains independent even if other clauses contain slashes or Latin words.
   if(!plainHasRawRule&&asciiLetter(s.charAt(i))&&words.find(s,i,true,"")==null&&
      (isolatedBySpace&&(i==0||wordSpace(s.charAt(i-1)))&&(i+1==s.length()||wordSpace(s.charAt(i+1)))&&(i>0||i+1<s.length())||
       isolatedBySlash&&(i==0||!asciiIdentifier(s.charAt(i-1)))&&(i+1==s.length()||!asciiIdentifier(s.charAt(i+1))))){
    append(slashPlain(plain.toString(),isolatedBySlash),output,dictionary,enableLiteralLatinToken,arrow,additionalCounters&&!plainHasRawRule,spaceProvenance&&!plainHasRawRule?literalSpaceTokens:null,ageTenAllowed,directionRightAllowed,edgeUrgencyAllowed);plain.setLength(0);
    output.add(LITERAL_LETTER_NAMES[Character.toLowerCase(s.charAt(i))-'a']);i++;continue;
   }
   WordReadings.Rule r=words.find(s,i,dictionary,custom);
   if(r==null){int cp=s.codePointAt(i);plain.appendCodePoint(cp);i+=Character.charCount(cp);continue;}
   if(r.raw){plain.append(r.kana);plainHasRawRule=true;}
   else{append(slashPlain(plain.toString(),isolatedBySlash&&!plainHasRawRule),output,dictionary,enableLiteralLatinToken&&!plainHasRawRule,arrow&&!plainHasRawRule,additionalCounters&&!plainHasRawRule,spaceProvenance&&!plainHasRawRule?literalSpaceTokens:null,ageTenAllowed,directionRightAllowed,edgeUrgencyAllowed);plain.setLength(0);plainHasRawRule=false;output.add(r.kana);}
   i+=r.key.length();
  }
  append(slashPlain(plain.toString(),isolatedBySlash&&!plainHasRawRule),output,dictionary,enableLiteralLatinToken&&!plainHasRawRule,arrow&&!plainHasRawRule,additionalCounters&&!plainHasRawRule,spaceProvenance&&!plainHasRawRule?literalSpaceTokens:null,ageTenAllowed,directionRightAllowed,edgeUrgencyAllowed);
  if(literalSpaceTokens!=null){
   long written=original.chars().filter(c->c==' '||c==0x3000).count();
   if(!spaceProvenance||literalSpaceTokens.size()!=written||written>64)literalSpaceTokens.clear();
  }
  return output;
 }
 private void append(String s,List<String> output,boolean dictionary,boolean enableLiteralLatinToken,boolean arrow,boolean additionalCounters,List<Integer> literalSpaceTokens,boolean ageTenAllowed,boolean directionRightAllowed,boolean edgeUrgencyAllowed){
  if(s.isEmpty())return;
  // ASCII/full-width word spaces are meaningful; do not treat other Unicode art padding as a pause.
  int at=0;
  for(int i=0;i<s.length();i++){
   char c=s.charAt(i);
   if(c==' '||c=='\u3000'){
    if(i>at)group(s.substring(at,i),output,dictionary,enableLiteralLatinToken,arrow,additionalCounters,ageTenAllowed,directionRightAllowed,edgeUrgencyAllowed);
    if(literalSpaceTokens!=null)literalSpaceTokens.add(output.size());
    output.add("、/");
    at=i+1;
   }
  }
  if(at<s.length())group(s.substring(at),output,dictionary,enableLiteralLatinToken,arrow,additionalCounters,ageTenAllowed,directionRightAllowed,edgeUrgencyAllowed);
 }
 private static final Pattern SCALED=Pattern.compile("(?<![A-Za-z0-9_.])([0-9]{1,13})([\u5343\u4e07\u5104\u5146])");
 private static String expandScales(String s){
  Matcher m=SCALED.matcher(s);
  StringBuffer out=new StringBuffer();
  while(m.find()){
   String digits=m.group(1);
   int zeros=new int[]{3,4,8,12}["\u5343\u4e07\u5104\u5146".indexOf(m.group(2).charAt(0))];
   if(digits.length()+zeros<=13&&!digits.matches("0[0-9].*"))
    m.appendReplacement(out,Matcher.quoteReplacement(digits+"0".repeat(zeros)+" "));
  }
  m.appendTail(out);
  return out.toString();
 }
 private static final Map<String,String> COUNTERS=new LinkedHashMap<>();
 static {
  String[][] entries={{"キログラム","きろぐらむ"},{"時間","じかん"},{"キロ","き'ろ"},{"歳","さい"},{"才","さい"},{"円","えん"},{"人","にん"},{"日","にち"},{"分","ふん"},{"回","かい"},{"本","ほん"},{"個","こ"},{"時","じ"},{"つ","つ"},{"年","ねん"}};
  for(String[] e:entries)COUNTERS.put(e[0],e[1]);
 }
 static { COUNTERS.put("階","か'い"); }
 static { COUNTERS.put("台","だい"); }
 static { COUNTERS.put("秒","びょー"); }
 static { COUNTERS.put("度","ど"); }
 static { COUNTERS.put("月","がつ"); }
 static { COUNTERS.put("匹","ひき"); }
 static { COUNTERS.put("km","きろめーとる"); }
 static { COUNTERS.put("%","ぱーせ'んと"); }
 static { COUNTERS.put("kg","きろぐらむ"); }
 static { COUNTERS.put("cm","せんちめーとる"); }
 static { COUNTERS.put("mm","みりめーとる"); }
 static { COUNTERS.put("ml","みりりっとる"); }
 static { COUNTERS.put("mb","めがばいと"); }
 static { COUNTERS.put("gb","ぎがばいと"); }
 static { COUNTERS.put("tb","てらばいと"); }
 static { COUNTERS.put("m","めーとる"); }
 private static final Pattern NUMBER=Pattern.compile("(?<![0-9])([0-9]{1,13}(?:\\.[0-9]{1,8})?)(?![0-9])");
 // Literal slash-separated letter names. Exclude mixed Latin words, digits, URLs and other syntax.
 private static String slashPlain(String s,boolean enabled){
  // A separator-only span must not generate an artificial terminal stop.
  return enabled&&s.matches("[/ 　]+")?s.replace("/",""):s;
 }
 private static boolean slashLatinSource(String s){
  if(s.length()>1024||!s.matches("[ぁ-ゖァ-ヺー一-龯A-Za-z/ 　]+。?")||!s.matches(".*(?:[A-Za-z]/|/[A-Za-z]).*")||s.matches(".*[A-Za-z]{2,}.*")||s.matches(".*(?:[A-Za-z][はへ]|[はへ][A-Za-z]).*"))return false;
  int count=0;for(int i=0;i<s.length();i++)if(asciiLetter(s.charAt(i))&&++count>64)return false;
  return count>0;
 }
 private static boolean spacedLatinSource(String s){
  if(s.length()>1024||s.indexOf('/')<0||s.indexOf('\\')>=0||!s.matches(".*[ぁ-ゖァ-ヺ一-龯].*")||s.matches(".*[A-Za-z]{2,}.*")||s.matches(".*(?:[A-Za-z]/|/[A-Za-z]).*"))return false;
  int count=0;
  for(int i=0;i<s.length();i++)if(asciiLetter(s.charAt(i))&&(i==0||wordSpace(s.charAt(i-1)))&&(i+1==s.length()||wordSpace(s.charAt(i+1)))&&++count>64)return false;
  return count>0;
 }
 // The earlier ASCII/numeric rewrites cannot consume isolated Japanese particles
 // or introduce an isolated は/へ. Re-enable only when every written isolated
 // marker and its immediate literal boundaries survives in the same order.
 private static String isolatedParticleSignature(String s){
  StringBuilder b=new StringBuilder();for(int i=0;i<s.length();i++){
   char c=s.charAt(i),left=i==0?0:s.charAt(i-1),right=i+1==s.length()?0:s.charAt(i+1);
   if((c=='\u306f'||c=='\u3078')&&(i==0||particleBoundary(left))&&(i+1==s.length()||particleBoundary(right)))b.append(left).append(c).append(right);
  }return b.toString();
 }
 private static boolean sameIsolatedParticleSignature(String original,String transformed){
  if(original.length()>1024||transformed.length()>1024)return false;String before=isolatedParticleSignature(original);return !before.isEmpty()&&before.equals(isolatedParticleSignature(transformed));
 }
 private static boolean particleBoundary(char c){return wordSpace(c)||"、。！？!?・「」『』【】（）()[]…‥".indexOf(c)>=0;}
 private static boolean wordSpace(char c){return c==' '||c=='\u3000';}
 private static boolean asciiLetter(char c){return c>='a'&&c<='z'||c>='A'&&c<='Z';}
 private static boolean asciiIdentifier(char c){return asciiLetter(c)||c>='0'&&c<='9'||c=='_';}
 private static boolean counterMatches(String s,int start,int end,String key,String digits){
  if(!s.regionMatches(true,end,key,0,key.length()))return false;
  if(!asciiLetter(key.charAt(0)))return true;
  int stop=end+key.length();
  if(digits.matches("0[0-9].*")||start>0&&asciiIdentifier(s.charAt(start-1)))return false;
  return stop==s.length()||!asciiIdentifier(s.charAt(stop));
 }
 private static final Pattern DURATION_INT=Pattern.compile("[1-9][0-9]{0,12}");
 private boolean isDuration(String s,int start,int end,String digits,String counter){
  if(end>=s.length()||s.charAt(end)!='間'||!DURATION_INT.matcher(digits).matches())return false;
  char unit=s.charAt(end-1);
  if(!(unit=='年'&&counter.equals("ねん")||unit=='日'&&counter.equals("にち")||unit=='分'&&counter.equals("ふん")))return false;
  if(start>0){
   char prior=s.charAt(start-1);
   if(asciiIdentifier(prior)||":/.-+\u2212=第".indexOf(prior)>=0)return false;
   if(start>1&&"年月日時分".indexOf(prior)>=0&&Character.isDigit(s.charAt(start-2)))return false;
  }
  if(end+1<s.length()&&s.charAt(end+1)=='違')return false;
  // Check lexical attachment in the unsplit numeric context (e.g. 間隔 is a different word).
  int stop=Math.min(s.length(),end+24);
  if(stop<s.length()&&Character.isHighSurrogate(s.charAt(stop-1)))stop--;
  for(Token token:tokenizer.tokenize(s.substring(start,stop))){
   if(token.getPosition()==end-1-start)
    return token.isKnown()&&token.getSurface().equals(s.substring(end-1,end+1))&&token.getPartOfSpeechLevel1().equals("名詞");
  }
  return false;
 }
 private void group(String s,List<String> output,boolean dictionary,boolean enableLiteralLatinToken,boolean arrow,boolean additionalCounters,boolean ageTenAllowed,boolean directionRightAllowed,boolean edgeUrgencyAllowed){
  Matcher m=NUMBER.matcher(s);
  final boolean kanjiCountersOnly=!NUMBER.matcher(s).find();
  boolean initialItemCount=false;
  int at=0;
  while(m.find(at)){
   int start=m.start(),end=m.end();
   if(start>at){
    char separator=s.charAt(at);
    // Keep a separator surrounded by numeric material inside the phonetic chain.
    if(dictionary&&start==at+1&&at>0&&s.charAt(at-1)>='0'&&s.charAt(at-1)<='9'&&(separator=='/'||separator==':'))
     output.add(separator==':'?"、/":"/");
    else groupWords(s.substring(at,start),output,dictionary,enableLiteralLatinToken,arrow,additionalCounters,initialItemCount,kanjiCountersOnly,ageTenAllowed,directionRightAllowed,edgeUrgencyAllowed);
   }
   String digits=m.group(1),counter="";
   if(end<s.length()&&digits.length()==1){
    int u="千万億兆".indexOf(s.charAt(end));
    if(u>=0){digits+= "0".repeat(new int[]{3,4,8,12}[u]);end++;}
   }
   for(Map.Entry<String,String> e:COUNTERS.entrySet())if(counterMatches(s,start,end,e.getKey(),digits)){
    counter=e.getValue();end+=e.getKey().length();break;
   }
   // A connected integer followed by a supported counter is one numeric atom.
   if(additionalCounters&&counter.isEmpty()&&digits.equals(m.group(1))&&digits.matches("0|[1-9][0-9]{0,12}")&&end<s.length()){
    char suffix=s.charAt(end);
    if(suffix=='\u66f2'||suffix=='\u4ef6'){counter=suffix=='\u66f2'?"\u304d\u3087\u304f":"\u3051\u3093";end++;}
   }
   initialItemCount=additionalCounters&&(start==0||Character.UnicodeScript.of(s.charAt(start-1))==Character.UnicodeScript.HIRAGANA)&&end==m.end()&&counter.isEmpty()&&digits.equals(m.group(1))&&digits.matches("0|[1-9][0-9]{0,12}")&&end<s.length()&&s.charAt(end)=='\u54c1';
   // Generated only from the fixed, non-executable numeric grammar.
   String form=digits.matches("0[0-9].*")?"NUM":"NUMK";
   boolean duration=dictionary&&end==m.end()+1&&digits.equals(m.group(1))&&isDuration(s,start,end,digits,counter);
   output.add("<"+form+" VAL="+digits+(counter.isEmpty()?"":" COUNTER="+counter)+">"+(duration?"かん":""));
   at=end+(duration?1:0);
   if(at>=s.length())break;
  }
  if(at<s.length())groupWords(s.substring(at),output,dictionary,enableLiteralLatinToken,arrow,additionalCounters,initialItemCount,kanjiCountersOnly,ageTenAllowed,directionRightAllowed,edgeUrgencyAllowed);
 }
 // Verified Windows names for isolated ASCII letters, before the bounded renderer.
 private static final String[] LITERAL_LETTER_NAMES={
  "エ'ー","ビ'ー","シ'ー","ディ'ー","イ'ー","エ'フ","ジ'ー","エ'ッチ","ア'イ","ジェ'ー","ケ'ー","エ'ル","エ'ム","エ'ヌ",
  "オ'ー","ピ'ー","キュ'ー","ア'ール","エ'ス","ティ'ー","ユ'ー","ブ'イ","ダ'ブル","エ'ックス","ワ'イ","ゼ'ット"};
 static String literalRomanLetter(char c){int n=Character.toLowerCase(c)-'a';return n>=0&&n<LITERAL_LETTER_NAMES.length?LITERAL_LETTER_NAMES[n]:null;}
 private static boolean initialRendaku(String compound,String standalone){
  if(compound==null||standalone==null||compound.length()!=standalone.length()||compound.isEmpty()||!compound.substring(1).equals(standalone.substring(1)))return false;
  int at="ガギグゲゴザジズゼゾダヂヅデドバビブベボパピプペポ".indexOf(compound.charAt(0));
  return at>=0&&"カキクケコサシスセソタチツテトハヒフヘホハヒフヘホ".charAt(at)==standalone.charAt(0);
 }
 private static boolean countryWide(String s,int at,List<Token> tokens,int i){
  if(at<0||at+3>s.length()||i<0||i+1>=tokens.size()||!s.regionMatches(at,"\u65e5\u672c\u4e2d",0,3))return false;
  if(at>0&&Character.UnicodeScript.of(s.charAt(at-1))==Character.UnicodeScript.HAN)return false;
  if(at+3<s.length()){
   Character.UnicodeScript script=Character.UnicodeScript.of(s.charAt(at+3));
   if(script==Character.UnicodeScript.HAN){
    if(i+2>=tokens.size()||!tokens.get(i+1).getPartOfSpeechLevel2().equals("\u63a5\u5c3e")||!tokens.get(i+2).isKnown()||tokens.get(i+2).getPosition()!=at+3)return false;
   }else if(script!=Character.UnicodeScript.HIRAGANA&&script!=Character.UnicodeScript.COMMON)return false;
  }
  Token name=tokens.get(i),suffix=tokens.get(i+1);
  return name.isKnown()&&suffix.isKnown()&&name.getPosition()==at&&suffix.getPosition()==at+2&&name.getSurface().equals("\u65e5\u672c")&&suffix.getSurface().equals("\u4e2d")&&
   name.getReading().equals("\u30cb\u30c3\u30dd\u30f3")&&suffix.getReading().equals("\u30c1\u30e5\u30a6")&&suffix.getPartOfSpeechLevel1().equals("\u540d\u8a5e");
 }
 // Permit explicit written pauses, but never a single dot embedded in a host-like word,
 // numbers, paths, URLs, identifiers, or arbitrary punctuation.
 private static boolean explicitRomanPunctuation(String text){
  if(text.length()>128||!text.matches("[A-Za-z.\\u3001]+")||!(text.contains("..")||text.endsWith(".")||text.indexOf('\u3001')>=0))return false;
  for(int i=1;i+1<text.length();i++)if(text.charAt(i)=='.'&&asciiLetter(text.charAt(i-1))&&asciiLetter(text.charAt(i+1)))return false;
  return true;
 }
 private static String ordinaryReadingCompound(String s,Token a,Token b){
  String first=a.getSurface();int at=a.getPosition();
  if(first.length()!=1||!a.isKnown()||b.isKnown()||!b.getSurface().equals("\u8aad")||b.getPosition()!=at+1||at<0||at+2>s.length())return null;
  if(at>0&&Character.UnicodeScript.of(s.charAt(at-1))==Character.UnicodeScript.HAN)return null;
  if(!s.regionMatches(at,first+"\u8aad",0,2))return null;
  String reading=a.getReading();
  if(first.equals("\u65e2")&&"\u30b9\u30f3\u30c7".equals(reading))return "\u30ad\u30c9\u30af";
  if(first.equals("\u901f")&&"\u30cf\u30e4".equals(reading))return "\u30bd\u30af\u30c9\u30af";
  if(first.equals("\u7a4d")&&"\u30bb\u30ad".equals(reading))return "\u30c4\u30f3\u30c9\u30af";
  return null;
 }
 private static boolean mixedRomanJapanese(String text){
  for(int i=0;i<text.length();i++){
   char c=text.charAt(i);if(c>='\u3041'&&c<='\u3096'||c>='\u30a1'&&c<='\u30fa'||c>='\u3400'&&c<='\u9fff')return true;
  }
  return false;
 }
 private static boolean ordinaryNowActionPredicate(List<Token> tokens,int index){
  if(index+2>=tokens.size())return false;
  Token action=tokens.get(index+1),verb=tokens.get(index+2);
  if(!action.isKnown()||!verb.isKnown()||action.getSurface().length()<2||action.getSurface().startsWith("\u4f1a"))return false;
  return (action.getSurface().matches("[\\p{IsHan}]+")||action.getSurface().matches("[\\p{IsHan}\\p{IsHiragana}]+")&&action.getSurface().matches(".*[\\p{IsHan}].*")&&action.getSurface().matches(".*[\\p{IsHiragana}].*"))&&verb.getPosition()==action.getPosition()+action.getSurface().length()&&verb.getPartOfSpeechLevel1().equals("\u52d5\u8a5e")&&verb.getBaseForm().equals("\u3059\u308b");
 }

 // A literal clause-start outside noun is not the suffix ガイ.
 // Require identical independently known particle in both original and clause-only tokenizations.
 private static boolean sameOutsideParticle(Token after,Token isolated,int at){
  String v=after.getSurface();
  return after.isKnown()&&isolated.isKnown()&&after.getPosition()==at+1&&isolated.getPosition()==1&&v.equals(isolated.getSurface())&&
   after.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")&&isolated.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")&&
   after.getPartOfSpeechLevel2().equals(isolated.getPartOfSpeechLevel2())&&Objects.equals(after.getReading(),isolated.getReading())&&
   Set.of("\u3092","\u3067","\u3078","\u304b\u3089","\u306b","\u306e","\u306f","\u304c","\u3082","\u3068").contains(v);
 }

 private static boolean cardinalThreeBoundary(String s,List<Token> tokens,int index,int at){
  if(s.indexOf('/')>=0||s.indexOf('+')>=0||s.indexOf('\'')>=0||s.indexOf(0xff0f)>=0||s.indexOf(0xff0b)>=0||s.indexOf(0xff07)>=0)return false;
  if(at==s.length())return index==tokens.size();
  if(index>=tokens.size())return false;
  Token next=tokens.get(index);
  if(next.getPosition()!=at)return false;
  if("?!\u3001\u3002".indexOf(s.charAt(at))>=0)return true;
  if(!next.isKnown())return false;
  String pos=next.getPartOfSpeechLevel1(),sub=next.getPartOfSpeechLevel2(),v=next.getSurface();
  if(pos.equals("\u52a9\u8a5e")||pos.equals("\u52a9\u52d5\u8a5e"))return true;
  if(!pos.equals("\u540d\u8a5e")||!sub.equals("\u63a5\u5c3e")||!Set.of("\u5186","\u4eba","\u500b","\u672c","\u679a","\u56de","\u70b9","\u4ef6","\u53f0","\u6b69").contains(v))return false;
  int end=at+v.length();
  return end==s.length()||!asciiIdentifier(s.charAt(end))&&Character.UnicodeScript.of(s.codePointAt(end))!=Character.UnicodeScript.HAN;
 }

 private static boolean ageTenBoundary(String s,List<Token> tokens,int index,int at){
  if(s.indexOf('/')>=0||s.indexOf('+')>=0||s.indexOf('\'')>=0||s.indexOf(0xff0f)>=0||s.indexOf(0xff0b)>=0||s.indexOf(0xff07)>=0)return false;
  if(at==s.length())return index==tokens.size();
  if(index>=tokens.size())return false;
  Token next=tokens.get(index);
  if(next.getPosition()!=at)return false;
  if("?!\u3001\u3002".indexOf(s.charAt(at))>=0)return true;
  if(!next.isKnown())return false;
  String pos=next.getPartOfSpeechLevel1();
  return pos.equals("\u52a9\u8a5e")||pos.equals("\u52a9\u52d5\u8a5e");
 }

 private static boolean directionRightBoundary(String s,List<Token> tokens,int index,int at){
  if(s.indexOf('/')>=0||s.indexOf('+')>=0||s.indexOf('\'')>=0||s.indexOf(0xff0f)>=0||s.indexOf(0xff0b)>=0||s.indexOf(0xff07)>=0)return false;
  if(at==s.length())return index==tokens.size();
  if(index>=tokens.size())return false;
  Token next=tokens.get(index);
  if(next.getPosition()!=at)return false;
  if("?!\u3001\u3002".indexOf(s.charAt(at))>=0)return true;
  if(!next.isKnown())return false;
  String pos=next.getPartOfSpeechLevel1();
  return pos.equals("\u52a9\u8a5e")||pos.equals("\u52a9\u52d5\u8a5e");
 }
 private void groupWords(String s,List<String> output,boolean dictionary,boolean enableLiteralLatinToken,boolean arrow,boolean trustedStockReadings,boolean initialItemCount,boolean kanjiCountersOnly,boolean ageTenAllowed,boolean directionRightAllowed,boolean edgeUrgencyAllowed){
  if(s.matches("[あいうえおアイウエオ]{3,}")){output.add(WordReadings.kana(s,false));return;}
  List<Group> groups=new ArrayList<>();
  Group g=null;
  Token prev=null;
  int clauseMarks=0;for(int k=0;k<s.length();k++)if(s.charAt(k)=='?'||s.charAt(k)=='!')clauseMarks++;
  if(trustedStockReadings)s=TrustedStockVariants.normalize(s,tokenizer);
  List<Token> localTokens=tokenizer.tokenize(s);
  for(int localIndex=0;localIndex<localTokens.size();localIndex++){
   Token t=localTokens.get(localIndex);
   String surface=t.getSurface(), pos=t.getPartOfSpeechLevel1(), sub=t.getPartOfSpeechLevel2();
   // Ordinary reading compounds absent from the stock morphological lexicon.
   // Require the exact known first token and the independently unknown single Han suffix.
   // Adjacent verbal nouns after the adverb "now" are not a temporal compound.
   if(trustedStockReadings&&t.isKnown()&&surface.equals("\u4eca")&&t.getReading().equals("\u30b3\u30f3")&&pos.equals("\u63a5\u982d\u8a5e")&&localIndex+1<localTokens.size()){
    Token next=localTokens.get(localIndex+1);int at=t.getPosition();
    if(at>=0&&(at==0||Character.UnicodeScript.of(s.charAt(at-1))!=Character.UnicodeScript.HAN)&&next.getPosition()==at+1&&next.isKnown()&&(next.getSurface().matches("(?:\u914d\u4fe1|\u958b\u59cb|\u4f1a\u8a71|\u98df\u4e8b|\u8aad\u66f8|\u505c\u6b62|\u8aac\u660e|\u5e30\u5b85|\u79fb\u52d5|\u8a2d\u5b9a|\u7d42\u4e86|\u5916\u51fa|\u4f11\u61a9|\u958b\u767a|\u767b\u9332|\u904b\u52d5|\u653e\u9001|\u6f14\u594f|\u516c\u6f14|\u958b\u50ac|\u8b1b\u6f14|\u6388\u696d|\u8a66\u9a13|\u5236\u4f5c|\u4f5c\u696d|\u8cfc\u5165|\u9023\u7d61|\u767a\u8868|\u64ae\u5f71|\u4e0a\u6620|\u51fa\u7248|\u9023\u8f09|\u7dcf\u4f1a|\u8a66\u5408|\u51fa\u5f35|\u9060\u5f81|\u512a\u52dd|\u5de1\u56de|\u8d77\u52d5|\u5229\u7528|\u5352\u696d|\u5165\u5b66|\u5207\u66ff|\u6539\u7d44)")||ordinaryNowActionPredicate(localTokens,localIndex))&&next.getPartOfSpeechLevel1().equals("\u540d\u8a5e")&&next.getPartOfSpeechLevel2().equals("\u30b5\u5909\u63a5\u7d9a")){
     g=new Group();g.add("\u3044\u307e");groups.add(g);prev=null;continue;
    }
   }
    // Ordinary user-confirmed lexical correction is independent of the context model.
    // Imported/custom source rules were consumed by tokens() before reaching this tokenizer.
    TrustedLexicalSupplement.Entry snowRoad=dictionary?TrustedLexicalSupplement.matchSnowRoad(s,localTokens,localIndex):null;
    if(snowRoad!=null){g=new Group();g.add(snowRoad.reading);groups.add(g);localIndex+=snowRoad.tokens.length-1;prev=localTokens.get(localIndex);continue;}
   if(trustedStockReadings){
    TrustedLexicalSupplement.Entry supplemental=TrustedLexicalSupplement.match(s,localTokens,localIndex);
    if(supplemental!=null){
     g=new Group();g.add(supplemental.reading);groups.add(g);localIndex+=supplemental.tokens.length-1;prev=localTokens.get(localIndex);if(!"\u540d\u8a5e".equals(prev.getPartOfSpeechLevel1()))prev=null;continue;
    }
   }





    // Literal edge noun in a grammatical position, not a bare ambiguous kanji.
    if(edgeUrgencyAllowed&&trustedStockReadings&&t.isKnown()&&surface.equals("\u7aef")&&"\u30cf\u30b8".equals(t.getReading())&&pos.equals("\u540d\u8a5e")&&sub.equals("\u4e00\u822c")&&localIndex>0&&localIndex+1<localTokens.size()){
     Token left=localTokens.get(localIndex-1),right=localTokens.get(localIndex+1);int at=t.getPosition(),end=at+1;
     if(at>0&&end<=s.length()&&s.charAt(at)=='\u7aef'&&left.isKnown()&&right.isKnown()&&left.getPosition()+left.getSurface().length()==at&&right.getPosition()==end&&
        left.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")&&right.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")&&
        Set.of("\u306e","\u3092","\u304c").contains(left.getSurface())&&Set.of("\u3078","\u306b","\u3092","\u304b\u3089","\u307e\u3067").contains(right.getSurface())){
      g=new Group();g.add("\u306f\u3057");groups.add(g);prev=t;continue;
     }
    }
    // Adverbial/attributive urgency: stock uses SAKKYUU, but the bare
    // noun and polite copula may remain SOUKYUU. Exact written grammatical suffix only.
    if(edgeUrgencyAllowed&&trustedStockReadings&&t.isKnown()&&surface.equals("\u65e9\u6025")&&"\u30bd\u30a6\u30ad\u30e5\u30a6".equals(t.getReading())&&pos.equals("\u540d\u8a5e")&&sub.equals("\u5f62\u5bb9\u52d5\u8a5e\u8a9e\u5e79")&&localIndex+1<localTokens.size()){
     Token next=localTokens.get(localIndex+1);int at=t.getPosition(),end=at+2;
     if(at>=0&&end<=s.length()&&s.regionMatches(at,surface,0,2)&&next.isKnown()&&next.getPosition()==end&&
        (at==0||Character.UnicodeScript.of(s.codePointBefore(at))!=Character.UnicodeScript.HAN&&!asciiIdentifier(s.charAt(at-1)))&&
        ((next.getSurface().equals("\u306b")||next.getSurface().equals("\u306e"))&&next.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")||
         next.getSurface().equals("\u306a")&&next.getPartOfSpeechLevel1().equals("\u52a9\u52d5\u8a5e"))){
      g=new Group();g.add("\u3055\u3063\u304d\u3085\u3046");groups.add(g);prev=t;continue;
     }
    }
    // Ordinary direction compounds not recognized as a single IPADIC token.
    // Left-hand compounds are already known; other upper/lower suffixes remain unchanged.
    if(directionRightAllowed&&trustedStockReadings&&t.isKnown()&&surface.equals("\u53f3")&&"\u30df\u30ae".equals(t.getReading())&&pos.equals("\u540d\u8a5e")&&sub.equals("\u4e00\u822c")&&localIndex+1<localTokens.size()){
     Token q=localTokens.get(localIndex+1);int at=t.getPosition(),end=at+2;
     if(at>=0&&end<=s.length()&&q.getPosition()==at+1&&q.isKnown()&&q.getPartOfSpeechLevel1().equals("\u540d\u8a5e")&&q.getPartOfSpeechLevel2().equals("\u63a5\u5c3e")&&
       (at==0||Character.UnicodeScript.of(s.codePointBefore(at))!=Character.UnicodeScript.HAN&&!asciiIdentifier(s.charAt(at-1)))&&
       s.regionMatches(at,surface+q.getSurface(),0,2)&&directionRightBoundary(s,localTokens,localIndex+2,end)){
      String joined=null;
      if(q.getSurface().equals("\u4e0a")&&"\u30b8\u30e7\u30a6".equals(q.getReading()))joined="\u307f\u304e\u3046\u3048";
      else if(q.getSurface().equals("\u4e0b")&&"\u30ab".equals(q.getReading()))joined="\u307f\u304e\u3057\u305f";
      if(joined!=null){g=new Group();g.add(joined);groups.add(g);prev=q;localIndex++;continue;}
     }
    }
    // Standalone ten + independently known age counter. Windows consistently
    // geminates this literal ten; twenty is context-dependent, so leave it unchanged.
    if(ageTenAllowed&&output.isEmpty()&&kanjiCountersOnly&&trustedStockReadings&&t.isKnown()&&surface.equals("\u5341")&&"\u30b8\u30e5\u30a6".equals(t.getReading())&&pos.equals("\u540d\u8a5e")&&sub.equals("\u6570")&&localIndex+1<localTokens.size()){
     Token q=localTokens.get(localIndex+1);int at=t.getPosition(),end=at+2;
     if(at>=0&&end<=s.length()&&q.isKnown()&&q.getPosition()==at+1&&q.getPartOfSpeechLevel1().equals("\u540d\u8a5e")&&q.getPartOfSpeechLevel2().equals("\u63a5\u5c3e")&&
        (q.getSurface().equals("\u6b73")||q.getSurface().equals("\u624d"))&&"\u30b5\u30a4".equals(q.getReading())&&s.regionMatches(at,surface+q.getSurface(),0,2)&&
        (at==0||Character.UnicodeScript.of(s.codePointBefore(at))!=Character.UnicodeScript.HAN&&!asciiIdentifier(s.charAt(at-1)))&&
        (at==0||s.charAt(at-1)!='/'&&s.charAt(at-1)!='+'&&s.charAt(at-1)!='\u3000'&&s.charAt(at-1)!=' ')&&
        ageTenBoundary(s,localTokens,localIndex+2,end)){
      g=new Group();g.add("\u3058\u3085\u3063\u3055\u3044");groups.add(g);prev=q;localIndex++;continue;
     }
    }
    // Independent written cardinal three hundred/thousand. Both observed tokens must be
    // known numeric nouns, and following material must prove a standalone quantity.
    // Do not consume longer numbers, proper names, years, or mixed numeric identifiers.
    if(kanjiCountersOnly&&trustedStockReadings&&t.isKnown()&&surface.equals("\u4e09")&&"\u30b5\u30f3".equals(t.getReading())&&pos.equals("\u540d\u8a5e")&&sub.equals("\u6570")&&localIndex+1<localTokens.size()){
     Token q=localTokens.get(localIndex+1);int at=t.getPosition(),end=at+2;
     if(at>=0&&end<=s.length()&&q.isKnown()&&q.getPosition()==at+1&&q.getPartOfSpeechLevel1().equals("\u540d\u8a5e")&&q.getPartOfSpeechLevel2().equals("\u6570")&&
        (at==0||Character.UnicodeScript.of(s.codePointBefore(at))!=Character.UnicodeScript.HAN&&!asciiIdentifier(s.charAt(at-1)))&&
        (at==0||s.charAt(at-1)!='/'&&s.charAt(at-1)!='+'&&s.charAt(at-1)!='\u3000'&&s.charAt(at-1)!=' ')&&
        s.regionMatches(at,surface+q.getSurface(),0,2)&&cardinalThreeBoundary(s,localTokens,localIndex+2,end)){
      String joined=null;
      if(q.getSurface().equals("\u767e")&&"\u30d2\u30e3\u30af".equals(q.getReading()))joined="\u3055\u3093\u3073\u3083\u304f";
      else if(q.getSurface().equals("\u5343")&&"\u30bb\u30f3".equals(q.getReading()))joined="\u3055\u3093\u305c\u3093";
      if(joined!=null){g=new Group();g.add(joined);groups.add(g);prev=q;localIndex++;continue;}
     }
    }
    // Literal two-day counter with a narrowly verified following counter/adverbial particle.
    // Windows is context-dependent for other continuations. Never change longer numerals.
    if(kanjiCountersOnly&&trustedStockReadings&&t.isKnown()&&surface.equals("\u4e8c")&&"\u30cb".equals(t.getReading())&&pos.equals("\u540d\u8a5e")&&sub.equals("\u6570")&&localIndex+2<localTokens.size()){
     Token day=localTokens.get(localIndex+1),next=localTokens.get(localIndex+2);int at=t.getPosition(),end=at+2;
     if(at>=0&&end<=s.length()&&(at==0||Character.UnicodeScript.of(s.codePointBefore(at))!=Character.UnicodeScript.HAN&&!asciiIdentifier(s.charAt(at-1)))&&day.isKnown()&&day.getPosition()==at+1&&day.getSurface().equals("\u65e5")&&"\u30cb\u30c1".equals(day.getReading())&&day.getPartOfSpeechLevel1().equals("\u540d\u8a5e")&&day.getPartOfSpeechLevel2().equals("\u63a5\u5c3e")&&s.regionMatches(at,"\u4e8c\u65e5",0,2)&&next.isKnown()&&next.getPosition()==end){
      String following=next.getSurface();
      boolean after=following.equals("\u5f8c")&&"\u30b4".equals(next.getReading())&&next.getPartOfSpeechLevel1().equals("\u540d\u8a5e")&&next.getPartOfSpeechLevel2().equals("\u63a5\u5c3e");
      boolean approximate=(following.equals("\u3060\u3051")||following.equals("\u307b\u3069")||following.equals("\u304f\u3089\u3044"))&&next.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")&&next.getPartOfSpeechLevel2().equals("\u526f\u52a9\u8a5e");
      if(after||approximate){g=new Group();g.add("\u3075\u3064\u304b");groups.add(g);prev=day;localIndex++;continue;}
     }
    }
    // Concessive "any time" only, not a request for a clock time.
    if(trustedStockReadings&&t.isKnown()&&surface.equals("\u4f55")&&"\u30ca\u30f3".equals(t.getReading())&&pos.equals("\u540d\u8a5e")&&sub.equals("\u6570")&&localIndex+2<localTokens.size()){
     Token hour=localTokens.get(localIndex+1),next=localTokens.get(localIndex+2);int at=t.getPosition();
     if(at>=0&&at+4<=s.length()&&(at==0||Character.UnicodeScript.of(s.codePointBefore(at))!=Character.UnicodeScript.HAN&&!asciiIdentifier(s.charAt(at-1)))&&s.regionMatches(at,"\u4f55\u6642\u3067\u3082",0,4)&&hour.isKnown()&&hour.getPosition()==at+1&&hour.getSurface().equals("\u6642")&&"\u30b8".equals(hour.getReading())&&hour.getPartOfSpeechLevel1().equals("\u540d\u8a5e")&&hour.getPartOfSpeechLevel2().equals("\u63a5\u5c3e")&&next.isKnown()&&next.getPosition()==at+2&&next.getSurface().equals("\u3067\u3082")&&next.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")&&next.getPartOfSpeechLevel2().equals("\u526f\u52a9\u8a5e")){
      g=new Group();g.add("\u3044\u3064");groups.add(g);prev=hour;localIndex++;continue;
     }
    }
   // A literal one + independently verified counter suffix has its normal geminated stem.
   // No longer numeral, identifier, proper compound, Arabic digit group or custom dictionary.
   if(kanjiCountersOnly&&trustedStockReadings&&localIndex+1<localTokens.size()&&t.isKnown()&&surface.equals("\u4e00")&&"\u30a4\u30c1".equals(t.getReading())&&pos.equals("\u540d\u8a5e")&&sub.equals("\u6570")){
    Token q=localTokens.get(localIndex+1);int start=t.getPosition(),end=start+2;
    if(start>=0&&end<=s.length()&&q.getPosition()==start+1&&q.isKnown()&&q.getPartOfSpeechLevel1().equals("\u540d\u8a5e")&&q.getPartOfSpeechLevel2().equals("\u63a5\u5c3e")&&q.getSurface().length()==1&&s.regionMatches(start,surface+q.getSurface(),0,2)&&
      (start==0||Character.UnicodeScript.of(s.codePointBefore(start))!=Character.UnicodeScript.HAN&&!asciiIdentifier(s.charAt(start-1)))&&
      (end==s.length()||Character.UnicodeScript.of(s.codePointAt(end))!=Character.UnicodeScript.HAN&&!asciiIdentifier(s.charAt(end)))){
     String joined=null,unit=q.getSurface(),r=q.getReading();
     if(unit.equals("\u56de")&&"\u30ab\u30a4".equals(r))joined="\u3044\u3063\u304b\u3044";
     else if(unit.equals("\u500b")&&"\u30b3".equals(r))joined="\u3044\u3063\u3053";
     else if(unit.equals("\u676f")&&"\u30cf\u30a4".equals(r))joined="\u3044\u3063\u3071\u3044";
     else if(unit.equals("\u672c")&&"\u30db\u30f3".equals(r))joined="\u3044\u3063\u307d\u3093";
     else if(unit.equals("\u518a")&&"\u30b5\u30c4".equals(r))joined="\u3044\u3063\u3055\u3064";
     if(joined!=null){g=new Group();g.add(joined);groups.add(g);prev=q;localIndex++;continue;}
    }
   }
   if(trustedStockReadings&&localIndex+1<localTokens.size()){
    Token next=localTokens.get(localIndex+1);
    String lexical=TrustedStockCompound.reading(s,t,next);
    if(lexical!=null){g=new Group();g.add(lexical);groups.add(g);prev=TrustedStockCompound.anchor(t,next);localIndex++;continue;}
    String compound=ordinaryReadingCompound(s,t,next);
    if(compound!=null){g=new Group();g.add(compound);groups.add(g);prev=next;localIndex++;continue;}
   }

   if(enableLiteralLatinToken&&surface.length()==1&&asciiLetter(surface.charAt(0))){
    int start=t.getPosition(),end=start+1;
    if(start>=0&&end<=s.length()&&(start==0||!asciiIdentifier(s.charAt(start-1)))&&(end==s.length()||!asciiIdentifier(s.charAt(end)))){
     g=new Group();g.add(LITERAL_LETTER_NAMES[Character.toLowerCase(surface.charAt(0))-'a']);groups.add(g);g=null;prev=null;continue;
    }
   }
   if(trustedStockReadings&&surface.length()>=2&&surface.length()<=18&&asciiLetter(surface.charAt(0))&&(mixedRomanJapanese(s)||explicitRomanPunctuation(s))){
    int start=t.getPosition(),end=start+surface.length();
    if(start>=0&&end<=s.length()&&(start==0||!asciiIdentifier(s.charAt(start-1)))&&(end==s.length()||!asciiIdentifier(s.charAt(end)))){
     String burst=TrustedRomanText.consonantBurst(surface);
     if(burst!=null){g=new Group();g.add(burst);groups.add(g);g=null;prev=null;continue;}
    }
   }
   if(trustedStockReadings&&surface.length()>=2&&surface.length()<=3&&asciiLetter(surface.charAt(0))&&(mixedRomanJapanese(s)||explicitRomanPunctuation(s))){
    int start=t.getPosition(),end=start+surface.length();
    if(start>=0&&end<=s.length()&&(start==0||!asciiIdentifier(s.charAt(start-1)))&&(end==s.length()||!asciiIdentifier(s.charAt(end)))){
     String syllable=TrustedRomanText.mixedSyllable(surface);
     if(syllable!=null){g=new Group();g.add(syllable);groups.add(g);g=null;prev=null;continue;}
    }
   }
   if(trustedStockReadings&&surface.length()>=3&&surface.length()<=11&&asciiLetter(surface.charAt(0))){
    int start=t.getPosition(),end=start+surface.length();
    if(start>=0&&end<=s.length()&&(start==0||!asciiIdentifier(s.charAt(start-1)))&&(end==s.length()||!asciiIdentifier(s.charAt(end)))){
     String closed=TrustedClosedRoman.render(surface);
     if(closed!=null){g=new Group();g.add(closed);groups.add(g);g=null;prev=null;continue;}
    }
   }
   if(trustedStockReadings&&surface.length()>=4&&surface.length()<=18&&asciiLetter(surface.charAt(0))&&(mixedRomanJapanese(s)||explicitRomanPunctuation(s))){
    int start=t.getPosition(),end=start+surface.length();
    if(start>=0&&end<=s.length()&&(start==0||!asciiIdentifier(s.charAt(start-1)))&&(end==s.length()||!asciiIdentifier(s.charAt(end)))){
     String open=TrustedRomanText.openSequence(surface);
     if(open!=null){g=new Group();g.add(open);groups.add(g);g=null;prev=null;continue;}
    }
   }
   if(arrow&&surface.matches("[←↑→↓⇒]+")){
    for(int k=0;k<surface.length();k++){g=new Group();g.add("やじるし");groups.add(g);}
    g=null;prev=null;continue;
   }
   String p=t.getReading();
   // Monetary predicate: the isolated noun 金 is sometimes parsed as KIN or a proper name KIM.
   // Conventional monetary contexts read KANE; mineral/jewelry contexts and any other contexts abstain.
   if(edgeUrgencyAllowed&&trustedStockReadings&&t.isKnown()&&surface.equals("\u91d1")&&pos.equals("\u540d\u8a5e")&&localIndex+2<localTokens.size()&&
      !s.matches(".*(?:\u91d1\u5c5e|\u7d14\u91d1|\u91d1\u7b94|\u91d1\u9271|\u91d1\u584a|\u6307\u8f2a|\u5b9d\u77f3|\u30cd\u30c3\u30af\u30ec\u30b9).*")){
    Token part=localTokens.get(localIndex+1),pred=localTokens.get(localIndex+2);int at=t.getPosition();String particle=part.getSurface(),base=pred.getBaseForm();
    boolean ga=particle.equals("\u304c")&&"\u30ac".equals(part.getReading())&&"\u30ad\u30e0".equals(p)&&sub.equals("\u56fa\u6709\u540d\u8a5e");
    boolean wo=particle.equals("\u3092")&&"\u30f2".equals(part.getReading())&&"\u30ad\u30f3".equals(p)&&sub.equals("\u4e00\u822c");
    String pp=pred.getPartOfSpeechLevel1(),ps=pred.getPartOfSpeechLevel2();
    boolean verb=pp.equals("\u52d5\u8a5e")&&ps.equals("\u81ea\u7acb");
    boolean moneyGa=ga&&(verb&&Set.of("\u3042\u308b","\u8db3\u308a\u308b","\u304b\u304b\u308b").contains(base)||pp.equals("\u5f62\u5bb9\u8a5e")&&ps.equals("\u81ea\u7acb")&&"\u306a\u3044".equals(base)||pp.equals("\u540d\u8a5e")&&ps.equals("\u5f62\u5bb9\u52d5\u8a5e\u8a9e\u5e79")&&"\u5fc5\u8981".equals(base));
    boolean moneyWo=wo&&verb&&Set.of("\u6255\u3046","\u4f7f\u3046","\u8caf\u3081\u308b","\u501f\u308a\u308b","\u8fd4\u3059","\u7a3c\u3050","\u51fa\u3059").contains(base);
    if((moneyGa||moneyWo)&&at>=0&&at+2+pred.getSurface().length()<=s.length()&&s.regionMatches(at,surface+particle+pred.getSurface(),0,2+pred.getSurface().length())&&
       (at==0||Character.UnicodeScript.of(s.codePointBefore(at))!=Character.UnicodeScript.HAN&&!asciiIdentifier(s.charAt(at-1)))&&part.isKnown()&&pred.isKnown()&&part.getPosition()==at+1&&pred.getPosition()==at+2&&part.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")&&part.getPartOfSpeechLevel2().equals("\u683c\u52a9\u8a5e"))p="\u30ab\u30cd";
   }

   if(trustedStockReadings)p=TrustedStockVariants.surname(t,p);
   // ASCII-normalized question/exclamation symbols are clause boundaries, not noun compound prefixes.
   // IPADIC can choose a suffix reading after them (e.g. a voiced kun reading or on reading).
   // Re-tokenize only an immediately following single Han noun, requiring the same surface and general noun POS.
   int afterMark=t.getPosition();
   if(enableLiteralLatinToken&&s.length()<=1024&&clauseMarks<=16&&afterMark>0&&afterMark<s.length()&&
      (s.charAt(afterMark-1)=='?'||s.charAt(afterMark-1)=='!')&&
      surface.length()==1&&Character.UnicodeScript.of(surface.charAt(0))==Character.UnicodeScript.HAN&&
      pos.equals("名詞")&&sub.equals("接尾")){
    List<Token> clause=tokenizer.tokenize(s.substring(afterMark));
    if(!clause.isEmpty()){
     Token first=clause.get(0);
     if(first.isKnown()&&first.getSurface().equals(surface)&&first.getPartOfSpeechLevel1().equals("名詞")&&
        first.getPartOfSpeechLevel2().equals("一般")&&first.getReading()!=null&&!first.getReading().equals("*")&&
        (initialRendaku(p,first.getReading())||
         (trustedStockReadings&&t.isKnown()&&surface.equals("\u5916")&&"\u30ac\u30a4".equals(p)&&"\u30bd\u30c8".equals(first.getReading())&&
          localIndex+1<localTokens.size()&&clause.size()>1&&sameOutsideParticle(localTokens.get(localIndex+1),clause.get(1),afterMark))))p=first.getReading();
    }
   }
   if(p==null||p.equals("*"))p=t.getPronunciation();
   if(p==null||p.equals("*"))p=surface;


   // Stock uses AKU for the progressive state of these specifically verified
   // ordinary apertures. Other nouns, transitive を, and the past/basic forms
   // are context-dependent. Preserve the existing verb token topology.
   if(edgeUrgencyAllowed&&trustedStockReadings&&t.isKnown()&&surface.equals("\u958b\u3044")&&p.equals("\u30d2\u30e9\u30a4")&&pos.equals("\u52d5\u8a5e")&&sub.equals("\u81ea\u7acb")&&t.getBaseForm().equals("\u958b\u304f")&&t.getConjugationForm().equals("\u9023\u7528\u30bf\u63a5\u7d9a")&&localIndex>=2&&localIndex+1<localTokens.size()){
    Token subject=localTokens.get(localIndex-2),particle=localTokens.get(localIndex-1),next=localTokens.get(localIndex+1);
    int at=t.getPosition();String noun=subject.getSurface();
    boolean subjectOk=subject.isKnown()&&subject.getPartOfSpeechLevel1().equals("\u540d\u8a5e")&&subject.getPartOfSpeechLevel2().equals("\u4e00\u822c")&&
      Set.of("\u30c9\u30a2","\u7a93","\u6249","\u6238").contains(noun)&&subject.getPosition()+noun.length()==particle.getPosition();
    boolean ga=particle.isKnown()&&particle.getSurface().equals("\u304c")&&"\u30ac".equals(particle.getReading())&&particle.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")&&particle.getPartOfSpeechLevel2().equals("\u683c\u52a9\u8a5e")&&particle.getPosition()+1==at;
    boolean state=next.isKnown()&&next.getPosition()==at+2&&next.getSurface().equals("\u3066\u308b")&&next.getPartOfSpeechLevel1().equals("\u52d5\u8a5e")&&next.getPartOfSpeechLevel2().equals("\u975e\u81ea\u7acb");
    if(!state&&next.isKnown()&&next.getPosition()==at+2&&next.getSurface().equals("\u3066")&&next.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")&&next.getPartOfSpeechLevel2().equals("\u63a5\u7d9a\u52a9\u8a5e")&&localIndex+2<localTokens.size()){
     Token v=localTokens.get(localIndex+2);state=v.isKnown()&&v.getPosition()==at+3&&v.getPartOfSpeechLevel1().equals("\u52d5\u8a5e")&&v.getPartOfSpeechLevel2().equals("\u975e\u81ea\u7acb")&&v.getBaseForm().equals("\u3044\u308b");
    }
    if(subjectOk&&ga&&state&&s.regionMatches(at,"\u958b\u3044\u3066",0,3))p="\u30a2\u30a4";
   }
   // Stock Windows uses the nasal interrogative stem with these contiguous particles.
   // Preserve the original token/group topology and all imported dictionary priorities.
   if(trustedStockReadings&&t.isKnown()&&surface.equals("\u4f55")&&p.equals("\u30ca\u30cb")&&pos.equals("\u540d\u8a5e")&&sub.equals("\u4ee3\u540d\u8a5e")&&localIndex+1<localTokens.size()){
    int at=t.getPosition();Token q=localTokens.get(localIndex+1);
    if(at>=0&&(at==0||Character.UnicodeScript.of(s.codePointBefore(at))!=Character.UnicodeScript.HAN)&&q.getPosition()==at+1&&q.isKnown()&&q.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")){
     boolean no=q.getSurface().equals("\u306e")&&"\u30ce".equals(q.getReading())&&(q.getPartOfSpeechLevel2().equals("\u683c\u52a9\u8a5e")||q.getPartOfSpeechLevel2().equals("\u9023\u4f53\u5316"));
     boolean demo=q.getSurface().equals("\u3067\u3082")&&"\u30c7\u30e2".equals(q.getReading())&&q.getPartOfSpeechLevel2().equals("\u526f\u52a9\u8a5e");
     if(!demo&&q.getSurface().equals("\u3067")&&"\u30c7".equals(q.getReading())&&q.getPartOfSpeechLevel2().equals("\u683c\u52a9\u8a5e")&&localIndex+2<localTokens.size()){
      Token r=localTokens.get(localIndex+2);demo=r.getPosition()==at+2&&r.isKnown()&&r.getSurface().equals("\u3082")&&"\u30e2".equals(r.getReading())&&r.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")&&r.getPartOfSpeechLevel2().equals("\u4fc2\u52a9\u8a5e");
     }
     if(no&&s.startsWith("\u4f55\u306e",at)||demo&&s.startsWith("\u4f55\u3067\u3082",at))p="\u30ca\u30f3";
    }
   }

   // The stock reference chooses the on-reading of seven with these exact counters.
   // Preserve the original number token topology. Other counters retain their own readings.
   if(kanjiCountersOnly&&trustedStockReadings&&t.isKnown()&&surface.equals("\u4e03")&&p.equals("\u30ca\u30ca")&&pos.equals("\u540d\u8a5e")&&sub.equals("\u6570")&&localIndex+1<localTokens.size()){
    Token q=localTokens.get(localIndex+1);int at=t.getPosition(),end=at+1+q.getSurface().length();String u=q.getSurface(),r=q.getReading();
    if(at>=0&&end<=s.length()&&q.getPosition()==at+1&&q.isKnown()&&q.getPartOfSpeechLevel1().equals("\u540d\u8a5e")&&q.getPartOfSpeechLevel2().equals("\u63a5\u5c3e")&&s.regionMatches(at,surface+u,0,end-at)&&
      (at==0||Character.UnicodeScript.of(s.codePointBefore(at))!=Character.UnicodeScript.HAN&&!asciiIdentifier(s.charAt(at-1)))){
     boolean following=end==s.length()||Character.UnicodeScript.of(s.codePointAt(end))!=Character.UnicodeScript.HAN&&!asciiIdentifier(s.charAt(end));
     if(!following&&u.equals("\u4eba")&&localIndex+2<localTokens.size()){
      Token q2=localTokens.get(localIndex+2);following=q2.isKnown()&&q2.getPosition()==end&&q2.getSurface().equals("\u5206")&&"\u30d6\u30f3".equals(q2.getReading())&&q2.getPartOfSpeechLevel1().equals("\u540d\u8a5e")&&q2.getPartOfSpeechLevel2().equals("\u63a5\u5c3e")&&(end+1==s.length()||Character.UnicodeScript.of(s.codePointAt(end+1))!=Character.UnicodeScript.HAN);
     }
     if(following&&(u.equals("\u65e5")&&"\u30cb\u30c1".equals(r)||u.equals("\u4eba")&&"\u30cb\u30f3".equals(r)||u.equals("\u6642")&&"\u30b8".equals(r)||u.equals("\u6642\u9593")&&"\u30b8\u30ab\u30f3".equals(r)))p="\u30b7\u30c1";
    }
   }
   // Ordinary country-wide expression: require exactly Japan + isolated middle suffix,
   // not a longer proper name such as a region or an institution.
   if(trustedStockReadings&&t.isKnown()&&pos.equals("\u540d\u8a5e")){
    int at=t.getPosition();
    if(surface.equals("\u65e5\u672c")&&p.equals("\u30cb\u30c3\u30dd\u30f3")&&countryWide(s,at,localTokens,localIndex))p="\u30cb\u30db\u30f3";
    else if(surface.equals("\u4e2d")&&p.equals("\u30c1\u30e5\u30a6")&&localIndex>0&&countryWide(s,at-2,localTokens,localIndex-1))p="\u30b8\u30e5\u30a6";
   }
   // A connected integer + independent item suffix retains its on reading, except a copular predicate.
   if(initialItemCount&&t.getPosition()==0&&t.isKnown()&&surface.equals("\u54c1")&&pos.equals("\u540d\u8a5e")&&p.equals("\u30b7\u30ca")&&(localIndex+1>=localTokens.size()||!localTokens.get(localIndex+1).getPartOfSpeechLevel1().equals("\u52a9\u52d5\u8a5e")&&!localTokens.get(localIndex+1).getSurface().equals("\u3067")))p="\u30d2\u30f3";
   String y=WordReadings.kana(p,false);
   // Preserve the existing historical path for every non-isolated-letter token.
    // Keep only the former legitimate literal long mark case. Do not pass ASCII as kana.
    if(!y.isEmpty()&&surface.codePoints().allMatch(cp->cp==0x30fc)&&WordReadings.kana(surface,false).equals(y))y=surface;
   if(y.isEmpty()){
    StringBuilder punctuation=new StringBuilder();
    for(int k=0;k<surface.length();k++){
      char c=surface.charAt(k);
      if("!！:：・()（）「」【】[]".indexOf(c)>=0)punctuation.append('、');
      else if(c=='…')punctuation.append("、、、");
      else if(c=='‥')punctuation.append("、、");
      else {punctuation.setLength(0);break;}
    }
    String mark=punctuation.length()>0?punctuation.toString():AquesPronunciation.punctuation(surface);
    if(!mark.isEmpty()){
     g=new Group();g.add(mark);groups.add(g);g=null;
    }else{
     ArrayList<String> letters=new ArrayList<>();WordReadings.spell(surface,letters);
     for(String letter:letters){g=new Group();g.add(letter);groups.add(g);}g=null;
    }
    prev=null;continue;
   }
   if(pos.equals("助詞")){
    if(surface.equals("は"))y="わ";
    else if(surface.equals("へ"))y="え";
   }else if(surface.equals("こんにちは")||surface.equals("こんばんは"))y=y.substring(0,y.length()-1)+"わ";
   String prevPos=prev==null?"":prev.getPartOfSpeechLevel1();
   boolean katakana=prev!=null&&prev.getSurface().matches("[\\p{IsKatakana}ー]+");
   boolean leadingSmall="ぁぃぅぇぉゃゅょゎーァィゥェォャュョヮ".indexOf(y.charAt(0))>=0;
   boolean attach=g!=null&&(leadingSmall||(g.last().endsWith("っ")||g.last().endsWith("ッ"))||(pos.equals("助動詞")&&!prevPos.equals("感動詞"))||pos.equals("助詞")&&!katakana||sub.equals("接尾")||
     prevPos.equals("接頭詞")||prev!=null&&prev.getPartOfSpeechLevel2().equals("サ変接続")&&pos.equals("動詞")&&t.getBaseForm().equals("する"));
   if(!attach){g=new Group();groups.add(g);}
   boolean joined=leadingSmall||(g.last().endsWith("っ")||g.last().endsWith("ッ"))||g.last().endsWith("ん")&&prevPos.equals("動詞")||
     prevPos.equals("助動詞")&&pos.equals("助動詞")&&("た".equals(surface)||"う".equals(surface))||
    prev!=null&&prevPos.equals("動詞")&&prev.getConjugationForm().contains("連用タ")&&(pos.equals("助動詞")||pos.equals("助詞"))||
    prevPos.equals("動詞")&&pos.equals("助動詞")&&g.last().length()==1&&"た".equals(surface);
   if(joined){g.join(y);}
   else if(pos.equals("動詞")||pos.equals("形容詞")||surface.equals("ござい")){
    // IME tends to group kanji stem and okurigana but not purely kana stems.
    boolean kanji=surface.matches(".*[\\p{IsHan}].*");
    String form=t.getConjugationForm();
    String base=t.getBaseForm();
    boolean godan=t.getConjugationType().startsWith("五段");
    int n=0;
    if((kanji||pos.equals("形容詞")||pos.equals("動詞")||surface.equals("ござい"))&&y.length()>1&&!y.endsWith("っ")){
     if(godan||surface.equals("ござい"))n=1;
     else if(form.equals("基本形")&&(pos.equals("形容詞")||t.getConjugationType().startsWith("一段")))n=1;
     else if(pos.equals("形容詞")){
      if(y.endsWith("かった"))n=3;else if(y.endsWith("く"))n=1;
     }
     if(pos.equals("形容詞")&&y.endsWith("しい"))n=2;
     if(pos.equals("形容詞")&&y.endsWith("しく"))n=2;
    }
    if(pos.equals("形容詞")&&y.endsWith("かっ"))n=2;
    if(!kanji&&pos.equals("形容詞")&&(y.endsWith("いい")||y.length()<=3&&y.endsWith("しい")))n=0;
    if(surface.equals("ください"))n=1;
    // A stem marker must not strand a sokuon away from the following consonant.
    if(n>0&&y.length()>n&&"っッ".indexOf(y.charAt(y.length()-n-1))>=0)n=0;
    if(n>0&&y.length()>n){g.add(y.substring(0,y.length()-n));g.add(y.substring(y.length()-n));}
    else g.add(y);
   }else g.add(y);
   prev=t;
  }
  StringBuilder raw=new StringBuilder("/+");
  for(Group phrase:groups)raw.append(phrase.raw()).append("+/+");
  raw.append("。");
  String v=dictionary?replace(raw.toString()):raw.toString();
  // Internal slash/plus pairs are wrapper marks in the imported dictionary.
  v=v.replace("+/+","/").replace("/+","/").replace("+/","/").replace("++","+");
  v=v.replaceAll("^/+","").replaceAll("/+$","");
  v=v.replaceAll("(^|[+/])([ぁ-ゖ])\\+([ぁ-ゖ])(?=[+/、。？]|$)","$1$2$3");
  v=v.replace("/。","").replace("、/","、").replace("/、","、").replace("/？","？");
  if(v.endsWith("+"))v=v.substring(0,v.length()-1);
  if(!v.isEmpty())output.add(v);
 }
 private String replace(String raw){
  StringBuilder out=new StringBuilder();
  for(int i=0;i<raw.length();){
   String[] found=null;
   for(String[] rule:talk)if(raw.startsWith(rule[0],i)){found=rule;break;}
   if(found==null){out.append(raw.charAt(i++));continue;}
   // The ending plus is also the next word's starting boundary.
   if(found[0].length()>1&&found[0].endsWith("+")&&found[1].endsWith("+")){
    int next=i+found[0].length()-1;
    String[] following=null;
    for(String[] rule:talk)if(raw.startsWith(rule[0],next)){following=rule;break;}
    if(following!=null&&following[0].endsWith("？")){
     out.append(found[1]);i+=found[0].length();
    }else{out.append(found[1],0,found[1].length()-1);i=next;}
   }else{out.append(found[1]);i+=found[0].length();}
  }
  return out.toString();
 }
}

