package jp.nicoreader;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Settings-dialog draft. The stored custom-dictionary format and ordering stay unchanged. */
final class CustomDictionaryDraft {
 private static final Pattern LINE=Pattern.compile("[^\\r\\n\\x0B\\f\\x85\\u2028\\u2029]*(?:\\R|$)");
 private String raw;
 CustomDictionaryDraft(String saved){raw=saved==null?"":saved;}
 String text(){return raw;}
 static final class Entry{
  final String text;final int start,end;
  Entry(String text,int start,int end){this.text=text;this.start=start;this.end=end;}
 }
 List<Entry> entries(){
  ArrayList<Entry> rows=new ArrayList<>();Matcher m=LINE.matcher(raw);
  while(m.find()){
   String line=m.group().replaceFirst("\\R$","");
   if(!line.isBlank())rows.add(new Entry(line,m.start(),m.end()));
  }
  return rows;
 }
 void add(String entry){
  String line=entry==null?"":entry.strip();
  List<WordReadings.Rule> parsed=WordReadings.parseCustom(line);
  if(Pattern.compile("\\R").matcher(line).find()||parsed.size()!=1)
   throw new IllegalArgumentException("単語=読み（かな）を1件入力してください。");
  WordReadings.Rule next=parsed.get(0);
  for(WordReadings.Rule existing:WordReadings.parseCustom(raw))
   if(existing.key.equalsIgnoreCase(next.key))throw new IllegalArgumentException("同じ単語は登録済みです。変更するときは一覧から削除してください。");
  String combined=raw+(raw.isEmpty()||Pattern.compile("\\R$").matcher(raw).find()?"":"\n")+line;
  WordReadings.parseCustom(combined);raw=combined;
 }
 boolean remove(Entry row){
  // Stale dialog callbacks must never remove a different entry.
  for(Entry current:entries())if(row.start==current.start&&row.end==current.end&&row.text.equals(current.text)){
   raw=raw.substring(0,current.start)+raw.substring(current.end);return true;
  }
  return false;
 }
}
