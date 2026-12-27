package jp.nicoreader;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.hardware.camera2.*;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.util.Size;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import com.google.zxing.*;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.util.*;
import java.util.concurrent.*;
import okhttp3.*;

// Private activity: camera frames never leave memory; only the validated short code is sent.
public final class KickPairScanActivity extends Activity {
 private final ExecutorService worker=Executors.newSingleThreadExecutor();
 private ImageView preview; private TextView status;
 private Button retry;
 private CameraDevice camera; private CameraCaptureSession cameraSession; private ImageReader imageReader;
 private HandlerThread cameraThread; private Handler cameraHandler; private final Handler mainHandler=new Handler(Looper.getMainLooper());
 private volatile boolean wantCamera,cameraReady; private volatile int cameraEpoch;
 private final AtomicBoolean frameBusy=new AtomicBoolean();private long lastFrameMs;private int frameLoggedEpoch=-1;
 private volatile boolean resumed; private volatile int generation;
 private volatile Call activeCall; private AlertDialog confirmation;
 private boolean working=false,waitingConfirm=false,permissionPending=false;
 private static final int REQUEST_CAMERA=61;
 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  if(!allowed()){finish();return;}
  setTitle("QRコードでKick中継設定");
  cameraThread=new HandlerThread("KickQrCamera");cameraThread.start();cameraHandler=new Handler(cameraThread.getLooper());
  LinearLayout page=RoseUi.vertical(this);int pad=RoseUi.dp(this,16);page.setPadding(pad,pad,pad,pad);
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(RoseUi.PAGE);scroll.addView(page);
  if(android.os.Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false);
  scroll.setOnApplyWindowInsetsListener((v,insets)->{
   if(android.os.Build.VERSION.SDK_INT>=30){android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());v.setPadding(bars.left,bars.top,bars.right,bars.bottom);}
   else v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
   return insets;
  });
  status=RoseUi.text(this,"PC設定ツールのQRコードをカメラに映してください。",16,true);
  RoseUi.add(page,status,0,12);
  preview=new ImageView(this);preview.setScaleType(ImageView.ScaleType.FIT_CENTER);int previewDp=Math.max(160,Math.min(320,getResources().getConfiguration().screenHeightDp/2));
  page.addView(preview,new LinearLayout.LayoutParams(-1,RoseUi.dp(this,previewDp)));
  retry=new Button(this);retry.setText("カメラを起動");RoseUi.button(retry,false);retry.setOnClickListener(v->requestCamera());RoseUi.add(page,retry,12,4);
  Button cancel=new Button(this);cancel.setText("キャンセル（手入力に戻る）");RoseUi.button(cancel,false);cancel.setOnClickListener(v->finish());RoseUi.add(page,cancel,4,0);
  setContentView(scroll);scroll.requestApplyInsets();
  requestCamera();
 }
 private boolean allowed(){return !ReadingState.active()&&!KickPhonePanel.enabled(this);}
 private boolean granted(){return checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED;}
 private void requestCamera(){
  if(!allowed()){finish();return;}
  if(granted()){startCamera();return;}
  if(permissionPending)return;permissionPending=true;
  requestPermissions(new String[]{Manifest.permission.CAMERA},REQUEST_CAMERA);
 }
 @Override public void onRequestPermissionsResult(int code,String[] perms,int[] results){
  super.onRequestPermissionsResult(code,perms,results);if(code!=REQUEST_CAMERA)return;permissionPending=false;
  if(granted())startCamera();else status.setText("カメラの許可が必要です。手入力も利用できます。");
 }
 @Override protected void onResume(){super.onResume();resumed=true;if(!allowed()){finish();return;}if(granted())startCamera();}
 @Override protected void onPause(){
  resumed=false;generation++;stopCamera();
  Call c=activeCall;if(c!=null)c.cancel();
  if(working||waitingConfirm){working=false;waitingConfirm=false;if(confirmation!=null)confirmation.dismiss();finish();}
  super.onPause();
 }
 @Override protected void onDestroy(){generation++;stopCamera();Call c=activeCall;if(c!=null)c.cancel();worker.shutdownNow();if(cameraHandler!=null&&cameraThread!=null)cameraHandler.postDelayed(()->cameraThread.quitSafely(),15000);super.onDestroy();}
 private void releaseCamera(){
  cameraReady=false;
  if(cameraSession!=null){try{cameraSession.close();}catch(Exception ignored){}cameraSession=null;}
  if(camera!=null){try{camera.close();}catch(Exception ignored){}camera=null;}
  if(imageReader!=null){try{imageReader.close();}catch(Exception ignored){}imageReader=null;}
 }
 private void cameraFailure(int epoch){
  // Old asynchronous callbacks must not close a newer session.
  if(epoch!=cameraEpoch||!wantCamera)return;
  releaseCamera();
  runOnUiThread(()->{if(epoch==cameraEpoch){wantCamera=false;retry.setEnabled(true);status.setText("カメラを起動できません。手入力も利用できます。");}});
 }
 private void startCamera(){
  if(wantCamera||!resumed||working||waitingConfirm||!granted()||!allowed()||preview==null||cameraHandler==null)return;
  wantCamera=true;cameraReady=false;
  final int epoch=++cameraEpoch;
  int rot=getWindowManager().getDefaultDisplay().getRotation();final int degrees=rot==Surface.ROTATION_90?90:rot==Surface.ROTATION_180?180:rot==Surface.ROTATION_270?270:0;
  retry.setEnabled(false);status.setText("カメラを起動しています…");
  cameraHandler.post(()->{
   if(!wantCamera||epoch!=cameraEpoch)return;
   try{
    
    CameraManager manager=(CameraManager)getSystemService(CAMERA_SERVICE);
    String id=null;CameraCharacteristics info=null;String fallback=null;
    for(String candidate:manager.getCameraIdList()){
     if(fallback==null)fallback=candidate;
     CameraCharacteristics cc=manager.getCameraCharacteristics(candidate);
     if(Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK).equals(cc.get(CameraCharacteristics.LENS_FACING))){id=candidate;info=cc;break;}
    }
    if(id==null&&fallback!=null){id=fallback;info=manager.getCameraCharacteristics(id);}
    if(id==null||info==null)throw new IllegalStateException("camera unavailable");
    StreamConfigurationMap map=info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);if(map==null)throw new IllegalStateException("no camera outputs");
    Size best=null;long score=Long.MAX_VALUE;
    for(Size size:map.getOutputSizes(ImageFormat.YUV_420_888)){
     long count=(long)size.getWidth()*size.getHeight();long diff=Math.abs(count-640L*480);
     if(count<=1920L*1080&&diff<score){score=diff;best=size;}
    }
    if(best==null)throw new IllegalStateException("no supported camera output");
    Integer sensor=info.get(CameraCharacteristics.SENSOR_ORIENTATION);
    boolean front=Integer.valueOf(CameraCharacteristics.LENS_FACING_FRONT).equals(info.get(CameraCharacteristics.LENS_FACING));
    int orientation=((sensor==null?0:sensor)+(front?degrees:-degrees)+360)%360;
    int[] modes=info.get(CameraCharacteristics.CONTROL_AF_AVAILABLE_MODES);boolean continuous=false;
    if(modes!=null)for(int mode:modes)if(mode==CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)continuous=true;
    final boolean focus=continuous;final int w=best.getWidth(),h=best.getHeight();
    
    manager.openCamera(id,new CameraDevice.StateCallback(){
     @Override public void onOpened(CameraDevice device){
      if(!wantCamera||epoch!=cameraEpoch){device.close();return;}
      camera=device;
      try{
       ImageReader reader=ImageReader.newInstance(w,h,ImageFormat.YUV_420_888,2);imageReader=reader;
       reader.setOnImageAvailableListener(q->onFrame(q,epoch,orientation),cameraHandler);
       device.createCaptureSession(java.util.Collections.singletonList(reader.getSurface()),new CameraCaptureSession.StateCallback(){
        @Override public void onConfigured(CameraCaptureSession session){
         if(!wantCamera||epoch!=cameraEpoch){session.close();return;}
         cameraSession=session;
         try{
          CaptureRequest.Builder request=device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);request.addTarget(reader.getSurface());
          if(focus)request.set(CaptureRequest.CONTROL_AF_MODE,CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
          session.setRepeatingRequest(request.build(),null,cameraHandler);cameraReady=true;
          runOnUiThread(()->{if(wantCamera&&epoch==cameraEpoch)status.setText("PC設定ツールのQRコードをカメラに映してください。");});
         }catch(Exception e){cameraFailure(epoch);}
        }
        @Override public void onConfigureFailed(CameraCaptureSession session){session.close();cameraFailure(epoch);}
       },cameraHandler);
      }catch(Exception e){cameraFailure(epoch);}
     }
     @Override public void onDisconnected(CameraDevice device){device.close();cameraFailure(epoch);}
     @Override public void onError(CameraDevice device,int error){device.close();cameraFailure(epoch);}
    },cameraHandler);
   }catch(Exception e){cameraFailure(epoch);}
  });
  mainHandler.postDelayed(()->{if(wantCamera&&epoch==cameraEpoch&&!cameraReady){stopCamera();status.setText("カメラの起動に時間がかかっています。手入力も利用できます。");}},12000);
 }
 private void stopCamera(){
  wantCamera=false;cameraReady=false;cameraEpoch++;
  if(cameraHandler!=null)cameraHandler.post(this::releaseCamera);
  if(retry!=null)retry.setEnabled(true);
  if(preview!=null)preview.setImageDrawable(null);
 }
 private void onFrame(ImageReader reader,int epoch,int rotation){
  byte[] y=null;int w=0,h=0;boolean acquired=false;
  try(Image img=reader.acquireLatestImage()){
   if(img==null||!wantCamera||epoch!=cameraEpoch||!resumed)return;
   long at=android.os.SystemClock.elapsedRealtime();if(at-lastFrameMs<120||!frameBusy.compareAndSet(false,true))return;acquired=true;lastFrameMs=at;
   Image.Plane plane=img.getPlanes()[0];ByteBuffer src=plane.getBuffer();
   w=img.getWidth();h=img.getHeight();
   if(w<=0||h<=0||(long)w*h>4_000_000L)throw new IllegalArgumentException();
   int row=plane.getRowStride(),px=plane.getPixelStride();int offset=src.position();
   y=new byte[w*h];
   for(int i=0;i<h;i++)for(int j=0;j<w;j++)y[i*w+j]=src.get(offset+i*row+j*px);
   
  }catch(RuntimeException e){if(acquired)frameBusy.set(false);return;}
  if(y==null)return;
  final int width=w,height=h;final byte[] bytes=y;
  try{worker.execute(()->{
   try{
    String raw=decodeLuma(bytes,width,height);KickPairProtocol q=KickPairProtocol.parse(raw);
    if(q!=null){runOnUiThread(()->{if(wantCamera&&epoch==cameraEpoch&&resumed){found(q);}});return;}
    // A grayscale live preview is sufficient for aligning a QR; only a single YUV stream is required.
    int step=width>960||height>960?2:1,pw=width/step,ph=height/step;
    int[] argb=new int[pw*ph];for(int i=0;i<ph;i++)for(int j=0;j<pw;j++){int v=bytes[(i*step)*width+j*step]&255;argb[i*pw+j]=0xff000000|(v<<16)|(v<<8)|v;}
    Bitmap b=Bitmap.createBitmap(argb,pw,ph,Bitmap.Config.ARGB_8888);
    if(rotation!=0){Matrix m=new Matrix();m.postRotate(rotation);Bitmap rotated=Bitmap.createBitmap(b,0,0,pw,ph,m,true);if(rotated!=b)b.recycle();b=rotated;}
    final Bitmap show=b;
    runOnUiThread(()->{if(wantCamera&&epoch==cameraEpoch&&resumed)preview.setImageBitmap(show);else show.recycle();});
   }catch(RuntimeException ignored){}finally{frameBusy.set(false);}
  });}catch(RejectedExecutionException e){frameBusy.set(false);}
 }
 private static String decode(LuminanceSource source){
  try{return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(source)),java.util.Collections.singletonMap(DecodeHintType.TRY_HARDER,Boolean.TRUE)).getText();}
  catch(ReaderException|RuntimeException e){return null;}
 }
 static String decodeLuma(byte[] y,int w,int h){return decode(new PlanarYUVLuminanceSource(y,w,h,0,0,w,h,false));}
 private void found(KickPairProtocol q){
  if(!allowed()||working||waitingConfirm||!resumed)return;
  stopCamera();waitingConfirm=true;
  confirmation=new AlertDialog.Builder(this).setTitle("中継設定を登録しますか？")
   .setMessage("PCの中継URL：\n"+q.origin.host()+"\n\n表示中のPCから中継トークンを受け取り、現在のPC中継設定を保存します。読み上げは開始しません。")
   .setNegativeButton("キャンセル",(d,w)->finish()).setPositiveButton("連携する",(d,w)->{waitingConfirm=false;claim(q);})
   .setOnCancelListener(d->finish()).create();confirmation.getWindow();confirmation.show();
  confirmation.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
 }
 private void claim(KickPairProtocol q){
  if(!allowed()||!resumed){finish();return;}
  working=true;retry.setEnabled(false);status.setText("PC中継を確認しています…");
  final int epoch=++generation;
  final String oldAddress=KickRelayConfig.address(this);
  final KickRelayConfig old=KickRelayConfig.get(this);
  worker.execute(()->{
   String token=null;boolean success=false;
   try{
    OkHttpClient client=KickPairProtocol.client();
    if(!resumed||epoch!=generation)return;
    Call claim=client.newCall(q.claim());activeCall=claim;if(!resumed||epoch!=generation)claim.cancel();
    try(Response r=claim.execute()){token=q.token(KickPairProtocol.json(r));}
    if(!resumed||epoch!=generation)return;
    Call check=client.newCall(q.status(token));activeCall=check;if(!resumed||epoch!=generation)check.cancel();
    try(Response r=check.execute()){success=KickPairProtocol.ready(KickPairProtocol.json(r));}
   }catch(Exception ignored){}finally{activeCall=null;}
   final String received=token;final boolean ok=success;
   runOnUiThread(()->{
    if(epoch!=generation||!resumed||isFinishing())return;
    working=false;
    KickRelayConfig current=KickRelayConfig.get(this);
    boolean same=oldAddress.equals(KickRelayConfig.address(this))&&(old==null?current==null:current!=null&&old.token.equals(current.token)&&old.origin.equals(current.origin));
    if(ok&&same&&allowed())try{
      KickRelayConfig.save(this,q.origin.toString(),received);setResult(RESULT_OK);finish();return;
    }catch(Exception ignored){}
    status.setText("連携できませんでした。PCでQRコードを開き直してください。以前の設定は変更していません。");
    retry.setEnabled(true);
   });
  });
 }
}
