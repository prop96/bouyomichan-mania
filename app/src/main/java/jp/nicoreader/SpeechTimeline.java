package jp.nicoreader;
import java.io.IOException;import java.util.*;import java.util.function.BooleanSupplier;
/** Prepare a single comment before media playback. Never retry an already-played prefix. */
final class SpeechTimeline {
 static final class Piece {
  final SpeechRules.Part part;final SpeechPlaybackPlan.Prepared prepared;
  Piece(SpeechRules.Part part,SpeechPlaybackPlan.Prepared prepared){this.part=part;this.prepared=prepared;}
 }
 static final class Prepared {
  final List<Piece> pieces;final PcmTimeline.Result audio;
  Prepared(List<Piece> pieces,PcmTimeline.Result audio){this.pieces=pieces;this.audio=audio;}
 }
 static Prepared prepare(SingleVoice engine,List<SpeechRules.Part> parts,boolean dictionary,String custom,boolean contextual,String literalSource,boolean roman,boolean kata,BooleanSupplier cancel)throws InterruptedException{
  if(parts.size()<2||parts.size()>PcmTimeline.MAX_PIECES)return null;
  if(BuildConfig.LOCAL_FIXTURE)android.util.Log.i("SingleBouyomi","TIMELINE_PREPARE_BEGIN "+parts.size());
  try{
   List<Piece> pieces=new ArrayList<>();List<PcmTimeline.Clip> clips=new ArrayList<>();int total=0;
   for(SpeechRules.Part part:parts){
    SpeechPlaybackPlan.check(cancel);
    try{
     boolean trusted=dictionary&&custom.isEmpty();
     SingleVoice.ReadPlan plan=engine.plan(part.text,dictionary,custom,contextual,literalSource,roman,kata,SpeechPlaybackPlan.capacity(part));
     List<String> baseline=TrustedTagBoundary.apply(part,plan.chunks,trusted);
     SpeechPlaybackPlan.Prepared item=SpeechPlaybackPlan.prepare(engine,part,plan,baseline,trusted,cancel);
     if(item!=null){if(item.deferred!=null)return null;total=add(pieces,clips,part,item,total);continue;}
     for(String symbols:baseline){
      SpeechPlaybackPlan.check(cancel);
      byte[] wav=PcmReverb.apply(engine.synth(part.voice,symbols,part.speed),part.reverb);
      total=add(pieces,clips,part,new SpeechPlaybackPlan.Prepared(Collections.singletonList(symbols),wav,"native"),total);
     }
    }catch(SingleVoice.Unreadable ignored){}
   }
   if(pieces.size()<2)return null;
   PcmTimeline.Result audio=PcmTimeline.compose(clips,cancel);SpeechPlaybackPlan.check(cancel);
   return new Prepared(pieces,audio);
  }catch(IOException|RuntimeException unavailable){SpeechPlaybackPlan.check(cancel);return null;}
 }
 private static int add(List<Piece> pieces,List<PcmTimeline.Clip> clips,SpeechRules.Part part,SpeechPlaybackPlan.Prepared prepared,int total)throws IOException{
  PcmJoin.channels(prepared.wav);int size=prepared.wav.length-44;if(pieces.size()>=PcmTimeline.MAX_PIECES||size>PcmTimeline.MAX_SOURCE_BYTES-total)throw new IOException("comment PCM budget");
  pieces.add(new Piece(part,prepared));clips.add(new PcmTimeline.Clip(prepared.wav,part.pitch,part.left,part.right));return total+size;
 }
 private SpeechTimeline(){}
}
