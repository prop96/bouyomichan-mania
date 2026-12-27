package jp.nicoreader;

import android.content.Context;
import android.content.SharedPreferences;

/** Final playback level; attenuation plus a bounded, session-local enhancement. Speech/tag settings and generated/prefetched audio are untouched. */
final class SpeechOutputLevel {
 static final int DEFAULT=100,MAX=200;
 private static volatile boolean enhancementUnavailable;
 private static final String FILE="speech-output",KEY="percent";
 private static volatile int level=-1;
 private SpeechOutputLevel(){}
 private static SharedPreferences prefs(Context c){return c.getSharedPreferences(FILE,Context.MODE_PRIVATE);}
 static int current(Context c){
  int value=level;
  if(value>=0)return value;
  synchronized(SpeechOutputLevel.class){
   if(level<0)level=clamp(prefs(c).getInt(KEY,DEFAULT));
   return level;
  }
 }
 static void set(int value){level=clamp(value);}
 static void persist(Context c){
  SharedPreferences p=prefs(c);
  int value=current(c);
  if(p.getInt(KEY,DEFAULT)!=value)p.edit().putInt(KEY,value).apply();
 }
 static float factor(int value){return Math.min(DEFAULT,clamp(value))/100f;}
 static int enhancementMb(int value){return value<=DEFAULT?0:(int)Math.round(2000.0*Math.log10(clamp(value)/100.0));}
 static void enhancementAvailable(boolean available){enhancementUnavailable=!available;}
 static boolean enhancementUnavailable(){return enhancementUnavailable;}
 private static int clamp(int value){return Math.max(0,Math.min(MAX,value));}
}
