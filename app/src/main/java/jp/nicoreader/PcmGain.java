package jp.nicoreader;
import java.io.IOException;
import java.nio.*;

final class PcmGain {
 static byte[] boost(byte[] wav,int left,int right)throws IOException{
  if(wav.length<44)throw new IOException("WAV too short");
  ByteBuffer in=ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
  int n=in.getInt(40), channels=in.getShort(22);
  if(in.getInt(0)!=0x46464952||in.getInt(8)!=0x45564157||in.getInt(12)!=0x20746d66
     ||in.getInt(16)!=16||in.getShort(20)!=1||in.getShort(34)!=16||in.getInt(36)!=0x61746164
     ||(channels!=1&&channels!=2)||n<0||n!=wav.length-44||n%(channels*2)!=0)
   throw new IOException("Unexpected PCM format");
  int frames=n/(channels*2);
  ByteBuffer out=ByteBuffer.allocate(44+frames*4).order(ByteOrder.LITTLE_ENDIAN);
  out.put(wav,0,44);
  out.putInt(4,out.capacity()-8);out.putShort(22,(short)2);out.putInt(28,in.getInt(24)*4);
  out.putShort(32,(short)4);out.putInt(40,frames*4);
  in.position(44);
  for(int i=0;i<frames;i++){
   short l=in.getShort(),r=channels==2?in.getShort():l;
   out.putShort(scaled(l,left)).putShort(scaled(r,right));
  }
  return out.array();
 }
 private static short scaled(short x,int gain){
  return (short)Math.max(Short.MIN_VALUE,Math.min(Short.MAX_VALUE,x*gain/100));
 }
}
