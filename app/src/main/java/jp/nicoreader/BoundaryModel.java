package jp.nicoreader;
import java.io.*;
import java.util.*;
import com.atilika.kuromoji.ipadic.*;

final class BoundaryModel {
 private final Map<Long,float[]> weights;
 private final Tokenizer tokenizer;
 private BoundaryModel(Map<Long,float[]> w,Tokenizer t){weights=w;tokenizer=t;}
 static BoundaryModel load(InputStream stream,Tokenizer tokenizer)throws IOException {
  if(stream==null)throw new IOException("missing boundary model");
  try(DataInputStream in=new DataInputStream(new BufferedInputStream(stream))){
   if(in.readInt()!=0x424e4432)throw new IOException("invalid model");
   int n=in.readInt();if(n<1||n>100000)throw new IOException("invalid model size");
   float scale=in.readFloat();if(!Float.isFinite(scale)||scale<=0||scale>1)throw new IOException("invalid scale");
   Map<Long,float[]> map=new HashMap<>(n*2);
   for(int i=0;i<n;i++){
    long k=in.readLong();float[] w={in.readByte()*scale,in.readByte()*scale,in.readByte()*scale,in.readByte()*scale};
    if(!Float.isFinite(w[0])||!Float.isFinite(w[1])||!Float.isFinite(w[2])||!Float.isFinite(w[3])||map.put(k,w)!=null)throw new IOException("invalid model record");
   }
   if(in.read()!=-1)throw new IOException("model trailing bytes");
   return new BoundaryModel(map,tokenizer);
  }
 }
 private static void key(StringBuilder b,Object o){
  if(o instanceof Object[]){b.append('[');for(Object x:(Object[])o)key(b,x);b.append(']');}
  else if(o instanceof Boolean)b.append((Boolean)o?"B1":"B0");
  else if(o instanceof Integer)b.append('I').append(o).append(';');
  else{String s=(String)o;b.append('S').append(s.length()).append(':').append(s);}
 }
 private void add(float[] z,Object... a){
  StringBuilder b=new StringBuilder();key(b,a);long h=0xcbf29ce484222325L;
  for(int i=0;i<b.length();i++)h=(h^b.charAt(i))*0x100000001b3L;
  float[] w=weights.get(h);if(w!=null)for(int i=0;i<4;i++)z[i]+=w[i];
 }
 private static String script(String s){
  if(s.matches(".*[一-龯].*"))return "K";
  if(s.matches("[ァ-ヺー]+"))return "T";
  if(s.matches("[ぁ-ゖー]+"))return "H";
  return "O";
 }
 private static class A {
  int n,li,lr;String sc,pos,sub,ct,cf;
  A(int n,int li,int lr,String sc,Token t){this.n=n;this.li=li;this.lr=lr;this.sc=sc;pos=t.getPartOfSpeechLevel1();sub=t.getPartOfSpeechLevel2();ct=t.getConjugationType();cf=t.getConjugationForm();}
 }
 private List<A> align(String text,String ch){
  List<A> a=new ArrayList<>();StringBuilder whole=new StringBuilder();int n=0;
  for(Token t:tokenizer.tokenize(SingleVoice.halfSpeech(text))){
   String surf=t.getSurface(),p=t.getReading();
   if(p==null||p.equals("*"))p=t.getPronunciation();if(p==null||p.equals("*"))p=surf;
   String y=WordReadings.kana(p,false);
   if(t.getPartOfSpeechLevel1().equals("助詞")){if(surf.equals("は"))y="わ";else if(surf.equals("へ"))y="え";}
   else if(surf.equals("こんにちは")||surf.equals("こんばんは"))y=y.substring(0,y.length()-1)+"わ";
   if(y.isEmpty())continue;
   String sc=script(surf);for(int i=0;i<y.length();i++)a.add(new A(n,i,y.length()-1-i,sc,t));
   whole.append(y);n++;
  }
  return whole.toString().equals(ch)?a:null;
 }
 private static int label(String g){return g.isEmpty()?0:g.equals("+")?1:g.equals("/")?2:g.equals("'")?3:-1;}
 private static String fold(String s){StringBuilder out=new StringBuilder();for(int i=0;i<s.length();i++){char c=s.charAt(i);out.append(c>='ァ'&&c<='ヴ'?(char)(c-96):c);}return out.toString();}
 private static boolean kana(char c){return c>='ぁ'&&c<='ゖ'||c=='ー';}
 String predict(String text,String symbols){
  String original=fold(symbols);
  if(!original.matches("[ぁ-ゖー/+;'、,。？]+"))return symbols;
  StringBuilder ch=new StringBuilder();List<String> gl=new ArrayList<>();gl.add("");
  for(int j=0;j<original.length();j++){
   char c=original.charAt(j);if(kana(c)){ch.append(c);gl.add("");}
   else gl.set(gl.size()-1,gl.get(gl.size()-1)+c);
  }
  if(ch.length()<2)return symbols;
  String[] gaps=gl.toArray(new String[0]),pred=gaps.clone();
  List<A> al=align(text,ch.toString());
  for(int i=1;i<ch.length();i++){
   String g=gaps[i];if(label(g)<0||"ぁぃぅぇぉゃゅょゎっー".indexOf(ch.charAt(i))>=0||ch.charAt(i-1)=='っ')continue;
   // Accent-bearing phrases frequently originate from the imported pronunciation dictionary.
   // Keep their existing internal boundaries and avoid merging them with neighbors.
   boolean anchored=false;
   for(int j=i;j>=0;j--){
    if(gaps[j].contains("'")){anchored=true;break;}
    if(j!=i&&gaps[j].matches(".*[/;、,。？].*"))break;
   }
   for(int j=i;j<gaps.length&&!anchored;j++){
    if(gaps[j].contains("'")){anchored=true;break;}
    if(j!=i&&gaps[j].matches(".*[/;、,。？].*"))break;
   }
   // Protect accents and nearby boundaries without freezing the whole phrase.
   if(anchored){
    boolean local=false;
    for(int a=Math.max(0,i-1);a<=Math.min(gaps.length-1,i+1);a++){
     if(gaps[a].contains("'")){local=true;break;}
    }
    if(local)continue;
   }
   String left=ch.substring(Math.max(0,i-3),i),right=ch.substring(i,Math.min(i+3,ch.length()));
   String l1=left.substring(left.length()-1),r1=right.substring(0,1);
   float[] z=new float[4];
   add(z,"bias",g);add(z,"near",gaps[i-1],g,gaps[i+1]);
   add(z,"len",Math.min(ch.length(),12),Math.min(i,5),Math.min(ch.length()-i,5),g);
   for(int[] lens:new int[][]{{3,3},{3,2},{2,3},{2,2},{2,1},{1,2},{1,1}})
    if(i>=lens[0]&&ch.length()-i>=lens[1])add(z,"kana",lens[0],lens[1],g,ch.substring(i-lens[0],i),ch.substring(i,i+lens[1]));
   if(al!=null){
    A l=al.get(i-1),r=al.get(i);boolean same=l.n==r.n;
    String l2=left.substring(Math.max(0,left.length()-2)),r2=right.substring(0,Math.min(2,right.length()));
    add(z,"style",same,l.sc,r.sc,g);add(z,"pos",same,l.pos,r.pos,g);
    add(z,"conj",same,l.pos,r.pos,l.ct,l.cf,r.ct,r.cf,g);
    add(z,"subpos",same,l.pos,r.pos,l.sub,r.sub,g);
    add(z,"pos2",same,l.pos,r.pos,l.sc,r.sc,g,l1,r1);
    add(z,"relative",same,l.pos,l.sc,Math.min(l.li,5),Math.min(l.lr,5),g);
    add(z,"relative2",same,l.pos,Math.min(l.lr,4),r.pos,Math.min(r.li,4),g,l1,r1);
    add(z,"conj2",same,l.pos,l.cf,r.pos,r.cf,g,l2,r2);
    if(same){add(z,"accentpos",l.pos,Math.min(l.li,6),Math.min(l.lr,6),g);add(z,"poskana",l.pos,l.ct,l.cf,Math.min(l.lr,3),g,l1,r1);}
    else add(z,"bound",l.pos,r.pos,l.sub,r.sub,l.sc,r.sc,g,l1,r1);
   }
   int best=0;for(int j=1;j<4;j++)if(z[j]>z[best])best=j;
   if(anchored&&best==3)continue;
   double total=0;for(float x:z)total+=Math.exp(x-z[best]);
   if(best!=label(g)&&z[best]-z[label(g)]>=.5f&&1/total>=((best==3||label(g)==3)?.55:.5))pred[i]=new String[]{"","+","/","'"}[best];
  }
  StringBuilder out=new StringBuilder(pred[0]);
  for(int i=0;i<ch.length();i++)out.append(ch.charAt(i)).append(pred[i+1]);
  String changed=out.toString();
  if(changed.equals(original)||changed.getBytes(AquesPronunciation.CP932).length>AquesPronunciation.MAX_CHUNK_BYTES)return symbols;
  // Keep all phonetic content and reject results that the existing grammar would alter.
  List<String> validated=AquesPronunciation.render(Collections.singletonList(changed));
  return validated.size()==1&&fold(validated.get(0)).equals(changed)?changed:symbols;
 }
}

