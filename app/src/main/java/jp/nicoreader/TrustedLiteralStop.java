package jp.nicoreader;

import java.util.*;
import java.util.regex.*;
import com.atilika.kuromoji.ipadic.*;

// One source-proven U+3002. All other render and source handling is unchanged.
final class TrustedLiteralStop {
 private TrustedLiteralStop(){}
 static String eligibleSource(String original,List<SpeechRules.Part> parts,boolean contextual){
  return contextual&&original!=null&&parts.size()==1&&parts.get(0).text.equals(original)&&(original.indexOf('。')>=0||SingleVoice.literalSuTaCandidate(original)||SingleVoice.literalDesuNounCandidate(original))?original:null;
 }
 static final Pattern LITERAL=Pattern.compile("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}ー]+。[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}ー]+");
 static final Pattern SYMBOLS=Pattern.compile("[ぁ-ゖー/+;'、,。？]+");
 static final Pattern KANA=Pattern.compile("[ぁ-ゖー]");
 static final Pattern BROAD_NUM=Pattern.compile("[〇零一二三四五六七八九十百千万億兆]+(?:人|円|時|間|分|秒|日|月|年|個|回|つ|枚|本|倍)");
 static String readSide(Tokenizer tz,String text){return readSide(tz,text,false);}
 private static String readSide(Tokenizer tz,String text,boolean literalKatakana){
  StringBuilder b=new StringBuilder();
  List<Token> tokens=tz.tokenize(text);
  if(tokens.isEmpty())return null;
  for(Token t:tokens){
   if(t.getPartOfSpeechLevel2().equals("数"))return null;
   if(!t.isKnown()){
    String surf=t.getSurface();
    if(!literalKatakana||!surf.matches("[\u30a1-\u30f6\u30fc]+"))return null;
    if(t.isKnown()&&!surf.equals(t.getReading()))return null;
    b.append(CleanBoundaryCnn.fold(WordReadings.kana(surf,false)));continue;
   }
   String read=t.getReading();
   if(read==null||read.equals("*"))read=t.getPronunciation();
   if(read==null||read.equals("*"))return null;
   String y=CleanBoundaryCnn.fold(WordReadings.kana(read,false));
   String surf=t.getSurface();
   if(t.getPartOfSpeechLevel1().equals("助詞")){
    if(surf.equals("は"))y="わ";
    else if(surf.equals("へ"))y="え";
   }else if(surf.equals("こんにちは")||surf.equals("こんばんは")){
    if(y.isEmpty())return null;
    y=y.substring(0,y.length()-1)+"わ";
   }
   if(y.isEmpty())return null;
   b.append(y);
  }
  return b.toString();
 }
 private static List<String> validatedPieces(Tokenizer tz,String original,List<String> baseline,boolean gate,boolean literalKatakana){
  if(!gate||baseline.size()!=1||!LITERAL.matcher(original).matches()||BROAD_NUM.matcher(original).find())return baseline;
  String raw=CleanBoundaryCnn.fold(baseline.get(0));
  if(!SYMBOLS.matcher(raw).matches()||!raw.endsWith("。")||raw.indexOf('。')!=raw.length()-1)return baseline;
  int at=original.indexOf('。');
  String left=readSide(tz,original.substring(0,at),literalKatakana),right=readSide(tz,original.substring(at+1),literalKatakana);
  if(left==null||right==null||left.isEmpty()||right.isEmpty())return baseline;
  StringBuilder content=new StringBuilder(); ArrayList<Integer> offsets=new ArrayList<>();
  for(Matcher m=KANA.matcher(raw);m.find();){content.append(m.group());offsets.add(m.start());}
  if(!content.toString().equals(left+right))return baseline;
  int lo=offsets.get(left.length()-1)+1,hi=offsets.get(left.length());
  if(hi-lo!=1||raw.charAt(lo)!='/')return baseline;
  String desired=raw.substring(0,lo)+"。"+raw.substring(hi);
  List<String> res=AquesPronunciation.render(Collections.singletonList(desired));
  if(res.size()!=2||!CleanBoundaryCnn.fold(String.join("",res)).equals(desired))return baseline;
  if(!CleanBoundaryCnn.fold(res.get(0)).equals(raw.substring(0,lo)+"。")||
     !CleanBoundaryCnn.fold(res.get(1)).equals(raw.substring(hi)))return baseline;
  for(String ch:res)if(ch.getBytes(AquesPronunciation.CP932).length>AquesPronunciation.MAX_CHUNK_BYTES)return baseline;
  return res;
 }
 // Use the existing renderer for all validation; only rejoin its exactly validated
 // two parts after a source-proven interior stop and same output content checks.
 static List<String> preserve(Tokenizer tz,String original,List<String> prior,boolean allowed){
  return preserve(tz,original,prior,allowed,false);
 }
 static List<String> preserveLiteralKatakana(Tokenizer tz,String original,List<String> prior,WordReadings words){
  if(!LITERAL.matcher(original).matches())return prior;
  for(int j=0;j<original.length();j++)if(words.find(original,j,true,"")!=null)return prior;
  return preserve(tz,original,prior,true,true);
 }

 // Exactly one literal full stop followed by one explicit ASCII or U+3000 space.
 // Preserve the existing generated comma/slash and add the lost full stop before it.
 private static final Pattern PERIOD_SPACE=Pattern.compile("([\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\u30fc]+)\\u3002[ \\u3000]([\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\u30fc]+)");
 static List<String> preservePeriodSpace(Tokenizer tz,String source,List<String> prior,WordReadings words){
  if(source.length()>256||prior.size()!=1||BROAD_NUM.matcher(source).find())return prior;
  Matcher src=PERIOD_SPACE.matcher(source);if(!src.matches())return prior;
  for(int j=0;j<source.length();j++)if(words.find(source,j,true,"")!=null)return prior;
  String raw=prior.get(0),q=CleanBoundaryCnn.fold(raw);
  if(!SYMBOLS.matcher(q).matches()||!q.endsWith("\u3002")||q.indexOf('\u3002')!=q.length()-1||q.indexOf('\uff1f')>=0||q.indexOf(',')>=0)return prior;
  int hit=q.indexOf("\u3001/");if(hit<1||hit+2>=q.length()-1||q.indexOf('\u3001')!=q.lastIndexOf('\u3001'))return prior;
  if(!KANA.matcher(q.substring(hit-1,hit)).matches()||!KANA.matcher(q.substring(hit+2,hit+3)).matches())return prior;
  String left=readSide(tz,src.group(1),true),right=readSide(tz,src.group(2),true);
  if(left==null||right==null||left.isEmpty()||right.isEmpty())return prior;
  StringBuilder before=new StringBuilder(),after=new StringBuilder();
  for(Matcher m=KANA.matcher(q.substring(0,hit));m.find();)before.append(m.group());
  for(Matcher m=KANA.matcher(q.substring(hit+2));m.find();)after.append(m.group());
  if(!left.contentEquals(before)||!right.contentEquals(after))return prior;
  String proposal=raw.substring(0,hit)+"\u3002"+raw.substring(hit);
  if(proposal.getBytes(AquesPronunciation.CP932).length>AquesPronunciation.MAX_CHUNK_BYTES)return prior;
  List<String> oldClean=AquesPronunciation.render(Collections.singletonList(raw)),newClean=AquesPronunciation.render(Collections.singletonList(proposal));
  if(oldClean.size()!=1||!CleanBoundaryCnn.fold(oldClean.get(0)).equals(q)||newClean.size()!=2||
   !CleanBoundaryCnn.fold(newClean.get(0)).equals(q.substring(0,hit)+"\u3002")||
   !CleanBoundaryCnn.fold(newClean.get(1)).equals(q.substring(hit+2)))return prior;
  return Collections.singletonList(proposal);
 }
 private static List<String> preserve(Tokenizer tz,String original,List<String> prior,boolean allowed,boolean literalKatakana){
  if(!allowed||prior.size()!=1)return prior;
  List<String> chunks=validatedPieces(tz,original,prior,true,literalKatakana);
  if(chunks.size()!=2)return prior;
  String one=String.join("",chunks);
  if(one.getBytes(AquesPronunciation.CP932).length>AquesPronunciation.MAX_CHUNK_BYTES)return prior;
  if(!AquesPronunciation.render(Collections.singletonList(one)).equals(chunks))return prior;
  // No independent sentence concatenation, no caller-provided boundary override.
  // The native seam and terminal are the only two stops and both stay in one call.
  if(one.chars().filter(c->c=='。').count()!=2||!one.endsWith("。"))return prior;
  return Collections.singletonList(one);
 }
}
