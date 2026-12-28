package jp.nicoreader;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

final class WordReadings {
 static final int MAX_CUSTOM_CHARS=4096;
 private static final int MAX_RULES=1500;
 static final class Rule {
  final String key, kana;
  final boolean english,raw,stockKatakana;
  Rule(String key,String kana,boolean english){this(key,kana,english,false);}
  Rule(String key,String kana,boolean english,boolean raw){this(key,kana,english,raw,false);}
  Rule(String key,String kana,boolean english,boolean raw,boolean stockKatakana){this.key=key;this.kana=kana;this.english=english;this.raw=raw;this.stockKatakana=stockKatakana;}
 }
 private final List<Rule> base;
 private String cachedCustom="";
 private List<Rule> custom=Collections.emptyList();
 WordReadings(File root) {
  ArrayList<Rule> all=new ArrayList<>();
  if(root!=null)for(String name:new String[]{"ReplaceWord.dic","Default_ReplaceWord.dic"}){
   File f=new File(root,name);
   if(!f.isFile()||f.length()>1024*1024)continue;
   try(BufferedReader reader=Files.newBufferedReader(f.toPath(),StandardCharsets.UTF_8)){
    String line;
    while(all.size()<MAX_RULES&&(line=reader.readLine())!=null){
     String[] v=line.replace("\uFEFF","").split("\\t",-1);
     if(v.length!=4||(!v[1].equals("N")&&!v[1].equals("E")))continue;
     Rule r=baseRule(v[2],v[3],v[1].equals("E"));if(r!=null)all.add(r);
    }
    break;
   }catch(IOException invalid){all.clear();}
  }
  sort(all);base=Collections.unmodifiableList(all);
 }
 static String kana(String s,boolean accent) {
  return AquesPronunciation.kana(s,accent);
 }
 private static Rule baseRule(String key,String value,boolean english){
  Rule direct=rule(key,value,english);
  if(direct!=null){
   // Preserve the original dictionary script before kana() folds the reading.
   // This is provenance only, never an additional substitution or custom rule.
   String stock=SingleVoice.half(value);
   if(english&&stock.matches("[\\u30a1-\\u30f6\\u30fc/+';]+"))return new Rule(direct.key,direct.kana,direct.english,direct.raw,true);
   return direct;
  }
  key=SingleVoice.half(key);value=SingleVoice.halfSpeech(value);
  if(key.isBlank()||key.length()>120||value.length()>120)return null;
  // Imported text substitutions are inert text; never reparse as commands.
  if(value.isEmpty()||value.matches("[\\p{L}\\p{N}ぁ-ゖァ-ヺー 、。？/+';\\u3000]+"))return new Rule(key,value,english,true);
  return null;
 }
 private static Rule rule(String key,String value,boolean english) {
  key=SingleVoice.half(key);value=SingleVoice.half(value);
  if(key.isBlank()||key.length()>120||value.length()>120)return null;
  String y=kana(value,true);
  if(kana(value,false).isEmpty()||y.length()!=value.length())return null;
  return new Rule(key,y,english);
 }
 static List<Rule> parseCustom(String s) {
  if(s.length()>MAX_CUSTOM_CHARS)throw new IllegalArgumentException("辞書が長すぎます。");
  ArrayList<Rule> list=new ArrayList<>();int row=0;
  for(String line:s.split("\\R",-1)) {
   row++;if(line.isBlank())continue;
   String[] fields=line.strip().split("[=＝]",2);
   Rule r=fields.length!=2?null:rule(fields[0],fields[1],englishKey(fields[0]));
   if(r==null)throw new IllegalArgumentException(row+"行目は「単語=読み（かな）」で入力してください。");
   list.add(r);
  }
  sort(list);return list;
 }
 private static void sort(List<Rule> rules){rules.sort(Comparator.comparingInt((Rule r)->r.key.length()).reversed());}
 Rule find(String s,int pos,boolean includeBase,String customText){
  if(!customText.equals(cachedCustom)){custom=parseCustom(customText);cachedCustom=customText;}
  Rule x=find(custom,s,pos,false);if(x!=null||!includeBase)return x;
  x=find(base,s,pos,true);return x!=null?x:TrustedEnglishLoans.find(s,pos);
 }
 private static Rule find(List<Rule> list,String s,int i,boolean stock) {
  for(Rule r:list){
   int end=i+r.key.length();
   if(end>s.length()||!s.regionMatches(true,i,r.key,0,r.key.length()))continue;
   if(r.english&&((i>0&&englishBoundary(s.charAt(i-1),stock))||(end<s.length()&&englishBoundary(s.charAt(end),stock))))continue;
   return r;
  }
  return null;
 }
 private static boolean englishBoundary(char c,boolean stock){
  return stock ? c>='a'&&c<='z'||c>='A'&&c<='Z' : ascii(c);
 }
 private static boolean englishKey(String s){s=SingleVoice.half(s);return !s.isEmpty()&&ascii(s.charAt(0));}
 private static boolean ascii(char c){return c>='a'&&c<='z'||c>='A'&&c<='Z'||c>='0'&&c<='9'||c=='_';}
 private static final String[] LETTERS="えー びー しー でぃー いー えふ じー えいち あい じぇー けー える えむ えぬ おー ぴー きゅー あーる えす てぃー ゆー ぶい だぶりゅー えっくす わい ぜっと".split(" ");
 private static final String[] DIGITS="ぜろ いち に さん よん ご ろく なな はち きゅう".split(" ");
 static void spell(String s,List<String> out){
  for(int i=0;i<s.length();i++){
   char c=Character.toLowerCase(s.charAt(i));
   if(c>='a'&&c<='z')out.add(LETTERS[c-'a']);
   else if(c>='0'&&c<='9')out.add(DIGITS[c-'0']);
  }
 }
}
