package jp.nicoreader;
import android.content.*;

final class SpeechSettings {
 static final String NAME="speech-settings", BACKGROUND_AWAKE_KEY="backgroundReadingAwake";
 static final String[] VOICES={"a) 中性","b) 女性2","d) 男性2","g) 機械2","h) 男性1","r) ロボット","t) 機械1","y) 女性1"};
 static final String KICK_GIFT_KEY="kickGiftReading", KICK_POINTS_KEY="kickPointsReading";
 final boolean tags, viewer, operator, dictionary, autoSpeed, contextual, kickGift,kickPoints;
 final int autoStart, autoRate, autoMax;
 static final String[] CHOICES={"指定なし（標準の声）","中性","女性2","男性2","機械2","男性1","ロボット","機械1","女性1"};
 static final String[] KEYS={"baseSpeed","baseTone","baseVolume","speedMin","speedMax","toneMin","toneMax","volumeMin","volumeMax"};
 static final String[] LABELS={"速度","音程","音量","速度 下限","速度 上限","音程 下限","音程 上限","音量 下限","音量 上限"};
 static final int[] DEFAULTS={100,100,100,0,600,0,400,100,100};
 static final int[] LOW={50,50,0,0,0,0,0,0,0};
 static final int[] HIGH={300,200,300,Integer.MAX_VALUE,Integer.MAX_VALUE,Integer.MAX_VALUE,Integer.MAX_VALUE,300,300};
 final int mask, voice, limit, allowed;
 final int[] values=new int[KEYS.length];
 final String custom;
 static SharedPreferences prefs(Context c){return c.getSharedPreferences(NAME,Context.MODE_PRIVATE);}
 static boolean notification(String kind){return "gift".equals(kind)||"points".equals(kind);}
 static boolean notificationEnabled(Context c,String kind){return !notification(kind)||prefs(c).getBoolean("gift".equals(kind)?KICK_GIFT_KEY:KICK_POINTS_KEY,true);}
 SpeechSettings(Context c) {
  SharedPreferences p=prefs(c);tags=p.getBoolean("tags",true);viewer=p.getBoolean("viewer",true);
  operator=p.getBoolean("operator",true);dictionary=p.getBoolean("dictionary",true);kickGift=p.getBoolean(KICK_GIFT_KEY,true);kickPoints=p.getBoolean(KICK_POINTS_KEY,true);
  int savedMask=p.getInt("mask",SpeechRules.all());
  mask=(savedMask&~SpeechRules.REVERB)|(p.getBoolean("reverbTag",savedMask!=0)?SpeechRules.REVERB:0);voice=SpeechRules.clamp(p.getInt("defaultVoice",p.getInt("voice",7)==7?SpeechRules.NONE:p.getInt("voice",SpeechRules.NONE)),-1,7);
  allowed=p.getInt("allowedVoices",255)&255;
  for(int i=0;i<KEYS.length;i++)values[i]=SpeechRules.clamp(p.getInt(KEYS[i],DEFAULTS[i]),LOW[i],HIGH[i]);
  for(int i=3;i<KEYS.length;i+=2)values[i+1]=Math.max(values[i],values[i+1]);
  contextual=p.getBoolean("contextualReading",true);
  autoSpeed=p.getBoolean("autoSpeed",true);
  autoStart=Math.max(0,p.getInt("autoStart",AutoSpeed.START));
  autoRate=Math.max(1,p.getInt("autoRate",AutoSpeed.RATE));
  autoMax=SpeechRules.clamp(p.getInt("autoMax",AutoSpeed.MAX),50,300);
  limit=Math.max(0,p.getInt("limit",0));custom=p.getString("custom","");
 }
 SpeechRules.Profile profile(int v){return profile(v,values[0]);}
 SpeechRules.Profile profile(int v,int speed){return new SpeechRules.Profile(v,speed,values[1],values[2],values[3],values[4],values[5],values[6],values[7],values[8],allowed);}
 int activeMask(){return tags?mask:0;}
}
