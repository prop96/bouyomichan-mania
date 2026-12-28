package jp.nicoreader;
import android.app.Activity;
import android.content.*;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.widget.*;
import android.util.Log;
import java.io.*;
import java.util.*;
import java.util.regex.*;

public final class SingleActivity extends Activity {
 private static final String PREF="voice-import";
 private static final String OFFICIAL_BETA_PAGE="https://chi.usamimi.info/Program/Application/BouyomiChan/";
 private static final int PICK=31,TRANSFER_EXPORT=32,TRANSFER_IMPORT=33,KICK_PAIR=34;
 private TextView status,reading,authStatus;
 private LinearLayout authBox, kickBox, kickGuide, firstSetup, details;
 private TextView outputNote;
 private KickPhonePanel kickPhonePanel;private TextView kickModeLabel;private Button kickRelaySettingsButton,kickRetryButton;
 private boolean pairCompletePending,kickStartConfigured; private android.app.AlertDialog pairCompleteDialog;
 private Button detailsButton;
 private boolean detailsOpen;
 private Button authButton;
 private boolean twitSelected,kickSelected;
 private Button start, reset;
 private final Runnable persistOutputVolume=()->SpeechOutputLevel.persist(this);
 private EditText url;
 private TextView broadcast, programTitle, phaseBadge, nowReading, pendingReading, streamSite, profileView;
 private Button checkProfile;
 private ChannelLookup lookup;
 private ChannelLookup.Result profileResult;
 private boolean lookupPending, resumed, targetEdited=true;
 private boolean stopShown;private long startPendingUntil,stopPendingUntil;
 private volatile int previewEpoch;private boolean previewRunning;
 private Button previewButton;private TextView previewResult;
 // Serialize explicit previews: a newly requested clip cannot start until any
 // cancelled predecessor has released its player. No service/restart scheduling.
 private final java.util.concurrent.ThreadPoolExecutor previewExecutor=new java.util.concurrent.ThreadPoolExecutor(
  1,1,30,java.util.concurrent.TimeUnit.SECONDS,new java.util.concurrent.LinkedBlockingQueue<>(),r->new Thread(r,"sample"));
 private java.util.concurrent.Future<?> previewTask;
 private int lookupSerial;
 private long lastLookupAt;
 private LinearLayout currentCard;
 private boolean busy;
 private volatile boolean closed;
 private StartupUpdatePrompt startupUpdate;
 static File installed(Context ctx){
  String stage=ctx.getSharedPreferences(PREF,0).getString("stage","");
  String root=ctx.getSharedPreferences(PREF,0).getString("subdir","");
  if(!stage.matches("incoming-[0-9a-f-]{36}")||root.contains("/")||root.contains("\\")||root.equals(".."))return null;
  File base=new File(ctx.getFilesDir(),stage);
  File voiceDir=root.isEmpty()?base:new File(base,root);
  return voiceDir.isDirectory()?voiceDir:null;
 }
 @Override public void onCreate(Bundle state){
  super.onCreate(state);
  pairCompletePending=state!=null&&state.getBoolean("pc_pair_complete_pending");
  RoseUi.applySystemBars(this);
  LinearLayout root=RoseUi.vertical(this);root.setPadding(dp(16),dp(14),dp(16),dp(20));root.setBackgroundColor(RoseUi.PAGE);
  LinearLayout title=new LinearLayout(this);title.setOrientation(LinearLayout.HORIZONTAL);title.setGravity(android.view.Gravity.CENTER_VERTICAL);
  RoseUi.add(root,title,0,14);
  ImageView brand=new ImageView(this);brand.setImageResource(R.drawable.rose_mark);brand.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);
  LinearLayout.LayoutParams mark=new LinearLayout.LayoutParams(dp(38),dp(38));mark.setMarginEnd(dp(8));title.addView(brand,mark);
  TextView header=RoseUi.text(this,"棒読みちゃんマニア",21,true);header.setAccessibilityHeading(true);header.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_HIGH_QUALITY);
  title.addView(header,new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1));
  Button menu=new Button(this);menu.setText("設定");RoseUi.button(menu,false);menu.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.rose_gear,0,0,0);
  menu.setCompoundDrawablePadding(dp(4));menu.setPadding(dp(8),dp(6),dp(8),dp(6));menu.setMinimumWidth(dp(48));menu.setMinWidth(dp(48));
  LinearLayout.LayoutParams menuLayout=new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,LinearLayout.LayoutParams.WRAP_CONTENT);menuLayout.setMarginStart(dp(6));title.addView(menu,menuLayout);
  menu.setOnClickListener(v->{
   if(lookupPending)cancelLookup(true);
   PopupMenu popup=new PopupMenu(this,menu);
   popup.getMenu().add(0,1,0,"棒読みちゃん設定").setEnabled(!busy);
   if(TwitAuth.token(this)!=null)popup.getMenu().add(0,2,1,"ツイキャスの連携を削除").setEnabled(!busy);
   popup.getMenu().add(0,4,2,"Kick中継設定").setEnabled(!busy);
   popup.getMenu().add(0,6,3,"読み上げ設定の移行").setEnabled(!busy&&!ReadingState.active());
   popup.getMenu().add(0,7,4,"アップデート確認").setEnabled(!busy&&!ReadingState.active());
    popup.getMenu().add(0,5,5,"ライセンス・著作権");
   popup.getMenu().add(0,3,6,"アプリを終了");
   popup.setOnMenuItemClickListener(item->{
    switch(item.getItemId()){
     case 1: settings();return true;
     case 2: confirmDisconnect();return true;
     case 4: kickSettings();return true;
     case 6: transferMenu();return true;
      case 7: if(startupUpdate!=null)startupUpdate.manual();return true;
     case 5: LicenseNotices.show(this,installed(this),this::openDownload);return true;
     case 3: closed=true;stopService(new Intent(this,SingleService.class));finishAndRemoveTask();return true;
     default:return false;
    }
   });popup.show();
  });
  firstSetup=RoseUi.card(root,16);
  TextView setup=label(firstSetup,"初回設定：作者配布の棒読みちゃん β21 ZIPを取り込んでください。");RoseUi.heading(setup,16);
  label(firstSetup,LicenseNotices.SETUP_CREDIT).setTextIsSelectable(true);
  archiveButtons(firstSetup);
  // RadioGroup retains platform accessibility/radio semantics and checked-state behavior.
  RadioGroup services=new RadioGroup(this);services.setOrientation(RadioGroup.HORIZONTAL);
  services.setBackground(RoseUi.shape(this,RoseUi.SEGMENT,24,0));services.setPadding(dp(4),dp(4),dp(4),dp(4));RoseUi.add(root,services,0,14);
  RadioButton nico=RoseUi.segment(services,"ニコ生");
  RadioButton twit=RoseUi.segment(services,"ツイキャス");
  RadioButton kick=RoseUi.segment(services,"Kick");
  LinearLayout connection=RoseUi.card(root,16);
  TextView inputLabel=label(connection,"ユーザーID・配信URL");RoseUi.heading(inputLabel,16);
  url=new EditText(this);url.setSingleLine();url.setId(android.view.View.generateViewId());
  inputLabel.setLabelFor(url.getId());
  url.setInputType(android.text.InputType.TYPE_TEXT_VARIATION_URI|android.text.InputType.TYPE_CLASS_TEXT);
  RoseUi.field(url);RoseUi.add(connection,url,6,0);
  url.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
  checkProfile=button(connection,"配信者を確認",()->checkChannel(false));
  profileView=label(connection,"");profileView.setTextIsSelectable(true);profileView.setVisibility(android.view.View.GONE);
  url.addTextChangedListener(new android.text.TextWatcher(){
   public void beforeTextChanged(CharSequence x,int start,int count,int after){}
   public void onTextChanged(CharSequence x,int start,int before,int count){targetEdited=true;cancelLookup(true);if(status!=null)setStatus("");if(kickSelected&&kickModeLabel!=null)renderKickReadiness();}
   public void afterTextChanged(android.text.Editable text){}
  });
  url.setOnEditorActionListener((v,action,event)->{
   if(action==android.view.inputmethod.EditorInfo.IME_ACTION_DONE){checkChannel(false);return true;}
   return false;
  });
  authBox=RoseUi.vertical(this);RoseUi.add(connection,authBox,0,0);
  authButton=button(authBox,"ツイキャスと連携",this::connectAuth);
  if(BuildConfig.LOCAL_FIXTURE)button(authBox,"Prepare simulated callback",()->{TwitAuth.prepare(this);setStatus("Fixture callback ready");});
  kickBox=RoseUi.vertical(this);RoseUi.add(connection,kickBox,0,0);
  kickModeLabel=label(kickBox,"");kickRelaySettingsButton=button(kickBox,"Kick中継設定",this::kickSettings);kickRetryButton=button(kickBox,"中継を再確認",this::checkKickRelay);
  kickGuide=RoseUi.vertical(this);RoseUi.add(kickBox,kickGuide,0,0);
  label(kickGuide,"スマホ中継（Cloudflare Quick Tunnel）\n公開URLは再起動ごとにKick側で設定します。");
  button(kickGuide,"設定手順を見る",()->KickPhonePanel.setupHelp(this));
  LinearLayout stream=RoseUi.card(root,16);
  phaseBadge=RoseUi.text(this,"停止中",14,true);phaseBadge.setTextColor(RoseUi.FOCUS);
  phaseBadge.setPadding(dp(12),dp(5),dp(12),dp(5));phaseBadge.setBackground(RoseUi.shape(this,RoseUi.SEGMENT,20,0));
  LinearLayout.LayoutParams badgeParams=new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,LinearLayout.LayoutParams.WRAP_CONTENT);badgeParams.bottomMargin=dp(8);stream.addView(phaseBadge,badgeParams);
  LinearLayout phoneContainer=RoseUi.vertical(this);RoseUi.add(stream,phoneContainer,0,0);kickPhonePanel=new KickPhonePanel(this,phoneContainer);
  streamSite=label(stream,"配信サイト：ニコ生");RoseUi.heading(streamSite,15);streamSite.setTextColor(RoseUi.FOCUS);
  programTitle=label(stream,"");RoseUi.heading(programTitle,21);programTitle.setTextIsSelectable(true);programTitle.setVisibility(android.view.View.GONE);
  broadcast=label(stream,"");broadcast.setTextIsSelectable(true);broadcast.setTextSize(14);broadcast.setTextColor(RoseUi.MUTED);broadcast.setVisibility(android.view.View.GONE);
  currentCard=RoseUi.card(root,16);currentCard.setBackground(RoseUi.shape(this,RoseUi.COMMENT,24,RoseUi.BORDER));
  LinearLayout nowHeader=new LinearLayout(this);nowHeader.setOrientation(LinearLayout.HORIZONTAL);nowHeader.setGravity(android.view.Gravity.CENTER_VERTICAL);currentCard.addView(nowHeader);
  TextView caption=RoseUi.text(this,"読み上げ中のコメント",15,true);caption.setTextColor(RoseUi.FOCUS);
  nowHeader.addView(caption,new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1));
  pendingReading=RoseUi.text(this,"待機 0件",13,true);pendingReading.setTextColor(RoseUi.FOCUS);pendingReading.setPadding(dp(9),dp(5),dp(9),dp(5));pendingReading.setBackground(RoseUi.shape(this,RoseUi.SEGMENT,20,0));
  LinearLayout.LayoutParams wait=new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,LinearLayout.LayoutParams.WRAP_CONTENT);wait.setMarginStart(dp(6));nowHeader.addView(pendingReading,wait);
  nowReading=label(currentCard,"");nowReading.setTextSize(20);RoseUi.heading(nowReading,20);
  nowReading.setMaxLines(6);nowReading.setEllipsize(android.text.TextUtils.TruncateAt.END);nowReading.setTextIsSelectable(true);
  nowReading.setPadding(0,dp(8),0,dp(4));currentCard.setVisibility(android.view.View.GONE);
  addOutputVolume(root);
  start=button(root,"読み上げ開始",this::toggleReading);RoseUi.button(start,true);start.setFilterTouchesWhenObscured(true);
  reset=button(root,"読み上げ待ちをクリア",()->{
   if(ReadingState.active())startService(new Intent(this,SingleService.class).setAction(SingleService.CLEAR));
  });reset.setVisibility(android.view.View.GONE);
  status=label(root,"");status.setTextColor(RoseUi.MUTED);status.setVisibility(android.view.View.GONE);
  LinearLayout detailCard=RoseUi.card(root,14);
  detailsOpen=state!=null&&state.getBoolean("reading_details_open");
  detailsButton=button(detailCard,"詳細情報を表示",()->{detailsOpen=!detailsOpen;syncDetails();});
  RoseUi.detailButton(detailsButton);
  detailsButton.setGravity(android.view.Gravity.CENTER_VERTICAL|android.view.Gravity.START);
  detailsButton.setPadding(dp(8),dp(8),dp(8),dp(8));
  details=RoseUi.vertical(this);RoseUi.add(detailCard,details,0,0);
  authStatus=label(details,"");
  reading=label(details,"停止中");reading.setTextSize(14);reading.setPadding(0,dp(8),0,dp(8));
  syncDetails();
  String selected=getPreferences(0).getString("selectedService",getPreferences(0).getBoolean("twitSelected",false)?"twit":"nico");
  twitSelected=selected.equals("twit");kickSelected=selected.equals("kick");
  services.check(kickSelected?kick.getId():twitSelected?twit.getId():nico.getId());
  showSelection();
  services.setOnCheckedChangeListener((g,id)->{
   targetEdited=true;cancelLookup(true);saveDraft();twitSelected=id==twit.getId();kickSelected=id==kick.getId();showSelection();setStatus("");
  });
  setStatus("");
  ScrollView scroll=new ScrollView(this);scroll.setBackgroundColor(RoseUi.PAGE);scroll.setFillViewport(true);scroll.setClipToPadding(false);
  scroll.addView(root);scroll.setOnApplyWindowInsetsListener((v,insets)->{
   if(android.os.Build.VERSION.SDK_INT>=30){
    android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout()|android.view.WindowInsets.Type.ime());
    v.setPadding(bars.left,bars.top,bars.right,bars.bottom);
   }else v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
   return insets;
  });
  setContentView(scroll);scroll.requestApplyInsets();
  startupUpdate=new StartupUpdatePrompt(this,state==null&&!BuildConfig.LOCAL_FIXTURE,()->!busy&&!lookupPending&&!stopShown&&!ReadingState.active()&&!pairCompletePending&&pairCompleteDialog==null&&android.os.SystemClock.elapsedRealtime()>=startPendingUntil&&android.os.SystemClock.elapsedRealtime()>=stopPendingUntil);
 }
 private String draftKey(){return kickSelected?"draftKick":twitSelected?"draftTwit":"draftNico";}
 private void saveDraft(){getPreferences(0).edit().putString(draftKey(),url.getText().toString()).putBoolean("twitSelected",twitSelected).putString("selectedService",kickSelected?"kick":twitSelected?"twit":"nico").apply();}
 private void showSelection(){
  SharedPreferences pref=getPreferences(0);
  url.setHint(kickSelected?"Kick配信者ID・配信ページURL":twitSelected?"配信者ID・ツイキャスのURL":"lv番組番号・配信者ユーザーID・URL");
  url.setText(pref.getString(draftKey(),pref.getString(kickSelected?"kickChannel":twitSelected?"twitChannel":"program",
   BuildConfig.LOCAL_FIXTURE&&!twitSelected&&!kickSelected?"lv123":"")));
  authBox.setVisibility(twitSelected?android.view.View.VISIBLE:android.view.View.GONE);
  kickBox.setVisibility(kickSelected?android.view.View.VISIBLE:android.view.View.GONE);
  refreshAuth();
 }
 private void syncDetails(){
  details.setVisibility(detailsOpen?android.view.View.VISIBLE:android.view.View.GONE);
  detailsButton.setText(detailsOpen?"詳細情報を隠す":"詳細情報を表示");
  detailsButton.setCompoundDrawablesRelativeWithIntrinsicBounds(0,0,detailsOpen?R.drawable.rose_chevron_up:R.drawable.rose_chevron_down,0);
 }
 @Override protected void onSaveInstanceState(Bundle state){
  super.onSaveInstanceState(state);
  state.putBoolean("reading_details_open",detailsOpen);
  state.putBoolean("pc_pair_complete_pending",pairCompletePending);
 }
 private final okhttp3.OkHttpClient kickProbeHttp=KickRelayReadiness.client();
 private KickRelayReadiness.Probe kickProbe;
 private KickRelayReadiness.Result kickProbeResult=KickRelayReadiness.result(KickRelayReadiness.State.UNSAVED);
 private KickRelayConfig kickProbeConfig;
 private boolean kickPcSaved,kickPhoneSaved,kickSessionWasActive;
 private final Runnable kickRecheck=this::recheckKickRelay;
 private void recheckKickRelay(){
  if(!resumed||closed||!kickSelected||KickPhonePanel.enabled(this))return;
  if(lookupPending||ReadingStartPermit.pending(android.os.SystemClock.elapsedRealtime())){screen.postDelayed(kickRecheck,1000);return;}
  checkKickRelay();
 }
 private void cancelKickProbe(){
  screen.removeCallbacks(kickRecheck);
  if(kickProbe!=null){kickProbe.close();kickProbe=null;}
  kickProbeConfig=null;
 }
 private static boolean sameRelay(KickRelayConfig a,KickRelayConfig b){
  return a!=null&&b!=null&&a.origin.equals(b.origin)&&a.token.equals(b.token);
 }
 private void checkKickRelay(){
  cancelKickProbe();
  if(!resumed||closed||!kickSelected||KickPhonePanel.enabled(this))return;
  KickRelayConfig saved=KickRelayConfig.get(this);kickPcSaved=saved!=null;
  if(saved==null){kickProbeResult=KickRelayReadiness.result(KickRelayReadiness.State.UNSAVED);renderKickReadiness();return;}
  kickProbeConfig=saved;kickProbeResult=KickRelayReadiness.result(KickRelayReadiness.State.CHECKING);
  KickRelayReadiness.Probe p=new KickRelayReadiness.Probe(kickProbeHttp,saved.origin,saved.token);kickProbe=p;
  renderKickReadiness();
  p.start(r->runOnUiThread(()->{
   if(!KickRelayReadiness.currentReply(p,kickProbe,resumed,closed||isFinishing()||isDestroyed(),kickSelected,KickPhonePanel.enabled(this)))return;
   kickProbe=null;
   if(!sameRelay(saved,KickRelayConfig.get(this))){refreshAuth();return;}
   kickProbeResult=r;renderKickReadiness();screen.postDelayed(kickRecheck,30000);
  }));
 }
 private void renderKickReadiness(){
  if(authStatus==null||kickModeLabel==null)return;
  boolean phoneMode=KickPhonePanel.enabled(this);
  String label="";
  boolean phoneReady=false,pcReady=false;
  if(kickSelected&&phoneMode){
   boolean activeKick=ReadingState.active()&&ReadingState.get().target.startsWith("Kick ");
   phoneReady=activeKick&&KickPhoneSession.relayReady();
   KickPhoneSession.Phase phase=KickPhoneSession.state().phase;
   label=phoneReady?"中継接続・購読確認済み":!kickPhoneSaved?"連携情報未設定":!activeKick?"連携情報保存済み・中継未開始":
    phase==KickPhoneSession.Phase.ERROR||phase==KickPhoneSession.Phase.EXPIRED||phase==KickPhoneSession.Phase.STOPPED?"中継未確認・設定を確認してください":"中継確認中";
  }else if(kickSelected){
   KickRelayReadiness.State v=kickProbeResult.forTarget(normalizedTarget());
   pcReady=kickProbeResult.ready(normalizedTarget());
   switch(v){
    case DYNAMIC:label="接続・認証確認済み（配信確認は開始時）";break;
    case FIXED:label="接続・認証確認済み（固定中継）";break;
    case CHECKING:label="中継確認中…";break;
    case AUTH:label="中継トークン認証失敗";break;
    case MISMATCH:label="PC側の配信者設定と一致しません";break;
    case NOT_READY:label="中継準備未完了";break;
    case INVALID:label="中継の応答を確認できません";break;
    case UNREACHABLE:label="中継に接続できません";break;
    default:label=kickPcSaved?"設定保存済み・接続未確認":"中継未設定";
   }
  }
  KickRelayReadiness.UiGate gate=new KickRelayReadiness.UiGate(kickSelected,phoneMode,kickPhoneSaved,phoneReady,kickPcSaved,pcReady,kickProbe!=null);
  kickStartConfigured=kickSelected&&gate.startAllowed;
  if(kickRelaySettingsButton!=null)kickRelaySettingsButton.setVisibility(gate.settingsVisible?android.view.View.VISIBLE:android.view.View.GONE);
  if(kickRetryButton!=null)kickRetryButton.setVisibility(gate.retryVisible?android.view.View.VISIBLE:android.view.View.GONE);
  boolean valid=twitSelected&&TwitAuth.token(this)!=null;
  text(authStatus,kickSelected?"Kick："+(phoneMode?"スマホ単体・":"PC中継・")+label:twitSelected?(valid?"ツイキャス：連携情報あり":"ツイキャス：未連携"):"");
  authButton.setVisibility(twitSelected&&!valid?android.view.View.VISIBLE:android.view.View.GONE);
  if(kickBox!=null)kickBox.setVisibility(kickSelected?android.view.View.VISIBLE:android.view.View.GONE);
  text(kickModeLabel,kickSelected?(phoneMode?"スマホ単体中継：":"PC中継：")+label:"");
  if(start!=null)refreshReadingButton();
 }
 private void refreshAuth(){
  cancelKickProbe();
  kickPcSaved=kickSelected&&!KickPhonePanel.enabled(this)&&KickRelayConfig.get(this)!=null;
  kickPhoneSaved=kickSelected&&KickPhonePanel.enabled(this)&&KickPhonePanel.configured(this);
  kickProbeResult=KickRelayReadiness.result(KickRelayReadiness.State.UNSAVED);
  if(resumed&&!closed&&kickPcSaved)checkKickRelay();else renderKickReadiness();
  refreshKickPanels();
 }
 private void kickSettings(){
  if(ReadingState.active()){setStatus("読み上げを停止してから中継設定を変更してください。");return;}
  cancelLookup(true);
  final int[] draft={KickPhonePanel.enabled(this)?1:0};
  // Android lays out the negative button left of the positive button. Commit only on explicit confirmation.
  new android.app.AlertDialog.Builder(this).setTitle("Kick中継方式")
   .setSingleChoiceItems(new String[]{"PC中継（別途配布しているツールを利用してください）","スマホ単体中継"},draft[0],(d,n)->draft[0]=n)
   .setNegativeButton("確定",(d,w)->{
    if(ReadingState.active()){setStatus("読み上げを停止してから中継設定を変更してください。");return;}
    KickPhonePanel.mode(this,draft[0]==1);refreshAuth();if(draft[0]==1)KickPhonePanel.credentialDialog(this,()->{refreshAuth();setStatus("スマホ中継設定を確認しました。");});else kickPcSettings();
   }).setPositiveButton("キャンセル",null).show();
 }
 private void kickPcSettings(){
  cancelLookup(true);
  LinearLayout form=RoseUi.vertical(this);form.setPadding(dp(18),dp(8),dp(18),dp(12));
  form.setFocusableInTouchMode(true);form.requestFocus();
  boolean compact=getResources().getConfiguration().screenHeightDp<400 || getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;
  label(form,"PC側の配信者IDは入力不要です。Androidで対象を選びます。自宅PCでKickRelaySetup 0.1.4-alpha以降を起動し、中継URLと読み取りトークンを設定します。KickのClient Secretは入力しません。古いPC中継では配信終了を自動検出できないため、停止は手動で行ってください。");
  EditText address=new EditText(this);address.setSingleLine();address.setHint("https://relay.example.com");
  address.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
  address.setText(KickRelayConfig.address(this));RoseUi.field(address);RoseUi.add(form,address,8,4);
  KickRelayConfig previous=KickRelayConfig.get(this);
  TextView savedState=RoseUi.text(this,previous!=null?"中継情報保存済み（接続状況はメイン画面で確認）":"中継未設定",15,true);
  if(previous!=null)savedState.setTextColor(RoseUi.FOCUS);
  form.addView(savedState,0);
  EditText token=new EditText(this);token.setSingleLine();token.setHint(previous!=null?"●●●●●●●●（中継トークン登録済み）":"中継トークン");
  token.setSaveEnabled(false);token.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
  token.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
  token.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);RoseUi.field(token);RoseUi.add(form,token,8,4);
  if(previous!=null)label(form,"●は登録済みの目印です。中継URLが同じなら空欄のまま保存できます。URLを変える場合は新しい中継トークンを入力してください。");
  ScrollView formScroll=new ScrollView(this);formScroll.setFillViewport(false);formScroll.addView(form);
  android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this).setTitle("Kick中継設定").setView(formScroll)
   .setNegativeButton("キャンセル",null).setPositiveButton("保存",null)
   .setNeutralButton("削除",(d,w)->new android.app.AlertDialog.Builder(this).setTitle("本当に削除しますか？")
     .setNegativeButton("キャンセル",null).setPositiveButton("削除",(c,x)->{
       if(ReadingState.active()&&ReadingState.get().target.startsWith("Kick "))stopService(new Intent(this,SingleService.class));
       KickRelayConfig.clear(this);refreshAuth();setStatus("Kick中継設定を削除しました。");
     }).show()).create();
  Button qrButton=button(form,"QRコードで設定",()->{
   if(ReadingState.active()||KickPhonePanel.enabled(this))return;
   dialog.dismiss();startActivityForResult(new Intent(this,KickPairScanActivity.class),KICK_PAIR);
  });
  // Very short/landscape displays prioritize the QR action and retain scroll access to all manual fields.
  if(compact){android.view.ViewGroup.LayoutParams params=qrButton.getLayoutParams();form.removeView(qrButton);form.addView(qrButton,0,params);}
  dialog.setOnShowListener(d->dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
   String a=address.getText().toString(),t=token.getText().toString().strip();
   okhttp3.HttpUrl normalized=KickRelayConfig.parseOrigin(a);
   if(normalized==null){address.setError("HTTPSの中継URLを入力してください。");return;}
   if(t.isEmpty()&&previous!=null&&normalized.equals(previous.origin))t=previous.token;
   if(!KickRelayConfig.validToken(t)){token.setError("PC側の中継トークンを入力してください。");return;}
   try{
    if(ReadingState.active()&&ReadingState.get().target.startsWith("Kick "))stopService(new Intent(this,SingleService.class));
    KickRelayConfig.save(this,a,t);refreshAuth();setStatus("Kick中継設定を保存しました。");dialog.dismiss();
   }catch(Exception e){setStatus("中継設定を保存できませんでした。");}
  }));
  if(dialog.getWindow()!=null)dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
  dialog.show();
  if(dialog.getWindow()!=null){dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN|android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);if(compact)dialog.getWindow().setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT,android.view.ViewGroup.LayoutParams.MATCH_PARENT);}
 }
 private void connectAuth(){
  cancelLookup(true);
  if(TwitAuth.token(this)!=null){refreshAuth();return;}
  try{TwitAuth.browser(this);}catch(RuntimeException e){setStatus("ブラウザーで連携画面を開けませんでした。");}
 }
 private void confirmDisconnect(){
  cancelLookup(true);
  if(TwitAuth.token(this)==null){refreshAuth();return;}
  new android.app.AlertDialog.Builder(this).setTitle("本当に削除しますか？")
   .setMessage("この端末のツイキャス連携情報を削除します。次に使うときは再連携が必要です。")
   .setNegativeButton("キャンセル",null)
   .setPositiveButton("削除",(dialog,which)->{
    if(ReadingState.active()&&ReadingState.get().target.startsWith("ツイキャス "))
     stopService(new Intent(this,SingleService.class));
    TwitAuth.clear(this);refreshAuth();setStatus("端末からツイキャスの連携情報を削除しました。");
   }).show();
 }
 private void toggleReading(){
  // Never reinterpret a displayed Stop as Start if the service just ended.
  if(stopShown||ReadingState.active()){
   ReadingStartPermit.revoke();startPendingUntil=0;stopPendingUntil=android.os.SystemClock.elapsedRealtime()+400;
   cancelLookup(true);ReadingState.stop("停止中");
   stopService(new Intent(this,SingleService.class));setStatus("");start.setEnabled(false);return;
  }
  if(!resumed||closed||isFinishing()||android.os.SystemClock.elapsedRealtime()<startPendingUntil||android.os.SystemClock.elapsedRealtime()<stopPendingUntil)return;
  if(kickSelected&&!kickSavedConfigReady()){refreshAuth();setStatus("先にKick中継設定を完了してください。");return;}
  begin();
 }
 private void archiveButtons(LinearLayout target){
  button(target,"公式配布ページを開く（β21）",this::openDownload);
  label(target,"本家 β21 のZIPを選んでください。ZIP以外は取り込めません。");
  button(target,"本家のZIPを選ぶ",()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
    .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(DocumentsContract.EXTRA_INITIAL_URI,
    DocumentsContract.buildDocumentUri("com.android.externalstorage.documents","primary:Download")),PICK));
 }
 private final android.os.Handler screen=new android.os.Handler(android.os.Looper.getMainLooper());
 private final Runnable refresh=new Runnable(){
  @Override public void run(){
   ReadingState.Snapshot s=ReadingState.get();
   String content=s.target.isEmpty()?s.phase:s.target+(s.program.isEmpty()?"":" ｜ 番組 "+s.program)
    +"\n"+s.phase+"\nコメント受信 "+s.received+"件 ／ 読み上げ "+s.played+"件"
    +(s.detail.isEmpty()?"":"\n"+s.detail);
   String apiCounts=ReadingState.api();
   if(!apiCounts.isEmpty())content+="\n"+apiCounts;
   if(detailsOpen&&!content.contentEquals(reading.getText()))reading.setText(content);
   boolean active=ReadingState.active();
   boolean activeKick=active&&s.target.startsWith("Kick ");
   // Recheck after any Kick session ends, including a rejected start; never retry Start itself.
   boolean endedKick=kickSessionWasActive&&!activeKick;
   kickSessionWasActive=activeKick;
   if(endedKick&&kickSelected&&!KickPhonePanel.enabled(SingleActivity.this))recheckKickRelay();
   boolean match=!targetEdited&&matchesTarget(s.target);
   boolean preflight=!active&&(lookupPending||profileResult!=null);
   ProgramInfo info=(active||match&&!preflight)?ReadingState.info():null;
   ChannelLookup.Site site=active||match?siteForTarget(s.target):selectedSite();
   text(streamSite,"配信サイト："+site.label);
   String current=ReadingState.current();
   String inactivePhase=lookupPending?"確認中":profileResult!=null?profileResult.state==ChannelLookup.State.OFFLINE?"配信していません":
    profileResult.state==ChannelLookup.State.LIVE?"配信中・読み上げ停止中":"停止中":match?s.phase:"停止中";
   text(phaseBadge,active?(current.isEmpty()?s.phase:"読み上げ中"):inactivePhase);
   text(programTitle,info==null?"":(info.title.isEmpty()?"（タイトルなし・未取得）":info.title));
   if(info==null)text(broadcast,"");
   else{
    String date=info.start>0&&info.start<253402300800L?java.time.format.DateTimeFormatter.ofPattern("uuuu/MM/dd HH:mm:ss z",java.util.Locale.JAPAN)
     .withZone(java.time.ZoneId.systemDefault()).format(java.time.Instant.ofEpochSecond(info.start)):"取得できません";
    String user=targetUser(s.target);
    text(broadcast,"配信者："+(info.name.isEmpty()?"取得できません":info.name)
     +(info.name.isEmpty()&&!user.isEmpty()?"\nユーザーID："+user:"")+"\n開始日時："+date);
   }
   text(nowReading,active?(current.isEmpty()?"（なし）":current):"");
   text(pendingReading,active?"待機 "+ReadingState.pending()+"件":"");
   currentCard.setVisibility(active?android.view.View.VISIBLE:android.view.View.GONE);
   reset.setVisibility(active?android.view.View.VISIBLE:android.view.View.GONE);
   if(kickSelected&&KickPhonePanel.enabled(SingleActivity.this))renderKickReadiness();else refreshReadingButton();refreshKickPanels();refreshOutputNote();
   screen.postDelayed(this,180);
  }
 };
 private void text(TextView view,String value){
  if(!value.contentEquals(view.getText()))view.setText(value);
  view.setVisibility(value.isEmpty()?android.view.View.GONE:android.view.View.VISIBLE);
 }
 @Override protected void onResume(){super.onResume();resumed=true;refreshAuth();screen.removeCallbacks(refresh);screen.post(refresh);showPairComplete();if(startupUpdate!=null)startupUpdate.resume();}
 @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(startupUpdate!=null)startupUpdate.windowFocusChanged();}
 @Override public void onUserInteraction(){super.onUserInteraction();if(startupUpdate!=null)startupUpdate.userInteraction();}
 private void showPairComplete(){
  if(!pairCompletePending||!resumed||closed||isFinishing()||isDestroyed()||pairCompleteDialog!=null)return;
  if(KickPhonePanel.enabled(this)||KickRelayConfig.get(this)==null){pairCompletePending=false;return;}
  pairCompleteDialog=new android.app.AlertDialog.Builder(this).setTitle("中継情報を保存しました")
   .setMessage("QR設定時のPC中継への接続・認証を確認し、中継情報を保存しました。\n現在の状態はメイン画面で確認します。\n\nKickの配信・コメント受信はまだ確認していません。読み上げは開始していません。")
   .setPositiveButton("閉じる",(d,w)->pairCompletePending=false).setCancelable(false).create();
  pairCompleteDialog.setOnDismissListener(d->pairCompleteDialog=null);pairCompleteDialog.show();
 }
 @Override protected void onPause(){if(startupUpdate!=null)startupUpdate.pause();screen.removeCallbacks(persistOutputVolume);persistOutputVolume.run();resumed=false;kickSessionWasActive=false;cancelKickProbe();cancelLookup(false);if(isFinishing())cancelPreview();screen.removeCallbacks(refresh);saveDraft();super.onPause();}
 @Override protected void onDestroy(){closed=true;if(startupUpdate!=null)startupUpdate.destroy();if(pairCompleteDialog!=null)pairCompleteDialog.dismiss();cancelPreview();previewExecutor.shutdownNow();cancelKickProbe();cancelLookup(true);screen.removeCallbacks(refresh);if(isFinishing()){ReadingStartPermit.revoke();stopService(new Intent(this,SingleService.class));}super.onDestroy();}
 private void openDownload(){
  Intent open=new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(OFFICIAL_BETA_PAGE))
   .addCategory(Intent.CATEGORY_BROWSABLE);
  try{startActivity(open);}
  catch(ActivityNotFoundException missing){
   setStatus("ブラウザが見つかりません。別の端末で入手したZIPも使えます。");
  }
 }
 private int dp(float value){return RoseUi.dp(this,value);}
 private Button button(LinearLayout root,String label,Runnable run){
  Button b=new Button(this);b.setText(label);RoseUi.button(b,false);
  b.setOnClickListener(v->{if(!busy||(v==start&&ReadingState.active()))run.run();});RoseUi.add(root,b,6,4);return b;
 }
 private void setStatus(String s){
  text(status,s);boolean ready=installed(this)!=null;
  firstSetup.setVisibility(ready?android.view.View.GONE:android.view.View.VISIBLE);
  refreshReadingButton();
 }
 private void addOutputVolume(LinearLayout root){
  LinearLayout box=RoseUi.vertical(this);
  TextView amount=RoseUi.text(this,"読み上げ音量 "+SpeechOutputLevel.current(this)+"%",14,true);
  amount.setTextColor(RoseUi.INK);
  RoseUi.add(box,amount,0,0);
  outputNote=label(box,"");outputNote.setTextColor(RoseUi.MUTED);refreshOutputNote();
  SeekBar slider=new SeekBar(this);
  slider.setId(android.view.View.generateViewId());
  slider.setContentDescription("読み上げ音量");
  slider.setFilterTouchesWhenObscured(true);
  slider.setMax(SpeechOutputLevel.MAX);
  slider.setProgress(SpeechOutputLevel.current(this));
  slider.setKeyProgressIncrement(5);
  slider.setMinimumHeight(dp(48));
  slider.setThumbTintList(android.content.res.ColorStateList.valueOf(RoseUi.PRIMARY));
  slider.setProgressTintList(android.content.res.ColorStateList.valueOf(RoseUi.PRIMARY));
  slider.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(RoseUi.BORDER));
  slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
   @Override public void onProgressChanged(SeekBar bar,int value,boolean fromUser){
    amount.setText("読み上げ音量 "+value+"%");
    if(!fromUser)return;
    SpeechOutputLevel.set(value);refreshOutputNote();
    screen.removeCallbacks(persistOutputVolume);
    screen.postDelayed(persistOutputVolume,200);
   }
   @Override public void onStartTrackingTouch(SeekBar bar){}
   @Override public void onStopTrackingTouch(SeekBar bar){
    screen.removeCallbacks(persistOutputVolume);persistOutputVolume.run();
   }
  });
  box.addView(slider,new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,dp(48)));
  RoseUi.add(root,box,3,0);
 }
 private void refreshKickPanels(){
  boolean active=ReadingState.active(),activeKick=active&&ReadingState.get().target.startsWith("Kick ");
  boolean phone=KickPhonePanel.enabled(this);
  if(kickGuide!=null)kickGuide.setVisibility(phone&&kickSelected&&(!active||activeKick)?android.view.View.VISIBLE:android.view.View.GONE);
  if(kickPhonePanel!=null)kickPhonePanel.refresh(phone&&activeKick);
 }
 private void refreshOutputNote(){
  if(outputNote==null)return;
  boolean enhanced=SpeechOutputLevel.current(this)>SpeechOutputLevel.DEFAULT;
  text(outputNote,enhanced?(SpeechOutputLevel.enhancementUnavailable()?"この端末では増幅が使えないため、100%が上限です。":"100%超は増幅です。音量にご注意ください。"):"");
 }
 private void refreshReadingButton(){
  boolean active=ReadingState.active();
  if(active||!ReadingStartPermit.pending(android.os.SystemClock.elapsedRealtime()))startPendingUntil=0;stopShown=active;String title=active?"停止":"読み上げ開始";
  if(!title.contentEquals(start.getText()))start.setText(title);
  long now=android.os.SystemClock.elapsedRealtime();
  start.setEnabled(active||!busy&&!lookupPending&&now>=startPendingUntil&&now>=stopPendingUntil&&installed(this)!=null&&(!kickSelected||kickStartConfigured));
  if(checkProfile!=null)checkProfile.setEnabled(!active&&!busy&&!lookupPending&&now>=startPendingUntil);
 }
 private boolean kickSavedConfigReady(){return KickPhonePanel.enabled(this)?KickPhonePanel.configured(this):kickProbeResult.ready(normalizedTarget())&&sameRelay(kickProbeConfig,KickRelayConfig.get(this));}
 private ChannelLookup.Site selectedSite(){return kickSelected?ChannelLookup.Site.KICK:twitSelected?ChannelLookup.Site.TWIT:ChannelLookup.Site.NICO;}
 private ChannelLookup.Site siteForTarget(String value){
  return value.startsWith("Kick ")?ChannelLookup.Site.KICK:value.startsWith("ツイキャス ")?ChannelLookup.Site.TWIT:ChannelLookup.Site.NICO;
 }
 private String normalizedTarget(){
  return kickSelected?KickComments.channelFrom(url.getText().toString()):twitSelected?TwitComments.channelFrom(url.getText().toString()):NicoDiscovery.input(url.getText().toString());
 }
 private String targetUser(String value){
  if(value.startsWith("Kick "))return value.substring(5);
  if(value.startsWith("ツイキャス "))return value.substring("ツイキャス ".length());
  if(value.startsWith("ニコ生 ユーザー "))return value.substring("ニコ生 ユーザー ".length());
  return "";
 }
 private boolean matchesTarget(String value){
  if(value.isEmpty()||url==null||siteForTarget(value)!=selectedSite())return false;
  String normalized=normalizedTarget(),user=targetUser(value);
  return normalized!=null&&(user.isEmpty()?value.equals(normalized):user.equals(normalized));
 }
 private void cancelLookup(boolean clear){
  lookupSerial++;
  if(lookup!=null){lookup.close();lookup=null;}
  boolean pending=lookupPending;lookupPending=false;
  if(clear||pending){profileResult=null;if(profileView!=null)text(profileView,"");}
  if(start!=null)refreshReadingButton();
 }
 private void begin(){checkChannel(true);}
 private void checkChannel(boolean startRequested){
  if(!resumed||closed||busy||lookupPending||ReadingState.active()||android.os.SystemClock.elapsedRealtime()<startPendingUntil)return;
  String target=normalizedTarget();
  ChannelLookup.Site site=selectedSite();
  if(target==null){
   cancelLookup(true);
   url.setError(kickSelected?"Kick配信者IDか配信ページURLを入力してください。":twitSelected?"ツイキャスの配信者IDか配信ページURLを入力してください。":"lv番組番号、配信者ユーザーID、または対応するURLを入力してください。");
   return;
  }
  if(startRequested&&installed(this)==null)return;
  if(site==ChannelLookup.Site.NICO&&target.startsWith("lv")){
   cancelLookup(true);
   if(startRequested)startChannel(site,target,"");
   else text(profileView,"配信サイト：ニコ生\n番組URL・lv番号の配信者は読み上げ開始時に取得します。");
   return;
  }
  boolean phoneChosen=site==ChannelLookup.Site.KICK&&KickPhonePanel.enabled(this);
  KickPhoneCredentials phoneCredentials=phoneChosen?KickPhoneCredentials.get(this):null;
  KickRelayConfig config=site==ChannelLookup.Site.KICK&&!phoneChosen?KickRelayConfig.get(this):null;
  String token=site==ChannelLookup.Site.TWIT?TwitAuth.token(this):null;
  if(profileResult!=null&&profileResult.site==site&&profileResult.id.equals(target)&&android.os.SystemClock.elapsedRealtime()-lastLookupAt<2000){
   if(startRequested&&profileResult.canStart())startChannel(site,target,profileResult.program);
   return;
  }
  cancelLookup(true);url.setError(null);
  if(phoneChosen&&phoneCredentials==null){
   text(profileView,"Kickスマホ単体中継：まず連携設定を保存してください。");if(startRequested)KickPhonePanel.credentialDialog(this,()->refreshAuth());return;
  }
  if(site==ChannelLookup.Site.KICK&&!phoneChosen&&config==null){
   text(profileView,"配信サイト：Kick\nユーザーID："+target+"\n先にKick中継設定を入力してください。");
   if(startRequested)kickSettings();return;
  }
  if(site==ChannelLookup.Site.TWIT&&token==null){
   text(profileView,"配信サイト：ツイキャス\nユーザーID："+target+"\n先にツイキャスと連携してください。");return;
  }
  int serial=++lookupSerial;
  // Explicit action only; no network on typing. One in-flight lookup, older replies discarded.
  lookupPending=true;
  text(profileView,"配信サイト："+site.label+"\nユーザーID："+target+"\n確認しています…");
  refreshReadingButton();
  ((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(url.getWindowToken(),0);
  lookup=new ChannelLookup(this,site,target,token,config,phoneCredentials,result->runOnUiThread(()->{
   if(closed||isFinishing()||isDestroyed()||!resumed||serial!=lookupSerial||site!=selectedSite()||!target.equals(normalizedTarget()))return;
   lookupPending=false;lookup=null;profileResult=result;lastLookupAt=android.os.SystemClock.elapsedRealtime();text(profileView,result.display());refreshReadingButton();
   if(startRequested&&result.canStart()&&!busy&&!ReadingState.active())startChannel(site,target,result.program);
   else if(site==ChannelLookup.Site.KICK&&!phoneChosen&&(result.state==ChannelLookup.State.ERROR||result.state==ChannelLookup.State.NOT_FOUND))checkKickRelay();
  }));
  lookup.start();
 }
 private void startChannel(ChannelLookup.Site site,String target,String verifiedProgram){
  if(site==ChannelLookup.Site.KICK&&!kickSavedConfigReady()){refreshAuth();setStatus("先にKick中継設定を完了してください。");return;}
  if(!resumed||closed||isFinishing()||busy||ReadingState.active()||site!=selectedSite()||!target.equals(normalizedTarget()))return;
  if(site==ChannelLookup.Site.NICO&&!target.startsWith("lv")&&!verifiedProgram.matches("lv[0-9]{1,14}")||site==ChannelLookup.Site.TWIT&&!verifiedProgram.matches("[0-9]{1,32}")||site==ChannelLookup.Site.KICK&&!verifiedProgram.isEmpty()&&!KickStreamGuard.validId(verifiedProgram))return;
  // Only the explicit visible Start button may reach this branch. Lookup/cancel
  // generations invalidate stale callbacks; a one-time permit is issued below.
  long now=android.os.SystemClock.elapsedRealtime();
  if(now<startPendingUntil||now<stopPendingUntil||ReadingStartPermit.pending(now))return;
  launchConfirmed(site,target,verifiedProgram);
 }
 private void launchConfirmed(ChannelLookup.Site site,String target,String verifiedProgram){
  if(!resumed||closed||isFinishing()||busy||ReadingState.active()||site!=selectedSite()||!target.equals(normalizedTarget()))return;
  long now=android.os.SystemClock.elapsedRealtime();
  if(now<startPendingUntil||now<stopPendingUntil||ReadingStartPermit.pending(now))return;
  cancelLookup(true);targetEdited=false;saveDraft();
  String field=site==ChannelLookup.Site.KICK?(KickPhonePanel.enabled(this)?"kick_phone_channel":"kick_channel"):site==ChannelLookup.Site.TWIT?"twit_channel":target.startsWith("lv")?"program":"nico_user";
  String verified=field.equals("nico_user")||field.equals("twit_channel")||field.equals("kick_channel")||field.equals("kick_phone_channel")?verifiedProgram:"";
  String permit=ReadingStartPermit.issue(ReadingStartPermit.key(field,target,verified),android.os.SystemClock.elapsedRealtime());
  Intent run=new Intent(this,SingleService.class).setAction(ReadingStartPermit.ACTION).putExtra(field,target).putExtra(ReadingStartPermit.EXTRA,permit);
  if(!verified.isEmpty())run.putExtra("verified_program",verified);
  startPendingUntil=android.os.SystemClock.elapsedRealtime()+ReadingStartPermit.TTL_MS;
  try{startForegroundService(run);}catch(RuntimeException e){ReadingStartPermit.revoke();startPendingUntil=0;setStatus("読み上げを開始できませんでした。");return;}
  setStatus("");start.setEnabled(false);
  ((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(url.getWindowToken(),0);
 }
 private void sample(boolean matrix,int pick,String entered,TextView result,SpeechSettings opts){
  if(installed(this)==null){result.setText("先に本家のZIPを選んでください。");return;}
  if(ReadingState.active()){result.setText("配信の読み上げを停止してから試聴してください。");return;}
  if(!resumed||closed||busy||previewRunning)return;
  final int preview=++previewEpoch;previewRunning=true;busy=true;result.setText("音声を生成しています…");updatePreviewButton();refreshReadingButton();
  previewTask=previewExecutor.submit(()->{
   try{
    if(!previewValid(preview))return;
    SingleVoice engine=new SingleVoice(installed(this),this,true);
    if(matrix){
     for(int i=0;i<8;i++)for(int j=0;j<SingleVoice.SAMPLES.length;j++){
      if(!previewValid(preview))return;
      byte[] wav=engine.synth(i,SingleVoice.SAMPLES[j]);
      Log.i("SingleBouyomi","WAVE "+SingleVoice.IDS[i]+" "+j+" "+wav.length+" "+SingleVoice.sha(wav));
     }
    }else{
     SpeechRules.Profile profile=opts.profile(pick==SpeechRules.NONE?opts.voice:pick);
     if(!entered.isBlank()){
     int count=0;
     boolean contextual=opts.contextual&&opts.dictionary&&opts.custom.isEmpty()&&!SpeechRules.hasExplicitTag(entered,opts.limit);
     java.util.List<SpeechRules.Part> previewParts=SpeechRules.split(entered,opts.activeMask(),profile,opts.limit);
     final String literalSource=TrustedQuestionSpace.eligibleSource(entered,previewParts,contextual);
     for(int partAt=0;partAt<previewParts.size();){
      if(!previewValid(preview))return;
      int end=Math.min(previewParts.size(),partAt+PcmTimeline.MAX_PIECES);SpeechTimeline.Prepared timeline=null;
      while(end-partAt>1){timeline=SpeechTimeline.prepare(engine,previewParts.subList(partAt,end),opts.dictionary,opts.custom,contextual,literalSource,opts.contextual,opts.contextual&&TrustedKatakanaText.safeSource(entered),()->!previewValid(preview));if(timeline!=null)break;end=partAt+(end-partAt)/2;}
      if(timeline!=null){
      SingleVoice.play(this,timeline.audio.wave,timeline.audio.pitch,timeline.audio.left,timeline.audio.right,()->!previewValid(preview),()->{});
      if(BuildConfig.LOCAL_FIXTURE)for(SpeechTimeline.Piece piece:timeline.pieces){SpeechRules.Part p=piece.part;for(String symbols:piece.prepared.calls)Log.i("SingleBouyomi","PREVIEW "+SingleVoice.IDS[p.voice]+" "+p.speed+" "+p.pitch+" "+p.left+" "+p.right+" "+symbols);}
      count+=timeline.pieces.size();partAt=end;continue;
      }
      SpeechRules.Part part=previewParts.get(partAt++);
      try{
       boolean trustedTags=opts.dictionary&&opts.custom.isEmpty();
       SingleVoice.ReadPlan plan=engine.plan(part.text,opts.dictionary,opts.custom,contextual,literalSource,opts.contextual,opts.contextual&&TrustedKatakanaText.safeSource(entered),SpeechPlaybackPlan.capacity(part));
       List<String> baseline=TrustedTagBoundary.apply(part,plan.chunks,trustedTags);
       SpeechPlaybackPlan.Prepared prepared=SpeechPlaybackPlan.prepare(engine,part,plan,baseline,trustedTags,()->!previewValid(preview));
       if(prepared!=null&&prepared.deferred!=null){
        for(String group:prepared.deferred){
         if(!previewValid(preview))return;
         SpeechPlaybackPlan.Prepared one=SpeechPlaybackPlan.renderGroup(engine,part,group,null,()->!previewValid(preview));
         SingleVoice.play(this,one.wav,part.pitch,part.left,part.right,()->!previewValid(preview),()->{});
         count++;
        }
        continue;
       }
       if(prepared!=null){
        if(!previewValid(preview))return;
        SingleVoice.play(this,prepared.wav,part.pitch,part.left,part.right,()->!previewValid(preview),()->{});
        if(BuildConfig.LOCAL_FIXTURE){for(String symbols:prepared.calls)Log.i("SingleBouyomi","PREVIEW "+SingleVoice.IDS[part.voice]+" "+part.speed+" "+part.pitch+" "+part.left+" "+part.right+" "+symbols);Log.i("SingleBouyomi","PLAYBACK_PLAN "+prepared.mode+" "+prepared.calls.size());}
        count++;continue;
       }
       for(String symbols:baseline){
        if(!previewValid(preview))return;
        byte[] wav=PcmReverb.apply(engine.synth(part.voice,symbols,part.speed),part.reverb);
        SingleVoice.play(this,wav,part.pitch,part.left,part.right,()->!previewValid(preview),()->{});
        if(BuildConfig.LOCAL_FIXTURE)Log.i("SingleBouyomi","PREVIEW "+SingleVoice.IDS[part.voice]+" "+part.speed+" "+part.pitch+" "+part.left+" "+part.right+" "+symbols);
        count++;
       }
      }catch(SingleVoice.Unreadable ignored){}
     }
     if(count==0)throw new SingleVoice.Unreadable();
     }else{
      int v=profile.baselineVoice();
      byte[] wav=engine.synth(v,SingleVoice.SAMPLES[0],profile.speed);SingleVoice.play(this,wav,profile.pitch,profile.volume,profile.volume,()->!previewValid(preview),()->{});
      Log.i("SingleBouyomi","SAMPLE_PLAYED "+SingleVoice.IDS[v]+" "+SingleVoice.sha(wav));
     }
    }
    runOnUiThread(()->{if(!previewValid(preview))return;previewRunning=false;previewTask=null;busy=false;result.setText(matrix?"8声 × 3文の合成完了":"試聴が完了しました");updatePreviewButton();refreshReadingButton();});
   }catch(InterruptedException cancelled){
    runOnUiThread(()->{if(!previewValid(preview))return;previewRunning=false;previewTask=null;busy=false;result.setText("試聴を中止しました。");updatePreviewButton();refreshReadingButton();});
   }catch(SingleVoice.Unreadable e){
    runOnUiThread(()->{if(!previewValid(preview))return;previewRunning=false;previewTask=null;busy=false;result.setText("読み上げられる文字がありません。");updatePreviewButton();refreshReadingButton();});
   }catch(Exception|LinkageError e){
    Log.w("SingleBouyomi","sample failed",e);
    runOnUiThread(()->{if(!previewValid(preview))return;previewRunning=false;previewTask=null;busy=false;result.setText("音声の生成または再生に失敗しました。");updatePreviewButton();refreshReadingButton();});
   }
  });
 }

 private boolean previewValid(int epoch){return !closed&&previewEpoch==epoch;}
 private void updatePreviewButton(){if(previewButton!=null)previewButton.setText(previewRunning?"読み上げ停止":"試しに読み上げる");}
 private void cancelPreview(){
  previewEpoch++;
  java.util.concurrent.Future<?> task=previewTask;previewTask=null;
  if(task!=null){task.cancel(true);previewExecutor.purge();}
  if(previewRunning){
   previewRunning=false;busy=false;
   if(previewResult!=null)previewResult.setText("試聴を中止しました。");
   updatePreviewButton();if(start!=null)refreshReadingButton();
  }
 }

 private CheckBox check(LinearLayout box,String text,boolean value){
  CheckBox c=new CheckBox(this);c.setText(text);c.setChecked(value);RoseUi.checkbox(c);RoseUi.add(box,c,2,2);return c;
 }
 private TextView label(LinearLayout box,String text){
  TextView t=RoseUi.text(this,text,14,false);RoseUi.add(box,t,3,3);return t;
 }
 private LinearLayout section(LinearLayout page,String title,String summary){
  LinearLayout box=RoseUi.card(page,12);
  TextView heading=label(box,title);RoseUi.heading(heading,17);heading.setTextColor(RoseUi.PRIMARY);
  heading.setAccessibilityHeading(true);heading.setPadding(0,0,0,dp(4));
  if(summary!=null){TextView caption=label(box,summary);caption.setTextColor(RoseUi.MUTED);caption.setPadding(0,0,0,dp(6));}
  return box;
 }
 private LinearLayout columns(LinearLayout box,int fields){
  LinearLayout row=new LinearLayout(this);
  boolean compact=getResources().getConfiguration().screenWidthDp/getResources().getConfiguration().fontScale<(fields==3?420:330);
  row.setOrientation(compact?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
  RoseUi.add(box,row,4,4);return row;
 }
 private LinearLayout column(LinearLayout row){
  LinearLayout box=RoseUi.vertical(this);
  if(row.getOrientation()==LinearLayout.VERTICAL)RoseUi.add(row,box,0,4);
  else{box.setPadding(dp(3),0,dp(3),0);row.addView(box,new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1));}
  return box;
 }
 private EditText number(LinearLayout box,String title,int value){
  TextView fieldLabel=label(box,title);
  EditText e=new EditText(this);e.setSingleLine(true);e.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
  e.setId(android.view.View.generateViewId());fieldLabel.setLabelFor(e.getId());
  e.setText(Integer.toString(value));RoseUi.field(e);RoseUi.add(box,e,2,2);return e;
 }
 private void settings(){
  SpeechSettings opts=new SpeechSettings(this);
  LinearLayout page=RoseUi.vertical(this);page.setPadding(dp(10),dp(8),dp(10),dp(12));page.setBackgroundColor(RoseUi.PAGE);
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.addView(page);scroll.setBackgroundColor(RoseUi.PAGE);
  LinearLayout box=section(page,"試聴","保存した設定で確認できます。");
  Spinner voice=new Spinner(this);String[] labels=SpeechSettings.CHOICES.clone();labels[0]="保存した設定の声で試聴";
  voice.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,labels));RoseUi.spinner(voice);RoseUi.add(box,voice,2,4);
  EditText preview=new EditText(this);preview.setSingleLine(true);preview.setHint("試聴用のコメント（例：ff）");RoseUi.field(preview);RoseUi.add(box,preview,4,4);
  TextView result=label(box,"");
  previewResult=result;
  previewButton=button(box,"試しに読み上げる",()->{});
  // This explicit Stop must bypass the general busy gate; all other buttons
  // retain their existing busy policy, including the main reading controls.
  previewButton.setOnClickListener(v->{if(previewRunning){cancelPreview();return;}if(!busy)sample(false,voice.getSelectedItemPosition()-1,preview.getText().toString(),result,new SpeechSettings(this));});
  if(BuildConfig.LOCAL_FIXTURE)button(box,"8声の波形を検証",()->sample(true,-1,"",result,new SpeechSettings(this)));
  box=section(page,"基本の声","コメントにタグ指定がないときの設定です。");
  label(box,"声質");
  Spinner defaultVoice=new Spinner(this);
  defaultVoice.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,SpeechSettings.CHOICES));
  defaultVoice.setSelection(opts.voice+1);RoseUi.spinner(defaultVoice);RoseUi.add(box,defaultVoice,2,4);
  EditText[] values=new EditText[SpeechSettings.KEYS.length];
  LinearLayout base=columns(box,3);
  for(int i=0;i<3;i++)values[i]=number(column(base),SpeechSettings.LABELS[i],opts.values[i]);
  box=section(page,"読み上げるコメント",null);
  CheckBox viewer=check(box,"通常コメントを読む",opts.viewer);
  CheckBox operator=check(box,"放送者コメントを読む",opts.operator);
  label(box,"1行の文字数上限（0＝制限なし）");
  EditText limit=new EditText(this);limit.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
  limit.setSingleLine(true);limit.setText(Integer.toString(opts.limit));RoseUi.field(limit);RoseUi.add(box,limit,2,4);
  box=section(page,"バックグラウンド",null);
  CheckBox awake=check(box,"読み上げ中は通信の継続を優先する",SpeechSettings.prefs(this).getBoolean(SpeechSettings.BACKGROUND_AWAKE_KEY,true));
  label(box,"有効にすると、配信確認済みの読み上げ中はCPUを休止させにくくします。電池の消費が増えることがあります。端末の省電力制限により通信が遅れる場合があります。停止すると解除されます。");
  box=section(page,"自動加速","読み上げ待ちの文字数に応じて、次のコメントから加速します。待ちが減ると基本速度に戻ります。");
  CheckBox auto=check(box,"コメントが溜まったら自動加速",opts.autoSpeed);
  LinearLayout adjust=columns(box,3);
  EditText autoStart=number(column(adjust),"開始文字数",opts.autoStart);
  EditText autoRate=number(column(adjust),"+100に必要な文字数",opts.autoRate);
  EditText autoMax=number(column(adjust),"自動加速の上限",opts.autoMax);
  label(box,"速度タグは、そのコメントの自動加速後の速度に対する％です。");
  Runnable autoEnable=()->{for(EditText f:new EditText[]{autoStart,autoRate,autoMax})f.setEnabled(auto.isChecked());};
  auto.setOnCheckedChangeListener((v,on)->autoEnable.run());autoEnable.run();
  box=section(page,"タグの許可","y) は女性1に切り替え、速度タグを許可していると速度の60％になります。");
  CheckBox tags=check(box,"視聴者・放送者の読み上げタグを使う",opts.tags);
  CheckBox voiceTag=check(box,"声質・a) などの声切替", (opts.mask&SpeechRules.VOICE)!=0);
  CheckBox speed=check(box,"速度タグを許可",(opts.mask&SpeechRules.SPEED)!=0);
  CheckBox pitch=check(box,"音程タグを許可",(opts.mask&SpeechRules.PITCH)!=0);
  CheckBox volume=check(box,"音量タグを許可",(opts.mask&SpeechRules.VOLUME)!=0);
  CheckBox reverb=check(box,"エコー・やまびこ・残響タグを許可 (上限 5秒 / 2秒 / 70%)",(opts.mask&SpeechRules.REVERB)!=0);
  boolean[] voices=new boolean[8];
  for(int i=0;i<voices.length;i++)voices[i]=(opts.allowed&(1<<i))!=0;
  Button allow=button(box,"タグで利用できる声質",()->{
   boolean[] selected=voices.clone();
   new android.app.AlertDialog.Builder(this).setTitle("タグで利用できる声質")
    .setMultiChoiceItems(SpeechSettings.VOICES,selected,(d,i,on)->selected[i]=on)
    .setNegativeButton("キャンセル",null)
    .setPositiveButton("決定",(d,w)->System.arraycopy(selected,0,voices,0,voices.length)).show();
  });
  box=section(page,"タグの上下限","値は基本設定に対する％です。実際の速度は50〜300、音程は50〜200です。音量タグの上下限を100％にすると、タグでは音量が変わりません。");
  for(int i=3;i<values.length;i+=2){
   LinearLayout row=columns(box,2);
   values[i]=number(column(row),SpeechSettings.LABELS[i],opts.values[i]);
   values[i+1]=number(column(row),SpeechSettings.LABELS[i+1],opts.values[i+1]);
  }
  Button resetLimits=button(box,"タグ範囲を既定値に戻す",()->{
   for(int i=3;i<values.length;i++){values[i].setError(null);values[i].setText(Integer.toString(SpeechSettings.DEFAULTS[i]));}
  });
  Runnable enable=()->{for(CheckBox item:new CheckBox[]{voiceTag,speed,pitch,volume,reverb})item.setEnabled(tags.isChecked());
   allow.setEnabled(tags.isChecked()&&voiceTag.isChecked());resetLimits.setEnabled(tags.isChecked());
   for(int i=3;i<values.length;i++)values[i].setEnabled(tags.isChecked());};
  tags.setOnCheckedChangeListener((v,on)->enable.run());voiceTag.setOnCheckedChangeListener((v,on)->enable.run());enable.run();
  box=section(page,"辞書",null);
  CheckBox dict=check(box,"取り込んだ本家の単語辞書を使う",opts.dictionary);
  CheckBox contextual=check(box,"文脈補正（試験）",opts.contextual);
  label(box,"タグのないコメントで発音の区切りを補正します。標準辞書を使い、自分の単語辞書を設定していないときのみ。読みに違和感があるときはオフにできます。");
  label(box,"自分の単語辞書（1行に「単語=読み」）");
  CustomDictionaryDraft dictionaryDraft=new CustomDictionaryDraft(opts.custom);
  EditText custom=new EditText(this);custom.setSingleLine(true);
  custom.setHint("例：推し=おし");
  custom.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(WordReadings.MAX_CUSTOM_CHARS)});
  RoseUi.field(custom);RoseUi.add(box,custom,2,4);
  LinearLayout dictionaryList=RoseUi.vertical(this);
  final boolean[] dictionaryExpanded={false};
  Button dictionaryToggle=button(box,"",()->{dictionaryExpanded[0]=!dictionaryExpanded[0];});
  // Add first, then the collapsible list directly below it.
  box.removeView(dictionaryToggle);
  final class DictionaryList { void refresh(){
   dictionaryList.removeAllViews();
   java.util.List<CustomDictionaryDraft.Entry> rows=dictionaryDraft.entries();
   dictionaryToggle.setText((dictionaryExpanded[0]?"辞書一覧を隠す":"辞書一覧を表示")+" ("+rows.size()+"件)");
   dictionaryToggle.setCompoundDrawablesRelativeWithIntrinsicBounds(0,0,dictionaryExpanded[0]?R.drawable.rose_chevron_up:R.drawable.rose_chevron_down,0);
   dictionaryList.setVisibility(dictionaryExpanded[0]?android.view.View.VISIBLE:android.view.View.GONE);
   if(!dictionaryExpanded[0])return;
   if(rows.isEmpty())label(dictionaryList,"登録された単語はありません。");
   for(CustomDictionaryDraft.Entry row:rows){
    LinearLayout item=RoseUi.vertical(SingleActivity.this);RoseUi.add(dictionaryList,item,4,4);
    TextView word=label(item,row.text);word.setTextIsSelectable(true);
    Button remove=button(item,"削除",()->new android.app.AlertDialog.Builder(SingleActivity.this).setTitle("この単語を削除しますか？").setMessage(row.text)
     .setNegativeButton("キャンセル",null).setPositiveButton("削除",(d,w)->{dictionaryDraft.remove(row);refresh();}).show());
    remove.setContentDescription(row.text+" を削除");
   }
  } }
  DictionaryList refreshDictionary=new DictionaryList();
  button(box,"辞書に加える",()->{
   try{dictionaryDraft.add(custom.getText().toString());custom.setText("");custom.setError(null);refreshDictionary.refresh();}
   catch(IllegalArgumentException invalid){custom.setError(invalid.getMessage());custom.requestFocus();}
  });
  box.addView(dictionaryToggle);RoseUi.add(box,dictionaryList,0,4);
  dictionaryToggle.setOnClickListener(v->{dictionaryExpanded[0]=!dictionaryExpanded[0];refreshDictionary.refresh();});
  refreshDictionary.refresh();
  label(box,"辞書編集はこの画面のみ。コメントからファイル再生・外部コマンドは実行しません。");
  box=section(page,"音声ファイル",installed(this)==null?"棒読みちゃんのZIPは未取り込みです。":"棒読みちゃんのZIPは取り込み済みです。");
  archiveButtons(box);
  box=section(page,"Kick設定",null);
  CheckBox kickGift=check(box,"ギフトを読み上げる",opts.kickGift);
  CheckBox kickPoints=check(box,"チャンネルポイントを読み上げる",opts.kickPoints);
  android.app.AlertDialog window=new android.app.AlertDialog.Builder(this).setTitle("棒読みちゃん設定")
   .setView(scroll).setNegativeButton("キャンセル",null).setPositiveButton("保存",null).create();
  window.setOnShowListener(d->window.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
   int length;
   try{length=Integer.parseInt(limit.getText().toString());if(length<0)throw new NumberFormatException();}
   catch(NumberFormatException e){limit.setError("0以上の整数を入力してください（0＝制限なし）。");limit.requestFocus();return;}
   int[] nums=new int[values.length];
   for(int i=0;i<nums.length;i++){
    int low=SpeechSettings.LOW[i],high=SpeechSettings.HIGH[i];
    try{nums[i]=Integer.parseInt(values[i].getText().toString());if(nums[i]<low||nums[i]>high)throw new NumberFormatException();}
    catch(NumberFormatException e){values[i].setError(low+"〜"+high+"を入力してください。");values[i].requestFocus();return;}
    if(i>=4&&i%2==0&&nums[i]<nums[i-1]){values[i].setError("上限は下限以上を指定してください。");values[i].requestFocus();return;}
   }
   EditText[] autoFields={autoStart,autoRate,autoMax};
   int[] floors={0,1,50}, ceilings={Integer.MAX_VALUE,Integer.MAX_VALUE,300};
   int[] speedValues={opts.autoStart,opts.autoRate,opts.autoMax};
   if(auto.isChecked())for(int i=0;i<autoFields.length;i++){
    try{speedValues[i]=Integer.parseInt(autoFields[i].getText().toString());
     if(speedValues[i]<floors[i]||speedValues[i]>ceilings[i])throw new NumberFormatException();}
    catch(NumberFormatException e){autoFields[i].setError(floors[i]+"〜"+ceilings[i]+"を入力してください。");autoFields[i].requestFocus();return;}
   }
   if(!custom.getText().toString().isBlank()){custom.setError("入力中の単語は「辞書に加える」を押してください。");custom.requestFocus();return;}
   String rules=dictionaryDraft.text();
   try{WordReadings.parseCustom(rules);}
   catch(IllegalArgumentException e){custom.setError(e.getMessage());custom.requestFocus();return;}
   int mask=(voiceTag.isChecked()?SpeechRules.VOICE:0)|(speed.isChecked()?SpeechRules.SPEED:0)
           |(pitch.isChecked()?SpeechRules.PITCH:0)|(volume.isChecked()?SpeechRules.VOLUME:0);
   int voiceMask=0;for(int i=0;i<voices.length;i++)if(voices[i])voiceMask|=1<<i;
   SharedPreferences.Editor editor=SpeechSettings.prefs(this).edit().putInt("allowedVoices",voiceMask).putBoolean("viewer",viewer.isChecked()).putBoolean("operator",operator.isChecked())
    .putBoolean(SpeechSettings.BACKGROUND_AWAKE_KEY,awake.isChecked()).putBoolean(SpeechSettings.KICK_GIFT_KEY,kickGift.isChecked()).putBoolean(SpeechSettings.KICK_POINTS_KEY,kickPoints.isChecked()).putBoolean("tags",tags.isChecked()).putBoolean("dictionary",dict.isChecked()).putBoolean("contextualReading",contextual.isChecked()).putInt("defaultVoice",defaultVoice.getSelectedItemPosition()-1)
    .putInt("limit",length).putInt("mask",mask).putBoolean("reverbTag",reverb.isChecked()).putString("custom",rules)
    .putBoolean("autoSpeed",auto.isChecked()).putInt("autoStart",speedValues[0])
    .putInt("autoRate",speedValues[1]).putInt("autoMax",speedValues[2]);
   for(int i=0;i<nums.length;i++)editor.putInt(SpeechSettings.KEYS[i],nums[i]);
   editor.apply();
   window.dismiss();setStatus("棒読みちゃん設定を保存しました。");
  }));
  window.setOnDismissListener(d->{cancelPreview();previewButton=null;previewResult=null;});window.show();
 }
 private static final String TRANSFER_SCOPE="声質・速度・音程・音量・タグと上下限・エコー・自動加速・文字数上限・読むコメントの種類だけを移行します。\n\nカスタム辞書・読み変換設定・Kickの通知読み上げ設定・バックグラウンド設定、配信ID、ツイキャス/Kickの連携情報、取り込んだ棒読みちゃんZIPと8声の原本は含みません。新しいアプリで連携を設定し、作者の公式ZIPを改めて取り込んでください。";
 private void transferMenu(){
  if(busy||ReadingState.active()){setStatus("読み上げを停止してから設定を移行してください。");return;}
  android.app.AlertDialog dialog=new android.app.AlertDialog.Builder(this).setTitle("読み上げ設定の移行")
   .setMessage(TRANSFER_SCOPE)
   .setNegativeButton("閉じる",null)
   .setNeutralButton("書き出す",(d,w)->chooseTransfer(true))
   .setPositiveButton("読み込む",(d,w)->chooseTransfer(false)).create();
  dialog.show();
 }
 private void chooseTransfer(boolean export){
  if(busy||ReadingState.active())return;
  Intent intent=new Intent(export?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT)
   .addCategory(Intent.CATEGORY_OPENABLE).setType(export?"text/plain":"*/*")
   .addFlags(export?Intent.FLAG_GRANT_WRITE_URI_PERMISSION:Intent.FLAG_GRANT_READ_URI_PERMISSION)
   .putExtra(DocumentsContract.EXTRA_INITIAL_URI,DocumentsContract.buildDocumentUri("com.android.externalstorage.documents","primary:Download"));
  if(export)intent.putExtra(Intent.EXTRA_TITLE,SpeechTransfer.FILE_NAME);
  try{startActivityForResult(intent,export?TRANSFER_EXPORT:TRANSFER_IMPORT);}
  catch(ActivityNotFoundException unavailable){setStatus("ファイル選択機能を利用できません。");}
 }
 private void performTransfer(int request,android.net.Uri uri){
  if(busy||ReadingState.active()||!"content".equals(uri.getScheme())){setStatus("設定移行を開始できませんでした。読み上げを停止し、ファイルを選び直してください。");return;}
  busy=true;setStatus(request==TRANSFER_EXPORT?"読み上げ設定を書き出しています…":"読み上げ設定ファイルを確認しています…");refreshReadingButton();
  new Thread(()->{
   try{
    if(request==TRANSFER_EXPORT){
     byte[] data=SpeechTransfer.exportSettings(SpeechSettings.prefs(this));
     try(OutputStream target=getContentResolver().openOutputStream(uri,"w")){
      if(target==null)throw new IOException("Cannot open file");
      target.write(data);target.flush();
     }
     runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()&&!closed){busy=false;setStatus("読み上げ設定を書き出しました。");refreshReadingButton();}});
    }else{
     final SpeechTransfer.Snapshot data;
     try(InputStream input=getContentResolver().openInputStream(uri)){data=SpeechTransfer.decode(input);}
     runOnUiThread(()->{
      if(isFinishing()||isDestroyed()||closed)return;
      busy=false;refreshReadingButton();
      confirmTransfer(data);
     });
    }
   }catch(IOException|RuntimeException invalid){
    // Never log the URI, user contents, or exception carrying a path.
    runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()&&!closed){
     busy=false;setStatus(request==TRANSFER_EXPORT?"書き出しできませんでした。保存先を確認してください。":
        "設定ファイルを読み込めません。形式・バージョン・内容を確認してください。現在の設定は変更していません。");
     refreshReadingButton();
    }});
   }
  },"speech-settings-transfer").start();
 }
 private void confirmTransfer(SpeechTransfer.Snapshot data){
  if(busy||ReadingState.active()){setStatus("読み上げを停止してから設定を移行してください。");return;}
  String summary="声質："+SpeechSettings.CHOICES[data.num("defaultVoice")+1]+
   "\n速度："+data.num("baseSpeed")+"　音程："+data.num("baseTone")+"　音量："+data.num("baseVolume")+
   "\nタグ："+(data.flag("tags")?"有効":"無効")+"　エコータグ："+(data.flag("reverbTag")?"許可":"不許可")+
   "\n自動加速："+(data.flag("autoSpeed")?"有効":"無効")+"　文字数上限："+(data.num("limit")==0?"制限なし":data.num("limit"))+
   "\n\nこのファイルの読み上げ設定で、現在の同じ項目だけを上書きします。辞書・連携・原本など、対象外の設定は変更しません。";
  new android.app.AlertDialog.Builder(this).setTitle("読み上げ設定を適用しますか？").setMessage(summary)
   .setNegativeButton("キャンセル",(d,w)->setStatus("設定の読み込みをキャンセルしました。"))
   .setPositiveButton("適用",(d,w)->{
    if(busy||ReadingState.active()){setStatus("読み上げを停止してから設定を移行してください。");return;}
    busy=true;refreshReadingButton();
    new Thread(()->{
     boolean success=false;
     try{success=data.applyTo(SpeechSettings.prefs(this));}catch(RuntimeException ignored){}
     final boolean saved=success;
     runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()&&!closed){
      busy=false;setStatus(saved?"読み上げ設定を読み込みました。":"設定の保存を確認できませんでした。再度読み込んでください。");refreshReadingButton();
     }});
    },"speech-settings-apply").start();
   }).show();
 }
 @Override protected void onActivityResult(int request,int result,Intent data){
  super.onActivityResult(request,result,data);
  if(request==KICK_PAIR){
   refreshAuth();
   // The scanner only returns RESULT_OK after the authenticated status check and encrypted commit.
   if(result==RESULT_OK&&!KickPhonePanel.enabled(this)&&KickRelayConfig.get(this)!=null){pairCompletePending=true;showPairComplete();}
   else if(result!=RESULT_OK)screen.postDelayed(()->{if(resumed&&!ReadingState.active()&&!KickPhonePanel.enabled(this))kickPcSettings();},120);
   return;
  }
  if(request==TRANSFER_IMPORT||request==TRANSFER_EXPORT){
   if(result==RESULT_OK&&data!=null&&data.getData()!=null)performTransfer(request,data.getData());
   return;
  }
  if(request!=PICK||result!=RESULT_OK||data==null||data.getData()==null)return;
  busy=true;setStatus("ZIPと8声のデータを確認しています…");
  new Thread(()->{
   File tmp=null,stage=null;
   try{
    tmp=File.createTempFile("input-",".zip",getCacheDir());
    try(InputStream in=getContentResolver().openInputStream(data.getData()); OutputStream out=new FileOutputStream(tmp)){
     if(in==null)throw new IOException("read failed");
     byte[] b=new byte[16384];long sum=0;int n;
     while((n=in.read(b))!=-1){sum+=n;if(sum>48L*1024*1024)throw new IOException("too large");out.write(b,0,n);}
    }
    stage=new File(getFilesDir(),"incoming-"+UUID.randomUUID());
    File engine=ArchiveImport.unpack(tmp,stage);
    SingleVoice checked=new SingleVoice(engine,this);
    checked.synth(6,SingleVoice.SAMPLES[0]);
    SharedPreferences pref=getSharedPreferences(PREF,0);
    String previous=pref.getString("stage","");
    if(!pref.edit().putString("stage",stage.getName()).putString("subdir",stage.equals(engine)?"":engine.getName()).commit())
     throw new IOException("save failed");
    if(previous.matches("incoming-[0-9a-f-]{36}"))erase(new File(getFilesDir(),previous));
    Log.i("SingleBouyomi","IMPORT_READY");
    runOnUiThread(()->{busy=false;setStatus("取り込み済み。試聴できます。");});
   }catch(Exception|LinkageError e){
    if(stage!=null)erase(stage);
    Log.w("SingleBouyomi","IMPORT_REJECTED "+e.getClass().getSimpleName()+" "+e.getMessage());
    runOnUiThread(()->{busy=false;setStatus("取り込めませんでした。対応するβ21のZIPを選び直してください。");});
   }finally{if(tmp!=null)tmp.delete();}
  },"zip-import").start();
 }
 private static void erase(File f){
  File[] children=f.listFiles();if(children!=null)for(File k:children)erase(k);f.delete();
 }
}