package jp.nicoreader;

import java.util.*;
import java.util.regex.*;

final class SpeechRules {
 static final int VOICE=1, SPEED=2, PITCH=4, VOLUME=8, REVERB=16;
 private static final String SHORTCUTS="ybhdartg";
 private static final int[] VOICE_INDEX={7,1,4,2,0,5,6,3};
 private static final int ALL=VOICE|SPEED|PITCH|VOLUME|REVERB;
 private static final Pattern LINE_BREAK=Pattern.compile("\\R");
 // Keep the stock syntax: ASCII decimal dots and a single ASCII separator.
 private static final String DEC="[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+";
 private static final String NUM="(?:"+DEC+")";
 private static final String RAW_DEC="[0-9０-９]+(?:\\.[0-9０-９]*)?|\\.[0-9０-９]+";
 private static final String RAW_NUM="(?:"+RAW_DEC+")";
 private static final Pattern RAW_REVERB=Pattern.compile("残響[（(]"+RAW_NUM+"[ ,]"+RAW_NUM+"[ ,]"+RAW_NUM+"[）)]");
 private static final Pattern TAG=Pattern.compile(
   "([ybhdartg])\\)|((?:エコー|echo|やまびこ)\\)|残響\\("+NUM+"[ ,]"+NUM+"[ ,]"+NUM+"\\))|[左両中右]\\)|(?:声[質種優色]*|速度|音程|音量)\\(\\s*[+-]?[0-9]+(?:\\s*[, ]\\s*[+-]?[0-9]+)?\\s*\\)|\\((?:Speed|Tone|Volume)\\s+[+-]?[0-9]+(?:\\s+[+-]?[0-9]+)?\\s*\\)",
   Pattern.CASE_INSENSITIVE);
 static final class Part {
  final String text;
  final int voice, speed, pitch, left, right;
  final PcmReverb.Spec reverb;
  final boolean beforeEnabledTag;
  Part(String text,int voice,int speed,int pitch,int left,int right){
   this(text,voice,speed,pitch,left,right,PcmReverb.NONE);
  }
  Part(String text,int voice,int speed,int pitch,int left,int right,PcmReverb.Spec reverb){
   this(text,voice,speed,pitch,left,right,reverb,false);
  }
  Part(String text,int voice,int speed,int pitch,int left,int right,PcmReverb.Spec reverb,boolean beforeEnabledTag){
   this.beforeEnabledTag=beforeEnabledTag;this.text=text;this.voice=voice;this.speed=speed;this.pitch=pitch;this.left=left;this.right=right;this.reverb=reverb;
  }
 }
 static int clamp(int value,int low,int high){return Math.max(low,Math.min(high,value));}
 static final int NONE=-1;
 static final class Profile {
  final int voice,speed,pitch,volume,smin,smax,tmin,tmax,vmin,vmax,allowed;
  Profile(int voice,int speed,int pitch,int volume,int smin,int smax,int tmin,int tmax,int vmin,int vmax,int allowed){
   this.voice=voice;this.speed=speed;this.pitch=pitch;this.volume=volume;
   this.smin=smin;this.smax=smax;this.tmin=tmin;this.tmax=tmax;this.vmin=vmin;this.vmax=vmax;this.allowed=allowed;
  }
  int baselineVoice(){return voice==NONE?7:voice;}
  boolean canUse(int v){return (allowed&(1<<v))!=0;}
 }
 static List<Part> split(String input,int mask,Profile profile,int limit) {
  String rawInput=limitLines(input,limit),s=SingleVoice.halfSpeechParts(rawInput);
  Set<Integer> allowedReverb=acceptedNumericReverbs(rawInput,s);
  int voice=profile.baselineVoice(), speed=profile.speed, pitch=profile.pitch, left=profile.volume,right=profile.volume;
  ArrayList<Part> out=new ArrayList<>();
  if(mask==0)return s.isBlank()?out:Collections.singletonList(new Part(s,voice,speed,pitch,left,right));
  Matcher m=TAG.matcher(s);int at=0; PcmReverb.Spec reverb=PcmReverb.NONE;
  while(m.find()){
   if(m.group().startsWith("残響(")&&!allowedReverb.contains(m.start()))continue;
   if(m.start()>at){
    int first=out.size();
    reverb=addScoped(out,s.substring(at,m.start()),voice,speed,pitch,left,right,reverb);
    if(out.size()>first&&activeBoundary(m,mask,profile)){
     int last=out.size()-1;Part b=out.get(last);
     out.set(last,new Part(b.text,b.voice,b.speed,b.pitch,b.left,b.right,b.reverb,true));
    }
   }
   String raw=m.group();at=m.end();
   if(m.group(1)!=null) {
    int next=VOICE_INDEX[SHORTCUTS.indexOf(m.group(1).toLowerCase(Locale.ROOT).charAt(0))];
    if(!profile.canUse(next))continue;
    if((mask&VOICE)!=0)voice=next;
    if(next==7&&(mask&SPEED)!=0)speed=relative(60,profile.speed,profile.smin,profile.smax,50,300);
   }else if(m.group(2)!=null){
    if((mask&REVERB)!=0)reverb=PcmReverb.tag(raw);
   }else if(raw.length()==2) {
    // Windows uses 左/両/右; keep 中 as an Android alias for 両.
    if((mask&VOLUME)!=0) {
     char balance=raw.charAt(0);
     left=relative(balance=='右'?0:100,profile.volume,profile.vmin,profile.vmax,0,300);
     right=relative(balance=='左'?0:100,profile.volume,profile.vmin,profile.vmax,0,300);
    }
   }else{
    int open=raw.indexOf('(');
    String args=raw.substring(open+1,raw.length()-1).strip();
    String kind=raw.substring(0,open);
    if(open==0){
     String[] parts=args.split("\\s+",2);kind=parts[0].toLowerCase(Locale.ROOT);args=parts[1];
    }
    String[] nums=args.split("[,\\s]+");
    int n=integer(nums[0]);
    if(raw.startsWith("声")&&(mask&VOICE)!=0&&nums.length==1&&n>=1&&n<=8&&profile.canUse(VOICE_INDEX[n-1]))voice=VOICE_INDEX[n-1];
    else if((kind.equals("速度")||kind.equals("speed"))&&(mask&SPEED)!=0&&nums.length==1)speed=relative(n,profile.speed,profile.smin,profile.smax,50,300);
    else if((kind.equals("音程")||kind.equals("tone"))&&(mask&PITCH)!=0&&nums.length==1)pitch=relative(n,profile.pitch,profile.tmin,profile.tmax,50,200);
    else if((kind.equals("音量")||kind.equals("volume"))&&(mask&VOLUME)!=0){left=relative(n,profile.volume,profile.vmin,profile.vmax,0,300);right=nums.length==2?relative(integer(nums[1]),profile.volume,profile.vmin,profile.vmax,0,300):left;}
   }
  }
  if(at<s.length())addScoped(out,s.substring(at),voice,speed,pitch,left,right,reverb);
  out.removeIf(x->x.text.isBlank());return out;
 }
 private static boolean activeBoundary(Matcher m,int mask,Profile profile){
  if(m.group(1)!=null){
   int next=VOICE_INDEX[SHORTCUTS.indexOf(m.group(1).toLowerCase(Locale.ROOT).charAt(0))];
   return (mask&VOICE)!=0&&profile.canUse(next);
  }
  if(m.group(2)!=null)return (mask&REVERB)!=0&&PcmReverb.tag(m.group())!=PcmReverb.NONE;
  String raw=m.group();
  if(raw.length()==2)return (mask&VOLUME)!=0;
  int open=raw.indexOf('(');String args=raw.substring(open+1,raw.length()-1).strip(),kind=raw.substring(0,open);
  if(open==0){String[] x=args.split("\\s+",2);if(x.length!=2)return false;kind=x[0].toLowerCase(Locale.ROOT);args=x[1];}
  String[] nums=args.split("[,\\s]+");if(nums.length<1||nums.length>2)return false;int n=integer(nums[0]);
  if(raw.startsWith("声"))return (mask&VOICE)!=0&&nums.length==1&&n>=1&&n<=8&&profile.canUse(VOICE_INDEX[n-1]);
  if(kind.equals("速度")||kind.equals("speed"))return (mask&SPEED)!=0&&nums.length==1;
  if(kind.equals("音程")||kind.equals("tone"))return (mask&PITCH)!=0&&nums.length==1;
  if(kind.equals("音量")||kind.equals("volume"))return (mask&VOLUME)!=0;
  return false;
 }
 // Reverb is scoped to the current line, like the Windows documented tag.
 private static PcmReverb.Spec addScoped(ArrayList<Part> out,String s,int voice,int speed,int pitch,int left,int right,PcmReverb.Spec reverb){
  if(reverb!=PcmReverb.NONE){
   Matcher line=LINE_BREAK.matcher(s);
   if(line.find()){
    out.add(new Part(s.substring(0,line.end()),voice,speed,pitch,left,right,reverb));
    if(line.end()<s.length())out.add(new Part(s.substring(line.end()),voice,speed,pitch,left,right));
    return PcmReverb.NONE;
   }
  }
  out.add(new Part(s,voice,speed,pitch,left,right,reverb));
  return reverb;
 }
 private static int integer(String raw){
  try{return Integer.parseInt(raw);}catch(NumberFormatException e){return raw.startsWith("-")?Integer.MIN_VALUE:Integer.MAX_VALUE;}
 }
 private static int relative(int tag,int base,int min,int max,int floor,int ceiling){
  long value=(long)clamp(tag,min,max)*base/100;
  return (int)Math.max(floor,Math.min(ceiling,value));
 }
 static String limitLines(String input,int limit){
  if(limit<=0)return input;
  String[] lines=input.split("\\R",-1);
  for(int i=0;i<lines.length;i++){
   String line=lines[i];
   int count=line.codePointCount(0,line.length());
   if(count>limit)lines[i]=line.substring(0,line.offsetByCodePoints(0,limit))+"以下略";
  }
  return String.join("\n",lines);
 }
 static boolean hasExplicitTag(String input,int limit){
  String raw=limitLines(input,limit),s=SingleVoice.halfSpeech(raw);
  Matcher m=TAG.matcher(s);Set<Integer> accepted=acceptedNumericReverbs(raw,s);
  while(m.find())if(!m.group().startsWith("残響(")||accepted.contains(m.start()))return true;
  return false;
 }
 // A raw-source gate avoids accepting new syntactic variants merely via NFKC.
 private static Set<Integer> acceptedNumericReverbs(String raw,String normalized){
  if(!raw.contains("残響")||raw.length()>8192)return Collections.emptySet();
  Set<Integer> result=new HashSet<>();Matcher m=RAW_REVERB.matcher(raw);
  while(m.find()){
   if(m.group().length()>128||result.size()>=64)break;
   int start=SingleVoice.halfSpeech(raw.substring(0,m.start())).length();
   if(normalized.startsWith(SingleVoice.halfSpeech(m.group()),start))result.add(start);
  }
  return result;
 }
 static int all(){return ALL;}
}
