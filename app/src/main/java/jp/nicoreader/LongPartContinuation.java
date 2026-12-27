package jp.nicoreader;
import java.util.*;import java.util.regex.*;
/** Optional continuous call; the independently verified 120-byte render remains the fallback. */
final class LongPartContinuation {
 static final Pattern RAW=Pattern.compile("[\\u3041-\\u3096\\u30a1-\\u30fa\\u30fc/+';_,\\u3001\\u3002\\uFF1F]+");
 // With explicit sentence punctuation, preserve the existing symbol plan. PCM fallback still removes player seams.
 static boolean hasHardStop(String source){return source!=null&&source.codePoints().anyMatch(c->c==0x3002||c=='.'||c==0xFF0E||c=='!'||c==0xFF01||c=='?'||c==0xFF1F||c=='\r'||c=='\n'||c==0x2025||c==0x2026);}
 private static boolean mora(char c){return AquesPronunciation.isKana(c)||c=='\u30fc';}
 private static String stem(String s){StringBuilder b=new StringBuilder();for(int j=0;j<s.length();j++)if(mora(s.charAt(j)))b.append(AquesPronunciation.folded(s.charAt(j)));return b.toString();}
 private static int tail(String s){int i=s.length();while(i>0&&!mora(s.charAt(i-1)))i--;return i;}
 private static Map<Integer,String> gaps(String s){Map<Integer,String> m=new HashMap<>();int at=0;for(int j=0;j<s.length();j++){char c=s.charAt(j);if(mora(c))at++;else m.merge(at,String.valueOf(c),(a,b)->a+b);}return m;}
 static String join(List<String> original,List<String> prior,String continuous,int capacity){
  if(continuous==null||capacity<=120||capacity>8192||prior.size()<2||prior.size()!=original.size()||!RAW.matcher(continuous).matches())return null;
  if(!stem(String.join("",prior)).equals(stem(continuous)))return null;
  Map<Integer,String> desired=gaps(continuous);int at=0;StringBuilder out=new StringBuilder();
  for(int i=0;i<prior.size();i++){
   String c=prior.get(i),o=original.get(i);if(!RAW.matcher(c).matches()||!RAW.matcher(o).matches()||!stem(c).equals(stem(o))||c.isEmpty()||i>0&&!mora(c.charAt(0)))return null;
   // Leading explicit punctuation is retained byte-for-byte from the already validated prior result.
   at+=stem(c).length();if(i+1==prior.size()){out.append(c);continue;}
   int t=tail(c),u=tail(o);String old=c.substring(t),initial=o.substring(u),want=desired.getOrDefault(at,"");
   // A deliberately refined clause or tag gap is authoritative. Only remove a renderer-introduced full stop or restore its source comma slash.
   if(old.equals(initial)&&!old.equals(want)){
    if(old.equals("\u3002")&&want.matches("[/+;]*")||old.equals("\u3001")&&want.equals("\u3001/"))old=want;
   }
   out.append(c,0,t).append(old);
  }
  String merged=out.toString();return RAW.matcher(merged).matches()&&stem(merged).equals(stem(continuous))&&merged.getBytes(AquesPronunciation.CP932).length<=capacity?merged:null;
 }

 static final class SpaceJoin {
  final String logical; final List<String> fallback;final Map<Integer,String> targets;
  SpaceJoin(String logical,List<String> fallback,Map<Integer,String> targets){this.logical=logical;this.fallback=fallback;this.targets=targets;}
 }
 static SpaceJoin joinSpaces(List<String> original,List<String> prior,List<String> tokens,List<Integer> literalSpaceTokens,int limit){
  if(literalSpaceTokens.isEmpty()||literalSpaceTokens.size()>64||prior.size()<2||prior.size()!=original.size()||limit>8192)return null;
  String continuous=AquesPronunciation.renderContinuousCandidate(tokens,limit);if(continuous==null||!RAW.matcher(continuous).matches())return null;
  String fullStem=stem(continuous);if(!stem(String.join("",prior)).equals(fullStem))return null;
  Map<Integer,String> desired=gaps(continuous);Set<Integer> positions=new HashSet<>();
  for(int index:literalSpaceTokens){
   if(index<0||index>=tokens.size()||!tokens.get(index).equals("\u3001/"))return null;
   // The marker closes the preceding phrase. A prefix render independently identifies its mora index.
   String prefix=AquesPronunciation.renderContinuousCandidate(tokens.subList(0,index+1),limit);
   if(prefix==null)continue;String pre=stem(prefix);if(!fullStem.startsWith(pre))return null;
   if(!pre.isEmpty()&&pre.length()<fullStem.length())positions.add(pre.length());
  }
  if(positions.isEmpty())return null;
  Map<Integer,String> targets=new HashMap<>();List<String> fallback=new ArrayList<>();StringBuilder full=new StringBuilder();int at=0;boolean fallbackSafe=true;
  for(int i=0;i<prior.size();i++){
   String c=prior.get(i),o=original.get(i);if(!RAW.matcher(c).matches()||!RAW.matcher(o).matches()||!stem(c).equals(stem(o))||c.isEmpty()||i>0&&!mora(c.charAt(0)))return null;
   at+=stem(c).length();String result=c;
   if(i+1<prior.size()&&positions.contains(at)){
    String tail=c.substring(tail(c)),initial=o.substring(tail(o)),want=desired.getOrDefault(at,"");
    // Only add the explicitly written space's slash at a renderer-produced comma seam.
    if(tail.equals(initial)&&tail.matches("\\u3001+")&&want.equals(tail+"/")){result=c+"/";targets.put(at,want);}
   }
   if(result.getBytes(AquesPronunciation.CP932).length>120)fallbackSafe=false;
   fallback.add(result);full.append(result);
  }
  String merged=full.toString();if(targets.isEmpty()||!RAW.matcher(merged).matches()||!stem(merged).equals(fullStem)||merged.getBytes(AquesPronunciation.CP932).length>limit)return null;
  return new SpaceJoin(merged,fallbackSafe?fallback:null,targets);
 }
 /** Preserve previously validated nonspace continuation repairs. Only append the missing
  * source-aligned slash to an existing identical comma sequence; never alter punctuation. */
 static String applySpaces(String existing,Map<Integer,String> targets,int limit){
  if(existing==null||!RAW.matcher(existing).matches())return null;
  StringBuilder out=new StringBuilder(),gap=new StringBuilder();int at=0,seen=0;
  for(int i=0;i<=existing.length();i++){
   char c=i<existing.length()?existing.charAt(i):0;
   if(i<existing.length()&&!mora(c)){gap.append(c);continue;}
   String want=targets.get(at),g=gap.toString();
   if(want!=null){if(!g.equals(want)&&!want.equals(g+"/"))return null;out.append(want);seen++;}else out.append(g);
   gap.setLength(0);if(i<existing.length()){out.append(c);at++;}
  }
  String result=out.toString();return seen==targets.size()&&result.getBytes(AquesPronunciation.CP932).length<=limit?result:null;
 }
 private LongPartContinuation(){}
}
