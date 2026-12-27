package jp.nicoreader;
import java.util.regex.*;
/** Compositional Hangul syllable -> katakana approximation matching the legacy Japanese reader's phoneme conventions.
 * Unicode precomposed Hangul has 19 initial, 21 medial and 28 final classes. No word or sentence dictionary.
 */
final class TrustedHangul {
 private static final Pattern PURE=Pattern.compile("[가-힣]+(?:[ 　]{1,16}[가-힣]+)*。?");
 private static final String[][] ROWS={
  {"ア","イ","ウ","エ","オ"}, {"カ","キ","ク","ケ","コ"}, {"ガ","ギ","グ","ゲ","ゴ"},
  {"ナ","ニ","ヌ","ネ","ノ"}, {"タ","チ","ツ","テ","ト"}, {"ダ","ディ","ドゥ","デ","ド"},
  {"ラ","リ","ル","レ","ロ"}, {"マ","ミ","ム","メ","モ"}, {"パ","ピ","プ","ペ","ポ"},
  {"バ","ビ","ブ","ベ","ボ"}, {"サ","シ","ス","セ","ソ"}, {"チャ","チ","チュ","チェ","チョ"},
  {"ジャ","ジ","ジュ","ジェ","ジョ"}, {"ハ","ヒ","フ","ヘ","ホ"}
 };
 private static final int[] ONSET={1,1,3,4,4,6,7,8,8,10,10,0,11,11,11,1,4,8,13};
 private static final boolean[] TENSE={false,true,false,false,true,false,false,false,true,false,true,false,false,true,false,false,false,false,false};
 private static final String CODA=" クククンンンツルルルルルルルルムププツツンツツクツプツ";
 private TrustedHangul(){}
 private static String vowel(int row,int med,boolean tense){
  String[] syll=ROWS[row];
  switch(med){
   case 0:return syll[0];
   case 1:case 5:return syll[3];
   case 4:case 8:return syll[4];
   case 13:case 18:return syll[2];
   case 20:return syll[1];
   case 3:case 7:return syll[1]+"クセ";
   case 10:case 11:case 15:return syll[2]+"クセ";
   case 14:return syll[2]+"クソ";
   case 16:case 19:return syll[2]+"クシ";
   case 9:
    switch(row){
     case 0:return "ワ";case 3:return "ンワ";case 4:return "トワ";case 5:return "ドワ";
     case 6:return "アワ";case 11:return "チワ";case 12:return "ジワ";case 13:return "ハワ";
     default:return syll[2]+"ワ";
    }
   case 2:case 6:case 12:case 17:
    boolean ya=med==2,yu=med==17;
    String full=ya?"ヤ":yu?"ユ":"ヨ",small=ya?"ャ":yu?"ュ":"ョ";
    if(row==0)return full;
    if(row==11&&tense)return "チ"+full;
    if(row==11||row==12)return syll[ya?0:yu?2:4];
    if(row==4&&!tense)return yu?"テュ":"ティ"+full;
    if(row==5)return yu?"デュ":"ディ"+full;
    return syll[1]+small;
   default:return "";
  }
 }
 static String render(String s,WordReadings words){
  if(s.length()>128||!PURE.matcher(s).matches())return null;
  for(int i=0;i<s.length();i++)if(words.find(s,i,true,"")!=null)return null;
  return generate(s);
 }
 /** Keeps the implicit-tag boundary limited to the exact payload of this literal converter. */
 static boolean isGenerated(String s,String payload){
  if(s.length()>128||s.endsWith("。")||!PURE.matcher(s).matches())return false;
  return payload.equals(generate(s));
 }
 private static String generate(String s){
  boolean initial=true;StringBuilder out=new StringBuilder("/");
  for(int i=0;i<s.length();i++){
   char c=s.charAt(i);
   if(c=='。'){continue;}
   if(c==' '||c=='　'){
    int j=i+1;while(j<s.length()&&(s.charAt(j)==' '||s.charAt(j)=='　'))j++;
    out.append("、".repeat(j-i)).append('/');initial=true;i=j-1;continue;
   }
   int h=c-0xac00,cho=h/588,med=h/28%21,fin=h%28;
   int row=ONSET[cho];
   if(!initial){
    if(cho==0)row=2;else if(cho==3)row=5;else if(cho==7)row=9;else if(cho==12)row=12;
   }
   if(TENSE[cho])out.append('ッ');
   out.append(vowel(row,med,TENSE[cho]));
   if(fin!=0)out.append(CODA.charAt(fin));
   initial=false;
  }
  out.append('。');String result=out.toString();
  if(result.getBytes(AquesPronunciation.CP932).length>120)return null;
  return result;
 }
}
