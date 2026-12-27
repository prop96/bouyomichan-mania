package jp.nicoreader;

import java.util.Locale;
import java.util.regex.Pattern;
/** Bounded orthographic spelling: up to four regular roman syllables plus a closed coda. */
final class TrustedClosedRoman {
 private static final Pattern FORM=Pattern.compile("[aiueo]?(?:[kspbmtrgdhf][aiueo]){1,4}(?:ck|d|t|p|ng)");
 private static final String[][] ROWS={ {"カ","キ","ク","ケ","コ"}, {"サ","シ","ス","セ","ソ"}, {"パ","ピ","プ","ペ","ポ"}, {"バ","ビ","ブ","ベ","ボ"}, {"マ","ミ","ム","メ","モ"}, {"タ","チ","ツ","テ","ト"}, {"ラ","リ","ル","レ","ロ"}, {"ガ","ギ","グ","ゲ","ゴ"}, {"ダ","ディ","ドゥ","デ","ド"}, {"ハ","ヒ","フ","ヘ","ホ"}, {"ファ","フィ","フ","フェ","フォ"} };
 private TrustedClosedRoman(){}
 static String render(String word){
  String low=word.toLowerCase(Locale.ROOT);
  if(!FORM.matcher(low).matches())return null;
  int stop=low.endsWith("ck")||low.endsWith("ng")?low.length()-2:low.length()-1;
  int v="aiueo".indexOf(low.charAt(stop-1));

  String tail=low.substring(stop),coda;
  switch(tail){case "ck":coda="ック";break;case "d":coda=v==3?"ド":"ッド";break;case "t":coda="ット";break;case "p":coda="ップ";break;case "ng":coda="ング";break;default:return null;}
  StringBuilder out=new StringBuilder();
  int start=0,initial="aiueo".indexOf(low.charAt(0));
  if(initial>=0){out.append("アイウエオ".charAt(initial));start=1;}
  for(int i=start;i<stop;i+=2)out.append(ROWS["kspbmtrgdhf".indexOf(low.charAt(i))]["aiueo".indexOf(low.charAt(i+1))]);
  return out.append(coda).toString();
 }
}
