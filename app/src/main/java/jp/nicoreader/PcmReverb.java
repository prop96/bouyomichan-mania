package jp.nicoreader;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Stock residual echo; bounded 8kHz PCM feedback before playback tone conversion. */
final class PcmReverb {
 // Defaults documented by the Windows beta. These are the hard safety caps.
 static final float MAX_ADD_SECONDS=5, MAX_DELAY_SECONDS=2, MAX_GAIN=70;
 static final class Spec {
  final int add,delay,gain;
  private Spec(int add,int delay,int gain){this.add=add;this.delay=delay;this.gain=gain;}
 }
 static final Spec NONE=new Spec(0,0,0), ECHO=new Spec(4000,800,40), YAMABIKO=new Spec(20000,5599,40);
 private PcmReverb(){}
 static Spec tag(String raw){
  if(raw.equals("やまびこ)"))return YAMABIKO;
  if(raw.equals("エコー)")||raw.equalsIgnoreCase("echo)"))return ECHO;
  if(!raw.startsWith("残響(")||!raw.endsWith(")"))return NONE;
  String[] s=raw.substring(3,raw.length()-1).split("[ ,]",-1);
  if(s.length!=3)return NONE;
  try{
   float add=Float.parseFloat(s[0]), delay=Float.parseFloat(s[1]), gain=Float.parseFloat(s[2]);
   if(add<0||delay<=0||gain<=0||Float.isNaN(add)||Float.isNaN(delay)||Float.isNaN(gain))return NONE;
   int a=(int)((double)Math.min(add,MAX_ADD_SECONDS)*8000),b=(int)((double)Math.min(delay,MAX_DELAY_SECONDS)*8000),c=(int)Math.min(gain,MAX_GAIN);
   if(b==0||c==0)return NONE;
   return new Spec(a,b,c);
  }catch(NumberFormatException ex){return NONE;}
 }
 static byte[] apply(byte[] wav,Spec spec)throws IOException{
  if(spec==NONE)return wav;
  if(spec==null||spec.add<0||spec.add>40000||spec.delay<1||spec.delay>16000||spec.gain<1||spec.gain>70)
    throw new IOException("Unsafe reverb parameters");
  if(wav.length<44)throw new IOException("WAV too short");
  ByteBuffer in=ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
  int rate=in.getInt(24),channels=in.getShort(22),align=in.getShort(32),bytes=in.getInt(40);
  if(in.getInt(0)!=0x46464952||in.getInt(8)!=0x45564157||in.getInt(12)!=0x20746d66||
     in.getInt(16)!=16||in.getShort(20)!=1||in.getShort(34)!=16||in.getInt(36)!=0x61746164||
     rate!=8000||(channels!=1&&channels!=2)||align!=channels*2||bytes!=wav.length-44||bytes%align!=0)
   throw new IOException("Unexpected reverb PCM");
  if(wav.length>Integer.MAX_VALUE-spec.add*align)throw new IOException("Reverb WAV too large");
  byte[] data=java.util.Arrays.copyOf(wav,wav.length+spec.add*align);
  ByteBuffer out=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
  out.putInt(4,data.length-8);out.putInt(40,data.length-44);
  final int total=bytes/align+spec.add;
  for(int i=spec.delay;i<total;i++)for(int c=0;c<channels;c++){
   int at=44+i*align+2*c;
   int sample=out.getShort(at)+out.getShort(at-spec.delay*align)*spec.gain/100;
   out.putShort(at,(short)Math.max(Short.MIN_VALUE,Math.min(Short.MAX_VALUE,sample)));
  }
  return data;
 }
}
