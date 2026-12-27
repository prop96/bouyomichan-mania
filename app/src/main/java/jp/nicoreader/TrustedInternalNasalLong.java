package jp.nicoreader;

import java.util.*;
import java.util.regex.Pattern;
/** Restore explicit, internal nasal prolongation only when all literal moras align. */
final class TrustedInternalNasalLong {
 private static final Pattern SOURCE=Pattern.compile("[\\u3041-\\u3096\\u30a1-\\u30fa\\u30fc\\u3001\\u3002!?\\uFF01\\uFF1F \\u3000]{2,100}");
 private static final Pattern OUTPUT=Pattern.compile("[\\u3041-\\u3096\\u30a1-\\u30fa\\u30fc'+/\\u3001\\u3002\\uFF1F]+");
 private TrustedInternalNasalLong(){}
 private static boolean literal(char c){return (c>='\u3041'&&c<='\u3096')||(c>='\u30a1'&&c<='\u30fa')||c=='\u30fc';}
 private static boolean safeInitial(char c){
  return literal(c)&&c!='\u30fc'&&"\u3041\u3043\u3045\u3047\u3049\u3063\u3083\u3085\u3087\u308e\u30a1\u30a3\u30a5\u30a7\u30a9\u30c3\u30e3\u30e5\u30e7\u30ee".indexOf(c)<0;
 }
 private static boolean nasal(char c){return c=='\u3093'||c=='\u30f3';}
 static List<String> repair(String source,List<String> prior,WordReadings words){
  if(prior.size()!=1||source.indexOf('\u30fc')<0||!SOURCE.matcher(source).matches())return prior;
  String previous=prior.get(0);if(!OUTPUT.matcher(previous).matches())return prior;
  // A literal dictionary substitution remains authoritative.
  for(int i=0;i<source.length();i++)if(words.find(source,i,true,"")!=null)return prior;
  StringBuilder expected=new StringBuilder(),actual=new StringBuilder();
  LinkedHashMap<Integer,String> inserts=new LinkedHashMap<>();Set<Integer> join=new HashSet<>(),optionalSokuon=new HashSet<>();
  for(int i=0;i<source.length();i++){
   char c=source.charAt(i);if(!literal(c))continue;
   expected.append(AquesPronunciation.folded(c));
   // Existing renderer may write a phrase-final small tsu as an accent or silence,
   // but it may never disappear inside a normal lexical mora.
   if(c=='\u3063'||c=='\u30c3'){
    int q=i+1;while(q<source.length()&&(source.charAt(q)=='\u3063'||source.charAt(q)=='\u30c3'))q++;
    if(q<source.length()&&"!?\uFF01\uFF1F\u3001\u3002".indexOf(source.charAt(q))>=0)optionalSokuon.add(expected.length()-1);
   }
   if(!nasal(c)||i+1>=source.length()||source.charAt(i+1)!='\u30fc')continue;
   int e=i+1;while(e<source.length()&&source.charAt(e)=='\u30fc')e++;
   int count=e-i-1;if(count>24)return prior;
   boolean internal=false;for(int q=e;q<source.length();q++)if(literal(source.charAt(q))&&source.charAt(q)!='\u30fc'){internal=true;break;}
   if(!internal)continue;
   int mora=expected.length()-1;inserts.put(mora,source.substring(i+1,e));if(e<source.length()&&literal(source.charAt(e)))join.add(mora);
   i=e-1;
  }
  if(inserts.isEmpty())return prior;
  for(int i=0;i<previous.length();i++){char c=previous.charAt(i);if(literal(c))actual.append(AquesPronunciation.folded(c));}
  Map<Integer,String> alignedInserts=new HashMap<>();Set<Integer> alignedJoin=new HashSet<>();int actualAt=0;
  for(int q=0;q<expected.length();q++){
   if(actualAt>=actual.length()||expected.charAt(q)!=actual.charAt(actualAt)){
    if(optionalSokuon.contains(q))continue;
    return prior;
   }
   if(inserts.containsKey(q)){alignedInserts.put(actualAt,inserts.get(q));if(join.contains(q))alignedJoin.add(actualAt);}
   actualAt++;
  }
  if(actualAt!=actual.length()||alignedInserts.size()!=inserts.size())return prior;
  StringBuilder repaired=new StringBuilder();int mora=-1;
  for(int i=0;i<previous.length();i++){
   char c=previous.charAt(i);repaired.append(c);if(!literal(c))continue;
   String marks=alignedInserts.get(++mora);if(marks==null)continue;
   repaired.append(marks);
   if(alignedJoin.contains(mora)&&i+1<previous.length()&&(previous.charAt(i+1)=='+'||previous.charAt(i+1)=='/'))i++;
  }
  String result=repaired.toString();
  if(result.getBytes(AquesPronunciation.CP932).length<=AquesPronunciation.MAX_CHUNK_BYTES)return Collections.singletonList(result);
  // Never enlarge the DLL limit. Only reuse already-present complete sentence stops;
  // no artificial seam, mora deletion, or pause insertion is allowed.
  List<String> chunks=new ArrayList<>();int start=0;
  while(start<result.length()){
   int size=0,safe=-1,end=start;
   while(end<result.length()){
    char c=result.charAt(end);int bytes=String.valueOf(c).getBytes(AquesPronunciation.CP932).length;
    if(size+bytes>AquesPronunciation.MAX_CHUNK_BYTES)break;
    size+=bytes;end++;
    if(c=='\u3002'&&end<result.length()&&safeInitial(result.charAt(end)))safe=end;
   }
   if(end==result.length()){chunks.add(result.substring(start));break;}
   if(safe<=start)return prior;
   chunks.add(result.substring(start,safe));start=safe;
   if(chunks.size()>8)return prior;
  }
  return result.contentEquals(String.join("",chunks))?chunks:prior;
 }
}
