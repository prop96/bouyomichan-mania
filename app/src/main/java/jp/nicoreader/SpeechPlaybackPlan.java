package jp.nicoreader;
import java.io.IOException;import java.util.*;import java.util.function.BooleanSupplier;
/** Bounded preparation. Effects are appended once per original-size phonetic group, never per internal DLL shard. */
final class SpeechPlaybackPlan {
 static int capacity(SpeechRules.Part part){return part.speed>=60?200:180;}
 static final class Prepared {
  final List<String> calls;final byte[] wav;final String mode;final int groups;final List<String> deferred;
  Prepared(List<String> calls,byte[] wav,String mode){this(calls,wav,mode,1);}
  Prepared(List<String> calls,byte[] wav,String mode,int groups){this.calls=calls;this.wav=wav;this.mode=mode;this.groups=groups;this.deferred=null;}
  Prepared(List<String> deferred){this.calls=Collections.emptyList();this.wav=null;this.mode="deferred_groups";this.groups=deferred.size();this.deferred=deferred;}
 }
 static void check(BooleanSupplier cancel)throws InterruptedException{if(cancel.getAsBoolean()||Thread.currentThread().isInterrupted())throw new InterruptedException();}
 private static byte[] dry(SingleVoice engine,SpeechRules.Part part,List<String> calls,BooleanSupplier cancel)throws IOException,InterruptedException{
  List<byte[]> waves=new ArrayList<>();int total=44;for(String text:calls){check(cancel);if(text.getBytes(AquesPronunciation.CP932).length>120)throw new IOException("fallback byte budget");byte[] wav=engine.synth(part.voice,text,part.speed);check(cancel);PcmJoin.channels(wav);if(wav.length-44>PcmJoin.MAX_BYTES-total)throw new IOException("dry budget");total+=wav.length-44;waves.add(wav);}
  return waves.size()==1?waves.get(0):PcmJoin.concatBounded(waves,64);
 }
 private static Prepared grouped(SingleVoice engine,SpeechRules.Part part,SingleVoice.ReadPlan plan,List<String> baseline,boolean trustedTags,BooleanSupplier cancel)throws IOException,InterruptedException{
  String full=plan.logical==null?String.join("",baseline):TrustedTagBoundary.apply(part,Collections.singletonList(plan.logical),trustedTags).get(0);
  List<String> groups=WindowsEquivalentSplit.groups(full);List<byte[]> waves=new ArrayList<>();List<String> calls=new ArrayList<>();int total=44;
  for(String group:groups){
   List<String> safe=plan.spaceFallback==null?baseline:TrustedTagBoundary.apply(part,plan.spaceFallback,trustedTags);
   Prepared one=renderGroup(engine,part,group,groups.size()==1?safe:null,cancel,plan.spaceRestored);
   if(one.wav.length-44>PcmJoin.MAX_BYTES-total)return new Prepared(groups);
   total+=one.wav.length-44;waves.add(one.wav);calls.addAll(one.calls);
  }
  byte[] wav=waves.size()==1?waves.get(0):PcmJoin.concatBounded(waves,64);check(cancel);
  return new Prepared(calls,wav,"grouped",groups.size());
 }
 // Each genuine source group is prepared independently; a huge total is streamed only at
 // these intended boundaries. Never apply effects separately to internal 120-byte shards.
 static Prepared renderGroup(SingleVoice engine,SpeechRules.Part part,String group,List<String> safeFallback,BooleanSupplier cancel)throws IOException,InterruptedException{
  return renderGroup(engine,part,group,safeFallback,cancel,group.contains("、/"));
 }
 private static Prepared renderGroup(SingleVoice engine,SpeechRules.Part part,String group,List<String> safeFallback,BooleanSupplier cancel,boolean restoreSpace)throws IOException,InterruptedException{
  check(cancel);byte[] wav=null;List<String> calls=null;int n=group.getBytes(AquesPronunciation.CP932).length;
  if(n<=capacity(part))try{wav=engine.synth(part.voice,group,part.speed);check(cancel);PcmJoin.channels(wav);calls=Collections.singletonList(group);}
  catch(IOException|RuntimeException invalid){check(cancel);wav=null;}
  if(wav==null){
   try{calls=WindowsEquivalentSplit.nativeShards(group,restoreSpace);wav=dry(engine,part,calls,cancel);}
   catch(IOException|RuntimeException invalid){check(cancel);if(safeFallback==null)throw new IOException("group render unavailable",invalid);calls=safeFallback;wav=dry(engine,part,calls,cancel);}
  }
  check(cancel);wav=PcmReverb.apply(wav,part.reverb);check(cancel);PcmJoin.channels(wav);return new Prepared(calls,wav,"source_group");
 }
 static Prepared tryAgePrimary(SingleVoice engine,SpeechRules.Part part,SingleVoice.ReadPlan plan,List<String> baseline,boolean trustedTags,BooleanSupplier cancel)throws InterruptedException{
  check(cancel);
  // Only the already eligible dry direct/continuous primary may use a revised reading.
  // On failure, the old complete plan (including fallback chunks) remains authoritative.
  if(trustedTags&&part.reverb==PcmReverb.NONE&&plan.agePrimary!=null){
   boolean direct=baseline.size()==1&&plan.continuous==null&&plan.logical==null;
   boolean continuous=baseline.size()>1&&baseline.size()<=PcmJoin.MAX_CHUNKS&&plan.continuous!=null&&
      !plan.spaceRestored&&!plan.nasalRestored&&!plan.multiLongRestored&&!plan.leadingSpaceRestored&&
      !plan.groupedExclamationRestored&&plan.spaceFallback==null;
   if(direct||continuous){
    String prior=direct?baseline.get(0):TrustedTagBoundary.apply(part,Collections.singletonList(plan.continuous),true).get(0);
    String fixed=TrustedTagBoundary.apply(part,Collections.singletonList(plan.agePrimary),true).get(0);
    int before=prior.getBytes(AquesPronunciation.CP932).length,after=fixed.getBytes(AquesPronunciation.CP932).length;
    if(!prior.equals(fixed)&&after>0&&after<=before&&(direct?before<=120:before>120&&after>120&&before<=capacity(part)))try{
     byte[] wav=engine.synth(part.voice,fixed,part.speed);check(cancel);PcmJoin.channels(wav);
     return new Prepared(Collections.singletonList(fixed),wav,direct?"direct":"continuous");
    }catch(IOException|RuntimeException unavailable){check(cancel);}
   }
  }
  return null;
 }
 static Prepared prepare(SingleVoice engine,SpeechRules.Part part,SingleVoice.ReadPlan plan,List<String> baseline,boolean trustedTags,BooleanSupplier cancel)throws InterruptedException{
  check(cancel);
  // One proven explicit leading space may cross the ordinary 120-byte
  // payload budget. Try it under the existing bounded native capacity;
  // failure returns to the original complete one-call route. Effects are
  // applied exactly once, and cancellation never enters that fallback.
  if(trustedTags&&baseline.size()==1&&plan.leadingSpaceRestored&&plan.continuous!=null&&
     baseline.get(0).getBytes(AquesPronunciation.CP932).length<=AquesPronunciation.MAX_CHUNK_BYTES){
   String text=TrustedTagBoundary.apply(part,Collections.singletonList(plan.continuous),true).get(0);
   int n=text.getBytes(AquesPronunciation.CP932).length;
   if(n>0&&n<=capacity(part))try{
    byte[] wav=engine.synth(part.voice,text,part.speed);check(cancel);PcmJoin.channels(wav);
    wav=PcmReverb.apply(wav,part.reverb);check(cancel);PcmJoin.channels(wav);
    return new Prepared(Collections.singletonList(text),wav,"leading_space");
   }catch(IOException|RuntimeException invalid){check(cancel);}
  }
  // This candidate is only for one existing grouped source part. If its
  // bounded call or effect fails, the ordinary grouped path is unchanged.
  if(trustedTags&&baseline.size()>PcmJoin.MAX_CHUNKS&&plan.groupedExclamationRestored&&plan.continuous!=null){
   String text=TrustedTagBoundary.apply(part,Collections.singletonList(plan.continuous),true).get(0);
   int n=text.getBytes(AquesPronunciation.CP932).length;
   if(n>120&&n<=capacity(part))try{
    byte[] wav=engine.synth(part.voice,text,part.speed);check(cancel);PcmJoin.channels(wav);
    wav=PcmReverb.apply(wav,part.reverb);check(cancel);PcmJoin.channels(wav);
    return new Prepared(Collections.singletonList(text),wav,"grouped_exclamation");
   }catch(IOException|RuntimeException invalid){check(cancel);}
  }
  Prepared age=tryAgePrimary(engine,part,plan,baseline,trustedTags,cancel);
  if(age!=null)return age;
  if(baseline.size()<2&&!plan.nasalRestored&&!plan.multiLongRestored)return null;
  if(BuildConfig.LOCAL_FIXTURE)android.util.Log.i("SingleBouyomi","PREPARE_BEGIN "+baseline.size());
  // Preserve the validated ordinary .56 path. Larger parts and all scoped effects use original-size groups.
  if(part.reverb!=PcmReverb.NONE||baseline.size()>PcmJoin.MAX_CHUNKS||plan.spaceRestored||plan.nasalRestored||plan.multiLongRestored)try{
   return grouped(engine,part,plan,baseline,trustedTags,cancel);
  }catch(IOException|RuntimeException invalid){
   check(cancel);
   // Fall back without playing any prepared audio. Keep one effect per original-size short part.
   if(part.reverb!=PcmReverb.NONE||plan.spaceRestored||plan.nasalRestored||plan.multiLongRestored)try{
    if(WindowsEquivalentSplit.groups(String.join("",baseline)).size()==1){
     List<String> safe=plan.spaceFallback==null?baseline:TrustedTagBoundary.apply(part,plan.spaceFallback,trustedTags);
     byte[] wav=PcmReverb.apply(dry(engine,part,safe,cancel),part.reverb);check(cancel);PcmJoin.channels(wav);return new Prepared(safe,wav,"grouped_fallback");
    }
   }catch(IOException|RuntimeException fallback){check(cancel);}
   return null;
  }
  if(plan.continuous!=null){
   List<String> candidate=TrustedTagBoundary.apply(part,Collections.singletonList(plan.continuous),trustedTags);
   String text=candidate.get(0);int size=text.getBytes(AquesPronunciation.CP932).length;
   if(size>AquesPronunciation.MAX_CHUNK_BYTES&&size<=capacity(part))try{
    byte[] wav=engine.synth(part.voice,text,part.speed);check(cancel);PcmJoin.channels(wav);
    return new Prepared(candidate,wav,"continuous");
   }catch(IOException|RuntimeException invalid){check(cancel);if(BuildConfig.LOCAL_FIXTURE)android.util.Log.i("SingleBouyomi","CONTINUOUS_FALLBACK");}
  }
  try{return new Prepared(baseline,dry(engine,part,baseline,cancel),"pcm_join");}
  catch(IOException|RuntimeException invalid){check(cancel);return null;}
 }
 private SpeechPlaybackPlan(){}
}
