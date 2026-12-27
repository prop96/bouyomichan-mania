package jp.nicoreader;
/** ASCII tilde is inert in Japanese text, while the original full-width wave is pronounced. */
final class TrustedLiteralTilde {
 private TrustedLiteralTilde(){}
 static String restore(String s,WordReadings words,boolean stock){
  String legacy=s.replace('\uFF5E','~');
  if(!stock||s.indexOf('~')<0||s.length()>1024||!s.matches("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\u30fc\\u301c\\uFF5E~ \\u3000\\u3001\\u3002\\uFF01\\uFF1F!?,\\u30fb\\u300c\\u300d\\u300e\\u300f\\u2026]+")||!s.matches(".*[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}].*"))return legacy;
  String fixed=s.replace("~","").replace('\uFF5E','~');
  if(fixed.equals(legacy)||s.matches(".*[\u3093\u30f3][~\uFF5E\u301c]*~.*"))return legacy;
  // Do not alter the input of any existing stock lexical substitution except the width-folded tilde itself.
  for(String text:new String[]{legacy,fixed})for(int i=0;i<text.length();i++){
   WordReadings.Rule rule=words.find(text,i,true,"");if(rule!=null&&!rule.key.equals("~"))return legacy;
  }
  return fixed;
 }
}