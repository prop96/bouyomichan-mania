package jp.nicoreader;
import java.io.IOException;import java.nio.*;import java.util.*;import java.util.function.BooleanSupplier;
/** Combine already synthesized, effected source parts into one gapless PCM stream.
 * Equal rates retain the sample bytes. Different pitch rates only upsample (windowed sinc);
 * no inserted padding, trimming, crossfade or voice-generation approximation. */
final class PcmTimeline {
 static final int MAX_BYTES=16*1024*1024,MAX_SOURCE_BYTES=8*1024*1024,MAX_PIECES=64,COMMON_RATE=48000;
 static final class Clip {
  final byte[] wave;final int pitch,left,right;
  Clip(byte[] wave,int pitch,int left,int right){this.wave=wave;this.pitch=pitch;this.left=left;this.right=right;}
 }
 static final class Result {
  final byte[] wave;final int pitch,left,right,rate;final long[] boundaries;final boolean resampled;
  Result(byte[] wave,int pitch,int left,int right,int rate,long[] boundaries,boolean resampled){this.wave=wave;this.pitch=pitch;this.left=left;this.right=right;this.rate=rate;this.boundaries=boundaries;this.resampled=resampled;}
 }
 private static short clip(double v){return (short)Math.max(Short.MIN_VALUE,Math.min(Short.MAX_VALUE,Math.round(v)));}
 private static short scale(short v,int gain){return (short)Math.max(Short.MIN_VALUE,Math.min(Short.MAX_VALUE,v*gain/100));}
 private static int gcd(int a,int b){while(b!=0){int z=a%b;a=b;b=z;}return a;}
 private static double sinc(double x){return Math.abs(x)<1e-10?1:Math.sin(Math.PI*x)/(Math.PI*x);}
 private static final class Kernel {
  final int gcd;final double[][] taps;
  Kernel(int rate){
   gcd=gcd(rate,COMMON_RATE);int phases=COMMON_RATE/gcd;taps=new double[phases][16];
   for(int phase=0;phase<phases;phase++){
    double frac=(double)phase/phases,total=0;
    for(int k=0;k<16;k++){double dist=frac-(k-7);double v=Math.abs(dist)>=8?0:sinc(dist)*sinc(dist/8);taps[phase][k]=v;total+=v;}
    for(int k=0;k<16;k++)taps[phase][k]/=total;
   }
  }
 }
 private static short sample(ByteBuffer buf,int frames,int channels,int frame,int channel,int gain,boolean boost){
  int i=Math.min(Math.max(frame,0),frames-1);short v=buf.getShort(44+(i*channels+(channels==2?channel:0))*2);
  return boost?scale(v,gain):v;
 }
 static Result compose(List<Clip> clips,BooleanSupplier cancel)throws IOException,InterruptedException{
  if(clips.size()<2||clips.size()>MAX_PIECES)throw new IOException("timeline piece budget");
  Clip first=clips.get(0);int channels0=PcmJoin.channels(first.wave),source=0;boolean samePitch=true,sameGain=true,sameChannels=true;
  int[] channels=new int[clips.size()],frames=new int[clips.size()];
  for(int i=0;i<clips.size();i++){
   SpeechPlaybackPlan.check(cancel);Clip c=clips.get(i);if(c.pitch<50||c.pitch>200||c.left<0||c.left>300||c.right<0||c.right>300)throw new IOException("timeline tags");
   channels[i]=PcmJoin.channels(c.wave);frames[i]=(c.wave.length-44)/(2*channels[i]);if(c.wave.length-44>MAX_SOURCE_BYTES-source)throw new IOException("timeline source budget");source+=c.wave.length-44;
   samePitch&=c.pitch==first.pitch;sameGain&=c.left==first.left&&c.right==first.right;sameChannels&=channels[i]==channels0;
  }
  boolean exact=samePitch&&sameGain&&sameChannels;int rate=samePitch?8000:COMMON_RATE,outputChannels=exact?channels0:2,align=2*outputChannels;long[] boundaries=new long[clips.size()+1];
  for(int i=0;i<clips.size();i++){
   long count=samePitch?frames[i]:Math.round((double)frames[i]*COMMON_RATE/(8000*clips.get(i).pitch/100));
   boundaries[i+1]=boundaries[i]+Math.max(1,count);
   if(boundaries[i+1]>(MAX_BYTES-44)/align)throw new IOException("timeline output budget");
  }
  byte[] wave=new byte[44+(int)boundaries[clips.size()]*align];System.arraycopy(first.wave,0,wave,0,44);
  ByteBuffer out=ByteBuffer.wrap(wave).order(ByteOrder.LITTLE_ENDIAN);out.putInt(4,wave.length-8);out.putShort(22,(short)outputChannels);out.putInt(24,rate);out.putInt(28,rate*align);out.putShort(32,(short)align);out.putInt(40,wave.length-44);out.position(44);
  Map<Integer,Kernel> kernels=new HashMap<>();
  for(int i=0;i<clips.size();i++){
   SpeechPlaybackPlan.check(cancel);Clip c=clips.get(i);
   if(exact){out.put(c.wave,44,c.wave.length-44);continue;}
   ByteBuffer in=ByteBuffer.wrap(c.wave).order(ByteOrder.LITTLE_ENDIAN);int n=frames[i],ch=channels[i],count=(int)(boundaries[i+1]-boundaries[i]);boolean boost=c.left>100||c.right>100;int inputRate=8000*c.pitch/100;
   if(samePitch){
    for(int j=0;j<n;j++){if((j&1023)==0)SpeechPlaybackPlan.check(cancel);out.putShort(scale(sample(in,n,ch,j,0,100,false),c.left)).putShort(scale(sample(in,n,ch,j,1,100,false),c.right));}
   }else{
    Kernel kernel=kernels.computeIfAbsent(inputRate,Kernel::new);
    for(int j=0;j<count;j++){
     if((j&1023)==0)SpeechPlaybackPlan.check(cancel);
     long num=(long)j*inputRate;int at=(int)(num/COMMON_RATE),phase=(int)((num%COMMON_RATE)/kernel.gcd);
     for(int side=0;side<2;side++){
      int gain=side==0?c.left:c.right;double value=0;
      if(phase==0)value=sample(in,n,ch,at,side,gain,boost);
      else for(int k=0;k<16;k++)value+=kernel.taps[phase][k]*sample(in,n,ch,at+k-7,side,gain,boost);
      out.putShort(clip(boost?value:value*gain/100.0));
     }
    }
   }
  }
  SpeechPlaybackPlan.check(cancel);return new Result(wave,samePitch?first.pitch:100,exact?first.left:100,exact?first.right:100,rate,boundaries,!samePitch);
 }
 private PcmTimeline(){}
}
