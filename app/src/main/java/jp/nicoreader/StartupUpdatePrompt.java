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

/** A single best-effort fresh-launch check. Uses the app's existing RoseDialog theme. */
final class StartupUpdatePrompt {
 private final Activity owner;
 private final BooleanSupplier idle;
 private final ReleaseUpdateCheck.LaunchGate gate;
 private final Handler main=new Handler(Looper.getMainLooper());
 private volatile boolean cancelled;
 private boolean closed;
 private Thread worker;
 private AlertDialog dialog;
 StartupUpdatePrompt(Activity owner,boolean fresh,BooleanSupplier idle){
  this.owner=owner;this.idle=idle;gate=new ReleaseUpdateCheck.LaunchGate(fresh);
 }
 void resume(){
  if(closed)return;
  if(gate.resume()){
   worker=new Thread(()->{
    ReleaseUpdateCheck.Release release=ReleaseUpdateCheck.fetch(BuildConfig.VERSION_NAME,()->cancelled);
    if(!cancelled)main.post(()->{if(closed||cancelled)return;worker=null;gate.receive(release);consider();});
   },"release-update-check");worker.setDaemon(true);worker.start();
  }
  consider();
 }
 void windowFocusChanged(){consider();}
 void userInteraction(){gate.touch();}
 void pause(){gate.pause();cancelled=true;if(worker!=null)worker.interrupt();if(dialog!=null)dialog.dismiss();}
 void destroy(){closed=true;pause();main.removeCallbacksAndMessages(null);worker=null;}
 private void consider(){
  if(closed||owner.isFinishing()||owner.isDestroyed())return;
  ReleaseUpdateCheck.Release release=gate.take(owner.hasWindowFocus(),idle.getAsBoolean(),owner.getCurrentFocus() instanceof EditText);
  if(release==null)return;
  dialog=new AlertDialog.Builder(owner).setTitle("\u30a2\u30c3\u30d7\u30c7\u30fc\u30c8")
   .setMessage("\u65b0\u3057\u3044\u30d0\u30fc\u30b8\u30e7\u30f3 "+release.version+" \u304c\u5229\u7528\u3067\u304d\u307e\u3059\u3002\u66f4\u65b0\u3057\u307e\u3059\u304b\uff1f")
   .setPositiveButton("\u306f\u3044",(d,w)->download(release)).setNegativeButton("\u3044\u3044\u3048",(d,w)->{}).create();
  dialog.setOnDismissListener(d->dialog=null);dialog.show();
 }
 private void download(ReleaseUpdateCheck.Release release){
  if(closed||cancelled||owner.isFinishing()||owner.isDestroyed())return;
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