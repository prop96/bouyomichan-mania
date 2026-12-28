package jp.nicoreader;
import android.media.MediaPlayer;
import android.content.Context;
import com.atilika.kuromoji.ipadic.Token;
import com.atilika.kuromoji.ipadic.Tokenizer;
import java.security.*;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.file.Files;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import java.text.Normalizer;

final class SingleVoice {
 // Stable UI/setting indices: d) male2 (Windows voice 4) uses m1.dll;
 // h) male1 (Windows voice 3) uses m2.dll. Labels and allowed-mask bits are unchanged.
 static final String[] IDS={"imd1","f2","m1","dvd","m2","r1","jgr","f1"};
 static final String TAGS="abdghrty";
 static final String[] SAMPLES={"すいか+を/たべ+る。","あおい/そら/が/ひろが+る。","きって/を/はる。"};
 private static final String[] DLL_HASH={
  "83421b4523ffc2102bfeafd8aeab7575e265f58b772e5052fdd28d17e0f54dec",
  "d5b2f85bc260bb5f55cd8d09a6f99fc7a0799af9f4e7287df1e43dcc238d16fe",
  "c144eabf42b229d631631a9e2f7737ff64d987583195a11c7f8e50066d0f119e",
  "ccc08d2c6cb9eb2851ed90abf4882569d30acefdf7a902061f39292e6d2a0c10",
  "55f2954a83168f5bc94d1810e3a0c52695cb31dbb70ead0e00655c2f85cd4b6f",
  "dd413181059d9bc038be1833bd7f384fa7030eb5e7ba0e1e20818fe0c08ef96d",
  "f7c6ec2375af708432f6d225c31a5ef5a4b14368a93b513e7177a80af0131dc2",
  "454784d7e74cca22b8af90c52967818bfb43a4e072d129abd70e9f7d3a3e76cb"};
 static {System.loadLibrary("singlesynth");}
 static native byte[] render(byte[] dll,byte[] symbols,int speed);
 private final byte[][] voices=new byte[8][];
 private final ReadingFrontend frontend;
 private final WordReadings words;
 private final BoundaryModel model;
 private final CleanBoundaryCnn contextual;
 private final ColloquialBoundaryCnn colloquial;
 static final class Unreadable extends IOException { Unreadable(){super("no readable characters");} }
 SingleVoice(File root,Context context) throws IOException {
  this(root,context,false);
 }
 SingleVoice(File root,Context context,boolean enableContextual) throws IOException {
  if(root==null)throw new IOException("ZIP not imported");
  words=new WordReadings(root);
  frontend=new ReadingFrontend(root,words);
  BoundaryModel candidate=null;
  if(stock(root,"Word","2745e68d479747766284cc8b037aa359159e817e0307499efbc808a188b5d04e")&&
     stock(root,"Talk","704f5590dc6cd0925e8c4eb608c39350721f58be6f5fc56c0f55d847e69be9fd")){
   try{candidate=BoundaryModel.load(context.getAssets().open("boundary-weights.bin"),frontend.tokenizer());}
   catch(IOException|RuntimeException invalid){android.util.Log.w("SingleBouyomi","Boundary model unavailable",invalid);}
  }
  model=candidate;
  CleanBoundaryCnn contextualCandidate=null;
  // The clean .22 model is loaded only for verified stock dictionaries.
  // Missing or modified stock/app assets cannot enable this experimental decoder.
  if(enableContextual&&candidate!=null){
   try(DataInputStream in=new DataInputStream(context.getAssets().open("clean-boundary-cnn.bin"))){
    byte[] data=new byte[21630];
    in.readFully(data);
    if(in.read()!=-1||!sha(data).equals("8a0b0f84a80ac37767c1c987ea7061f3dce47304ac6519cacb227b83dd2862d8"))
     throw new IOException("Invalid contextual model");
    contextualCandidate=CleanBoundaryCnn.load(new ByteArrayInputStream(data));
   }catch(IOException|RuntimeException invalid){
    android.util.Log.w("SingleBouyomi","Contextual model unavailable",invalid);
   }
  }
  contextual=contextualCandidate;
  ColloquialBoundaryCnn colloquialCandidate=null;
  // Reuse the existing experimental switch and stock provenance requirements.
  // Missing or invalid extra asset does not affect the old model or synthesis.
  if(contextual!=null){
   try(DataInputStream in=new DataInputStream(context.getAssets().open("colloquial-cnn.bin"))){
    byte[] data=new byte[21630];
    in.readFully(data);
    if(in.read()!=-1||!sha(data).equals("aca3b6c8f4e27bf854b8b171296384895f1b7319e56ee5f755163796fd8e5be4"))
     throw new IOException("Invalid colloquial model");
    colloquialCandidate=ColloquialBoundaryCnn.load(new ByteArrayInputStream(data));
   }catch(IOException|RuntimeException invalid){
    android.util.Log.w("SingleBouyomi","Colloquial model unavailable",invalid);
   }
  }
  colloquial=colloquialCandidate;
  if(BuildConfig.LOCAL_FIXTURE&&model!=null)android.util.Log.i("SingleBouyomi","BOUNDARY_MODEL_READY");
  for(int i=0;i<voices.length;i++){
   File f=child(child(child(root,"AquesTalk"),IDS[i]),"AquesTalk.dll");
   if(f.length()<100000||f.length()>160000)throw new IOException("unsupported size "+IDS[i]);
   voices[i]=Files.readAllBytes(f.toPath());
   if(!sha(voices[i]).equals(DLL_HASH[i]))throw new IOException("unsupported voice "+IDS[i]);
  }
 }
 private static boolean stock(File root,String name,String expected) {
  File f=new File(root,"Replace"+name+".dic");
  if(!f.isFile())f=new File(root,"Default_Replace"+name+".dic");
  try{return f.isFile()&&f.length()<1024*1024&&sha(Files.readAllBytes(f.toPath())).equals(expected);}
  catch(IOException e){return false;}
 }
 static File child(File parent,String name) throws IOException {
  File[] items=parent.listFiles();
  if(items!=null)for(File f:items)if(f.getName().equalsIgnoreCase(name))return f;
  throw new IOException("missing "+name);
 }
 static String sha(byte[] data) {
  try{
   StringBuilder b=new StringBuilder();
   for(byte x:MessageDigest.getInstance("SHA-256").digest(data))
    b.append(Character.forDigit((x>>4)&15,16)).append(Character.forDigit(x&15,16));
   return b.toString();
  }catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);}
 }
 byte[] synth(int voice,String symbols)throws IOException{
  return synth(voice,symbols,voice==7?60:100);
 }
 byte[] synth(int voice,String symbols,int speed)throws IOException{
  ByteBuffer encoded=AquesPronunciation.CP932.newEncoder().onMalformedInput(CodingErrorAction.REPORT)
   .onUnmappableCharacter(CodingErrorAction.REPORT).encode(CharBuffer.wrap(symbols));
  byte[] input=new byte[encoded.remaining()];encoded.get(input);
  byte[] wav=render(voices[voice],input,speed);
  if(wav==null||wav.length<=44)throw new IOException("synth "+IDS[voice]);
  return wav;
 }

 static String half(String s){return Normalizer.normalize(s,Normalizer.Form.NFKC).strip();}
 static String halfSpeech(String s){return halfSpeech(s,false);}
 static String halfSpeechParts(String s){return halfSpeech(s,true);}
 private static String halfSpeech(String s,boolean preserveWideTilde){
  // Keep distinct spaces and Japanese pause marks through width conversion.
  StringBuilder out=new StringBuilder();int from=0;
  for(int i=0;i<s.length();i++){
   char c=s.charAt(i);
   if(Character.isSpaceChar(c)||c=='\u2025'||c=='\u2026'||preserveWideTilde&&(c=='\uFF5E'||c=='\uFF3C')){
    out.append(Normalizer.normalize(s.substring(from,i),Normalizer.Form.NFKC)).append(c);
    from=i+1;
   }
  }
  out.append(Normalizer.normalize(s.substring(from),Normalizer.Form.NFKC));
  return out.toString();
 }
 List<String> readings(String s,boolean dictionary,String custom)throws IOException{
  return readings(s,dictionary,custom,false);
 }
 // Set plainUntaggedPart only for a verified plain comment with no explicit speech control tags.
 List<String> readings(String s,boolean dictionary,String custom,boolean plainUntaggedPart)throws IOException{
  return readings(s,dictionary,custom,plainUntaggedPart,null);
 }
 List<String> readings(String s,boolean dictionary,String custom,boolean plainUntaggedPart,String literalSource)throws IOException{
  return readings(s,dictionary,custom,plainUntaggedPart,literalSource,false);
 }
 List<String> readings(String s,boolean dictionary,String custom,boolean plainUntaggedPart,String literalSource,boolean romanEnabled)throws IOException{
  return readings(s,dictionary,custom,plainUntaggedPart,literalSource,romanEnabled,false);
 }
 List<String> readings(String s,boolean dictionary,String custom,boolean plainUntaggedPart,String literalSource,boolean romanEnabled,boolean kataEnabled)throws IOException{
  return readings(s,dictionary,custom,plainUntaggedPart,literalSource,romanEnabled,kataEnabled,true);
 }
 private List<String> readings(String s,boolean dictionary,String custom,boolean plainUntaggedPart,String literalSource,boolean romanEnabled,boolean kataEnabled,boolean allowCrossSmall)throws IOException{
  return readings(s,dictionary,custom,plainUntaggedPart,literalSource,romanEnabled,kataEnabled,allowCrossSmall,null);
 }
 static final class ReadPlan {List<String> chunks;String continuous,logical,agePrimary,betweenPrimary,scriptPrimary,twoSentencePrimary,groupedLiteralPrimary,betweenScriptPrimary;boolean spaceRestored,nasalRestored,multiLongRestored,leadingSpaceRestored,groupedExclamationRestored;List<String> spaceFallback,unknownSpanPrimary;final int capacity;ReadPlan(int capacity){this.capacity=capacity;}}
 ReadPlan plan(String s,boolean dictionary,String custom,boolean plainUntaggedPart,String literalSource,boolean romanEnabled,boolean kataEnabled,int capacity)throws IOException{
  ReadPlan plan=new ReadPlan(capacity);plan.chunks=readings(s,dictionary,custom,plainUntaggedPart,literalSource,romanEnabled,kataEnabled,true,plan);return plan;
 }
 private List<String> readings(String s,boolean dictionary,String custom,boolean plainUntaggedPart,String literalSource,boolean romanEnabled,boolean kataEnabled,boolean allowCrossSmall,ReadPlan plan)throws IOException{
  String romanPairSource=TrustedRomanText.eligibleElongatedPair(literalSource)?literalSource:null;
  if(romanPairSource!=null)literalSource=null;
  String asciiDotsSource=TrustedAsciiTripleDot.eligibleLiteral(literalSource)?literalSource:null;
  String repeatedRomanNasalSource=TrustedRepeatedRomanNasalPlan.eligibleLiteral(literalSource)?literalSource:null;
  if(asciiDotsSource!=null||repeatedRomanNasalSource!=null)literalSource=null;
  String literalNasalSource=s;
  s=TrustedLiteralTilde.restore(s,words,kataEnabled&&dictionary&&custom.isEmpty()&&model!=null);
  if(kataEnabled&&dictionary&&custom.isEmpty()&&model!=null){
   String kana=TrustedKatakanaText.render(s,words);
   if(kana!=null)return Collections.singletonList(kana);
  }
  if(romanEnabled&&dictionary&&custom.isEmpty()&&model!=null){
   String loan=TrustedEnglishLoans.exactStandalone(s,words);
   if(loan!=null)return Collections.singletonList(loan);
   String repeated=TrustedStandaloneConsonant.render(s,words);
   if(repeated!=null)return Collections.singletonList(repeated);
   String slashRoman=TrustedBackslashRoman.render(s,words);
   if(slashRoman!=null)return Collections.singletonList(slashRoman);
   String roman=TrustedRomanText.render(s,words);
   if(roman==null)roman=TrustedRomanText.renderPause(s,words);
   if(roman==null)roman=TrustedRomanText.renderBracketPause(s,words);
   if(roman==null&&plan!=null&&allowCrossSmall&&plainUntaggedPart&&romanPairSource!=null&&s.equals(halfSpeechParts(romanPairSource)))
    roman=TrustedRomanText.renderElongatedPair(romanPairSource,words);
   if(roman!=null)return Collections.singletonList(roman);
  }
  if(kataEnabled&&dictionary&&custom.isEmpty()&&model!=null){
   String hangul=TrustedHangul.render(s,words);
   if(hangul!=null)return Collections.singletonList(hangul);
  }
  if(kataEnabled&&dictionary&&custom.isEmpty()&&model!=null){
   List<String> consonants=TrustedRepeatedConsonant.render(s,words);
   if(consonants!=null){
    // This verified specialized renderer already produced the exact fallback chunks.
    // Do not repack: opt into only the existing bounded continuous native path.
    if(allowCrossSmall&&plan!=null&&repeatedRomanNasalSource!=null&&
       repeatedRomanNasalSource.equals(literalNasalSource)&&repeatedRomanNasalSource.equals(s)){
     try{String joined=TrustedRepeatedRomanNasalPlan.join(repeatedRomanNasalSource,consonants,words,plan.capacity,
       side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false));
      if(joined!=null){plan.logical=joined;plan.continuous=joined;}}
     catch(IOException|RuntimeException invalid){/* Keep the exact original fallback. */}
    }
    return consonants;
   }
  }
  if(kataEnabled&&dictionary&&custom.isEmpty()&&model!=null){
   String slashLetters=TrustedSlashLetterChain.render(s,words);
   if(slashLetters!=null)return Collections.singletonList(slashLetters);
  }
  List<Integer> literalSpaceTokens=plan!=null&&(s.indexOf(' ')>=0||s.indexOf(0x3000)>=0)?new ArrayList<>():null;
  List<String> phoneticTokens=frontend.tokens(s,dictionary,custom,kataEnabled&&dictionary&&custom.isEmpty()&&model!=null,literalSpaceTokens,allowCrossSmall&&plan!=null);
  List<String> provenanceTokens=phoneticTokens;
  if(kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)phoneticTokens=TrustedVoicedV.repair(s,phoneticTokens,words);
  List<String> result=AquesPronunciation.render(phoneticTokens);
  List<String> originalPacking=result;
  if(result.isEmpty())throw new Unreadable();
  String raw=result.size()==1?result.get(0):null;
  if(model!=null&&dictionary&&custom.isEmpty()&&raw!=null){
   try{
    String changed=model.predict(s,raw);
    if(!changed.equals(raw)){
     if(BuildConfig.LOCAL_FIXTURE)android.util.Log.i("SingleBouyomi","BOUNDARY_MODEL_CHANGED");
     result=Collections.singletonList(changed);
    }
   }catch(RuntimeException invalid){android.util.Log.w("SingleBouyomi","Boundary prediction skipped",invalid);}
  }
  List<String> finalResult=PunctuationEdges.apply(s,result);
  if(contextual!=null&&plainUntaggedPart&&dictionary&&custom.isEmpty()&&raw!=null&&finalResult.size()==1){
   String baseline=finalResult.get(0);
   try{
    String proposal=contextual.propose(frontend.tokenizer(),s,raw,baseline);
    String safe=CleanBoundaryCnn.guarded(proposal,baseline);
    finalResult=Collections.singletonList(safe);
   }catch(RuntimeException invalid){android.util.Log.w("SingleBouyomi","Contextual prediction skipped",invalid);}
   // Preserve .23 fallback on disabled model, failed stock checks, or custom/explicit controls.
   try{
    String repaired=OnePersonReading.repair(frontend.tokenizer(),s,finalResult.get(0));
    if(!repaired.equals(finalResult.get(0)))finalResult=Collections.singletonList(repaired);
   }catch(RuntimeException invalid){android.util.Log.w("SingleBouyomi","Counter correction skipped",invalid);}
   if(colloquial!=null){
    String previous=finalResult.get(0);
    try{
     String proposal=colloquial.propose(frontend.tokenizer(),s,raw,previous,2);
     if(proposal!=null)finalResult=Collections.singletonList(ColloquialBoundaryCnn.guarded(proposal,previous));
    }catch(RuntimeException invalid){android.util.Log.w("SingleBouyomi","Colloquial prediction skipped",invalid);}
   }
   // Original untruncated comment must be carried by the caller before SpeechRules normalization.
   if(literalSource!=null&&literalSource.equals(s)){
    try{
     List<String> oldLiteral=finalResult;
     finalResult=TrustedLiteralStop.preserve(frontend.tokenizer(),literalSource,finalResult,true);
     if(finalResult.equals(oldLiteral))finalResult=TrustedLiteralStop.preserveLiteralKatakana(frontend.tokenizer(),literalSource,finalResult,words);
     if(finalResult.equals(oldLiteral))finalResult=TrustedLiteralStop.preservePeriodSpace(frontend.tokenizer(),literalSource,finalResult,words);
    }catch(RuntimeException invalid){android.util.Log.w("SingleBouyomi","Literal stop skipped",invalid);}
   }
   // This is disjoint from literal 。 and never rerenders the result into multiple calls.
   if(literalSource!=null&&SingleVoice.halfSpeech(literalSource).equals(s)){
    try{
     finalResult=TrustedQuestionSpace.candidate(frontend.tokenizer(),literalSource,finalResult,true);
    }catch(RuntimeException invalid){android.util.Log.w("SingleBouyomi","Question-space pause skipped",invalid);}
   }
  }
  // Tagged segments may use the same strictly aligned local person counter, without enabling contextual prediction.
  if(!plainUntaggedPart&&kataEnabled&&contextual!=null&&model!=null&&dictionary&&custom.isEmpty()&&raw!=null&&finalResult.size()==1&&taggedPersonCounterBoundary(s)){
   try{
    String previous=finalResult.get(0),repaired=OnePersonReading.repair(frontend.tokenizer(),s,previous);
    if(!repaired.equals(previous))finalResult=Collections.singletonList(repaired);
   }catch(RuntimeException invalid){android.util.Log.w("SingleBouyomi","Tagged counter correction skipped",invalid);}
  }
  if(plainUntaggedPart&&dictionary&&custom.isEmpty()&&finalResult.size()==1){
   String old=finalResult.get(0),fixed=schoolGrade(s,old);
   if(!fixed.equals(old))finalResult=Collections.singletonList(fixed);
  }
  if(plainUntaggedPart&&dictionary&&custom.isEmpty()&&literalSource!=null&&literalSource.equals(s)&&finalResult.size()==1){
   String old=finalResult.get(0),fixed=restoreLiteralSuTa(literalSource,old);
   if(!fixed.equals(old))finalResult=Collections.singletonList(fixed);
  }
  if(plainUntaggedPart&&dictionary&&custom.isEmpty()&&literalSource!=null&&literalSource.equals(s)&&finalResult.size()==1){
   String old=finalResult.get(0),fixed=restoreLiteralDesuNoun(frontend.tokenizer(),literalSource,old);
   if(!fixed.equals(old))finalResult=Collections.singletonList(fixed);
  }
  if(kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)finalResult=TrustedSokuon.repair(s,finalResult,words);
  if(kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&s.contains("。。")){
   try{finalResult=TrustedRepeatedStop.repair(s,finalResult,words,side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false));}
   catch(IOException|RuntimeException invalid){/* preserve prior */}
  }
  if(kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)finalResult=TrustedNasalSwitch.repair(s,finalResult,words);
  if(kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&(s.indexOf('?')>=0||s.indexOf('？')>=0)){
   try{finalResult=TrustedQuestionRun.repair(s,finalResult,words,fragment->readings(fragment,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false));}
   catch(IOException|RuntimeException invalid){/* return prior */}
  }
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null){
   try{finalResult=TrustedCrossSmall.repair(s,finalResult,words,fragment->readings(fragment,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false));}
   catch(IOException|RuntimeException invalid){/* preserve prior */}
  }
  if(kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)finalResult=TrustedHonorificParticle.repair(s,finalResult,words);
  if(kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)finalResult=TrustedDistributionCounter.repair(s,finalResult,words);
  if(kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)finalResult=TrustedTerminalSokuon.repair(s,finalResult,words);
  if(kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)finalResult=TrustedExplanatoryCopula.repair(frontend.tokenizer(),s,finalResult,words);
  if(kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)finalResult=TrustedLongInterjection.repair(s,finalResult,words);
  if(allowCrossSmall&&!plainUntaggedPart&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)finalResult=TrustedTaggedLiteralStop.repair(frontend.tokenizer(),s,finalResult,words);
  if(allowCrossSmall&&(!plainUntaggedPart||s.equals(literalSource))&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)finalResult=TrustedMultipleLiteralStops.repair(frontend.tokenizer(),s,finalResult,words);
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)finalResult=TrustedTerminalLongMark.repair(s,finalResult,words);
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)finalResult=TrustedInternalNasalLong.repair(s,finalResult,words);
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)finalResult=TrustedExplicitLongMark.repair(s,finalResult,phoneticTokens,words);
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)finalResult=TrustedMixedNasalLong.repair(s,finalResult,phoneticTokens,words);
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)finalResult=TrustedLexicalNasalLong.repair(literalNasalSource,finalResult,phoneticTokens,words);
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)finalResult=TrustedBoundedLongRun.repair(literalNasalSource,finalResult,phoneticTokens,words);
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)finalResult=TrustedKatakanaHanStop.repair(s,finalResult,words,side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false));
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)finalResult=TrustedLongLiteralStop.repair(s,finalResult,words,side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false));
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)finalResult=TrustedLongQuestionStop.repair(s,finalResult,words,side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false));
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)finalResult=TrustedLongHonorificBoundary.repair(frontend.tokenizer(),s,finalResult,words);
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)finalResult=TrustedLongKatakanaParticle.repair(frontend.tokenizer(),s,finalResult,words);
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)finalResult=TrustedAdjectiveNaru.repair(frontend.tokenizer(),s,finalResult,words);
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null)finalResult=TrustedInitialLiteralHe.repair(frontend.tokenizer(),s,finalResult,words);
  if(plan!=null&&dictionary&&custom.isEmpty()&&kataEnabled&&model!=null&&finalResult.size()>1&&!LongPartContinuation.hasHardStop(literalNasalSource)){
   String continuous=AquesPronunciation.renderContinuousCandidate(phoneticTokens,plan.capacity);
   plan.continuous=LongPartContinuation.join(originalPacking,finalResult,continuous,plan.capacity);
   plan.logical=plan.continuous;
   if(plan.logical==null){
    String logical=AquesPronunciation.renderContinuousCandidate(phoneticTokens,8192);
    plan.logical=LongPartContinuation.join(originalPacking,finalResult,logical,8192);
   }
  }
  // Compatibility symbols that expand into Latin words may have a different stem from the original IME.
  if(plan!=null&&literalSpaceTokens!=null&&!literalSpaceTokens.isEmpty()&&phoneticTokens.equals(provenanceTokens)&&finalResult.size()>1&&(kataEnabled||!s.matches(".*[A-Za-z]{2,}.*"))){
   LongPartContinuation.SpaceJoin spaces=LongPartContinuation.joinSpaces(originalPacking,finalResult,phoneticTokens,literalSpaceTokens,8192);
   if(spaces!=null){
    String merged=plan.logical==null?spaces.logical:LongPartContinuation.applySpaces(plan.logical,spaces.targets,8192);
    if(merged!=null){plan.logical=merged;plan.spaceRestored=true;plan.spaceFallback=spaces.fallback;
     if(merged.getBytes(AquesPronunciation.CP932).length<=plan.capacity)plan.continuous=merged;
    }
   }
  }
  if(plan!=null&&dictionary&&custom.isEmpty()&&kataEnabled&&model!=null){
   String nasal=TrustedNasalSwitch.continuous(literalNasalSource,finalResult,words);
   if(nasal!=null){plan.logical=nasal;plan.nasalRestored=true;
    plan.continuous=nasal.getBytes(AquesPronunciation.CP932).length<=plan.capacity?nasal:null;}
  }
  if(plan!=null&&dictionary&&custom.isEmpty()&&kataEnabled&&model!=null&&!plan.nasalRestored){
   String elongated=TrustedMultiLongPlan.restore(literalNasalSource,finalResult,phoneticTokens,words);
   if(elongated!=null){plan.logical=elongated;plan.multiLongRestored=true;
    plan.continuous=elongated.getBytes(AquesPronunciation.CP932).length<=plan.capacity?elongated:null;}
  }
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null){
   List<String> nasalQuestion=TrustedNasalQuestion.repair(literalNasalSource,finalResult,words);
   if(!nasalQuestion.equals(finalResult)){
    finalResult=nasalQuestion;
    if(plan!=null&&!plan.spaceRestored&&!plan.nasalRestored&&!plan.multiLongRestored){
     String joined=TrustedNasalQuestion.continuous(finalResult,plan.capacity);
     if(joined!=null){plan.logical=joined;plan.continuous=joined;plan.nasalRestored=true;}
    }
   }
  }
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null){
   try{finalResult=TrustedRomanNasalQuestion.repair(literalNasalSource,finalResult,words,fragment->readings(fragment,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false));}
   catch(IOException|RuntimeException invalid){/* Preserve the prior valid part if suffix proof fails. */}
  }
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null){
   finalResult=TrustedMixedSlashAccent.repair(literalNasalSource,finalResult,words);
   if(plan!=null&&plan.logical!=null&&!plan.spaceRestored&&!plan.nasalRestored&&!plan.multiLongRestored&&plan.logical.getBytes(AquesPronunciation.CP932).length<=plan.capacity){
    String repaired=TrustedMixedSlashAccent.repair(literalNasalSource,Collections.singletonList(plan.logical),words,plan.capacity).get(0);
    if(!repaired.equals(plan.logical)){plan.logical=repaired;plan.continuous=repaired;}
   }
  }
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null){
   try{if(finalResult.size()==1){String v=TrustedMixedRunContinuity.refine(literalNasalSource,finalResult.get(0),words,120,fragment->readings(fragment,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false));finalResult=Collections.singletonList(v);}
   if(plan!=null&&plan.logical!=null&&!plan.spaceRestored&&!plan.nasalRestored&&!plan.multiLongRestored&&plan.logical.getBytes(AquesPronunciation.CP932).length<=plan.capacity){
    String v=TrustedMixedRunContinuity.refine(literalNasalSource,plan.logical,words,plan.capacity,fragment->readings(fragment,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false));if(!v.equals(plan.logical)){plan.logical=v;plan.continuous=v;}
   }
   }catch(IOException|RuntimeException invalid){/* Preserve earlier proven output. */}
  }
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null){
   try{
    if(finalResult.size()==1){String v=TrustedElongatedLiteralIsland.repair(literalNasalSource,finalResult.get(0),words,120);finalResult=Collections.singletonList(v);}
    if(plan!=null&&plan.logical!=null&&!plan.spaceRestored&&!plan.nasalRestored&&!plan.multiLongRestored&&plan.logical.getBytes(AquesPronunciation.CP932).length<=plan.capacity){
     String v=TrustedElongatedLiteralIsland.repair(literalNasalSource,plan.logical,words,plan.capacity);if(!v.equals(plan.logical)){plan.logical=v;plan.continuous=v;}
    }
   }catch(RuntimeException invalid){/* Preserve existing source and plan. */}
  }
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&s.contains("\u3002\u3002")&&(plan==null||plan.logical==null)){
   try{TrustedRepeatedStop.LongRepair repeated=TrustedRepeatedStop.repairLong(s,finalResult,words,side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false));
    if(repeated!=null){finalResult=repeated.fallback;if(plan!=null){plan.logical=repeated.logical;plan.continuous=repeated.logical.getBytes(AquesPronunciation.CP932).length<=plan.capacity?repeated.logical:null;}}
   }catch(IOException|RuntimeException invalid){/* Preserve prior validated output. */}
  }
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&(plan==null||!plan.spaceRestored&&!plan.nasalRestored&&!plan.multiLongRestored)){
   try{String prior=plan!=null&&plan.logical!=null?plan.logical:finalResult.size()==1?finalResult.get(0):null;
    if(prior!=null){String v=TrustedLiteralScriptVowel.repair(literalNasalSource,prior,words);v=TrustedLiteralScriptVowel.restoreRepeatedVowelTail(literalNasalSource,v,words);if(!v.equals(prior)){
     List<String> parts=WindowsEquivalentSplit.nativeShards(v,true);if(String.join("",parts).equals(v)){
      finalResult=parts;if(plan!=null){plan.logical=v;plan.continuous=v.getBytes(AquesPronunciation.CP932).length<=plan.capacity?v:null;}
     }
    }}
   }catch(IOException|RuntimeException invalid){/* Keep prior validated packing. */}
  }
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null){
   try{finalResult=TrustedStockLatinSokuon.repair(s,finalResult,words,side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false));}
   catch(IOException|RuntimeException invalid){/* Preserve the proven prior reading. */}
  }
  if(allowCrossSmall&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&plan!=null&&plan.logical==null){
   try{finalResult=TrustedPunctuationEmoji.repair(s,finalResult,words,side->readings(side,true,"",plainUntaggedPart,side,romanEnabled,kataEnabled,false));}
   catch(IOException|RuntimeException invalid){/* Preserve the existing reading. */}
  }

  // Final local boundary repair. Never re-run packing or punctuation restoration.
  if(allowCrossSmall&&!plainUntaggedPart&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&literalNasalSource.equals(s)&&finalResult.size()==1&&plan!=null){
   String prior=finalResult.get(0);
   if(!plan.spaceRestored&&!plan.nasalRestored&&!plan.multiLongRestored&&plan.spaceFallback==null&&(plan.logical==null||prior.equals(plan.logical))&&(plan.continuous==null||prior.equals(plan.continuous))){
    List<String> candidate=TrustedQuestionSpace.taggedPartCandidate(frontend.tokenizer(),literalNasalSource,finalResult,words);
    if(!candidate.equals(finalResult)){finalResult=candidate;String fixed=candidate.get(0);if(plan.logical!=null)plan.logical=fixed;if(plan.continuous!=null)plan.continuous=fixed;}
   }
  }
  if(allowCrossSmall&&plainUntaggedPart&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&literalNasalSource.equals(s)&&finalResult.size()==1){
   String prior=finalResult.get(0);
   if(plan==null||!plan.spaceRestored&&!plan.nasalRestored&&!plan.multiLongRestored&&plan.spaceFallback==null&&(plan.logical==null||prior.equals(plan.logical))&&(plan.continuous==null||prior.equals(plan.continuous))){
    String fixed=repairNegativeCopula(frontend.tokenizer(),literalNasalSource,prior,words);
    if(fixed.equals(prior))fixed=repairModalYoda(frontend.tokenizer(),literalNasalSource,prior,words);
    if(fixed.equals(prior))fixed=repairTerminalNounMitai(frontend.tokenizer(),literalNasalSource,prior,words);
    if(fixed.equals(prior))fixed=repairCommonGrammarBoundary(frontend.tokenizer(),literalNasalSource,prior,words);
    if(fixed.equals(prior))fixed=repairTerminalGrammarBoundary(frontend.tokenizer(),literalNasalSource,prior,words);
    if(fixed.equals(prior))fixed=repairConditionalGrammarBoundary(frontend.tokenizer(),literalNasalSource,prior,words);
    if(fixed.equals(prior))fixed=repairInternalAuxiliaryBoundary(frontend.tokenizer(),literalNasalSource,prior,words);
    if(fixed.equals(prior))fixed=repairSingleInteriorExclamation(literalNasalSource,prior,words);
    if(fixed.equals(prior))fixed=repairInteriorDoubleExclamation(literalNasalSource,prior,words);
    if(fixed.equals(prior))fixed=repairWideComma(frontend.tokenizer(),literalNasalSource,prior,words);
    if(!fixed.equals(prior)){finalResult=Collections.singletonList(fixed);if(plan!=null){if(plan.logical!=null)plan.logical=fixed;if(plan.continuous!=null)plan.continuous=fixed;}}
   }
  }
  // Final opt-in only: preserve all earlier repairs, bounded packing and the original fallback.
  if(allowCrossSmall&&plan!=null&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&
     !plan.spaceRestored&&!plan.nasalRestored&&!plan.multiLongRestored&&plan.spaceFallback==null&&
     plan.logical==null&&plan.continuous==null){
   if(asciiDotsSource!=null&&literalNasalSource.equals(asciiDotsSource)&&s.equals(asciiDotsSource)){
    try{finalResult=TrustedAsciiTripleDot.repair(asciiDotsSource,finalResult,words,
     side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false));}
    catch(IOException|RuntimeException invalid){/* Preserve prior validated payload. */}
   }
  }

  // Bounded source-proven question seam: continuous native call only, old chunks unchanged.
  if(allowCrossSmall&&plainUntaggedPart&&plan!=null&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&
     literalNasalSource.equals(s)&&plan.logical==null&&plan.continuous==null&&!plan.spaceRestored&&!plan.nasalRestored&&
     !plan.multiLongRestored&&plan.spaceFallback==null){
   try{String question=TrustedLongQuestionStop.restoreSpacedSeam(s,finalResult,words,
     side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false),plan.capacity);
    if(question!=null){
     String joined=TrustedLongQuestionStop.connectNegativePotential(s,question,frontend.tokenizer(),
       side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false));
     plan.logical=joined;plan.continuous=joined;
    }}
   catch(IOException|RuntimeException invalid){/* Keep the original fallback. */}
  }



  // One fully quoted long part with independently aligned literal stops.
  // Keep the old shards and logical fallback; only the existing no-effect
  // continuous path sees this candidate. Effects keep their prior grouping.
  if(allowCrossSmall&&plan!=null&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&
     literalNasalSource.equals(s)&&plan.logical==null&&plan.continuous==null&&!plan.spaceRestored&&
     !plan.nasalRestored&&!plan.multiLongRestored&&plan.spaceFallback==null){
   try{String quoted=TrustedQuotedLongStops.restore(s,finalResult,words,
     side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false),plan.capacity);
    if(quoted!=null)plan.continuous=quoted;
   }catch(IOException|RuntimeException invalid){/* Keep prior safe shards. */}
  }

  // The explicit mixed-script voiced-v island can carry a redundant
  // boundary after the small-i pair. Keep all prior fallback shards.
  if(allowCrossSmall&&plan!=null&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&
     !plan.spaceRestored&&!plan.nasalRestored&&!plan.multiLongRestored&&plan.spaceFallback==null){
   if(finalResult.size()==1){
    String prior=finalResult.get(0);
    if((plan.logical==null||prior.equals(plan.logical))&&(plan.continuous==null||prior.equals(plan.continuous))){
     String repaired=TrustedVoicedVBoundary.restore(literalNasalSource,prior,words);
     if(!repaired.equals(prior)){finalResult=Collections.singletonList(repaired);if(plan.logical!=null)plan.logical=repaired;if(plan.continuous!=null)plan.continuous=repaired;}
    }
   }else if(plan.logical!=null&&plan.logical.equals(plan.continuous)){
    String repaired=TrustedVoicedVBoundary.restore(literalNasalSource,plan.logical,words);
    int bytes=repaired.getBytes(AquesPronunciation.CP932).length;
    if(!repaired.equals(plan.logical)&&bytes>120&&bytes<=plan.capacity){plan.logical=repaired;plan.continuous=repaired;}
   }
  }

  // Explicit period followed by one written space at an aligned seam;
  // only the bounded continuous candidate changes. Existing shards remain.
  if(allowCrossSmall&&plainUntaggedPart&&plan!=null&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&
     literalNasalSource.equals(s)&&plan.logical==null&&plan.continuous==null&&!plan.spaceRestored&&
     !plan.nasalRestored&&!plan.multiLongRestored&&plan.spaceFallback==null){
   try{String joined=TrustedPeriodSpaceSeam.restore(s,finalResult,words,
     side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false),plan.capacity);
    if(joined!=null)plan.continuous=joined;
   }catch(IOException|RuntimeException invalid){/* Keep prior safe shards. */}
  }

  // The already proven space packing may still omit the written period
  // before its comma/slash. Correct only that aligned logical gap.
  if(allowCrossSmall&&plainUntaggedPart&&plan!=null&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&
     literalNasalSource.equals(s)&&plan.spaceRestored&&!plan.nasalRestored&&!plan.multiLongRestored&&
     plan.logical!=null&&plan.logical.equals(plan.continuous)&&plan.spaceFallback!=null){
   try{String restored=TrustedPeriodSpaceSeam.restoreLogical(s,plan.logical,words,
     side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false),plan.capacity);
    if(restored!=null){plan.logical=restored;plan.continuous=restored;}
   }catch(IOException|RuntimeException invalid){/* Keep validated prior space packing. */}
  }
  // Source-aligned comma seam: retain both genuine written punctuation marks.
  if(allowCrossSmall&&plan!=null&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&
     literalNasalSource.equals(s)&&plan.logical==null&&plan.continuous==null&&!plan.spaceRestored&&
     !plan.nasalRestored&&!plan.multiLongRestored&&plan.spaceFallback==null){
   try{String joined=TrustedCommaStopSeam.join(s,finalResult,words,
      side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false),plan.capacity);
    if(joined!=null)plan.continuous=joined;
   }catch(IOException|RuntimeException invalid){/* Keep prior safe shards. */}
  }
  // Preserve one explicitly written leading ASCII space when every
  // subsequent fullwidth space can be aligned in the original single call.
  // Keep that original call as the complete, safe fallback.
  if(allowCrossSmall&&plan!=null&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&
     literalNasalSource.equals(s)&&plan.logical==null&&plan.continuous==null&&!plan.spaceRestored&&
     !plan.nasalRestored&&!plan.multiLongRestored&&plan.spaceFallback==null&&finalResult.size()==1){
   try{String restored=TrustedLeadingSpace.restore(s,finalResult.get(0),words,
      side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false),plan.capacity);
    if(restored!=null){plan.continuous=restored;plan.leadingSpaceRestored=true;}
   }catch(IOException|RuntimeException invalid){/* Keep prior safe call. */}
  }
  // Preserve all three explicitly written periods. Only remove an extra
  // terminal marker generated at a proven internal split in sentence three.
  if(allowCrossSmall&&plan!=null&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&
     literalNasalSource.equals(s)&&plan.logical==null&&plan.continuous==null&&!plan.spaceRestored&&
     !plan.nasalRestored&&!plan.multiLongRestored&&plan.spaceFallback==null){
   try{String joined=TrustedArtificialStopSeam.join(s,finalResult,words,
      side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false),plan.capacity);
    if(joined!=null)plan.continuous=joined;
   }catch(IOException|RuntimeException invalid){/* Keep prior safe shards. */}
  }
  // The existing large-shard grouped path can omit the explicit
  // exclamation phrase reset. Restore source-aligned internal markers only.
  if(allowCrossSmall&&plan!=null&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&
     literalNasalSource.equals(s)&&plan.logical==null&&plan.continuous==null&&!plan.spaceRestored&&
     !plan.nasalRestored&&!plan.multiLongRestored&&plan.spaceFallback==null){
   try{String restored=TrustedGroupedExclamation.restore(s,finalResult,words,
      side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false),plan.capacity);
    if(restored!=null){plan.continuous=restored;plan.groupedExclamationRestored=true;}
   }catch(IOException|RuntimeException invalid){/* Keep prior grouped route. */}
  }
  // Stock interval reading in the specific written conjunctive duration
  // context only. No change to calendar years, school years or other counters.
  if(allowCrossSmall&&plan!=null&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&
     literalNasalSource.equals(s)&&plan.logical==null&&plan.continuous==null&&!plan.spaceRestored&&
     !plan.nasalRestored&&!plan.multiLongRestored&&plan.spaceFallback==null&&finalResult.size()==1){
   String prior=finalResult.get(0);
   try{String fixed=TrustedElapsedYear.restore(s,prior,frontend.tokenizer(),words,
      side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false));
    if(!fixed.equals(prior))finalResult=Collections.singletonList(fixed);
   }catch(IOException|RuntimeException invalid){/* Keep prior safe reading. */}
  }
  // Correct this common noun only after a short single payload is established;
  // never change a multi-shard or restored/continuous fallback route.
  if(allowCrossSmall&&plan!=null&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&
     literalNasalSource.equals(s)&&plan.logical==null&&plan.continuous==null&&!plan.spaceRestored&&
     !plan.nasalRestored&&!plan.multiLongRestored&&plan.spaceFallback==null&&finalResult.size()==1){
   String prior=finalResult.get(0);
   try{String fixed=TrustedManagerReading.restore(s,prior,frontend.tokenizer(),words);
    if(!fixed.equals(prior))finalResult=Collections.singletonList(fixed);
   }catch(RuntimeException invalid){/* Keep the prior safe reading. */}
  }
  // Apply the isolated noun/case reading only to a valid direct single payload.
  if(allowCrossSmall&&plan!=null&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&
     literalNasalSource.equals(s)&&plan.logical==null&&plan.continuous==null&&!plan.spaceRestored&&
     !plan.nasalRestored&&!plan.multiLongRestored&&plan.spaceFallback==null&&finalResult.size()==1){
   String prior=finalResult.get(0);
   try{String fixed=TrustedGoldDeReading.restore(s,prior,frontend.tokenizer(),words);
    if(!fixed.equals(prior))finalResult=Collections.singletonList(fixed);
   }catch(RuntimeException invalid){/* Keep the prior safe reading. */}
  }
  // Keep the stock manner-question onset on the validated short direct path.
  if(allowCrossSmall&&plan!=null&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&
     literalNasalSource.equals(s)&&plan.logical==null&&plan.continuous==null&&!plan.spaceRestored&&
     !plan.nasalRestored&&!plan.multiLongRestored&&plan.spaceFallback==null&&finalResult.size()==1){
   String prior=finalResult.get(0);
   try{String fixed=TrustedHowBoundary.restore(s,prior,frontend.tokenizer(),words);
    if(!fixed.equals(prior))finalResult=Collections.singletonList(fixed);
   }catch(RuntimeException invalid){/* Keep the prior safe reading. */}
  }
  // Preserve the known initial negative explanatory expression only on
  // the already validated short direct path; no other reading is changed.
  if(allowCrossSmall&&plan!=null&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&
     literalNasalSource.equals(s)&&plan.logical==null&&plan.continuous==null&&!plan.spaceRestored&&
     !plan.nasalRestored&&!plan.multiLongRestored&&plan.spaceFallback==null&&finalResult.size()==1){
   String prior=finalResult.get(0);
   try{String fixed=TrustedNoMistakeBoundary.restore(s,prior,frontend.tokenizer(),words);
    if(!fixed.equals(prior))finalResult=Collections.singletonList(fixed);
   }catch(RuntimeException invalid){/* Keep the prior safe reading. */}
  }
  // The age correction is an optional primary call, never a replacement fallback plan.
  if(allowCrossSmall&&plan!=null&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&
     literalNasalSource.equals(s)&&!plan.spaceRestored&&!plan.nasalRestored&&!plan.multiLongRestored&&
     !plan.leadingSpaceRestored&&!plan.groupedExclamationRestored&&plan.spaceFallback==null){
   String ageRaw=finalResult.size()==1&&plan.logical==null&&plan.continuous==null?finalResult.get(0):
       finalResult.size()>1&&finalResult.size()<=PcmJoin.MAX_CHUNKS?plan.continuous:null;
   if(ageRaw!=null)try{String fixed=TrustedAgePrimary.restore(s,ageRaw,frontend.tokenizer(),words,
      side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false),plan.capacity);
     if(!fixed.equals(ageRaw))plan.agePrimary=fixed;
    }catch(IOException|RuntimeException invalid){/* Original plan remains complete. */}
  }
  // A second independent reading candidate may replace only an already eligible dry
  // continuous primary. All ordinary chunks and the original long-call fallback stay intact.
  if(allowCrossSmall&&plan!=null&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&
     literalNasalSource.equals(s)&&plan.agePrimary==null&&plan.continuous!=null&&
     finalResult.size()>1&&finalResult.size()<=PcmJoin.MAX_CHUNKS&&!plan.spaceRestored&&
     !plan.nasalRestored&&!plan.multiLongRestored&&!plan.leadingSpaceRestored&&
     !plan.groupedExclamationRestored&&plan.spaceFallback==null){
   try{String fixed=TrustedBetweenContinuous.restore(s,plan.continuous,frontend.tokenizer(),words,
      side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false),plan.capacity);
     if(!fixed.equals(plan.continuous))plan.betweenPrimary=fixed;
    }catch(IOException|RuntimeException invalid){/* Original plan remains complete. */}
  }
  // Pure source kana only: the known initial noun's written script is an optional
  // short direct payload. Existing normal and failure paths keep the original payload.
  if(allowCrossSmall&&plan!=null&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&
     literalNasalSource.equals(s)&&plan.agePrimary==null&&plan.betweenPrimary==null&&
     plan.logical==null&&plan.continuous==null&&!plan.spaceRestored&&!plan.nasalRestored&&
     !plan.multiLongRestored&&!plan.leadingSpaceRestored&&!plan.groupedExclamationRestored&&
     plan.spaceFallback==null&&finalResult.size()==1){
   String prior=finalResult.get(0);try{String fixed=TrustedLiteralNounScript.restore(s,prior,frontend.tokenizer(),words,
      side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false));
     if(!fixed.equals(prior))plan.scriptPrimary=fixed;
    }catch(IOException|RuntimeException invalid){/* Original plan remains complete. */}
  }
  // Exactly two source sentences and a proven artificial stop at a near-cap
  // internal shard boundary. Keep the original complete two-call plan as fallback.
  if(allowCrossSmall&&plan!=null&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&
     literalNasalSource.equals(s)&&plan.agePrimary==null&&plan.betweenPrimary==null&&plan.scriptPrimary==null&&
     plan.logical==null&&plan.continuous==null&&!plan.spaceRestored&&!plan.nasalRestored&&!plan.multiLongRestored&&
     !plan.leadingSpaceRestored&&!plan.groupedExclamationRestored&&plan.spaceFallback==null&&finalResult.size()==2){
   try{plan.twoSentencePrimary=TrustedTwoSentenceStopSeam.join(s,finalResult,words,
      side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false),plan.capacity);}
    catch(IOException|RuntimeException invalid){/* Original plan remains complete. */}
  }
  // Retain the written initial noun script inside one existing, space-restored
  // source group. Only the optional successful grouped call can change.
  if(allowCrossSmall&&plan!=null&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&
     literalNasalSource.equals(s)&&plan.spaceRestored&&plan.logical!=null&&plan.continuous!=null&&
     plan.logical.equals(plan.continuous)&&finalResult.size()>1&&!plan.nasalRestored&&!plan.multiLongRestored&&
     !plan.leadingSpaceRestored&&!plan.groupedExclamationRestored&&plan.agePrimary==null&&
     plan.betweenPrimary==null&&plan.scriptPrimary==null&&plan.twoSentencePrimary==null){
   try{String fixed=TrustedGroupedLiteralWa.restore(s,plan.logical,frontend.tokenizer(),words,
      side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false),plan.capacity);
     if(!fixed.equals(plan.logical))plan.groupedLiteralPrimary=fixed;
    }catch(IOException|RuntimeException invalid){/* Original groups and fallbacks stay complete. */}
  }
  // Preserve a simple written terminal common noun only in the already
  // source-aligned interval primary. A separate optional payload keeps its
  // proven reading correction and all original fallbacks available.
  if(allowCrossSmall&&plan!=null&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&
     literalNasalSource.equals(s)&&plan.betweenPrimary!=null&&plan.agePrimary==null){
   try{String fixed=TrustedTerminalLiteralBetween.restore(s,plan.betweenPrimary,frontend.tokenizer(),words,
      side->readings(side,true,"",plainUntaggedPart,null,romanEnabled,kataEnabled,false),plan.capacity);
     if(!fixed.equals(plan.betweenPrimary))plan.betweenScriptPrimary=fixed;
   }catch(IOException|RuntimeException invalid){/* Keep verified interval primary. */}
  }
  // One unique source-local anchor and an identical suffix prove the
  // target even when unrelated earlier conversion displaced its global index.
  // Keep the original complete join as an optional failure fallback.
  if(allowCrossSmall&&plan!=null&&kataEnabled&&dictionary&&custom.isEmpty()&&model!=null&&
     literalNasalSource.equals(s)&&plan.agePrimary==null&&plan.betweenPrimary==null&&plan.scriptPrimary==null&&
     plan.twoSentencePrimary==null&&plan.groupedLiteralPrimary==null&&plan.betweenScriptPrimary==null&&
     plan.logical==null&&plan.continuous==null&&!plan.spaceRestored&&!plan.nasalRestored&&!plan.multiLongRestored&&
     !plan.leadingSpaceRestored&&!plan.groupedExclamationRestored&&plan.spaceFallback==null&&
     finalResult.size()>1&&finalResult.size()<=PcmJoin.MAX_CHUNKS){
   try{List<String> fixed=TrustedUnknownDaySpan.restore(s,finalResult,frontend.tokenizer(),words);
    if(!fixed.equals(finalResult))plan.unknownSpanPrimary=fixed;
   }catch(RuntimeException invalid){/* Original complete join remains available. */}
  }
  return finalResult;
 }
 private static String repairWideComma(com.atilika.kuromoji.ipadic.Tokenizer tz,String source,String raw,WordReadings words){
  if(source.length()>256||!source.matches("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\u30fc]+\\u3000\\u3001[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\u30fc]+")||TrustedLiteralStop.BROAD_NUM.matcher(source).find())return raw;
  for(int j=0;j<source.length();j++)if(words.find(source,j,true,"")!=null)return raw;
  String q=CleanBoundaryCnn.fold(raw);
  if(!TrustedLiteralStop.SYMBOLS.matcher(q).matches()||!q.endsWith("\u3002")||q.indexOf('\u3002')!=q.length()-1||q.indexOf(',')>=0)return raw;
  int hit=q.indexOf("\u3001\u3001/");
  if(hit<1||hit+3>=q.length()-1||q.indexOf('\u3001')!=hit||q.lastIndexOf('\u3001')!=hit+1||q.length()!=raw.length())return raw;
  int at=source.indexOf('\u3000');String left=TrustedLiteralStop.readSide(tz,source.substring(0,at)),right=TrustedLiteralStop.readSide(tz,source.substring(at+2));
  if(left==null||right==null||left.isEmpty()||right.isEmpty())return raw;
  String before=q.substring(0,hit).replaceAll("[^\\u3041-\\u3096\\u30fc]",""),after=q.substring(hit+3).replaceAll("[^\\u3041-\\u3096\\u30fc]","");
  if(!left.equals(before)||!right.equals(after))return raw;
  String fixed=raw.substring(0,hit+2)+raw.substring(hit+3);
  if(fixed.getBytes(AquesPronunciation.CP932).length>AquesPronunciation.MAX_CHUNK_BYTES)return raw;
  List<String> validated=AquesPronunciation.render(Collections.singletonList(fixed));
  if(validated.size()!=1||!CleanBoundaryCnn.fold(validated.get(0)).equals(CleanBoundaryCnn.fold(fixed)))return raw;
  return fixed;
 }


 // Verified modal expression: Windows keeps these source tokens in a single
 // accent phrase. Final marker-only edit, after all existing packing.

 // Bare terminal simile after a written ordinary noun. The source-token
 // signature excludes desiderative verb endings and Katakana nouns.
 private static String repairTerminalNounMitai(Tokenizer tokenizer,String source,String prior,WordReadings words){
  String literal="\u307f\u305f\u3044",plain="/\u307f\u305f\u3044",accent="/\u307f\u305f'\u3044";
  int at=source.indexOf(literal),end=at+literal.length();String mark=prior.contains(accent)?accent:plain;int hit=prior.indexOf(mark);
  if(source.length()>512||source.indexOf('+')>=0||source.indexOf(0xff0b)>=0||source.indexOf('/')>=0||source.indexOf(0xff0f)>=0||source.indexOf('\'')>=0||source.indexOf(0xff07)>=0||at<=0||at!=source.lastIndexOf(literal)||hit<0||hit!=prior.lastIndexOf(mark)||prior.indexOf('<')>=0||prior.getBytes(AquesPronunciation.CP932).length>120)return prior;
  if(prior.contains(accent)&&prior.contains(plain))return prior;
  if(end!=source.length()&&!(end+1==source.length()&&"\u3002\uff01\uff1f!?".indexOf(source.charAt(end))>=0))return prior;
  if(!prior.substring(hit+mark.length()).matches("[\u3001\u3002\uff01\uff1f!?]*"))return prior;
  java.util.List<com.atilika.kuromoji.ipadic.Token> tokens=tokenizer.tokenize(source);
  boolean verified=false;int beforeStart=at;
  for(int i=1;i<tokens.size();i++){
   com.atilika.kuromoji.ipadic.Token before=tokens.get(i-1),y=tokens.get(i);
   if(y.getPosition()!=at)continue;
   String written=before.getSurface();
   verified=before.isKnown()&&before.getPosition()>=0&&before.getPosition()+written.length()==at&&before.getPartOfSpeechLevel1().equals("\u540d\u8a5e")&&before.getPartOfSpeechLevel2().equals("\u4e00\u822c")&&written.matches("[\\p{IsHan}\\p{IsHiragana}]+")&&written.matches(".*[\\p{IsHan}].*")&&y.isKnown()&&y.getSurface().equals(literal)&&"\u30df\u30bf\u30a4".equals(y.getReading())&&y.getPartOfSpeechLevel1().equals("\u540d\u8a5e")&&y.getPartOfSpeechLevel2().equals("\u975e\u81ea\u7acb");
   beforeStart=before.getPosition();break;
  }
  if(!verified)return prior;
  for(int i=0;i<source.length();i++){WordReadings.Rule r=words.find(source,i,true,"");if(r!=null&&i<end&&i+r.key.length()>beforeStart)return prior;}
  return prior.substring(0,hit)+"+\u307f\u305f\u3044"+prior.substring(hit+mark.length());
 }

 private static String repairModalYoda(Tokenizer tokenizer,String source,String prior,WordReadings words){
  String literal="\u3088\u3046\u3060",mark="/\u3088'\u3046+\u3060";
  int at=source.indexOf(literal),hit=prior.indexOf(mark);
  if(source.length()>512||source.indexOf('+')>=0||source.indexOf(0xff0b)>=0||source.indexOf('/')>=0||source.indexOf(0xff0f)>=0||source.indexOf('\'')>=0||source.indexOf(0xff07)>=0||at<=0||at!=source.lastIndexOf(literal)||hit<0||hit!=prior.lastIndexOf(mark)||prior.indexOf('<')>=0||prior.getBytes(AquesPronunciation.CP932).length>120)return prior;
  java.util.List<com.atilika.kuromoji.ipadic.Token> tokens=tokenizer.tokenize(source);
  boolean verified=false;int beforeStart=at;
  for(int i=1;i+1<tokens.size();i++){
   com.atilika.kuromoji.ipadic.Token before=tokens.get(i-1),y=tokens.get(i),d=tokens.get(i+1);
   if(y.getPosition()!=at)continue;
   String pos=before.getPartOfSpeechLevel1(),sub=before.getPartOfSpeechLevel2();
   boolean allowed=pos.equals("\u52d5\u8a5e")&&(sub.equals("\u81ea\u7acb")||sub.equals("\u975e\u81ea\u7acb"));
   verified=allowed&&before.isKnown()&&before.getPosition()>=0&&before.getPosition()+before.getSurface().length()==at&&y.isKnown()&&y.getSurface().equals("\u3088\u3046")&&"\u30e8\u30a6".equals(y.getReading())&&y.getPartOfSpeechLevel1().equals("\u540d\u8a5e")&&y.getPartOfSpeechLevel2().equals("\u975e\u81ea\u7acb")&&d.getPosition()==at+2&&d.isKnown()&&d.getSurface().equals("\u3060")&&"\u30c0".equals(d.getReading())&&d.getPartOfSpeechLevel1().equals("\u52a9\u52d5\u8a5e");
   beforeStart=before.getPosition();break;
  }
  if(!verified)return prior;
  for(int i=0;i<source.length();i++){WordReadings.Rule r=words.find(source,i,true,"");if(r!=null&&i<at+literal.length()&&i+r.key.length()>beforeStart)return prior;}
  return prior.substring(0,hit)+"+\u3088\u3046\u3060"+prior.substring(hit+mark.length());
 }

 // Local, source-proven common grammar markers; no phonetic kana changes.
 private static String repairCommonGrammarBoundary(Tokenizer tokenizer,String source,String prior,WordReadings words){
  if(source.length()>512||source.indexOf('+')>=0||source.indexOf(0xff0b)>=0||source.indexOf('/')>=0||source.indexOf(0xff0f)>=0||source.indexOf('\'')>=0||source.indexOf(0xff07)>=0||prior.indexOf('<')>=0||prior.getBytes(AquesPronunciation.CP932).length>120)return prior;
  String[] literals={"\u304b\u3069\u3046\u304b","\u3088\u3046\u306b","\u305d\u3046\u3060"};
  String[] marks={"+\u304b/\u3069'\u3046+\u304b","/\u3088'\u3046+\u306b","+\u305d'\u3046+\u3060"};
  String[] replacements={"+\u304b\u3069\u3046\u304b","+\u3088\u3046'\u306b","+\u305d'\u3046\u3060"};
  java.util.List<com.atilika.kuromoji.ipadic.Token> tokens=tokenizer.tokenize(source);
  for(int kind=0;kind<literals.length;kind++){
   String literal=literals[kind],mark=marks[kind];int at=source.indexOf(literal),end=at+literal.length(),hit=prior.indexOf(mark);
   if(at<=0||at!=source.lastIndexOf(literal)||hit<=0||hit!=prior.lastIndexOf(mark))continue;
   if(kind==2&&(end!=source.length()&&!(end+1==source.length()&&"\u3002\uff01\uff1f!?".indexOf(source.charAt(end))>=0)))continue;
   if(kind==2&&!prior.substring(hit+mark.length()).matches("[\u3001\u3002\uff01\uff1f!?]*"))continue;
   boolean verified=false;int beforeStart=at;
   for(int i=1;i+1<tokens.size();i++){
    com.atilika.kuromoji.ipadic.Token prev=tokens.get(i-1),a=tokens.get(i),b=tokens.get(i+1);
    if(a.getPosition()!=at)continue;
    String pos=prev.getPartOfSpeechLevel1(),sub=prev.getPartOfSpeechLevel2();
    boolean predicate=pos.equals("\u52d5\u8a5e")||pos.equals("\u5f62\u5bb9\u8a5e")||pos.equals("\u52a9\u52d5\u8a5e");
    if(!prev.isKnown()||prev.getPosition()<0||prev.getPosition()+prev.getSurface().length()!=at||!a.isKnown()||!b.isKnown())break;
    if(kind==0&&i+2<tokens.size()){
     com.atilika.kuromoji.ipadic.Token c=tokens.get(i+2);
     verified=(predicate||pos.equals("\u540d\u8a5e"))&&a.getSurface().equals("\u304b")&&"\u30ab".equals(a.getReading())&&a.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")&&a.getPartOfSpeechLevel2().equals("\u526f\u52a9\u8a5e\uff0f\u4e26\u7acb\u52a9\u8a5e\uff0f\u7d42\u52a9\u8a5e")&&b.getPosition()==at+1&&b.getSurface().equals("\u3069\u3046")&&"\u30c9\u30a6".equals(b.getReading())&&b.getPartOfSpeechLevel1().equals("\u526f\u8a5e")&&b.getPartOfSpeechLevel2().equals("\u52a9\u8a5e\u985e\u63a5\u7d9a")&&c.isKnown()&&c.getPosition()==at+3&&c.getSurface().equals("\u304b")&&"\u30ab".equals(c.getReading())&&c.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")&&c.getPartOfSpeechLevel2().equals("\u526f\u52a9\u8a5e\uff0f\u4e26\u7acb\u52a9\u8a5e\uff0f\u7d42\u52a9\u8a5e");
    }else if(kind==1){
     verified=predicate&&a.getSurface().equals("\u3088\u3046")&&"\u30e8\u30a6".equals(a.getReading())&&a.getPartOfSpeechLevel1().equals("\u540d\u8a5e")&&a.getPartOfSpeechLevel2().equals("\u975e\u81ea\u7acb")&&b.getPosition()==at+2&&b.getSurface().equals("\u306b")&&"\u30cb".equals(b.getReading())&&b.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")&&(b.getPartOfSpeechLevel2().equals("\u526f\u8a5e\u5316")||b.getPartOfSpeechLevel2().equals("\u683c\u52a9\u8a5e"));
    }else if(kind==2){
     verified=pos.equals("\u52d5\u8a5e")&&(sub.equals("\u81ea\u7acb")||sub.equals("\u975e\u81ea\u7acb"))&&a.getSurface().equals("\u305d\u3046")&&"\u30bd\u30a6".equals(a.getReading())&&a.getPartOfSpeechLevel1().equals("\u540d\u8a5e")&&a.getPartOfSpeechLevel2().equals("\u63a5\u5c3e")&&b.getPosition()==at+2&&b.getSurface().equals("\u3060")&&"\u30c0".equals(b.getReading())&&b.getPartOfSpeechLevel1().equals("\u52a9\u52d5\u8a5e");
    }
    beforeStart=prev.getPosition();break;
   }
   if(!verified)continue;
   boolean lock=false;for(int i=0;i<source.length();i++){WordReadings.Rule r=words.find(source,i,true,"");if(r!=null&&i<end&&i+r.key.length()>beforeStart){lock=true;break;}}
   if(lock)continue;
   String proposal=prior.substring(0,hit)+replacements[kind]+prior.substring(hit+mark.length());
   if(proposal.getBytes(AquesPronunciation.CP932).length<=120)return proposal;
  }
  return prior;
 }

 // Fixed common continuative/terminal boundaries. Only one source-proven,
 // marker-only repair after the unchanged final singleton guard.
 private static String repairTerminalGrammarBoundary(Tokenizer tokenizer,String source,String prior,WordReadings words){
  if(source.length()>512||source.indexOf('+')>=0||source.indexOf(0xff0b)>=0||source.indexOf('/')>=0||source.indexOf(0xff0f)>=0||source.indexOf('\'')>=0||source.indexOf(0xff07)>=0||prior.indexOf('<')>=0||prior.getBytes(AquesPronunciation.CP932).length>120)return prior;
  String[] literals={"\u307e\u307e","\u3068\u3044\u3044","\u3066\u3082\u3044\u3044","\u3067\u3082\u3044\u3044","\u306f\u305a"};
  java.util.List<com.atilika.kuromoji.ipadic.Token> tokens=tokenizer.tokenize(source);
  for(int kind=0;kind<literals.length;kind++){
   String literal=literals[kind];int at=source.indexOf(literal),end=at+literal.length();
   if(at<=0||at!=source.lastIndexOf(literal))continue;
   if((kind==2||kind==3)&&end!=source.length())continue;
   if(kind!=0&&(end!=source.length()&&!(end+1==source.length()&&"\u3002\uff01\uff1f!?".indexOf(source.charAt(end))>=0)))continue;
   String mark="",replacement="";
   if(kind==0){mark="/\u307e\u307e";replacement="+\u307e\u307e";}
   else if(kind==1){mark="\u3068\u3044\u3044";replacement="+\u3068\u3044\u3044";}
   else if(kind==2&&prior.contains("+\u3066\u3082\u3044\u3044")){mark="+\u3066\u3082\u3044\u3044";replacement="+\u3066+\u3082\u3044\u3044";}
   else if(kind==2||kind==3){mark="+\u3082/\u3044\u3044";replacement="+\u3082\u3044\u3044";}
   else{mark="/\u306f\u305a";replacement="+\u306f\u305a";}
   int hit=prior.indexOf(mark);
   if(hit<=0||hit!=prior.lastIndexOf(mark))continue;
   if(kind!=0&&!prior.substring(hit+mark.length()).matches("[\u3001\u3002\uff01\uff1f!?]*"))continue;
   if(kind==1&&!("\u3041" .charAt(0)<=prior.charAt(hit-1)&&prior.charAt(hit-1)<='\u3096'))continue;
   if((kind==2||kind==3)&&mark.equals("+\u3082/\u3044\u3044")&&prior.charAt(hit-1)!=(kind==2?'\u3066':'\u3067'))continue;
   boolean verified=false;int beforeStart=at;
   for(int i=1;i<tokens.size();i++){
    com.atilika.kuromoji.ipadic.Token prev=tokens.get(i-1);com.atilika.kuromoji.ipadic.Token a=tokens.get(i);
    if(a.getPosition()!=at)continue;
    if(!prev.isKnown()||prev.getPosition()<0||prev.getPosition()+prev.getSurface().length()!=at||!a.isKnown())break;
    String pos=prev.getPartOfSpeechLevel1(),sub=prev.getPartOfSpeechLevel2(),written=prev.getSurface();
    boolean predicate=pos.equals("\u52d5\u8a5e")||pos.equals("\u5f62\u5bb9\u8a5e")||pos.equals("\u52a9\u52d5\u8a5e");
    if(kind==0){
     boolean no=i>=2&&written.equals("\u306e")&&"\u30ce".equals(prev.getReading())&&pos.equals("\u52a9\u8a5e")&&sub.equals("\u9023\u4f53\u5316")&&tokens.get(i-2).isKnown()&&(tokens.get(i-2).getPartOfSpeechLevel1().equals("\u540d\u8a5e")||tokens.get(i-2).getPartOfSpeechLevel1().equals("\u526f\u8a5e"));
     verified=(predicate||no)&&a.getSurface().equals("\u307e\u307e")&&"\u30de\u30de".equals(a.getReading())&&a.getPartOfSpeechLevel1().equals("\u540d\u8a5e")&&a.getPartOfSpeechLevel2().equals("\u975e\u81ea\u7acb");
    }else if(kind==1&&i+1<tokens.size()){
     com.atilika.kuromoji.ipadic.Token b=tokens.get(i+1);
     verified=pos.equals("\u52d5\u8a5e")&&a.getSurface().equals("\u3068")&&"\u30c8".equals(a.getReading())&&a.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")&&a.getPartOfSpeechLevel2().equals("\u683c\u52a9\u8a5e")&&b.isKnown()&&b.getPosition()==at+1&&b.getSurface().equals("\u3044\u3044")&&"\u30a4\u30a4".equals(b.getReading())&&b.getPartOfSpeechLevel1().equals("\u52d5\u8a5e");
    }else if((kind==2||kind==3)&&i+2<tokens.size()){
     com.atilika.kuromoji.ipadic.Token b=tokens.get(i+1);com.atilika.kuromoji.ipadic.Token c=tokens.get(i+2);
     String first=kind==2?"\u3066":"\u3067";
     verified=pos.equals("\u52d5\u8a5e")&&a.getSurface().equals(first)&&a.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")&&a.getPartOfSpeechLevel2().equals("\u63a5\u7d9a\u52a9\u8a5e")&&b.isKnown()&&b.getPosition()==at+1&&b.getSurface().equals("\u3082")&&"\u30e2".equals(b.getReading())&&b.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")&&b.getPartOfSpeechLevel2().equals("\u4fc2\u52a9\u8a5e")&&c.isKnown()&&c.getPosition()==at+2&&c.getSurface().equals("\u3044\u3044")&&"\u30a4\u30a4".equals(c.getReading())&&c.getPartOfSpeechLevel1().equals("\u5f62\u5bb9\u8a5e")&&c.getPartOfSpeechLevel2().equals("\u975e\u81ea\u7acb");
    }else if(kind==4){
     boolean allowed=pos.equals("\u52d5\u8a5e")||pos.equals("\u5f62\u5bb9\u8a5e")||pos.equals("\u52a9\u52d5\u8a5e")&&(written.equals("\u306a\u3044")||written.equals("\u306a"));
     verified=allowed&&a.getSurface().equals("\u306f\u305a")&&"\u30cf\u30ba".equals(a.getReading())&&a.getPartOfSpeechLevel1().equals("\u540d\u8a5e")&&a.getPartOfSpeechLevel2().equals("\u975e\u81ea\u7acb");
    }
    beforeStart=prev.getPosition();break;
   }
   if(!verified)continue;
   boolean lock=false;for(int i=0;i<source.length();i++){WordReadings.Rule r=words.find(source,i,true,"");if(r!=null&&i<end&&i+r.key.length()>beforeStart){lock=true;break;}}
   if(lock)continue;
   String proposal=prior.substring(0,hit)+replacement+prior.substring(hit+mark.length());
   if(proposal.getBytes(AquesPronunciation.CP932).length<=120)return proposal;
  }
  return prior;
 }

 // Literal terminal conditional and negative-permission forms. Sentence-final
 // punctuation and lexical "\u3044\u3044 + noun" are excluded; leave distal symbols intact.
 private static String repairConditionalGrammarBoundary(Tokenizer tokenizer,String source,String prior,WordReadings words){
  if(source.length()>512||source.indexOf('+')>=0||source.indexOf(0xff0b)>=0||source.indexOf('/')>=0||source.indexOf(0xff0f)>=0||source.indexOf('\'')>=0||source.indexOf(0xff07)>=0||prior.indexOf('<')>=0||prior.getBytes(AquesPronunciation.CP932).length>120)return prior;
  String[] literals={"\u3070\u3044\u3044","\u305f\u3089\u3044\u3044","\u306a\u304f\u3066\u3044\u3044","\u306a\u304f\u3066\u3082\u3044\u3044"};
  java.util.List<com.atilika.kuromoji.ipadic.Token> tokens=tokenizer.tokenize(source);
  for(int kind=0;kind<literals.length;kind++){
   String literal=literals[kind];int at=source.indexOf(literal),end=at+literal.length();
   if(at<=0||at!=source.lastIndexOf(literal)||end!=source.length())continue;
   String mark="",replacement="";
   if(kind==0){mark=prior.contains("\u3070/\u3044\u3044")?"\u3070/\u3044\u3044":"\u3070+\u3044\u3044";replacement="\u3070\u3044\u3044";}
   else if(kind==1){mark="\u305f'\u3089/\u3044\u3044";replacement="\u305f\u3089\u3044\u3044";}
   else if(kind==2){mark="+\u306a'\u304f+\u3066\u3044\u3044";replacement="+\u306a\u304f\u3066\u3044\u3044";}
   else{mark="+\u306a'\u304f+\u3066+\u3082\u3044\u3044";replacement="+\u306a'\u304f\u3066+\u3082\u3044\u3044";}
   int hit=prior.indexOf(mark);
   if(hit<=0||hit!=prior.lastIndexOf(mark)||!prior.substring(hit+mark.length()).matches("[\u3002]*"))continue;
   if(kind==0&&"\u3041".charAt(0)>prior.charAt(hit-1)||kind==0&&prior.charAt(hit-1)>'\u3096')continue;
   boolean verified=false;int beforeStart=at;
   for(int i=1;i+1<tokens.size();i++){
    com.atilika.kuromoji.ipadic.Token prev=tokens.get(i-1);com.atilika.kuromoji.ipadic.Token a=tokens.get(i);com.atilika.kuromoji.ipadic.Token b=tokens.get(i+1);
    if(a.getPosition()!=at)continue;
    if(!prev.isKnown()||prev.getPosition()<0||prev.getPosition()+prev.getSurface().length()!=at||!a.isKnown()||!b.isKnown())break;
    String pos=prev.getPartOfSpeechLevel1();
    if(kind==0){
     verified=(pos.equals("\u52d5\u8a5e")||pos.equals("\u5f62\u5bb9\u8a5e")||pos.equals("\u52a9\u52d5\u8a5e"))&&prev.getConjugationForm().equals("\u4eee\u5b9a\u5f62")&&a.getSurface().equals("\u3070")&&"\u30d0".equals(a.getReading())&&a.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")&&a.getPartOfSpeechLevel2().equals("\u63a5\u7d9a\u52a9\u8a5e")&&b.getPosition()==at+1&&b.getSurface().equals("\u3044\u3044")&&"\u30a4\u30a4".equals(b.getReading())&&b.getPartOfSpeechLevel1().equals("\u5f62\u5bb9\u8a5e")&&b.getPartOfSpeechLevel2().equals("\u975e\u81ea\u7acb");
    }else if(kind==1){
     verified=pos.equals("\u52d5\u8a5e")&&a.getSurface().equals("\u305f\u3089")&&"\u30bf\u30e9".equals(a.getReading())&&a.getPartOfSpeechLevel1().equals("\u52a9\u52d5\u8a5e")&&b.getPosition()==at+2&&b.getSurface().equals("\u3044\u3044")&&"\u30a4\u30a4".equals(b.getReading())&&b.getPartOfSpeechLevel1().equals("\u5f62\u5bb9\u8a5e");
    }else{
     int ii=i+2;
     boolean mo=kind==3;
     if(mo){if(ii>=tokens.size())break;com.atilika.kuromoji.ipadic.Token c=tokens.get(ii++);if(!c.isKnown()||c.getPosition()!=at+3||!c.getSurface().equals("\u3082")||!"\u30e2".equals(c.getReading())||!c.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")||!c.getPartOfSpeechLevel2().equals("\u4fc2\u52a9\u8a5e"))break;}
     if(ii>=tokens.size())break;com.atilika.kuromoji.ipadic.Token c=tokens.get(ii);
     verified=pos.equals("\u52d5\u8a5e")&&a.getSurface().equals("\u306a\u304f")&&"\u30ca\u30af".equals(a.getReading())&&a.getPartOfSpeechLevel1().equals("\u52a9\u52d5\u8a5e")&&b.getPosition()==at+2&&b.getSurface().equals("\u3066")&&"\u30c6".equals(b.getReading())&&b.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")&&b.getPartOfSpeechLevel2().equals("\u63a5\u7d9a\u52a9\u8a5e")&&c.isKnown()&&c.getPosition()==at+(mo?4:3)&&c.getSurface().equals("\u3044\u3044")&&"\u30a4\u30a4".equals(c.getReading())&&c.getPartOfSpeechLevel1().equals("\u5f62\u5bb9\u8a5e")&&c.getPartOfSpeechLevel2().equals("\u975e\u81ea\u7acb");
    }
    beforeStart=prev.getPosition();break;
   }
   if(!verified)continue;
   boolean lock=false;for(int i=0;i<source.length();i++){WordReadings.Rule r=words.find(source,i,true,"");if(r!=null&&i<end&&i+r.key.length()>beforeStart){lock=true;break;}}
   if(lock)continue;
   String proposal=prior.substring(0,hit)+replacement+prior.substring(hit+mark.length());
   if(proposal.getBytes(AquesPronunciation.CP932).length<=120)return proposal;
  }
  return prior;
 }

 // Internal auxiliary boundary: one written occurrence and one phonetic
 // occurrence, exact known POS, no imported dictionary span overlap.
 private static String repairInternalAuxiliaryBoundary(Tokenizer tokenizer,String source,String prior,WordReadings words){
  if(source.length()>512||source.indexOf('+')>=0||source.indexOf(0xff0b)>=0||source.indexOf('/')>=0||source.indexOf(0xff0f)>=0||source.indexOf('\'')>=0||source.indexOf(0xff07)>=0||prior.indexOf('<')>=0||prior.getBytes(AquesPronunciation.CP932).length>120)return prior;
  String[] literals={"\u3082\u3089\u3048\u308b","\u3057\u76f4\u3059"};
  String[] markers={"\u3082\u3089\u3048+\u308b","+\u3057/\u306a\u304a+\u3059"};
  String[] replacements={"\u3082\u3089+\u3048\u308b","+\u3057+\u306a\u304a+\u3059"};
  java.util.List<com.atilika.kuromoji.ipadic.Token> ts=tokenizer.tokenize(source);
  for(int k=0;k<literals.length;k++){
   String literal=literals[k],mark=markers[k];int at=source.indexOf(literal),end=at+literal.length(),hit=prior.indexOf(mark);
   if(at<=0||at!=source.lastIndexOf(literal)||hit<=0||hit!=prior.lastIndexOf(mark))continue;
   boolean verified=false;int beforeStart=at;
   for(int i=1;i<ts.size();i++){
    com.atilika.kuromoji.ipadic.Token prev=ts.get(i-1);com.atilika.kuromoji.ipadic.Token a=ts.get(i);if(a.getPosition()!=at)continue;
    if(!prev.isKnown()||prev.getPosition()<0||prev.getPosition()+prev.getSurface().length()!=at||!a.isKnown())break;
    if(k==0&&i>=2){
     com.atilika.kuromoji.ipadic.Token v=ts.get(i-2);String p=prev.getSurface();
     verified=v.isKnown()&&v.getPosition()+v.getSurface().length()==prev.getPosition()&&v.getPartOfSpeechLevel1().equals("\u52d5\u8a5e")&&(p.equals("\u3066")||p.equals("\u3067"))&&prev.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")&&prev.getPartOfSpeechLevel2().equals("\u63a5\u7d9a\u52a9\u8a5e")&&a.getSurface().equals("\u3082\u3089\u3048\u308b")&&"\u30e2\u30e9\u30a8\u30eb".equals(a.getReading())&&a.getPartOfSpeechLevel1().equals("\u52d5\u8a5e")&&a.getPartOfSpeechLevel2().equals("\u975e\u81ea\u7acb");
     beforeStart=v.getPosition();
    }else if(k==1&&i+1<ts.size()){
     com.atilika.kuromoji.ipadic.Token b=ts.get(i+1);
     verified=prev.getPartOfSpeechLevel1().equals("\u540d\u8a5e")&&prev.getPartOfSpeechLevel2().equals("\u30b5\u5909\u63a5\u7d9a")&&a.getSurface().equals("\u3057")&&"\u30b7".equals(a.getReading())&&a.getPartOfSpeechLevel1().equals("\u52d5\u8a5e")&&"\u3059\u308b".equals(a.getBaseForm())&&b.isKnown()&&b.getPosition()==at+1&&b.getSurface().equals("\u76f4\u3059")&&"\u30ca\u30aa\u30b9".equals(b.getReading())&&b.getPartOfSpeechLevel1().equals("\u52d5\u8a5e")&&b.getPartOfSpeechLevel2().equals("\u975e\u81ea\u7acb");
     beforeStart=prev.getPosition();
    }
    break;
   }
   if(!verified)continue;
   boolean lock=false;for(int i=0;i<source.length();i++){WordReadings.Rule r=words.find(source,i,true,"");if(r!=null&&i<end&&i+r.key.length()>beforeStart){lock=true;break;}}
   if(lock)continue;
   String proposal=prior.substring(0,hit)+replacements[k]+prior.substring(hit+mark.length());
   if(proposal.getBytes(AquesPronunciation.CP932).length<=120)return proposal;
  }
  return prior;
 }
 // Source-proven single interior exclamation in ordinary Japanese only.
 // The stock renderer retains a slash after its generated comma in this case.
 private static String repairSingleInteriorExclamation(String source,String prior,WordReadings words){
  if(source.length()>256||!source.matches("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\u30fc]+[!\uff01][\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\u30fc]+")||prior.indexOf('<')>=0||prior.getBytes(AquesPronunciation.CP932).length>=120)return prior;
  int hit=prior.indexOf("\u3001");if(hit<=0||hit!=prior.lastIndexOf("\u3001")||hit+1>=prior.length())return prior;
  if(!prior.substring(hit+1,hit+2).matches("[\u3041-\u3096\u30a1-\u30f6]"))return prior;
  for(int i=0;i<source.length();i++){if(words.find(source,i,true,"")!=null)return prior;}
  String proposal=prior.substring(0,hit+1)+"/"+prior.substring(hit+1);
  return proposal.getBytes(AquesPronunciation.CP932).length<=120?proposal:prior;
 }


 // Double literal exclamation carries two comma pauses plus the stock phrase reset.
 private static String repairInteriorDoubleExclamation(String source,String prior,WordReadings words){
  if(source.length()>256||!source.matches("[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\u30fc]+[!\\uff01]{2}[\\p{IsHan}\\p{IsHiragana}\\p{IsKatakana}\\u30fc]+")||prior.indexOf('<')>=0||prior.getBytes(AquesPronunciation.CP932).length>=120)return prior;
  int hit=prior.indexOf("\u3001\u3001");if(hit<=0||prior.indexOf("\u3001")!=hit||prior.lastIndexOf("\u3001")!=hit+1||hit+2>=prior.length())return prior;
  if(!prior.substring(hit+2,hit+3).matches("[\u3041-\u3096\u30a1-\u30f6]"))return prior;
  for(int j=0;j<source.length();j++)if(words.find(source,j,true,"")!=null)return prior;
  String proposal=prior.substring(0,hit+2)+"/"+prior.substring(hit+2);
  return proposal.getBytes(AquesPronunciation.CP932).length<=120?proposal:prior;
 }
 private static String repairNegativeCopula(Tokenizer tokenizer,String source,String prior,WordReadings words){
  String literal="\u3058\u3083\u306a\u3044",mark="\u3058\u3083+\u306a";
  int at=source.indexOf(literal),hit=prior.indexOf(mark);
  if(source.length()>512||source.indexOf('+')>=0||source.indexOf(0xff0b)>=0||at<=0||at!=source.lastIndexOf(literal)||hit<0||hit!=prior.lastIndexOf(mark)||prior.indexOf('<')>=0||prior.getBytes(AquesPronunciation.CP932).length>120)return prior;
  if(!prior.startsWith("\u3058\u3083+\u306a'\u3044",hit)&&!prior.startsWith("\u3058\u3083+\u306a\u3044",hit))return prior;
  java.util.List<com.atilika.kuromoji.ipadic.Token> tokens=tokenizer.tokenize(source);
  boolean verified=false;int beforeStart=at;
  for(int i=1;i+1<tokens.size();i++){
   com.atilika.kuromoji.ipadic.Token before=tokens.get(i-1),j=tokens.get(i),n=tokens.get(i+1);
   if(j.getPosition()!=at)continue;
   verified=before.isKnown()&&before.getPosition()>=0&&before.getPosition()+before.getSurface().length()==at&&j.isKnown()&&j.getSurface().equals("\u3058\u3083")&&"\u30b8\u30e3".equals(j.getReading())&&j.getPartOfSpeechLevel1().equals("\u52a9\u8a5e")&&j.getPartOfSpeechLevel2().equals("\u526f\u52a9\u8a5e")&&n.getPosition()==at+2&&n.isKnown()&&n.getSurface().equals("\u306a\u3044")&&"\u30ca\u30a4".equals(n.getReading())&&n.getPartOfSpeechLevel1().equals("\u52a9\u52d5\u8a5e");
   beforeStart=before.getPosition();break;
  }
  if(!verified)return prior;
  for(int i=0;i<source.length();i++){WordReadings.Rule r=words.find(source,i,true,"");if(r!=null&&i<at+literal.length()&&i+r.key.length()>beforeStart)return prior;}
  return prior.substring(0,hit+2)+prior.substring(hit+3);
 }

 // Keep tagged compounds with adjacent Han characters on the historical path.
 private static boolean taggedPersonCounterBoundary(String text){
  int occurrences=0;
  for(int i=0;i+1<text.length();i++){
   if((text.charAt(i)=='\u4e00'||text.charAt(i)=='\u4e8c')&&text.charAt(i+1)=='\u4eba'){
    if(++occurrences>1||i+2<text.length()&&Character.UnicodeScript.of(text.codePointAt(i+2))==Character.UnicodeScript.HAN)return false;
   }
  }
  return occurrences==1;
 }

 private static final java.util.regex.Pattern LITERAL_DESU_NOUN=java.util.regex.Pattern.compile("([ァ-ヲーン]{2,55})です。?");
 static boolean literalDesuNounCandidate(String text){return LITERAL_DESU_NOUN.matcher(text).matches();}
 static String restoreLiteralDesuNoun(Tokenizer tokenizer,String source,String payload){
  java.util.regex.Matcher m=LITERAL_DESU_NOUN.matcher(source);
  if(!m.matches())return payload;
  String word=m.group(1);
  StringBuilder normal=new StringBuilder(word.length());
  for(int i=0;i<word.length();i++){
   char c=word.charAt(i);
   normal.append(c=='ー'?c:(char)(c-0x60));
  }
  String prefix=normal.toString();
  // Never replace an imported/custom reading that disagrees with the existing literal noun alignment.
  if(!payload.equals(prefix+"+で'す。"))return payload;
  List<Token> matches=tokenizer.tokenize(word);
  if(matches.size()!=1)return payload;
  Token token=matches.get(0);
  if(!token.isKnown()||!token.getSurface().equals(word)||!token.getPartOfSpeechLevel1().equals("名詞")||!token.getPartOfSpeechLevel2().equals("一般"))return payload;
  // At most 55 two-byte katakana, then at most 8 CP932 bytes for the fixed suffix.
  return prefix+(word.endsWith("ー")?"です。":"/で'す。");
 }

 private static final java.util.regex.Pattern GRADE_SURFACE=java.util.regex.Pattern.compile(
  "^(?:小学校|中学校|高等学校|小学|中学|高校|大学)?([1-6])年生(?=$|[。！？!?]|[がをのにはともでへや]|です|だ(?:った)?(?:$|[。！？!?]))");
 private static final java.util.regex.Pattern GRADE_OCCURRENCE=java.util.regex.Pattern.compile("[0-9０-９]+年生");
 // Only replace the ambiguous kana immediately following the same already-generated numeric atom.
 // Never introduce or alter the numeric atom, its value, boundaries, or byte length.
 static String schoolGrade(String source,String speech){
  java.util.regex.Matcher surface=GRADE_SURFACE.matcher(source);
  if(!surface.find()||speech.indexOf('|')>=0)return speech;
  java.util.regex.Matcher occurrences=GRADE_OCCURRENCE.matcher(source);
  if(!occurrences.find()||occurrences.find())return speech;
  String atom="<NUMK VAL="+surface.group(1)+" COUNTER=ねん>/";
  int pos=speech.indexOf(atom);
  if(pos<0||speech.indexOf(atom,pos+atom.length())>=0)return speech;
  int from=pos+atom.length(),end=from+2;
  if(!speech.startsWith("なま",from)||end<speech.length()&&"+/。？！".indexOf(speech.charAt(end))<0)return speech;
  return speech.substring(0,from)+"せい"+speech.substring(end);
 }

 private static final java.util.regex.Pattern LITERAL_SU_TA=java.util.regex.Pattern.compile("ス[タチツテト]");
 private static final java.util.regex.Pattern LITERAL_KATAKANA=java.util.regex.Pattern.compile("[ァ-ヲーン]+");
 static boolean literalSuTaCandidate(String s){
  return s.length()<=59&&LITERAL_KATAKANA.matcher(s).matches()&&LITERAL_SU_TA.matcher(s).find();
 }
 static String restoreLiteralSuTa(String src,String reading){
  if(!literalSuTaCandidate(src)||reading.length()!=src.length()+1||!reading.endsWith("。"))return reading;
  // All arrows here are kana-script substitutions, so CP932 bytes and the chunk boundary are unchanged.
  StringBuilder out=new StringBuilder(reading);
  for(int i=0;i<src.length();i++){
   char c=src.charAt(i);
   char hira=c=='ー'?c:(char)(c-0x60);
   if(reading.charAt(i)!=hira)return reading;
   if(c=='ス'&&i+1<src.length()&&"タチツテト".indexOf(src.charAt(i+1))>=0)out.setCharAt(i,'ス');
  }
  return out.toString();
 }
 static void play(Context context,byte[] wav)throws IOException,InterruptedException {
  play(context,wav,100,100,100);
 }
 static void play(Context context,byte[] wav,int pitch,int left,int right)throws IOException,InterruptedException {
  play(context,wav,pitch,left,right,()->false,()->{});
 }
 static void play(Context context,byte[] wav,int pitch,int left,int right,BooleanSupplier cancel,Runnable started)throws IOException,InterruptedException {
  if(cancel.getAsBoolean())throw new InterruptedException();
  File clip=File.createTempFile("utterance-",".wav",context.getCacheDir());
  java.util.concurrent.atomic.AtomicBoolean ok=new java.util.concurrent.atomic.AtomicBoolean(false);
  CountDownLatch latch=new CountDownLatch(1);
  android.os.HandlerThread thread=new android.os.HandlerThread("player");
  thread.start();
  MediaPlayer[] ref={null};
  android.os.Handler handler=new android.os.Handler(thread.getLooper());
  // Existing gains are applied either in the WAV (boost) or here as float channel gains.
  // The new independent master is always applied just once, after either route.
  boolean boost=left>100||right>100;
  final float baseLeft=boost?1f:left/100f,baseRight=boost?1f:right/100f;
  final class PlayerGain implements Runnable {
   int level=SpeechOutputLevel.DEFAULT;
   android.media.audiofx.LoudnessEnhancer enhancer;
   boolean enhancementFailed;
   void sync(MediaPlayer player){
    int next=SpeechOutputLevel.current(context);
    if(next==level)return;
    set(player,next);
   }
   void set(MediaPlayer player,int next){
    float scale=SpeechOutputLevel.factor(next);
    // Keep MediaPlayer channel gains within [0,1]. The separate session effect
    // applies at most +6.02 dB, with Android's sample-range compression.
    if(next<=SpeechOutputLevel.DEFAULT){
     player.setVolume(baseLeft*scale,baseRight*scale);
     releaseEnhancer();
    }else{
     player.setVolume(baseLeft,baseRight);
     if(!enhancementFailed)try{
      if(enhancer==null){
       int session=player.getAudioSessionId();
       if(session<=0)throw new IllegalStateException("No local audio session");
       enhancer=new android.media.audiofx.LoudnessEnhancer(session);
      }
      enhancer.setTargetGain(SpeechOutputLevel.enhancementMb(next));
      if(!enhancer.hasControl()||enhancer.setEnabled(true)!=android.media.audiofx.AudioEffect.SUCCESS||!enhancer.getEnabled())throw new IllegalStateException("Enhancement unavailable");
      SpeechOutputLevel.enhancementAvailable(true);
     }catch(RuntimeException unavailable){
      releaseEnhancer();enhancementFailed=true;SpeechOutputLevel.enhancementAvailable(false);
     }
    }
    level=next;
    if(BuildConfig.LOCAL_FIXTURE)android.util.Log.i("SingleBouyomi","OUTPUT_GAIN "+next+" "+baseLeft+" "+baseRight);
   }
   void releaseEnhancer(){
    if(enhancer==null)return;
    try{enhancer.setEnabled(false);}catch(RuntimeException ignored){}
    try{enhancer.release();}catch(RuntimeException ignored){}
    enhancer=null;
   }
   @Override public void run(){
    if(latch.getCount()==0||cancel.getAsBoolean())return;
    try{sync(ref[0]);}catch(IllegalStateException ended){return;}
    handler.postDelayed(this,60);
   }
  }
  PlayerGain gain=new PlayerGain();
  try{
   byte[] adjusted=PcmTone.rate(boost?PcmGain.boost(wav,left,right):wav,pitch);
   Files.write(clip.toPath(),adjusted);
   handler.post(()->{
    try {
     if(cancel.getAsBoolean()){latch.countDown();return;}
     MediaPlayer mp=new MediaPlayer();ref[0]=mp;
     mp.setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA)
       .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build());
     mp.setDataSource(clip.getAbsolutePath());
     mp.setOnCompletionListener(v->{ok.set(true);latch.countDown();});
     mp.setOnErrorListener((v,a,b)->{latch.countDown();return true;});
     mp.prepare();
     int output=SpeechOutputLevel.current(context);
     // Leave boosted playback at the player's existing unity default for migration parity.
     if(!boost||output!=SpeechOutputLevel.DEFAULT)gain.set(mp,output);
     if(BuildConfig.LOCAL_FIXTURE)android.util.Log.i("SingleBouyomi","TONE "+pitch+" "+PcmTone.durationMs(adjusted)+" "+mp.getDuration());
     if(cancel.getAsBoolean()){latch.countDown();return;}
     mp.start();
     handler.postDelayed(gain,60);
     started.run();
    }catch(Exception e){latch.countDown();}
   });
   // 8 kHz mono PCM16 plus ample startup slack. Poll the cancellation flag without blocking the UI.
   long deadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(15000+PcmTone.durationMs(adjusted));
   while(!latch.await(60,TimeUnit.MILLISECONDS)){
    if(cancel.getAsBoolean())throw new InterruptedException();
    if(System.nanoTime()>deadline)throw new IOException("playback timed out");
   }
   if(cancel.getAsBoolean())throw new InterruptedException();
   if(!ok.get())throw new IOException("playback incomplete");
  }finally{
   CountDownLatch released=new CountDownLatch(1);
   handler.removeCallbacks(gain);
   handler.post(()->{try{gain.releaseEnhancer();if(ref[0]!=null)ref[0].release();}finally{clip.delete();thread.quitSafely();released.countDown();}});
   released.await(2,TimeUnit.SECONDS);
  }
 }
}