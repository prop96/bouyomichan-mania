package jp.nicoreader;
import java.util.Locale;
import java.util.regex.Pattern;
/** Complete Roman phonetic parts separated by the old Windows yen delimiter.
 * Only reinterpret a fully parseable, bounded run; paths, URLs and mixed text stay on legacy handling. */
final class TrustedBackslashRoman {
 private static final String VOWELS="aiueo",KANA="\u30a2\u30a4\u30a6\u30a8\u30aa";
 private static final Pattern FORM=Pattern.compile("[A-Za-z]+(?:[\\\\\u00a5\uFF3C][A-Za-z]+){2,15}");
 private static final Pattern EMPHASIS=Pattern.compile("(?i)([a-z])\\1{1,31}");
 static String render(String source,WordReadings words){
  if(source.length()>128||!FORM.matcher(source).matches()||!EMPHASIS.matcher(source).find())return null;
  boolean wide=source.indexOf('\uFF3C')>=0;
  if(wide&&(source.indexOf('\\')>=0||source.indexOf('\u00a5')>=0))return null;
  for(int i=0;i<source.length();i++){
   WordReadings.Rule rule=words.find(source,i,true,"");
   if(rule==null)continue;
   char c=source.charAt(i);
   if((c!='\\'&&c!='\u00a5'&&c!='\uFF3C')||rule.key.length()!=1||!rule.kana.isEmpty())return null;
  }
  String[] parts=source.toLowerCase(Locale.ROOT).split("[\\\\\u00a5\uFF3C]",-1);
  if(parts.length<3||parts[0].length()<2||parts[parts.length-1].length()<2)return null;
  boolean interiorVowel=false;for(int i=1;i+1<parts.length;i++)if(parts[i].length()==1&&VOWELS.indexOf(parts[i].charAt(0))>=0)interiorVowel=true;
  if(!interiorVowel)return null;
  StringBuilder out=new StringBuilder("/");
  if(wide){String p=sequence(String.join("",parts));if(p==null)return null;out.append(p);}
  else for(int i=0;i<parts.length;i++){String p=parts[i].length()==1?letter(parts[i].charAt(0)):sequence(parts[i]);if(p==null)return null;if(i>0)out.append('/');out.append(p);}
  out.append('\u3002');String value=out.toString();return value.getBytes(AquesPronunciation.CP932).length<=AquesPronunciation.MAX_CHUNK_BYTES?value:null;
 }
 private static String letter(char c){switch(c){case 'a':return "\u30a8'\u30fc";case 'e':return "\u30a4'\u30fc";case 'i':return "\u30a2'\u30a4";case 'o':return "\u30aa'\u30fc";case 'u':return "\u30e6'\u30fc";default:return null;}}
 private static String sequence(String word){
  if(word.length()<2||word.length()>96)return null;StringBuilder out=new StringBuilder();int syllables=0;
  for(int i=0;i<word.length();){char c=word.charAt(i);int run=i+1;while(run<word.length()&&word.charAt(run)==c)run++;
   if("kstpbcdgjf".indexOf(c)>=0&&run-i>=2&&run<word.length()&&VOWELS.indexOf(word.charAt(run))>=0){String syllable=TrustedRomanText.mixedSyllable(word.substring(run-1,run+1));if(syllable==null)return null;out.append('\u30c3').append(syllable);i=run+1;syllables++;continue;}
   String match=null;int amount=0;for(int n=Math.min(3,word.length()-i);n>=2;n--){match=TrustedRomanText.mixedSyllable(word.substring(i,i+n));if(match!=null){amount=n;break;}}
   if(amount>0){out.append(match);i+=amount;syllables++;continue;}
   int v=VOWELS.indexOf(c);if(v>=0){out.append(KANA.charAt(v));i++;continue;}
   if(c=='n'&&(i+1==word.length()||VOWELS.indexOf(word.charAt(i+1))<0&&word.charAt(i+1)!='y')){out.append('\u30f3');i++;continue;}
   return null;
  }
  return syllables>0?out.toString():null;
 }
 private TrustedBackslashRoman(){}
}
