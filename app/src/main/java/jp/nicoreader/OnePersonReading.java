package jp.nicoreader;

import com.atilika.kuromoji.ipadic.Token;
import com.atilika.kuromoji.ipadic.Tokenizer;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class OnePersonReading {
 private static final Pattern SAFE=Pattern.compile("[\u3041-\u3096\u30fc/+;'\u3001,\u3002\uff1f]+");
 private static final Pattern KANA=Pattern.compile("[\u3041-\u3096\u30fc]");
 private static final Pattern NUM_PREFIX=Pattern.compile("[\\p{Nd}〇零一二三四五六七八九十百千万億兆]+$");
 private OnePersonReading(){}
 static String repair(Tokenizer tokenizer,String text,String baseline) {
  // This prefilter avoids tokenization for ordinary comments and preserves the
  // untouched baseline unless the proven standalone counter is present.
  final boolean one=text.indexOf("一人")>=0;
  if(!one&&!standaloneTwoSurface(text))return baseline;
  final String numeral=one?"一":"二";
  final String numeralReading=one?"いち":"に";
  String raw=CleanBoundaryCnn.fold(baseline).replace('\u2019','\'');
  if(!SAFE.matcher(raw).matches())return baseline;
  StringBuilder kana=new StringBuilder(), aligned=new StringBuilder();
  ArrayList<Integer> indexes=new ArrayList<>();
  for(Matcher m=KANA.matcher(raw);m.find();){
   indexes.add(m.start());kana.append(m.group());
  }
  ArrayList<Token> tokens=new ArrayList<>();
  ArrayList<Integer> offsets=new ArrayList<>();
  ArrayList<String> readings=new ArrayList<>();
  for(Token t:tokenizer.tokenize(SingleVoice.halfSpeech(text))){
   String reading=t.getReading();
   if(reading==null||reading.equals("*"))reading=t.getPronunciation();
   if(reading==null||reading.equals("*"))reading=t.getSurface();
   reading=WordReadings.kana(reading,false);
   String surf=t.getSurface(),p=t.getPartOfSpeechLevel1();
   if(p.equals("助詞")){
    if(surf.equals("は"))reading="わ";
    else if(surf.equals("へ"))reading="え";
   }else if(surf.equals("こんにちは")||surf.equals("こんばんは")){
    if(reading.isEmpty())return baseline;
    reading=reading.substring(0,reading.length()-1)+"わ";
   }
   if(reading.isEmpty())continue;
   offsets.add(aligned.length());tokens.add(t);readings.add(reading);
   aligned.append(CleanBoundaryCnn.fold(reading));
  }
  offsets.add(aligned.length());
  if(!kana.toString().contentEquals(aligned))return baseline;
  int from=-1,to=-1;
  for(int i=0;i+1<tokens.size();i++){
   Token a=tokens.get(i),b=tokens.get(i+1);
   if(!a.getSurface().equals(numeral)||!readings.get(i).equals(numeralReading)||
      !a.getPartOfSpeechLevel1().equals("名詞")||!a.getPartOfSpeechLevel2().equals("数")||
      !b.getSurface().equals("人")||!readings.get(i+1).equals("にん")||
      !b.getPartOfSpeechLevel1().equals("名詞")||!b.getPartOfSpeechLevel2().equals("接尾"))continue;
   if(i>0){
    Token prev=tokens.get(i-1);
    if(prev.getPartOfSpeechLevel2().equals("数")||NUM_PREFIX.matcher(prev.getSurface()).find()||
       (prev.getPartOfSpeechLevel1().equals("接頭詞")&&!prev.getSurface().equals("各")))continue;
   }
   if(i+2<tokens.size()){
    Token after=tokens.get(i+2);
    String p=after.getPartOfSpeechLevel1(),s=after.getSurface();
    if(!one&&!p.equals("助詞")&&!p.equals("動詞")&&!p.equals("助動詞"))continue;
    if(!p.equals("助詞")&&!p.equals("動詞")&&!p.equals("助動詞")&&
       !s.equals("当たり")&&!s.equals("用")&&!s.equals("分"))continue;
   }
   int j=indexes.get(offsets.get(i)),k=indexes.get(offsets.get(i+2)-1)+1;
   String expected=raw.substring(j,k);
   if(!expected.equals(numeralReading+"+にん")&&!expected.equals(numeralReading+"にん"))continue;
   if((j>0&&raw.charAt(j-1)=='\'')||(k<raw.length()&&raw.charAt(k)=='\''))continue;
   if(from>=0)return baseline;
   from=j;to=k;
  }
  if(from<0)return baseline;
  return CleanBoundaryCnn.guarded(raw.substring(0,from)+(one?"ひとり":"ふたり")+raw.substring(to),baseline);
 }

 private static boolean standaloneTwoSurface(String text){
  int i=text.indexOf("二人");
  if(i<0||text.indexOf("二人",i+2)>=0)return false;
  if(i>0){
   int p=text.codePointBefore(i);
   if(Character.isDigit(p)||"〇零一二三四五六七八九十百千万億兆第".indexOf(p)>=0)return false;
  }
  int e=i+2;
  if(e<text.length()){
   // Close compound/quoted-title neighbors even when the tokenizer splits them freely.
   char c=text.charAt(e);
   if("目前分用組類連静羽暮乗橋校麻各一二三四五六七八九十百千万億兆」』】）\"".indexOf(c)>=0
       ||text.startsWith("とも",e))return false;
  }
  return true;
 }
}
