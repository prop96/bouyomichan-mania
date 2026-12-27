package jp.nicoreader;
import java.io.IOException;import java.nio.ByteBuffer;import java.nio.ByteOrder;import java.util.List;
/** Join already-rendered PCM samples only; no resynthesis, trimming, silence insertion or rate changes. */
final class PcmJoin {
 static final int MAX_BYTES=4*1024*1024,MAX_CHUNKS=4;
 static int channels(byte[] wav)throws IOException{
  if(wav==null||wav.length<44||wav.length>MAX_BYTES)throw new IOException("PCM size");
  ByteBuffer b=ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);int c=b.getShort(22),align=b.getShort(32),size=b.getInt(40);
  if(b.getInt(0)!=0x46464952||b.getInt(4)!=wav.length-8||b.getInt(8)!=0x45564157||b.getInt(12)!=0x20746d66||b.getInt(16)!=16||b.getShort(20)!=1||b.getInt(24)!=8000||b.getInt(28)!=8000*align||(c!=1&&c!=2)||align!=c*2||b.getShort(34)!=16||b.getInt(36)!=0x61746164||size!=wav.length-44||size<=0||size%align!=0)throw new IOException("PCM format");return c;
 }
 static byte[] concat(List<byte[]> waves)throws IOException{
  return concatBounded(waves,MAX_CHUNKS);
 }
 static byte[] concatBounded(List<byte[]> waves,int cap)throws IOException{
  if(waves.size()<1||waves.size()>cap||cap>64)throw new IOException("PCM count");int c=0,total=44;
  for(byte[] wav:waves){int wc=channels(wav);if(c==0)c=wc;else if(c!=wc)throw new IOException("PCM channels");if(wav.length-44>MAX_BYTES-total)throw new IOException("PCM budget");total+=wav.length-44;}
  byte[] joined=new byte[total];System.arraycopy(waves.get(0),0,joined,0,44);int at=44;
  for(byte[] wav:waves){int n=wav.length-44;System.arraycopy(wav,44,joined,at,n);at+=n;}
  ByteBuffer b=ByteBuffer.wrap(joined).order(ByteOrder.LITTLE_ENDIAN);b.putInt(4,total-8);b.putInt(40,total-44);channels(joined);return joined;
 }
 private PcmJoin(){}
}
