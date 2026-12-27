package jp.nicoreader;

import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Collections;

/** Produces the kana-only AquesTalk1 alphabet supported by the imported Windows voices. */
final class AquesPronunciation {
 static final Charset CP932=Charset.forName("windows-31j");
 static final int MAX_CHUNK_BYTES=120;
 private static final String SINGLE="あいうえおかきくけこさしすせそたちつてとなにぬねのはひふへほまみむめもやゆよらりるれろわをんがぎぐげござじずぜぞだでどばびぶべぼぱぴぷぺぽ";
 private static final String SMALL="ぁぃぅぇぉゃゅょゎ";
 private static final String LARGE="あいうえおやゆよわ";
 private static final Set<String> PAIRS=set(
  ("いぇ きゃ しゃ ちゃ にゃ ひゃ みゃ りゃ ぎゃ じゃ つぁ ふぁ びゃ ぴゃ すぃ とぅ "+
   "きゅ しゅ ちゅ にゅ ひゅ みゅ りゅ ぎゅ じゅ うぃ つぃ ふぃ びゅ ぴゅ てぃ どぅ "+
   "きぇ しぇ ちぇ にぇ ひぇ みぇ りぇ ぎぇ じぇ うぇ つぇ ふぇ びぇ ぴぇ ずぃ でゅ "+
   "きょ しょ ちょ にょ ひょ みょ りょ ぎょ じょ うぉ つぉ ふぉ びょ ぴょ でぃ てゅ").split(" "));
 private static final Set<String> DEVOICE=set(
  "き","く","すぃ","す","てぃ","とぅ","ひ","ふ","ぴ","ぷ","し","しゅ","ち","ちゅ","つぃ","つ","ふぃ");
 private static final Set<String> BLOCK_AFTER_DEVOICE=set(
  "あ","い","う","え","お","ん","や","ゆ","いぇ","よ","わ","を","だ","で","ど","ば","び","ぶ","べ","ぼ",
  "うぃ","うぇ","うぉ","びゃ","びゅ","びぇ","びょ","でぃ","どぅ","でゅ","が","ぎ","ぐ","げ","ご",
  "ぎゃ","ぎゅ","ぎぇ","ぎょ");
 private static final java.util.regex.Pattern NUMBER=java.util.regex.Pattern.compile("<NUMK? VAL=[0-9]{1,13}(?:\\.[0-9]{1,8})?(?: COUNTER=(?:さい|えん|にん|にち|ふん|かい|じかん|き'ろ|きろぐらむ|ほん|こ|じ|つ|ねん|か'い|だい|びょー|ど|がつ|ひき|きろめーとる|ぱーせ'んと|せんちめーとる|みりめーとる|みりりっとる|めがばいと|ぎがばいと|てらばいと|めーとる|\u304d\u3087\u304f|\u3051\u3093))?>");
 private AquesPronunciation(){}
 private static Set<String> set(String... values){return Collections.unmodifiableSet(new HashSet<>(Arrays.asList(values)));}
 static boolean delimiter(char c){return "/+;、,。？".indexOf(c)>=0;}
 private static char separator(char c){
  switch(c){
   case '?': case '？': return '？';
   case '。': case '！': case '!': case '\r': case '\n': return '。';
   case '、': case '，': case '…': return '、';
   case ',': return ',';
   default:return 0;
  }
 }
 static String punctuation(String s){
  char best=0;
  for(int i=0;i<s.length();i++){char ch=separator(s.charAt(i));if(rank(ch)>=rank(best)&&ch!=0)best=ch;}
  return best==0?"":String.valueOf(best);
 }
 private static int rank(char c){
  switch(c){case '？':return 5;case '。':return 4;case '、':return 3;case ',':return 2;case 0:return 0;default:return 1;}
 }
 static boolean isKana(char c){return c=='ー'||(c>='ぁ'&&c<='ゔ')||(c>='ァ'&&c<='ヺ');}
 static char folded(char c){
  if(c>='ァ'&&c<='ヴ')c-=96;
  switch(c){
   case 'ぢ': return 'じ'; case 'づ': return 'ず'; case 'ゐ': return 'い'; case 'ゑ': return 'え';
   case 'ヵ': return 'か'; case 'ヶ': return 'け';
   case 'ヷ': return 'ば'; case 'ヸ': return 'び'; case 'ヹ': return 'べ'; case 'ヺ': return 'ぼ';
   default:return c;
  }
 }
 // Rule entries are allowed to contain phonetic punctuation, including an optional devoicing marker.
 // Never interpret comment text as raw AquesTalk XML-like tags.
 static String kana(String s,boolean dictionary){
  StringBuilder out=new StringBuilder();
  for(int i=0;i<s.length();i++){
   char c=s.charAt(i);
   if(isKana(c))out.append(folded(c));
   else if(dictionary&&(delimiter(c)||c=='\''||c=='_'))out.append(c);
   else if(dictionary&&separator(c)!=0)out.append(separator(c));
  }
  return out.toString();
 }
 private static final class Unit {
  String mora, suffix="";
  boolean sokuon,devoice;
  Unit(String mora,boolean sokuon,boolean devoice){this.mora=mora;this.sokuon=sokuon;this.devoice=devoice;}
  String render(String next){
   String sound=mora;
   if(devoice&&DEVOICE.contains(mora)&&suffix.indexOf("ー")<0&&next!=null&&!BLOCK_AFTER_DEVOICE.contains(next)){
    StringBuilder k=new StringBuilder("_");for(int j=0;j<mora.length();j++)k.append((char)(mora.charAt(j)+96));
    sound=k.toString();
   }
   return (sokuon?"っ":"")+sound+suffix;
  }
 }
 private static boolean consonant(String mora){
  return "かきくけこがぎぐげごさしすせそざじずぜぞたちつてとだでどはひふへほばびぶべぼぱぴぷぺぽ".indexOf(mora.charAt(0))>=0;
 }
 private static List<Unit> parse(String s,int longLimit,boolean allowNasal){
  ArrayList<Unit> units=new ArrayList<>();
  boolean small=false,accent=false,devoice=false;
  for(int i=0;i<s.length();i++){
   char c=folded(s.charAt(i));
   Unit prev=units.isEmpty()?null:units.get(units.size()-1);
   if(c=='っ'){small=true;devoice=false;continue;}
   if(c=='ー'){
    // A prolonged vowel must refer to a preceding mora in the same phrase.
    if(prev!=null&&(allowNasal||!prev.mora.equals("ん"))&&prev.suffix.length()<longLimit)prev.suffix+="ー";
    devoice=false;small=false;continue;
   }
   if(c=='\''){
    if(!accent&&prev!=null&&!small){prev.suffix+="'";accent=true;}
    continue;
   }
   if(c=='_'){devoice=true;continue;}
   int little=SMALL.indexOf(c);
   if(little>=0)c=LARGE.charAt(little);
   String mora=String.valueOf(c);
   if(c=='ゔ'){
    char next=i+1<s.length()?folded(s.charAt(i+1)):0;
    int k="ぁぃぇぉ".indexOf(next);
    if(k>=0){mora=String.valueOf("ばびべぼ".charAt(k));i++;}
    else if(next=='ぅ'){mora="ぶ";i++;}
    else mora="ぶ";
   }else if(SINGLE.indexOf(c)>=0){
    int j=i+1;
    // An accent written between the two characters of one mora must move after it.
    while(j<s.length()&&s.charAt(j)=='\'')j++;
    if(j<s.length()){
     String candidate=mora+folded(s.charAt(j));
     if(PAIRS.contains(candidate)){
      Unit u=new Unit(candidate,small&&(prev==null||consonant(candidate)),devoice);
      if(j>i+1&&!accent){u.suffix="'";accent=true;}
      units.add(u);
      i=j;small=false;devoice=false;continue;
     }
    }
   }else continue;
   units.add(new Unit(mora,small&&(prev==null||consonant(mora)),devoice));
   small=false;devoice=false;
  }
  return units;
 }
 private static int endKana(StringBuilder s){
  int i=s.length()-1;while(i>=0&&s.charAt(i)=='\'')i--;return i;
 }
 private static boolean join(StringBuilder prev,String token){
  if(prev.length()==0||token.isEmpty())return false;
  int end=endKana(prev);
  if(end<0)return false;
  return prev.charAt(end)=='っ'||token.charAt(0)=='っ'||SMALL.indexOf(token.charAt(0))>=0||token.charAt(0)=='ー';
 }
 private static final class Phrase {
  final List<Unit> units;
  char end;
  int repeats=1;
  boolean afterPauseSlash=false;
  Phrase(List<Unit> units,char end){this.units=units;this.end=end;}
 }
 private static void finish(List<Phrase> list,StringBuilder pending,char separator,int longLimit,boolean allowNasal){
  List<Unit> units=parse(pending.toString(),longLimit,allowNasal);pending.setLength(0);
  if(!units.isEmpty())list.add(new Phrase(units,separator));
  else if(!list.isEmpty()){
   Phrase last=list.get(list.size()-1);
   if(separator=='、'&&last.end=='、')last.repeats=Math.min(16,last.repeats+1);
   else if(separator=='/'&&last.end=='、')last.afterPauseSlash=true;
   else if(rank(separator)>rank(last.end)){last.end=separator;last.repeats=1;last.afterPauseSlash=false;}
  }
 }
 // Only the generated, exact duration atom may attach phonetics to a numeric tag.
 private static final java.util.regex.Pattern DURATION=java.util.regex.Pattern.compile("<NUMK VAL=[1-9][0-9]{0,12} COUNTER=(?:ねん|にち|ふん)>かん");
 static List<String> render(List<String> tokens){return render(tokens,7,false);}
 // Only the source-alignment guard calls the expanded renderer; legacy and custom paths keep seven.
 static List<String> renderLongMarks(List<String> tokens){return render(tokens,25,false);}
 static List<String> renderNasalLongMarks(List<String> tokens){return render(tokens,25,true);}
 // Text-only expanded source probe; the existing native chunk cap is unchanged.
 static List<String> renderBoundedLongRun(List<String> tokens){return render(tokens,57,true);}
 private static List<String> render(List<String> tokens,int longLimit,boolean allowNasal){
  return render(tokens,longLimit,allowNasal,0);
 }
 static String renderMultiLongCandidate(List<String> tokens){
  List<String> result=render(tokens,25,false,200);return result.size()==1?result.get(0):null;
 }
 static String renderContinuousCandidate(List<String> tokens,int capacity){
  if(capacity<=MAX_CHUNK_BYTES||capacity>8192)return null;
  List<String> result=render(tokens,7,false,capacity);return result.size()==1?result.get(0):null;
 }
 private static List<String> render(List<String> tokens,int longLimit,boolean allowNasal,int continuousLimit){
  List<Phrase> phrases=new ArrayList<>();
  StringBuilder pending=new StringBuilder();
  for(String raw:tokens){
   if(NUMBER.matcher(raw).matches()||DURATION.matcher(raw).matches()){
    if(pending.length()>0)finish(phrases,pending,'/',longLimit,allowNasal);
    phrases.add(new Phrase(new ArrayList<>(java.util.Collections.singletonList(new Unit(raw,false,false))),'/'));
    continue;
   }
   if(raw.isEmpty()){if(pending.length()>0)finish(phrases,pending,'/',longLimit,allowNasal);continue;}
   String token=kana(raw,true);
   if(pending.length()>0&&!token.isEmpty()&&!delimiter(token.charAt(0))&&!join(pending,token))finish(phrases,pending,'/',longLimit,allowNasal);
   for(int i=0;i<token.length();i++){
    char ch=token.charAt(i);
    if(delimiter(ch))finish(phrases,pending,ch,longLimit,allowNasal);
    else pending.append(ch);
   }
  }
  finish(phrases,pending,'。',longLimit,allowNasal);
  if(continuousLimit>0){
   StringBuilder full=new StringBuilder();
   for(Phrase phrase:phrases){
    for(int i=0;i<phrase.units.size();i++){
     Unit unit=phrase.units.get(i);String rendered=unit.render(next(phrase,i));
     if(full.length()==0&&unit.sokuon)rendered=rendered.substring(1);
     full.append(rendered);
    }
    for(int j=0;j<phrase.repeats;j++)full.append(phrase.end);
    if(phrase.afterPauseSlash)full.append('/');
    if(bytes(full.toString())>continuousLimit)return Collections.emptyList();
   }
   List<String> one=new ArrayList<>();emit(one,full);
   return one.size()==1&&bytes(one.get(0))<=continuousLimit?one:Collections.emptyList();
  }
  List<String> chunks=new ArrayList<>();
  StringBuilder b=new StringBuilder();
  int size=0;
  int remaining=0;
  for(Phrase ph:phrases){
   for(int i=0;i<ph.units.size();i++)remaining+=bytes(ph.units.get(i).render(next(ph,i)));
   remaining+=bytes(String.valueOf(ph.end))*ph.repeats+(ph.afterPauseSlash?1:0);
  }
  for(Phrase phrase:phrases){
   int phraseBytes=0;
   for(int i=0;i<phrase.units.size();i++)phraseBytes+=bytes(phrase.units.get(i).render(next(phrase,i)));
   int suffixBytes=2*phrase.repeats+(phrase.afterPauseSlash?1:0);
    remaining-=phraseBytes+bytes(String.valueOf(phrase.end))*phrase.repeats+(phrase.afterPauseSlash?1:0);
   if(b.length()>0&&size+Math.min(phraseBytes,MAX_CHUNK_BYTES)+suffixBytes>MAX_CHUNK_BYTES){emit(chunks,b);size=0;}
   for(int from=0;from<phrase.units.size();){
    int end=from,added=0;
    while(end<phrase.units.size()){
     int len=bytes(phrase.units.get(end).render(next(phrase,end)));
     if(size+added+len+suffixBytes>MAX_CHUNK_BYTES)break;
     added+=len;end++;
    }
    if(end==from){if(longLimit>25&&b.length()==0)return Collections.emptyList();emit(chunks,b);size=0;continue;}
    if(end<phrase.units.size()&&phrase.units.get(end).sokuon){
     // Prefer splitting before the preceding complete mora, not at the sokuon itself.
     int safe=end-1;
     while(safe>from&&phrase.units.get(safe).sokuon)safe--;
     if(safe>from)end=safe;
    }
    for(int i=from;i<end;i++){
     Unit unit=phrase.units.get(i);
     String rendered=unit.render(i+1<end?next(phrase,i):null);
     if(i==from&&size==0&&unit.sokuon)rendered=rendered.substring(1);
     b.append(rendered);size+=bytes(rendered);
    }
    from=end;
    if(from<phrase.units.size()){emit(chunks,b);size=0;}
   }
   for(int j=0;j<phrase.repeats;j++){b.append(phrase.end);size+=bytes(String.valueOf(phrase.end));}
   if(phrase.afterPauseSlash){b.append("/");size++;}
   if(phrase.end=='。'||(phrase.end=='？'||phrase.end=='、')&&size+remaining>MAX_CHUNK_BYTES){emit(chunks,b);size=0;}
  }
  emit(chunks,b);
  return chunks;
 }
 private static String next(Phrase p,int i){return i+1>=p.units.size()?null:p.units.get(i+1).mora;}
 private static int bytes(String s){return s.getBytes(CP932).length;}
 private static void emit(List<String> out,StringBuilder b){
  if(b.length()==0)return;
  char last=b.charAt(b.length()-1);
  if(last=='/'&&b.length()>1&&b.charAt(b.length()-2)=='、')b.setLength(b.length()-1);
   else if(last=='/'||last=='+'||last==';')b.setCharAt(b.length()-1,'。');
  else if(!delimiter(last))b.append('。');
  out.add(b.toString());b.setLength(0);
 }
}


