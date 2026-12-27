package jp.nicoreader;

import android.content.SharedPreferences;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Local, explicit speech-settings-only migration. No general preference serialization.
 * Fixed v1 ASCII text format, bounded reader, exact declared fields, no strings from the user.
 */
final class SpeechTransfer {
 static final String FILE_NAME="bouyomi-speech-settings-v1.txt";
 static final int MAX_BYTES=2048;
 static final String HEADER="BOUYOMI-SPEECH-SETTINGS 1";
 private static final String[] FLAGS={"tags","viewer","operator","reverbTag","autoSpeed"};
 private static final String[] NUMBERS={"defaultVoice","allowedVoices","mask","limit","autoStart","autoRate","autoMax"};
 private static final int[] LOW={-1,0,0,0,0,1,50};
 private static final int[] HIGH={7,255,15,Integer.MAX_VALUE,Integer.MAX_VALUE,Integer.MAX_VALUE,300};

 // Build only from known numeric/boolean preferences, not getAll(), custom dictionary, or other stores.
 static byte[] exportSettings(SharedPreferences prefs)throws IOException{
  LinkedHashMap<String,String> m=new LinkedHashMap<>();
  int mask=prefs.getInt("mask",SpeechRules.all());
  int voice=SpeechRules.clamp(prefs.getInt("defaultVoice",prefs.getInt("voice",7)==7?SpeechRules.NONE:prefs.getInt("voice",SpeechRules.NONE)),-1,7);
  boolean[] flags={prefs.getBoolean("tags",true),prefs.getBoolean("viewer",true),prefs.getBoolean("operator",true),
    prefs.getBoolean("reverbTag",mask!=0),prefs.getBoolean("autoSpeed",true)};
  for(int i=0;i<FLAGS.length;i++)m.put(FLAGS[i],Boolean.toString(flags[i]));
  int[] numbers={voice,prefs.getInt("allowedVoices",255)&255,mask&15,Math.max(0,prefs.getInt("limit",0)),
   Math.max(0,prefs.getInt("autoStart",AutoSpeed.START)),Math.max(1,prefs.getInt("autoRate",AutoSpeed.RATE)),
   SpeechRules.clamp(prefs.getInt("autoMax",AutoSpeed.MAX),50,300)};
  for(int i=0;i<NUMBERS.length;i++)m.put(NUMBERS[i],Integer.toString(numbers[i]));
  int[] values=new int[SpeechSettings.KEYS.length];
  for(int i=0;i<values.length;i++)values[i]=SpeechRules.clamp(prefs.getInt(SpeechSettings.KEYS[i],SpeechSettings.DEFAULTS[i]),SpeechSettings.LOW[i],SpeechSettings.HIGH[i]);
  for(int i=3;i<values.length;i+=2)values[i+1]=Math.max(values[i],values[i+1]);
  for(int i=0;i<values.length;i++)m.put(SpeechSettings.KEYS[i],Integer.toString(values[i]));
  StringBuilder result=new StringBuilder(HEADER).append('\n');
  for(Map.Entry<String,String> e:m.entrySet())result.append(e.getKey()).append('=').append(e.getValue()).append('\n');
  byte[] bytes=result.toString().getBytes(StandardCharsets.US_ASCII);
  // Export format must satisfy the same rules as import.
  decode(new ByteArrayInputStream(bytes));return bytes;
 }

 static Snapshot decode(InputStream stream)throws IOException{
  if(stream==null)throw new IOException("Cannot open file");
  ByteArrayOutputStream data=new ByteArrayOutputStream(512);
  byte[] buf=new byte[256];int read;
  while((read=stream.read(buf))!=-1){
   if(read==0){int one=stream.read();if(one==-1)break;buf[0]=(byte)one;read=1;}
   if(data.size()+read>MAX_BYTES)throw new IOException("Excess file size");
   data.write(buf,0,read);
  }
  byte[] raw=data.toByteArray();
  if(raw.length==0)throw new IOException("Empty file");
  for(byte b:raw){int v=b&255;if(v!=10&&v!=13&&(v<32||v>126))throw new IOException("Non-ASCII settings");}
  String text=new String(raw,StandardCharsets.US_ASCII).replace("\r\n","\n");
  if(text.indexOf('\r')>=0)throw new IOException("Invalid line break");
  // Allow ordinary CRLF and optional final LF, no blank lines/duplicates/extra fields.
  if(text.endsWith("\n"))text=text.substring(0,text.length()-1);
  String[] lines=text.split("\n",-1);
  if(lines.length!=1+FLAGS.length+NUMBERS.length+SpeechSettings.KEYS.length||!HEADER.equals(lines[0]))
   throw new IOException("Unexpected version/fields");
  LinkedHashMap<String,Object> values=new LinkedHashMap<>(); int row=1;
  for(String key:FLAGS){
   String v=field(lines[row++],key);
   if(!v.equals("true")&&!v.equals("false"))throw new IOException("Invalid flag");
   values.put(key,Boolean.valueOf(v));
  }
  for(int i=0;i<NUMBERS.length;i++)values.put(NUMBERS[i],number(field(lines[row++],NUMBERS[i]),LOW[i],HIGH[i]));
  for(int i=0;i<SpeechSettings.KEYS.length;i++)
   values.put(SpeechSettings.KEYS[i],number(field(lines[row++],SpeechSettings.KEYS[i]),SpeechSettings.LOW[i],SpeechSettings.HIGH[i]));
  for(int i=3;i<SpeechSettings.KEYS.length;i+=2)
   if((Integer)values.get(SpeechSettings.KEYS[i])>(Integer)values.get(SpeechSettings.KEYS[i+1]))
    throw new IOException("Invalid bounds");
  return new Snapshot(values);
 }
 private static String field(String line,String key)throws IOException{
  String prefix=key+"=";
  if(!line.startsWith(prefix)||line.length()==prefix.length())throw new IOException("Unexpected field");
  return line.substring(prefix.length());
 }
 private static int number(String v,int low,int high)throws IOException{
  if(!v.matches("-?(?:0|[1-9][0-9]{0,9})")||v.equals("-0"))throw new IOException("Invalid number");
  try{int n=Integer.parseInt(v);if(n>=low&&n<=high)return n;}catch(NumberFormatException ignored){}
  throw new IOException("Out of range");
 }
 static final class Snapshot {
  private final Map<String,Object> values;
  private Snapshot(Map<String,Object> v){values=Collections.unmodifiableMap(new LinkedHashMap<>(v));}
  int num(String key){return (Integer)values.get(key);}
  boolean flag(String key){return (Boolean)values.get(key);}
  // Exactly one transaction. Never clear() and never read/write other preference stores.
  boolean applyTo(SharedPreferences p){
   SharedPreferences.Editor e=p.edit();
   for(Map.Entry<String,Object> field:values.entrySet()){
    if(field.getValue() instanceof Integer)e.putInt(field.getKey(),(Integer)field.getValue());
    else e.putBoolean(field.getKey(),(Boolean)field.getValue());
   }
   return e.commit();
  }
 }
}
