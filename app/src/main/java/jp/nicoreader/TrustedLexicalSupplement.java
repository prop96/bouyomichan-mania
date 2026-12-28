
package jp.nicoreader;
import java.util.*;
import com.atilika.kuromoji.ipadic.Token;
/** Small independently verified Windows-compatible lexical supplement.
 * Surface candidates are self-authored; local licensed analyzer was only a discovery cross-check.
 * No sentence entries; exact surface and exact original POS/reading/token provenance. */
final class TrustedLexicalSupplement {
 static final class Atom {
  final String surface,reading,pos,sub;final boolean known;
  Atom(String s,boolean k,String r,String p,String b){surface=s;known=k;reading=r;pos=p;sub=b;}
  boolean matches(Token t){return surface.equals(t.getSurface())&&known==t.isKnown()&&reading.equals(t.getReading())&&pos.equals(t.getPartOfSpeechLevel1())&&sub.equals(t.getPartOfSpeechLevel2());}
 }
 static final class Entry {
  final String surface,reading;final Atom[] tokens;
  Entry(String s,String r,Atom... p){surface=s;reading=r;tokens=p;}
 }
 // User-confirmed ordinary noun. This entry is independent of experimental context decoding.
 private static final Entry SNOW_ROAD=new Entry("\u96ea\u9053","\u3086\u304d\u307f\u3061",new Atom("\u96ea",true,"\u30e6\u30ad","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u9053",true,"\u30c9\u30a6","\u540d\u8a5e","\u63a5\u5c3e"));
 static Entry matchSnowRoad(String text,List<Token> tokens,int index){
  if(index+2>tokens.size())return null;
  Token first=tokens.get(index),second=tokens.get(index+1);
  int at=first.getPosition(),end=at+2;
  if(at<0||end>text.length()||!text.regionMatches(at,SNOW_ROAD.surface,0,2)||second.getPosition()!=at+1)return null;
  if(!SNOW_ROAD.tokens[0].matches(first)||!SNOW_ROAD.tokens[1].matches(second))return null;
  // Do not infer a longer compound or personal name.
  if(at>0&&Character.UnicodeScript.of(text.codePointBefore(at))==Character.UnicodeScript.HAN||end<text.length()&&Character.UnicodeScript.of(text.codePointAt(end))==Character.UnicodeScript.HAN)return null;
  if(index+2<tokens.size()){
   Token following=tokens.get(index+2);
   if(following.getPosition()==end&&Set.of("\u3055\u3093","\u3055\u307e","\u69d8","\u541b","\u304f\u3093","\u3061\u3083\u3093","\u6c0f").contains(following.getSurface()))return null;
  }
  return SNOW_ROAD;
 }
 private static final Entry[] ITEMS={
  new Entry("\u4e00\u6669\u4e2d","\u3072\u3068\u3070\u3093\u3058\u3085\u3046",new Atom("\u4e00",true,"\u30a4\u30c1","\u540d\u8a5e","\u6570"),new Atom("\u6669",true,"\u30d0\u30f3","\u540d\u8a5e","\u63a5\u5c3e"),new Atom("\u4e2d",true,"\u30c1\u30e5\u30a6","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u6570\u65e5\u5f8c","\u3059\u3046\u3058\u3064\u3054",new Atom("\u6570",true,"\u30b9\u30a6","\u540d\u8a5e","\u6570"),new Atom("\u65e5",true,"\u30cb\u30c1","\u540d\u8a5e","\u63a5\u5c3e"),new Atom("\u5f8c",true,"\u30b4","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u6570\u65e5\u524d","\u3059\u3046\u3058\u3064/\u307e\u3048",new Atom("\u6570",true,"\u30b9\u30a6","\u540d\u8a5e","\u6570"),new Atom("\u65e5",true,"\u30cb\u30c1","\u540d\u8a5e","\u63a5\u5c3e"),new Atom("\u524d",true,"\u30de\u30a8","\u540d\u8a5e","\u526f\u8a5e\u53ef\u80fd")),
  new Entry("\u4f55\u7a2e\u985e","\u306a\u3093+\u3057\u3085\u308b\u3044",new Atom("\u4f55",true,"\u30ca\u30cb","\u540d\u8a5e","\u4ee3\u540d\u8a5e"),new Atom("\u7a2e\u985e",true,"\u30b7\u30e5\u30eb\u30a4","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u4e00\u8a00\u4e00\u53e5","\u3044\u3061\u3054\u3093/\u3044\u3063\u304f",new Atom("\u4e00\u8a00",true,"\u30d2\u30c8\u30b3\u30c8","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u4e00",true,"\u30a4\u30c1","\u540d\u8a5e","\u6570"),new Atom("\u53e5",true,"\u30af","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u4f55\u8272","\u306a\u306b\u3044\u308d",new Atom("\u4f55",true,"\u30ca\u30cb","\u540d\u8a5e","\u4ee3\u540d\u8a5e"),new Atom("\u8272",true,"\u30b7\u30e7\u30af","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u660e\u5f8c\u65e5","\u3042\u3055\u3063\u3066",new Atom("\u660e\u5f8c\u65e5",true,"\u30df\u30e7\u30a6\u30b4\u30cb\u30c1","\u540d\u8a5e","\u526f\u8a5e\u53ef\u80fd")),
  new Entry("\u4eca\u65e5\u4e2d","\u304d\u3087'\u3046/\u3058\u3085\u3046",new Atom("\u4eca\u65e5",true,"\u30ad\u30e7\u30a6","\u540d\u8a5e","\u526f\u8a5e\u53ef\u80fd"),new Atom("\u4e2d",true,"\u30ca\u30ab","\u540d\u8a5e","\u975e\u81ea\u7acb")),
  new Entry("\u4eca\u65e5\u4e2d","\u304d\u3087'\u3046/\u3058\u3085\u3046",new Atom("\u4eca\u65e5",true,"\u30ad\u30e7\u30a6","\u540d\u8a5e","\u526f\u8a5e\u53ef\u80fd"),new Atom("\u4e2d",true,"\u30c1\u30e5\u30a6","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u5f8c\u3005","\u306e\u3061\u306e\u3061",new Atom("\u5f8c\u3005",true,"\u30a2\u30c8\u30a2\u30c8","\u540d\u8a5e","\u526f\u8a5e\u53ef\u80fd")),
  new Entry("\u65e5\u4e2d","\u306b\u3063\u3061\u3085\u3046",new Atom("\u65e5",true,"\u30cb\u30c1","\u540d\u8a5e","\u56fa\u6709\u540d\u8a5e"),new Atom("\u4e2d",true,"\u30c1\u30e5\u30a6","\u540d\u8a5e","\u56fa\u6709\u540d\u8a5e")),
  new Entry("\u4e00\u6669","\u3072\u3068\u3070\u3093",new Atom("\u4e00",true,"\u30a4\u30c1","\u540d\u8a5e","\u6570"),new Atom("\u6669",true,"\u30d0\u30f3","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u4e00\u901a\u308a","\u3072\u3068\u3068\u304a\u308a",new Atom("\u4e00",true,"\u30a4\u30c1","\u540d\u8a5e","\u6570"),new Atom("\u901a\u308a",true,"\u30c8\u30aa\u30ea","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u610f\u5473\u6df1","\u3044\u307f\u3057\u3093",new Atom("\u610f\u5473",true,"\u30a4\u30df","\u540d\u8a5e","\u30b5\u5909\u63a5\u7d9a"),new Atom("\u6df1",true,"\u30d5\u30ab","\u5f62\u5bb9\u8a5e","\u81ea\u7acb")),
  new Entry("\u5225\u8179","\u3079\u3064\u3070\u3089",new Atom("\u5225",true,"\u30d9\u30c4","\u63a5\u982d\u8a5e","\u540d\u8a5e\u63a5\u7d9a"),new Atom("\u8179",true,"\u30cf\u30e9","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u5225\u3005","\u3079\u3064\u3079\u3064",new Atom("\u5225",true,"\u30d9\u30c4","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u3005",true,"\u3005","\u8a18\u53f7","\u4e00\u822c")),
  new Entry("\u4eba\u6c17\u8005","\u306b\u3093\u304d/\u3082\u306e",new Atom("\u4eba\u6c17",true,"\u30cb\u30f3\u30ad","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u8005",true,"\u30b7\u30e3","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u4eba\u5fb3","\u3058\u3093\u3068\u304f",new Atom("\u4eba\u5fb3",true,"\u30cb\u30f3\u30c8\u30af","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u7c73\u7c92","\u3053\u3081\u3064\u3076",new Atom("\u7c73",true,"\u30d9\u30a4","\u540d\u8a5e","\u56fa\u6709\u540d\u8a5e"),new Atom("\u7c92",true,"\u30c4\u30d6","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u98df\u7528\u6cb9","\u3057\u3087\u304f\u3088\u3046\u3042\u3076\u3089",new Atom("\u98df\u7528",true,"\u30b7\u30e7\u30af\u30e8\u30a6","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u6cb9",true,"\u30e6","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u5e8a\u677f","\u3086\u304b\u3044\u305f",new Atom("\u5e8a\u677f",true,"\u30c8\u30b3\u30a4\u30bf","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u624b\u6d17\u3044\u5834","\u3066\u3042\u3089\u3044/\u3070",new Atom("\u624b\u6d17\u3044",true,"\u30c6\u30a2\u30e9\u30a4","\u540d\u8a5e","\u30b5\u5909\u63a5\u7d9a"),new Atom("\u5834",true,"\u30b8\u30e7\u30a6","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u8131\u8863\u6240","\u3060\u3064\u3044/\u3058\u3087",new Atom("\u8131\u8863",true,"\u30c0\u30c4\u30a4","\u540d\u8a5e","\u30b5\u5909\u63a5\u7d9a"),new Atom("\u6240",true,"\u30b7\u30e7","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u53d6\u308a\u76bf","\u3068\u308a/\u3056\u3089",new Atom("\u53d6\u308a",true,"\u30c8\u30ea","\u52d5\u8a5e","\u81ea\u7acb"),new Atom("\u76bf",true,"\u30b5\u30e9","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u6df1\u76bf","\u3075\u304b\u3056\u3089",new Atom("\u6df1",true,"\u30d5\u30ab","\u5f62\u5bb9\u8a5e","\u81ea\u7acb"),new Atom("\u76bf",true,"\u30b5\u30e9","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u4f5c\u696d\u5834","\u3055\u304e\u3087\u3046/\u3058\u3087\u3046",new Atom("\u4f5c\u696d\u5834",true,"\u30b5\u30ae\u30e7\u30a6\u30d0","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u4e00\u672c\u9053","\u3044\u3063\u307d\u3093\u307f\u3061",new Atom("\u4e00",true,"\u30a4\u30c1","\u540d\u8a5e","\u6570"),new Atom("\u672c\u9053",true,"\u30db\u30f3\u30c9\u30a6","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u7a7a\u5ba4","\u304f\u3046\u3057\u3064",new Atom("\u7a7a",true,"\u30bd\u30e9","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u5ba4",true,"\u30b7\u30c4","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u884c\u304d\u6b62\u307e\u308a","\u3044\u304d\u3069\u307e\u308a",new Atom("\u884c\u304d\u6b62\u307e\u308a",true,"\u30e6\u30ad\u30c9\u30de\u30ea","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u53d7\u9818\u5370","\u3058\u3085\u308a\u3087\u3046\u3044\u3093",new Atom("\u53d7\u9818",true,"\u30b8\u30e5\u30ea\u30e7\u30a6","\u540d\u8a5e","\u30b5\u5909\u63a5\u7d9a"),new Atom("\u5370",true,"\u30b7\u30eb\u30b7","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u51fa\u5f35\u6240","\u3057\u3085\u3063\u3061\u3087\u3046/\u3058\u3087",new Atom("\u51fa\u5f35\u6240",true,"\u30b7\u30e5\u30c3\u30c1\u30e7\u30a6\u30b7\u30e7","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u8aad\u307f\u4eee\u540d","\u3088\u307f/\u304c\u306a",new Atom("\u8aad\u307f",true,"\u30e8\u30df","\u52d5\u8a5e","\u81ea\u7acb"),new Atom("\u4eee\u540d",true,"\u30ab\u30e1\u30a4","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u632f\u308a\u4eee\u540d","\u3075\u308a\u304c\u306a",new Atom("\u632f\u308a",true,"\u30d5\u30ea","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u4eee\u540d",true,"\u30ab\u30e1\u30a4","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u9ad8\u97f3","\u3053\u3046\u304a\u3093",new Atom("\u9ad8\u97f3",true,"\u30bf\u30ab\u30cd","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u716e\u9b5a","\u306b\u3056\u304b\u306a",new Atom("\u716e",true,"\u30cb","\u52d5\u8a5e","\u81ea\u7acb"),new Atom("\u9b5a",true,"\u30ae\u30e7","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u51fa\u6765\u7acb\u3066","\u3067\u304d\u305f\u3066",new Atom("\u51fa\u6765",true,"\u30c7\u30ad","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u7acb\u3066",true,"\u30c0\u30c6","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u98f2\u307f\u9803","\u306e\u307f\u3054\u308d",new Atom("\u98f2\u307f",true,"\u30ce\u30df","\u52d5\u8a5e","\u81ea\u7acb"),new Atom("\u9803",true,"\u30b3\u30ed","\u540d\u8a5e","\u975e\u81ea\u7acb")),
  new Entry("\u98df\u3079\u5fdc\u3048","\u305f\u3079/\u3054\u305f\u3048",new Atom("\u98df\u3079",true,"\u30bf\u30d9","\u52d5\u8a5e","\u81ea\u7acb"),new Atom("\u5fdc\u3048",true,"\u30b3\u30bf\u30a8","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u7269\u5e72\u3057\u7aff","\u3082\u306e\u307b\u3057/\u3056\u304a",new Atom("\u7269\u5e72\u3057",true,"\u30e2\u30ce\u30db\u30b7","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u7aff",true,"\u30b5\u30aa","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u53d7\u53d6\u4eba","\u3046\u3051\u3068\u308a/\u306b\u3093",new Atom("\u53d7\u53d6",true,"\u30a6\u30b1\u30c8\u30ea","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u4eba",true,"\u30b8\u30f3","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u4e00\u76ee\u60da\u308c","\u3072\u3068\u3081/\u307c\u308c",new Atom("\u4e00\u76ee",true,"\u30d2\u30c8\u30e1","\u526f\u8a5e","\u4e00\u822c"),new Atom("\u60da\u308c",true,"\u30db\u30ec","\u52d5\u8a5e","\u81ea\u7acb")),
  new Entry("\u5e74\u6708","\u306d\u3093\u3052\u3064",new Atom("\u5e74\u6708",true,"\u30c8\u30b7\u30c4\u30ad","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u884c\u697d\u65e5\u548c","\u3053\u3046\u3089\u304f/\u3073\u3088\u308a",new Atom("\u884c\u697d",true,"\u30b3\u30a6\u30e9\u30af","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u65e5\u548c",true,"\u30d2\u30e8\u30ea","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u6563\u6b69\u65e5\u548c","\u3055\u3093\u307d/\u3073\u3088\u308a",new Atom("\u6563\u6b69",true,"\u30b5\u30f3\u30dd","\u540d\u8a5e","\u30b5\u5909\u63a5\u7d9a"),new Atom("\u65e5\u548c",true,"\u30d2\u30e8\u30ea","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u6d17\u6fef\u65e5\u548c","\u305b\u3093\u305f\u304f/\u3073\u3088\u308a",new Atom("\u6d17\u6fef",true,"\u30bb\u30f3\u30bf\u30af","\u540d\u8a5e","\u30b5\u5909\u63a5\u7d9a"),new Atom("\u65e5\u548c",true,"\u30d2\u30e8\u30ea","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u767d\u9aea","\u3057\u3089\u304c",new Atom("\u767d\u9aea",true,"\u30cf\u30af\u30cf\u30c4","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u725b\u4e3c","\u304e\u3085\u3046\u3069\u3093",new Atom("\u725b",true,"\u30a6\u30b7","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u4e3c",true,"\u30c9\u30f3\u30d6\u30ea","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u6d17\u6fef\u7269","\u305b\u3093\u305f\u304f\u3082\u306e",new Atom("\u6d17\u6fef",true,"\u30bb\u30f3\u30bf\u30af","\u540d\u8a5e","\u30b5\u5909\u63a5\u7d9a"),new Atom("\u7269",true,"\u30d6\u30c4","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u89aa\u5b50\u4e3c","\u304a\u3084\u3053\u3069\u3093",new Atom("\u89aa\u5b50",true,"\u30aa\u30e4\u30b3","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u4e3c",true,"\u30c9\u30f3\u30d6\u30ea","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u6d77\u9bae\u4e3c","\u304b\u3044\u305b\u3093\u3069\u3093",new Atom("\u6d77\u9bae",true,"\u30ab\u30a4\u30bb\u30f3","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u4e3c",true,"\u30c9\u30f3\u30d6\u30ea","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u90e8\u5c4b\u5e72\u3057","\u3078\u3084/\u307c\u3057",new Atom("\u90e8\u5c4b",true,"\u30d8\u30e4","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u5e72\u3057",true,"\u30db\u30b7","\u52d5\u8a5e","\u81ea\u7acb")),
  new Entry("\u5916\u5e72\u3057","\u305d\u3068/\u307c\u3057",new Atom("\u5916",true,"\u30bd\u30c8","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u5e72\u3057",true,"\u30db\u30b7","\u52d5\u8a5e","\u81ea\u7acb")),
  new Entry("\u6d17\u9762\u6240","\u305b\u3093\u3081\u3093/\u3058\u3087",new Atom("\u6d17\u9762",true,"\u30bb\u30f3\u30e1\u30f3","\u540d\u8a5e","\u30b5\u5909\u63a5\u7d9a"),new Atom("\u6240",true,"\u30b7\u30e7","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u885d\u52d5\u8cb7\u3044","\u3057\u3087\u3046\u3069\u3046/\u304c\u3044",new Atom("\u885d\u52d5",true,"\u30b7\u30e7\u30a6\u30c9\u30a6","\u540d\u8a5e","\u30b5\u5909\u63a5\u7d9a"),new Atom("\u8cb7\u3044",true,"\u30ab\u30a4","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u8a70\u66ff\u3048","\u3064\u3081\u304b\u3048",new Atom("\u8a70",true,"\u30c4\u30e1","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u66ff\u3048",true,"\u30ac\u30a8","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u524d\u67a0","\u307e\u3048/\u308f\u304f",new Atom("\u524d",true,"\u30bc\u30f3","\u63a5\u982d\u8a5e","\u540d\u8a5e\u63a5\u7d9a"),new Atom("\u67a0",true,"\u30ef\u30af","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u6ed1\u820c","\u304b\u3064\u305c\u3064",new Atom("\u6ed1",true,"\u30ca\u30e1\u30e9","\u540d\u8a5e","\u56fa\u6709\u540d\u8a5e"),new Atom("\u820c",true,"\u30b7\u30bf","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u8aa4\u5909\u63db","\u3054\u3078\u3093\u304b\u3093",new Atom("\u8aa4",true,"\u30a2\u30e4\u30de","\u52d5\u8a5e","\u81ea\u7acb"),new Atom("\u5909\u63db",true,"\u30d8\u30f3\u30ab\u30f3","\u540d\u8a5e","\u30b5\u5909\u63a5\u7d9a")),
  new Entry("\u521d\u898b\u3055\u3093","\u3057\u3087\u3051\u3093/\u3055\u3093",new Atom("\u521d",true,"\u30cf\u30c4","\u63a5\u982d\u8a5e","\u540d\u8a5e\u63a5\u7d9a"),new Atom("\u898b",true,"\u30df","\u52d5\u8a5e","\u81ea\u7acb"),new Atom("\u3055",true,"\u30b5","\u540d\u8a5e","\u63a5\u5c3e"),new Atom("\u3093",true,"\u30f3","\u52a9\u8a5e","\u7d42\u52a9\u8a5e")),
  new Entry("\u521d\u898b\u3055\u3093","\u3057\u3087\u3051\u3093/\u3055\u3093",new Atom("\u521d",true,"\u30cf\u30c4","\u63a5\u982d\u8a5e","\u540d\u8a5e\u63a5\u7d9a"),new Atom("\u898b",true,"\u30df","\u52d5\u8a5e","\u81ea\u7acb"),new Atom("\u3055",true,"\u30b5","\u540d\u8a5e","\u63a5\u5c3e"),new Atom("\u3093",true,"\u30f3","\u540d\u8a5e","\u975e\u81ea\u7acb")),
  new Entry("\u98df\u6d17\u6a5f","\u3057\u3087\u304f\u305b\u3093\u304d",new Atom("\u98df",true,"\u30b7\u30e7\u30af","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u6d17",true,"\u30a2\u30e9\u30a4","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u6a5f",true,"\u30ad","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u9664\u6e7f\u6a5f","\u3058\u3087\u3057\u3064\u304d",new Atom("\u9664",true,"\u30b8\u30e7","\u540d\u8a5e","\u30b5\u5909\u63a5\u7d9a"),new Atom("\u6e7f",true,"\u30b7\u30e1","\u52d5\u8a5e","\u81ea\u7acb"),new Atom("\u6a5f",true,"\u30ad","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u9664\u6e7f\u6a5f","\u3058\u3087\u3057\u3064\u304d",new Atom("\u9664",true,"\u30b8\u30e7","\u540d\u8a5e","\u30b5\u5909\u63a5\u7d9a"),new Atom("\u6e7f",true,"\u30b7\u30e1","\u52d5\u8a5e","\u81ea\u7acb"),new Atom("\u6a5f",true,"\u30ad","\u540d\u8a5e","\u975e\u81ea\u7acb")),
  new Entry("\u9664\u6e7f\u6a5f","\u3058\u3087\u3057\u3064\u304d",new Atom("\u9664",true,"\u30b8\u30e7","\u540d\u8a5e","\u30b5\u5909\u63a5\u7d9a"),new Atom("\u6e7f",true,"\u30b7\u30e1","\u52d5\u8a5e","\u81ea\u7acb"),new Atom("\u6a5f",true,"\u30ad","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u65e2\u8996\u611f","\u304d\u3057\u304b\u3093",new Atom("\u65e2",true,"\u30b9\u30f3\u30c7","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u8996",true,"\u30b7","\u540d\u8a5e","\u63a5\u5c3e"),new Atom("\u611f",true,"\u30ab\u30f3","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u8aa4\u9001\u4fe1","\u3054\u305d\u3046\u3057\u3093",new Atom("\u8aa4",true,"\u30a2\u30e4\u30de","\u52d5\u8a5e","\u81ea\u7acb"),new Atom("\u9001\u4fe1",true,"\u30bd\u30a6\u30b7\u30f3","\u540d\u8a5e","\u30b5\u5909\u63a5\u7d9a")),
  new Entry("\u591c\u66f4\u304b\u3057","\u3088\u3075\u304b\u3057",new Atom("\u591c",true,"\u30e8\u30eb","\u540d\u8a5e","\u526f\u8a5e\u53ef\u80fd"),new Atom("\u66f4\u304b\u3057",true,"\u30d5\u30ab\u30b7","\u52d5\u8a5e","\u81ea\u7acb")),
  new Entry("\u540c\u63a5","\u3069'\u3046/\u305b\u3064",new Atom("\u540c",true,"\u30c9\u30a6","\u63a5\u982d\u8a5e","\u540d\u8a5e\u63a5\u7d9a"),new Atom("\u63a5",true,"\u30bb\u30c3","\u540d\u8a5e","\u30b5\u5909\u63a5\u7d9a")),
  new Entry("\u521d\u898b","\u3057\u3087\u3051\u3093",new Atom("\u521d",true,"\u30cf\u30c4","\u63a5\u982d\u8a5e","\u540d\u8a5e\u63a5\u7d9a"),new Atom("\u898b",true,"\u30df","\u52d5\u8a5e","\u81ea\u7acb")),
  new Entry("\u6d88\u81ed\u5264","\u3057\u3087\u3046\u3057\u3085\u3046\u3056\u3044",new Atom("\u6d88",true,"\u30b7\u30e7\u30a6","\u63a5\u982d\u8a5e","\u540d\u8a5e\u63a5\u7d9a"),new Atom("\u81ed",true,"\u30cb\u30aa\u30a4","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u5264",true,"\u30b6\u30a4","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u8a66\u7740\u5ba4","\u3057\u3061\u3083\u304f\u3057\u3064",new Atom("\u8a66",false,"*","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u7740",true,"\u30ae","\u540d\u8a5e","\u63a5\u5c3e"),new Atom("\u5ba4",true,"\u30b7\u30c4","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u76ee\u4e00\u676f","\u3081/\u3044\u3063\u3071\u3044",new Atom("\u76ee",true,"\u30e1","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u4e00",true,"\u30a4\u30c1","\u540d\u8a5e","\u6570"),new Atom("\u676f",true,"\u30cf\u30a4","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u65e5\u713c\u3051\u6b62\u3081","\u3072\u3084\u3051/\u3069\u3081",new Atom("\u65e5\u713c\u3051",true,"\u30d2\u30e4\u30b1","\u540d\u8a5e","\u30b5\u5909\u63a5\u7d9a"),new Atom("\u6b62\u3081",true,"\u30c8\u30e1","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u53ce\u7d0d\u68da","\u3057\u3085\u3046\u306e\u3046/\u3060\u306a",new Atom("\u53ce\u7d0d",true,"\u30b7\u30e5\u30a6\u30ce\u30a6","\u540d\u8a5e","\u30b5\u5909\u63a5\u7d9a"),new Atom("\u68da",true,"\u30bf\u30ca","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u98a8\u5442\u5834","\u3075\u308d/\u3070",new Atom("\u98a8\u5442",true,"\u30d5\u30ed","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u5834",true,"\u30b8\u30e7\u30a6","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u66ff\u3048\u5203","\u304b\u3048\u3070",new Atom("\u66ff\u3048",true,"\u30ab\u30a8","\u52d5\u8a5e","\u81ea\u7acb"),new Atom("\u5203",true,"\u30cf","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u56de\u6570\u5238\u58f2\u5834","\u304b\u3044\u3059\u3046\u3051\u3093/\u3046\u308a\u3070",new Atom("\u56de\u6570",true,"\u30ab\u30a4\u30b9\u30a6","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u5238\u58f2",true,"\u30b1\u30f3\u30d0\u30a4","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u5834",true,"\u30b8\u30e7\u30a6","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u6b6f\u9593\u30d6\u30e9\u30b7","\u3057\u304b\u3093\u3076\u3089\u3057",new Atom("\u6b6f",true,"\u30cf","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u9593",true,"\u30ab\u30f3","\u540d\u8a5e","\u63a5\u5c3e"),new Atom("\u30d6\u30e9\u30b7",true,"\u30d6\u30e9\u30b7","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u9aea\u7559\u3081","\u304b\u307f/\u3069\u3081",new Atom("\u9aea",true,"\u30ab\u30df","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u7559\u3081",true,"\u30c8\u30e1","\u540d\u8a5e","\u4e00\u822c")),
  new Entry("\u58f0\u639b\u3051","\u3053\u3048/\u304c\u3051",new Atom("\u58f0",true,"\u30b3\u30a8","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u639b\u3051",true,"\u30ab\u30b1","\u540d\u8a5e","\u63a5\u5c3e")),
  new Entry("\u722a\u5207\u308a","\u3064\u3081\u304d\u308a",new Atom("\u722a",true,"\u30c4\u30e1","\u540d\u8a5e","\u4e00\u822c"),new Atom("\u5207\u308a",true,"\u30ae\u30ea","\u540d\u8a5e","\u63a5\u5c3e"))
 };
 static Entry match(String text,List<Token> tokens,int index){
  Token first=tokens.get(index);int at=first.getPosition();if(at<0)return null;
  for(Entry e:ITEMS){
   int end=at+e.surface.length();
   if(index+e.tokens.length>tokens.size()||end>text.length()||!text.regionMatches(at,e.surface,0,e.surface.length()))continue;
   // Do not guess the reading of a longer attached kanji compound.
   if(at>0&&Character.UnicodeScript.of(text.codePointBefore(at))==Character.UnicodeScript.HAN||end<text.length()&&Character.UnicodeScript.of(text.codePointAt(end))==Character.UnicodeScript.HAN)continue;
   int offset=at;boolean ok=true;
   for(int i=0;i<e.tokens.length;i++){
    Token t=tokens.get(index+i);if(t.getPosition()!=offset||!e.tokens[i].matches(t)){ok=false;break;}offset+=e.tokens[i].surface.length();
   }
   if(ok&&offset==end)return e;
  }
  return null;
 }
 private TrustedLexicalSupplement(){}
}
