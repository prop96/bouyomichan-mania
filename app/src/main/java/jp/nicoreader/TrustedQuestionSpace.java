package jp.nicoreader;

import java.util.*;
import java.util.regex.*;
import com.atilika.kuromoji.ipadic.Tokenizer;

// One local, source-proven question + single space or U+3001 at a stock reading seam.
final class TrustedQuestionSpace {
 private TrustedQuestionSpace(){}
 private static final Pattern SOURCE=Pattern.compile("([\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}ー]+)[?？]([ \\u3000\\u3001])([\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}ー]+)");
 private static final Pattern KANA=Pattern.compile("[ぁ-ゖー]");
 private static final String FIXED_SUFFIX="？。、/";

 // Preserve existing source-period behavior unchanged; the additional branch only
 // accepts one literal ASCII/full-width question + exactly one true space or Japanese comma.
 static String eligibleSource(String original,List<SpeechRules.Part> parts,boolean contextual){
  String period=TrustedLiteralStop.eligibleSource(original,parts,contextual);
  if(period!=null)return period;
  if(contextual&&original!=null&&parts.size()==1&&TrustedRomanText.eligibleElongatedPair(original)&&parts.get(0).text.equals(SingleVoice.halfSpeechParts(original)))return original;
  String dots=TrustedAsciiTripleDot.eligibleSource(original,parts);if(dots!=null)return dots;
  String repeat=TrustedRepeatedRomanNasalPlan.eligibleSource(original,parts);if(repeat!=null)return repeat;
  return contextual&&original!=null&&parts.size()==1&&SOURCE.matcher(original).matches()&&
    parts.get(0).text.equals(SingleVoice.halfSpeechParts(original))?original:null;
 }
 static List<String> candidate(Tokenizer t,String original,List<String> prior,boolean gate){
  if(!gate||prior.size()!=1||original==null||TrustedLiteralStop.BROAD_NUM.matcher(original).find())return prior;
  Matcher src=SOURCE.matcher(original);
  if(!src.matches())return prior;
  String q=CleanBoundaryCnn.fold(prior.get(0));
  if(!TrustedLiteralStop.SYMBOLS.matcher(q).matches()||!q.endsWith("。")||q.indexOf('。')!=q.length()-1)return prior;
  int at=q.indexOf('？');
  if(at<1||at>=q.length()-2||q.lastIndexOf('？')!=at||
    !KANA.matcher(q.substring(at-1,at)).matches()||!KANA.matcher(q.substring(at+1,at+2)).matches())return prior;
  String left=TrustedLiteralStop.readSide(t,src.group(1)),right=TrustedLiteralStop.readSide(t,src.group(3));
  if(left==null||right==null||
    !KANA.matcher(q.substring(0,at)).replaceAll("").matches("^[/+;'、,]*$")||
    !KANA.matcher(q.substring(at+1)).replaceAll("").matches("^[/+;'、,]*。$"))return prior;
  String leftKana=q.substring(0,at).replaceAll("[^ぁ-ゖー]","");
  String rightKana=q.substring(at+1).replaceAll("[^ぁ-ゖー]","");
  if(!left.equals(leftKana)||!right.equals(rightKana))return prior;
  String result=q.substring(0,at)+(src.group(2).charAt(0)==0x3001?FIXED_SUFFIX.substring(0,FIXED_SUFFIX.length()-1):FIXED_SUFFIX)+q.substring(at+1);
  if(result.getBytes(AquesPronunciation.CP932).length>AquesPronunciation.MAX_CHUNK_BYTES)return prior;
  // Preserve an exact, locally observed Windows native question/pause sequence.
  // The standard app renderer must reduce it identically to the prior valid grammar;
  // only this one typed, source-supported seam is eligible. Runtime still uses 1 call.
  List<String> oldClean=AquesPronunciation.render(Collections.singletonList(q));
  List<String> comparable=AquesPronunciation.render(Collections.singletonList(result));
  if(oldClean.size()!=1||!CleanBoundaryCnn.fold(oldClean.get(0)).equals(q)||!comparable.equals(oldClean))return prior;
  return Collections.singletonList(result);
 }

 // Like the source-proven untagged question-space path, but an already separated
 // tagged text part can contain the earlier question stop without its written space.
 static List<String> taggedPartCandidate(Tokenizer tz,String source,List<String> prior,WordReadings words){
  if(source==null||source.length()>256||prior.size()!=1||TrustedLiteralStop.BROAD_NUM.matcher(source).find())return prior;
  Matcher src=SOURCE.matcher(source);if(!src.matches())return prior;
  for(int j=0;j<source.length();j++)if(words.find(source,j,true,"")!=null)return prior;
  String raw=prior.get(0),q=CleanBoundaryCnn.fold(raw);
  if(!TrustedLiteralStop.SYMBOLS.matcher(q).matches()||!q.endsWith("\u3002"))return prior;
  int at=q.indexOf('\uff1f');if(at<1||at>=q.length()-2||at!=q.lastIndexOf('\uff1f')||!KANA.matcher(q.substring(at-1,at)).matches())return prior;
  int end=at+1;if(q.charAt(end)=='\u3002')end++;
  if(end>=q.length()-1||!KANA.matcher(q.substring(end,end+1)).matches()||q.substring(0,at).indexOf('\u3002')>=0||q.substring(end).indexOf('\u3002')!=q.length()-end-1)return prior;
  String left=TrustedLiteralStop.readSide(tz,src.group(1)),right=TrustedLiteralStop.readSide(tz,src.group(3));
  if(left==null||right==null)return prior;
  String leftKana=q.substring(0,at).replaceAll("[^\u3041-\u3096\u30fc]",""),rightKana=q.substring(end).replaceAll("[^\u3041-\u3096\u30fc]","");
  if(!left.equals(leftKana)||!right.equals(rightKana))return prior;
  if(!KANA.matcher(q.substring(0,at)).replaceAll("").matches("^[/+;']*$")||!KANA.matcher(q.substring(end)).replaceAll("").matches("^[/+;']*\u3002$"))return prior;
  String mark=src.group(2).charAt(0)==0x3001?FIXED_SUFFIX.substring(0,FIXED_SUFFIX.length()-1):FIXED_SUFFIX;
  String proposal=raw.substring(0,at)+mark+raw.substring(end);
  if(proposal.getBytes(AquesPronunciation.CP932).length>AquesPronunciation.MAX_CHUNK_BYTES)return prior;
  List<String> oldClean=AquesPronunciation.render(Collections.singletonList(q)),newClean=AquesPronunciation.render(Collections.singletonList(proposal));
  if(oldClean.size()!=1||!newClean.equals(oldClean))return prior;
  return Collections.singletonList(proposal);
 }
}
