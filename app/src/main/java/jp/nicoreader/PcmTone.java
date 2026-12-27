package jp.nicoreader;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Windows beta21 encodes tone as PCM sample rate; never time-stretch speech. */
final class PcmTone {
 static byte[] rate(byte[] wav,int tone)throws IOException{
  if(tone==100)return wav;
  if(tone<50||tone>200||wav.length<44)throw new IOException("Invalid tone or WAV");
  ByteBuffer view=ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
  int old=view.getInt(24),channels=view.getShort(22),align=view.getShort(32),bytes=view.getInt(40);
  if(view.getInt(0)!=0x46464952||view.getInt(8)!=0x45564157||view.getInt(12)!=0x20746d66||
    view.getInt(16)!=16||view.getShort(20)!=1||view.getShort(34)!=16||view.getInt(36)!=0x61746164||
    old!=8000||channels<1||channels>2||align!=channels*2||bytes!=wav.length-44||bytes%align!=0)
   throw new IOException("Unexpected tone PCM format");
  int rate=old*tone/100;
  byte[] copy=wav.clone();
  ByteBuffer out=ByteBuffer.wrap(copy).order(ByteOrder.LITTLE_ENDIAN);
  out.putInt(24,rate);out.putInt(28,rate*align);
  return copy;
 }
 static long durationMs(byte[] wav){
  ByteBuffer b=ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);return b.getInt(40)*1000L/b.getInt(28);
 }
}

