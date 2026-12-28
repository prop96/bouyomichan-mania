package jp.nicoreader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.app.DownloadManager;
import android.content.Intent;
import android.net.Uri;
import android.database.Cursor;
import android.os.Environment;
import java.util.UUID;
import android.os.Handler;
import android.os.Looper;
import android.widget.EditText;
import android.widget.Toast;
import java.util.function.BooleanSupplier;

/** Single automatic startup check and explicit repeatable manual check. */
final class StartupUpdatePrompt {
 private final Activity owner;
 private final BooleanSupplier idle;
 private final ReleaseUpdateCheck.LaunchGate gate;
 private final Fetcher fetcher;
 private final Handler main=new Handler(Looper.getMainLooper());
 // Serialize even across an Activity recreation: cancellation cannot create concurrent requests.
 private static final java.util.concurrent.ExecutorService CHECKS=java.util.concurrent.Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"release-update-check");t.setDaemon(true);return t;});
 interface Fetcher {ReleaseUpdateCheck.Check fetch(BooleanSupplier cancelled);}
 private static final class Work {
  volatile boolean cancelled;boolean manual;java.util.concurrent.Future<?> future;
  Work(boolean manual){this.manual=manual;}
 }
 private boolean foreground,closed;
 private Work task;
 private AlertDialog dialog;
 StartupUpdatePrompt(Activity owner,boolean fresh,BooleanSupplier idle){
  this(owner,fresh,idle,cancelled->ReleaseUpdateCheck.fetchResult(BuildConfig.VERSION_NAME,cancelled));
 }
 StartupUpdatePrompt(Activity owner,boolean fresh,BooleanSupplier idle,Fetcher fetcher){
  this.owner=owner;this.idle=idle;this.fetcher=fetcher;gate=new ReleaseUpdateCheck.LaunchGate(fresh);
 }
 private boolean visible(){return foreground&&!closed&&!owner.isFinishing()&&!owner.isDestroyed();}
 void resume(){
  if(closed)return;
  foreground=true;
  if(gate.resume())start(false);
  consider();
 }
 void windowFocusChanged(){consider();}
 void userInteraction(){gate.touch();}
 void pause(){foreground=false;gate.pause();cancelTask();dismissDialog();}
 void destroy(){closed=true;pause();main.removeCallbacksAndMessages(null);}
 private void cancelTask(){
  Work w=task;task=null;
  if(w!=null){w.cancelled=true;if(w.future!=null)w.future.cancel(true);}
 }
 private void dismissDialog(){
  AlertDialog old=dialog;dialog=null;if(old!=null)old.dismiss();
 }
 private void show(AlertDialog d,Runnable dismissed){
  dialog=d;d.setOnDismissListener(ignored->{if(dialog==d){dialog=null;dismissed.run();}});d.show();
 }
 // Called only by the explicit menu item, even after startup was dismissed/suppressed.
 void manual(){
  if(!visible()||BuildConfig.LOCAL_FIXTURE)return;
  if(!idle.getAsBoolean()){
   Toast.makeText(owner,"読み上げ停止後にアップデートを確認してください。",Toast.LENGTH_SHORT).show();return;
  }
  if(dialog!=null||task!=null&&task.manual)return;
  // Promote an in-flight automatic check rather than make a duplicate HTTP request.
  gate.pause();
  if(task!=null){task.manual=true;showChecking(task);return;}
  start(true);
 }
 private void showChecking(Work w){
  AlertDialog checking=new AlertDialog.Builder(owner).setTitle("アップデート確認").setMessage("確認しています…")
   .setNegativeButton("キャンセル",(d,x)->{}).create();
  show(checking,()->{if(task==w)cancelTask();});
 }
 private void start(boolean manual){
  if(!visible()||task!=null)return;
  Work w=new Work(manual);task=w;
  if(manual)showChecking(w);
  w.future=CHECKS.submit(()->{
   if(w.cancelled)return;
   ReleaseUpdateCheck.Check result=fetcher.fetch(()->w.cancelled);
   if(!w.cancelled)main.post(()->complete(w,result));
  });
 }
 private void complete(Work w,ReleaseUpdateCheck.Check result){
  if(task!=w||w.cancelled||!visible())return;
  task=null;
  if(!w.manual){gate.receive(result==null?null:result.release);consider();return;}
  dismissDialog();
  if(!idle.getAsBoolean())return; // A concurrent reading start cannot be interrupted.
  if(result!=null&&result.outcome==ReleaseUpdateCheck.Outcome.UPDATE){showDownload(result.release,true);return;}
  String message=result!=null&&result.outcome==ReleaseUpdateCheck.Outcome.LATEST
   ?"現在のバージョンは最新版です。":"アップデートを確認できませんでした。通信状況を確認して、もう一度お試しください。";
  show(new AlertDialog.Builder(owner).setTitle("アップデート確認").setMessage(message)
   .setPositiveButton("閉じる",(d,x)->{}).create(),()->{});
 }
 private void consider(){
  if(!visible()||dialog!=null||task!=null&&task.manual)return;
  ReleaseUpdateCheck.Release release=gate.take(owner.hasWindowFocus(),idle.getAsBoolean(),owner.getCurrentFocus() instanceof EditText);
  if(release!=null)showDownload(release,false);
 }
 private void showDownload(ReleaseUpdateCheck.Release release,boolean manual){
  if(release==null||!visible()||dialog!=null)return;
  boolean[] used={false};
  AlertDialog d=new AlertDialog.Builder(owner).setTitle(manual?"アップデート確認":"アップデート")
   .setMessage(manual?"アップデートがあります。アップデートを開始しますか？":"新しいバージョン "+release.version+" が利用できます。更新しますか？")
   .setPositiveButton("はい",(which,x)->{
    if(dialog!=which||used[0]||!visible()||!idle.getAsBoolean())return;
    used[0]=true;download(release);
   }).setNegativeButton("いいえ",(which,x)->{}).create();
  show(d,()->{});
 }
 private void download(ReleaseUpdateCheck.Release release){
  if(!visible()||!idle.getAsBoolean())return;
  try{
   DownloadManager manager=owner.getSystemService(DownloadManager.class);
   if(manager==null)throw new IllegalStateException("No download manager");
   if(hasActiveDownload(manager,release.apkUrl)){
    Toast.makeText(owner,"\u3059\u3067\u306b\u30c0\u30a6\u30f3\u30ed\u30fc\u30c9\u4e2d\u3067\u3059\u3002",Toast.LENGTH_SHORT).show();
    return;
   }
   // Unique destination: never overwrite another download, including a failed earlier attempt.
   String name=release.apkName.substring(0,release.apkName.length()-4)+"-"+UUID.randomUUID().toString().substring(0,12)+".apk";
   DownloadManager.Request request=new DownloadManager.Request(Uri.parse(release.apkUrl))
    .setTitle(release.apkName)
    .setMimeType("application/vnd.android.package-archive")
    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS,name)
    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
   manager.enqueue(request);
   Toast.makeText(owner,"\u30c0\u30a6\u30f3\u30ed\u30fc\u30c9\u3092\u958b\u59cb\u3057\u307e\u3057\u305f\u3002\u5b8c\u4e86\u5f8c\u306b\u901a\u77e5\u304b\u3089APK\u3092\u958b\u3044\u3066\u304f\u3060\u3055\u3044\u3002",Toast.LENGTH_LONG).show();
  }catch(RuntimeException unavailable){
   // If the system download service is unavailable, still use the exact validated APK link, never the release page.
   Intent view=new Intent(Intent.ACTION_VIEW,Uri.parse(release.apkUrl)).addCategory(Intent.CATEGORY_BROWSABLE);
   try{owner.startActivity(view);}catch(ActivityNotFoundException|SecurityException missing){
    Toast.makeText(owner,"\u30c0\u30a6\u30f3\u30ed\u30fc\u30c9\u3092\u958b\u59cb\u3067\u304d\u307e\u305b\u3093\u3067\u3057\u305f\u3002",Toast.LENGTH_LONG).show();
   }
  }
 }
 private static boolean hasActiveDownload(DownloadManager manager,String url){
  int mask=DownloadManager.STATUS_PENDING|DownloadManager.STATUS_RUNNING|DownloadManager.STATUS_PAUSED;
  try(Cursor cursor=manager.query(new DownloadManager.Query().setFilterByStatus(mask))){
   if(cursor==null)return false;
   int col=cursor.getColumnIndex(DownloadManager.COLUMN_URI);
   if(col<0)return false;
   while(cursor.moveToNext())if(url.equals(cursor.getString(col)))return true;
   return false;
  }
 }
}