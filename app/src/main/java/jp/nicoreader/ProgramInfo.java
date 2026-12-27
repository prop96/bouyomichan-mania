package jp.nicoreader;

import org.json.JSONObject;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class ProgramInfo {
 final String id,title,name;
 final long start;
 ProgramInfo(String id,String title,String name,long start) {
  this.id=id;this.title=title;this.name=name;this.start=start;
 }
 private static String str(JSONObject root,String key){
  return root==null||root.isNull(key)?"":root.optString(key,"").strip();
 }
 static ProgramInfo nico(String id,JSONObject config){
  JSONObject p=config.optJSONObject("program");
  if(p==null)return new ProgramInfo(id,"","",0);
  JSONObject supplier=p.optJSONObject("supplier");
  if(supplier==null)supplier=config.optJSONObject("supplier");
  JSONObject owner=supplier==null?null:supplier.optJSONObject("owner");
  String name=str(owner,"name");
  if(name.isEmpty())name=str(supplier,"name");
  // supplier.name is also the official channel display name for channel-owned programs.
  if(name.isEmpty())name=str(config.optJSONObject("socialGroup"),"name");
  return new ProgramInfo(id,str(p,"title"),name,p.optLong("beginTime",0));
 }
 static ProgramInfo twit(String id,JSONObject movie,String displayName,String channel){
  return new ProgramInfo(id,str(movie,"title"),displayName,movie.optLong("created",0));
 }
 String display(){
  String date=start>0&&start<253402300800L?DateTimeFormatter.ofPattern("uuuu/MM/dd HH:mm:ss z",Locale.JAPAN)
   .withZone(ZoneId.systemDefault()).format(Instant.ofEpochSecond(start)):"取得できません";
  return "タイトル："+(title.isEmpty()?"（タイトルなし・未取得）":title)
   +"\n配信者："+(name.isEmpty()?"取得できません":name)+"\n開始日時："+date;
 }
}
