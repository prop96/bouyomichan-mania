package jp.nicoreader;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.*;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

final class LicenseNotices {
 static final String SETUP_CREDIT="棒読みちゃんマニアは独立したアプリです。作者配布の棒読みちゃん β21（© みちあき）から、旧版 AquesTalk（Windows 用、© 株式会社アクエスト）を利用します。音声DLLは本アプリに同梱していません。";
 private static final String LICENSE_SHA="64fd7f847a092f1fbcd25f0e127c29d2841dd8e0b7d8d4129cdedcc31e27f53e";
 private static final String[][] VOICE_LICENSES={
  {"f1","AqLicence.txt"},{"f2","AqLicence.txt"},{"m1","AqLicence.txt"},{"m2","AqLicence.txt"},
  {"r1","AqLicence.txt"},{"imd1","AqLicense.txt"},{"jgr","AqLicense.txt"},{"dvd","AqLicense.txt"}
 };
 private LicenseNotices(){}

 static void show(Activity a,File importedRoot,Runnable officialPage){
  ScrollView scroll=new ScrollView(a);
  LinearLayout list=new LinearLayout(a);list.setOrientation(LinearLayout.VERTICAL);
  int padding=Math.round(18*a.getResources().getDisplayMetrics().density);
  list.setPadding(padding,padding,padding,padding);
  scroll.addView(list);
  label(list,asset(a,"LICENSES-ja.txt"),15);
  entry(list,"棒読みちゃんマニアの利用条件","APP-LICENSE-ja.txt");
  button(list,"棒読みちゃん作者の公式配布ページ（β21）",officialPage);
  button(list,"取り込んだ AquesTalk の使用許諾契約書",()->textDialog(a,
    "AquesTalk 使用許諾契約書（端末内）",importedTerms(importedRoot)));
  entry(list,"Tiny386 / BSD 3-Clause","tiny386-BSD-3-Clause.txt");
  entry(list,"Kuromoji core / Apache 2.0","kuromoji-core-0.9.0-LICENSE.md","kuromoji-core-0.9.0-CONTRIBUTORS.md");
  entry(list,"Kuromoji IPADIC / ライセンス・辞書の表示","kuromoji-ipadic-0.9.0-LICENSE.md",
    "kuromoji-ipadic-0.9.0-NOTICE.md","kuromoji-ipadic-0.9.0-CONTRIBUTORS.md");
  entry(list,"OkHttp / Okio / Kotlin 標準ライブラリ","NETWORK-DEPENDENCIES.txt","Apache-2.0.txt");
  entry(list,"Public Suffix List / MPL 2.0","PUBLIC-SUFFIX-SOURCE.txt","okhttp-4.12.0-publicsuffix-NOTICE.txt","MPL-2.0.txt");
  entry(list,"ZXing / Apache 2.0","ZXing-NOTICE.txt","Apache-2.0.txt");
  button(list,"Cloudflare・Go・Gson・NDK の原文表示",()->phoneNotices(a));
  new AlertDialog.Builder(a).setTitle("ライセンス・著作権").setView(scroll)
   .setPositiveButton("閉じる",null).show();
 }
 private static void phoneNotices(Activity a){
  java.util.ArrayList<String> entries=new java.util.ArrayList<>();
  try(java.util.zip.ZipInputStream zip=new java.util.zip.ZipInputStream(a.getAssets().open("notices/cloudflared-android-NOTICES.zip"))){
   for(java.util.zip.ZipEntry e;(e=zip.getNextEntry())!=null;){if(!e.isDirectory()&&!e.getName().endsWith(".zip"))entries.add(e.getName());zip.closeEntry();}
  }catch(IOException ex){textDialog(a,"追加の原文許諾","許諾一覧を読み込めませんでした。");return;}
  java.util.Collections.sort(entries);String[] names=entries.toArray(new String[0]);
  new AlertDialog.Builder(a).setTitle("Cloudflare・Go・Gson・NDK 原文").setItems(names,(dialog,which)->{
   String wanted=names[which];
   try(java.util.zip.ZipInputStream zip=new java.util.zip.ZipInputStream(a.getAssets().open("notices/cloudflared-android-NOTICES.zip"))){
    for(java.util.zip.ZipEntry e;(e=zip.getNextEntry())!=null;){
     if(e.getName().equals(wanted)){textDialog(a,wanted,new String(readBounded(zip,2*1024*1024),StandardCharsets.UTF_8));return;}
     zip.closeEntry();
    }
   }catch(IOException ex){textDialog(a,wanted,"原文を読み込めませんでした。");}
  }).setNegativeButton("閉じる",null).show();
 }
 private static void entry(LinearLayout list,String title,String... names){
  Activity a=(Activity)list.getContext();
  button(list,title,()->{
   StringBuilder text=new StringBuilder();
   for(String n:names){
    if(text.length()>0)text.append("\n\n──────────\n\n");
    text.append(asset(a,n));
   }
   textDialog(a,title,text.toString());
  });
 }
 private static TextView label(LinearLayout list,String text,int size){
  TextView v=new TextView(list.getContext());v.setText(text);v.setTextSize(size);v.setTextIsSelectable(true);
  list.addView(v);return v;
 }
 private static void button(LinearLayout list,String title,Runnable action){
  Button button=new Button(list.getContext());button.setText(title);RoseUi.button(button,false);
  button.setOnClickListener(v->action.run());RoseUi.add(list,button,6,4);
 }
 private static void textDialog(Activity a,String title,String text){
  ScrollView scroll=new ScrollView(a);
  TextView body=new TextView(a);
  int padding=Math.round(18*a.getResources().getDisplayMetrics().density);
  body.setPadding(padding,padding,padding,padding);body.setTextSize(14);
  body.setText(text);body.setTextIsSelectable(true);scroll.addView(body);
  new AlertDialog.Builder(a).setTitle(title).setView(scroll).setPositiveButton("閉じる",null).show();
 }
 private static String asset(Activity a,String name){
  try(InputStream in=a.getAssets().open("notices/"+name)){
   byte[] data=readBounded(in,256*1024);
   return new String(data,StandardCharsets.UTF_8);
  }catch(IOException e){return "ライセンス文書を読み込めませんでした。";}
 }
 private static String importedTerms(File root){
  if(root==null)return "まだ棒読みちゃん β21 ZIPが取り込まれていません。作者の公式配布ZIPにある AquesTalk 配下の AqLicense.txt / AqLicence.txt をご確認ください。";
  StringBuilder names=new StringBuilder();
  byte[] original=null;
  int verified=0;
  for(String[] v:VOICE_LICENSES){
   String relative="AquesTalk/"+v[0]+"/"+v[1];
   try{
    File f=new File(root,relative).getCanonicalFile();
    if(!f.getPath().startsWith(root.getCanonicalPath()+File.separator)||!f.isFile())continue;
    try(InputStream in=new FileInputStream(f)){
     byte[] data=readBounded(in,16*1024);
     if(!sameLicense(data))continue;
     verified++;
     if(original==null)original=data;
     names.append(relative).append('\n');
    }
   }catch(IOException ignored){}
  }
  if(original==null)return "端末内で公式β21の契約書原文と一致するファイルを確認できませんでした。ご自身で入手した公式配布ZIPの AquesTalk 配下をご確認ください。ここでは音声設定を変更しません。";
  String head="端末内の公式β21契約書と一致したファイル: "+verified+"/8\n";
  if(verified==8)head+="8ファイルの本文は同一のため、原文を1回だけ表示します。\n";
  else head+="未確認のファイルは公式配布ZIPでご確認ください。設定は変更していません。\n";
  return head+names+"\n"+new String(original,Charset.forName("windows-31j"));
 }
 private static byte[] readBounded(InputStream in,int max)throws IOException{
  ByteArrayOutputStream out=new ByteArrayOutputStream();
  byte[] buf=new byte[4096];
  for(int n;(n=in.read(buf))!=-1;){
   if(out.size()+n>max)throw new IOException("license too large");
   out.write(buf,0,n);
  }
  return out.toByteArray();
 }
 private static boolean sameLicense(byte[] data){
  try{
   byte[] sha=MessageDigest.getInstance("SHA-256").digest(data);
   StringBuilder s=new StringBuilder(64);
   for(byte b:sha)s.append(Character.forDigit((b>>>4)&15,16)).append(Character.forDigit(b&15,16));
   return LICENSE_SHA.equals(s.toString());
  }catch(java.security.NoSuchAlgorithmException e){return false;}
 }
}

