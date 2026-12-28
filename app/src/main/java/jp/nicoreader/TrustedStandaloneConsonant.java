package jp.nicoreader;
/** Exact isolated lowercase repeated-letter forms verified in existing native-reference text labels. */
final class TrustedStandaloneConsonant {
 private TrustedStandaloneConsonant(){}
 static String render(String s,WordReadings words){
  String key=s.endsWith("\u3002")?s.substring(0,s.length()-1):s;
  if(key.length()<2||key.length()>6)return null;
  char c=key.charAt(0);if(!key.chars().allMatch(x->x==c))return null;
  for(int i=0;i<key.length();i++)if(words.find(key,i,true,"")!=null)return null;
  int n=key.length();String reading=null;
  if(c=='k'&&(n==2||n==3||n==6))reading="\u30c3\u30af";
  else if(c=='t'&&(n==2||n==3))reading="\u30c3\u30c8";
  else if(c=='s'&&n==2)reading="\u30c3\u30b9";
  else if(c=='n'&&(n==2||n==6))reading="\u30f3".repeat(n);
  return reading==null?null:"/"+reading+"\u3002";
 }
}
