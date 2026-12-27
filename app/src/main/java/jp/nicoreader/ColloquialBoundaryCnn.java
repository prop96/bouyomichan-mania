package jp.nicoreader;

import com.atilika.kuromoji.ipadic.Token;
import com.atilika.kuromoji.ipadic.Tokenizer;
import java.io.*;
import java.util.*;
import java.util.regex.Pattern;

/** Experimental NC19 clean-only boundary refinement. No strings, dictionaries or executable code in the asset. */
final class ColloquialBoundaryCnn {
 private static final int FRAMES=60,H=40,DE=6,IN=108;
 private static final int[] VOCAB={100,100,5,5,5,13,13,5,5,3,8,8,9,9,12,12,10,9};
 private static final int[] DILATIONS={1,2,4};
 private static final String[] LABEL={"","","+","/","'"};
 private static final Pattern RAW=Pattern.compile("[\u3041-\u3096\u30fc/+;'\u3001,\u3002\uff1f]+");
 private static final Pattern HAN=Pattern.compile(".*[\u4e00-\u9faf].*");
 private static final Pattern KATA=Pattern.compile("[\u30a0-\u30ff\u30fc]+");
 private static final Pattern HIRA=Pattern.compile("[\u3040-\u309f\u30fc]+");
 private static final String SMALL="\u3083\u3085\u3087\u3041\u3043\u3045\u3047\u3049\u308e\u30fc";
 private static final String[] PARTS={"\u540d\u8a5e","\u52d5\u8a5e","\u52a9\u8a5e","\u52a9\u52d5\u8a5e","\u526f\u8a5e","\u5f62\u5bb9\u8a5e","\u63a5\u982d\u8a5e","\u8a18\u53f7","\u63a5\u7d9a\u8a5e","\u611f\u52d5\u8a5e","\u9023\u4f53\u8a5e"};
 private static final String[] FORMS={"\u57fa\u672c","\u9023\u7528","\u672a\u7136","\u4eee\u5b9a","\u547d\u4ee4","\u4f53\u8a00","\u30ac\u30eb","\u30bf\u63a5\u7d9a","\u30c6\u63a5\u7d9a","\u30bf\u30ea\u63a5\u7d9a"};
 private static final String[] TYPES={"\u4e94\u6bb5","\u4e00\u6bb5","\u30b5\u5909","\u30ab\u5909","\u5f62\u5bb9\u8a5e","\u7279\u6b8a","\u4e0d\u5909\u5316","\u6587\u8a9e"};
 private static final String HA="\u306f",HE="\u3078",E="\u3048",WA="\u308f";
 private static final String SMALL_TSU="\u3063";
 private final float minProb,minMargin;
 private final float[][] emb=new float[VOCAB.length][];
 private final float[] inW,inB,headW,headB;
 private final float[][] cvW=new float[3][],cvB=new float[3][];

 private ColloquialBoundaryCnn(DataInputStream in)throws IOException{
  if(in.readInt()!=0x4e433139||in.readInt()!=1)throw new IOException("Bad NC19 header");
  minProb=in.readFloat();minMargin=in.readFloat();
  if(!Float.isFinite(minProb)||minProb<.5f||minProb>1||!Float.isFinite(minMargin)||minMargin<0||minMargin>1)throw new IOException("Bad NC19 gate");
  for(int i=0;i<VOCAB.length;i++)emb[i]=w(in,VOCAB[i]*DE);
  inW=w(in,H*IN);inB=b(in,H);
  for(int i=0;i<3;i++){cvW[i]=w(in,H*H*3);cvB[i]=b(in,H);}
  headW=w(in,4*H);headB=b(in,4);
  if(in.read()!=-1)throw new IOException("Trailing NC19 data");
 }
 static ColloquialBoundaryCnn load(InputStream f)throws IOException{
  try(DataInputStream in=new DataInputStream(new BufferedInputStream(f))){return new ColloquialBoundaryCnn(in);}
 }
 private static float[] w(DataInputStream in,int n)throws IOException{
  float s=in.readFloat();
  if(!Float.isFinite(s)||s<=0||s>1)throw new IOException("Bad NC19 scale");
  float[] v=new float[n];
  for(int j=0;j<n;j++)v[j]=in.readByte()*s;
  return v;
 }
 private static float[] b(DataInputStream in,int n)throws IOException{
  float[] v=new float[n];
  for(int j=0;j<n;j++){
   v[j]=in.readFloat();if(!Float.isFinite(v[j])||Math.abs(v[j])>100)throw new IOException("Bad NC19 bias");
  }
  return v;
 }
 static String fold(String s){
  StringBuilder b=new StringBuilder(s.length());
  for(int j=0;j<s.length();j++){
   char c=s.charAt(j);
   b.append(c>='\u30a1'&&c<='\u30f4'?(char)(c-96):c=='\u2019'?'\'':c);
  }
  return b.toString();
 }
 private static final class Seq{
  final String kana;final String[] gaps;
  Seq(String y,String[] g){kana=y;gaps=g;}
 }
 private static boolean kana(char c){return c>='\u3041'&&c<='\u3096'||c=='\u30fc';}
 private static Seq seq(String y){
  if(y.length()>240||!RAW.matcher(y).matches())return null;
  StringBuilder ch=new StringBuilder(),gap=new StringBuilder();
  ArrayList<String> out=new ArrayList<>();
  for(int i=0;i<y.length();i++){
   char c=y.charAt(i);
   if(kana(c)){out.add(gap.toString());gap.setLength(0);ch.append(c);}
   else gap.append(c);
  }
  out.add(gap.toString());
  return new Seq(ch.toString(),out.toArray(new String[0]));
 }
 private static int lk(String s){
  switch(s){case "":return 1;case "+":return 2;case "/":return 3;case "'":return 4;default:return 0;}
 }
 private static int kid(char c){return c=='\u30fc'?88:c>='\u3041'&&c<='\u3096'?c-0x3040:0;}
 private static int pos(String s){for(int i=0;i<PARTS.length;i++)if(s.equals(PARTS[i]))return i+1;return 12;}
 private static int starts(String s,String[] a,int other){
  for(int i=0;i<a.length;i++)if(s.startsWith(a[i]))return i+1;
  return s.isEmpty()||s.equals("*")?0:other;
 }
 private static int script(String s){return HAN.matcher(s).matches()?1:KATA.matcher(s).matches()?3:HIRA.matcher(s).matches()?2:4;}
 private static final class M{
  final int token,offset,right,script,pos,form,type;
  M(int k,int i,int j,int sc,Token t){token=k;offset=i;right=j;script=sc;pos=pos(t.getPartOfSpeechLevel1());form=starts(t.getConjugationForm(),FORMS,11);type=starts(t.getConjugationType(),TYPES,9);}
 }
 private static List<M> align(Tokenizer tokenizer,String text,String ch){
  ArrayList<M> out=new ArrayList<>();StringBuilder actual=new StringBuilder();int n=0;
  for(Token t:tokenizer.tokenize(SingleVoice.halfSpeech(text))){
   String s=t.getSurface(),p=t.getReading();
   if(p==null||p.equals("*"))p=t.getPronunciation();if(p==null||p.equals("*"))p=s;
   String y=WordReadings.kana(p,false);
   if(t.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")){
    if(s.equals(HA))y=WA;else if(s.equals(HE))y=E;
   }else if(s.equals("\u3053\u3093\u306b\u3061\u306f")||s.equals("\u3053\u3093\u3070\u3093\u306f")){
    if(!y.isEmpty())y=y.substring(0,y.length()-1)+WA;
   }
   if(y.isEmpty())continue;
   y=fold(y);int sc=script(s),len=y.length();
   for(int i=0;i<len;i++)out.add(new M(n,i,len-1-i,sc,t));
   actual.append(y);n++;
  }
  return actual.toString().equals(ch)?out:null;
 }

 /**
  * Returns an unvalidated one-gap proposal, or null. Call guarded() to validate and fail closed.
  * raw is before the existing clean boundary model; baseline is the .22 final symbol sequence.
  * Existing accent and mora constraints are never relaxed.
  */
 String propose(Tokenizer tokenizer,String text,String raw,String baseline,int budget){
  if(budget<1||budget>2)return null;
  if(text.length()>512||raw.indexOf('|')>=0||raw.indexOf('<')>=0||raw.indexOf('_')>=0||baseline.indexOf('|')>=0)return null;
  String original=fold(baseline);Seq a=seq(fold(raw)),b=seq(original);
  if(a==null||b==null||!a.kana.equals(b.kana))return null;
  String ch=a.kana;int n=ch.length();
  if(n<3||n>FRAMES)return null;
  String[] ag=a.gaps,bg=b.gaps;
  List<M> aligned=align(tokenizer,text,ch);
  float[][] z=new float[n][H],next=new float[n][H];
  int[] k=new int[VOCAB.length];float[] v=new float[IN];
  int phase=0;
  for(int i=1;i<n;i++){
   M l=aligned==null?null:aligned.get(i-1),r=aligned==null?null:aligned.get(i);
   char cl=ch.charAt(i-1),cr=ch.charAt(i);
   String prev=ag[i-1];
   phase=prev.equals("/")||prev.equals("\u3001")||prev.equals("\u3002")||prev.equals("\uff1f")?1:phase+1;
   k[0]=kid(cl);k[1]=kid(cr);k[2]=lk(ag[i]);k[3]=lk(prev);k[4]=lk(ag[i+1]);
   k[5]=l==null?0:l.pos;k[6]=r==null?0:r.pos;k[7]=l==null?0:l.script;k[8]=r==null?0:r.script;
   k[9]=l==null?0:l.token==r.token?1:2;
   k[10]=l==null?0:Math.min(6,l.right)+1;
   k[11]=r==null?0:Math.min(6,r.offset)+1;
   k[12]=l==null?0:Math.min(8,l.offset+l.right+1);
   k[13]=r==null?0:Math.min(8,r.offset+r.right+1);
   k[14]=l==null?0:l.form;k[15]=r==null?0:r.form;k[16]=r==null?0:r.type;k[17]=Math.min(8,phase);
   for(int j=0;j<k.length;j++)System.arraycopy(emb[j],k[j]*DE,v,j*DE,DE);
   for(int j=0;j<H;j++){
    float u=0;int at=j*IN;
    for(int h=0;h<IN;h++)u+=v[h]*inW[at+h];
    z[i][j]=Math.max(0,u+inB[j]);
   }
  }
  for(int layer=0;layer<DILATIONS.length;layer++){
   int d=DILATIONS[layer];float[] weight=cvW[layer],bias=cvB[layer];
   for(int i=1;i<n;i++)for(int o=0;o<H;o++){
    int at=o*H*3;float p0=0,p1=0,p2=0;
    for(int j=0;j<H;j++){
     int v0=at+j*3;
     if(i-d>=1)p0+=z[i-d][j]*weight[v0];
     p1+=z[i][j]*weight[v0+1];
     if(i+d<n)p2+=z[i+d][j]*weight[v0+2];
    }
    next[i][o]=z[i][o]+Math.max(0,p0+p1+p2+bias[o]);
   }
   float[][] sw=z;z=next;next=sw;
  }
  int count=0;int[] proposed=new int[n];float[] logit=new float[4];
  for(int i=1;i<n;i++){
   int ra=lk(ag[i]),ba=lk(bg[i]);
   if(ra==0||ra==4||ba==0||ba==4||SMALL.indexOf(ch.charAt(i))>=0||ch.charAt(i-1)==SMALL_TSU.charAt(0))continue;
   boolean anchored=false;
   for(int j=Math.max(0,i-1);j<=Math.min(n,i+1);j++)if(ag[j].indexOf('\'')>=0||bg[j].indexOf('\'')>=0)anchored=true;
   if(anchored)continue;
   int best=0;
   for(int j=0;j<4;j++){
    float u=0;int off=j*H;
    for(int h=0;h<H;h++)u+=z[i][h]*headW[off+h];
    logit[j]=u+headB[j];if(logit[j]>logit[best])best=j;
   }
   if(best==3||best==ba-1)continue;
   double sum=0;for(int j=0;j<4;j++)sum+=Math.exp(logit[j]-logit[best]);
   double prob=1/sum,old=Math.exp(logit[ba-1]-logit[best])/sum;
   if(prob<minProb||prob-old<minMargin)continue;
   if(++count>budget)return null;
   proposed[i]=best+1;
  }
  if(count==0)return null;
  StringBuilder candidate=new StringBuilder(bg[0]);
  for(int i=1;i<=n;i++)candidate.append(ch.charAt(i-1)).append(i<n&&proposed[i]!=0?LABEL[proposed[i]]:bg[i]);
  String s=candidate.toString();
  return s.equals(original)?null:s;
 }
 static String guarded(String candidate,String baseline){
  if(candidate==null||candidate.getBytes(AquesPronunciation.CP932).length>AquesPronunciation.MAX_CHUNK_BYTES)return baseline;
  List<String> validated=AquesPronunciation.render(Collections.singletonList(candidate));
  return validated.size()==1&&fold(validated.get(0)).equals(candidate)?candidate:baseline;
 }
}

