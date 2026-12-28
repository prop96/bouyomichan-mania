package jp.nicoreader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.PersistableBundle;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** User-controlled smartphone relay setup and state display. */
final class KickPhonePanel {
 private static final String PREF="kick-phone-mode-v1";
 private static final String DEVELOPER_URL="https://kick.com/?settings=developer";
 private final Activity activity;
 private final LinearLayout box,actions;
 private final TextView summary,delivery;
 private String last="";

 KickPhonePanel(Activity a,LinearLayout parent){
  activity=a;
  box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);
  box.setPadding(0,dp(a,4),0,dp(a,4));parent.addView(box);
  summary=text(a,"スマホ中継",15);summary.setPadding(0,dp(a,4),0,dp(a,5));
  box.addView(summary);
  delivery=text(a,"",14);delivery.setVisibility(View.GONE);box.addView(delivery);
  actions=new LinearLayout(a);actions.setOrientation(LinearLayout.VERTICAL);box.addView(actions);
 }

 static boolean enabled(Context c){return c.getSharedPreferences(PREF,0).getBoolean("phone",false);}
 static void mode(Context c,boolean phone){c.getSharedPreferences(PREF,0).edit().putBoolean("phone",phone).commit();}
 static boolean configured(Context c){return KickPhoneCredentials.get(c)!=null;}

 private static int dp(Context c,int n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
 private static TextView text(Activity a,String content,int sp){
  return RoseUi.text(a,content,sp,false);
 }
 private static Button addButton(Activity a,LinearLayout parent,String label,Runnable task){
  return addButton(a,parent,label,false,task);
 }
 private static Button addButton(Activity a,LinearLayout parent,String label,boolean primary,Runnable task){
  Button b=new Button(a);b.setText(label);RoseUi.button(b,primary);
  b.setFilterTouchesWhenObscured(true);b.setOnClickListener(v->task.run());RoseUi.add(parent,b,5,3);
  return b;
 }
 private static LinearLayout column(Activity a){
  LinearLayout v=new LinearLayout(a);v.setOrientation(LinearLayout.VERTICAL);
  v.setPadding(dp(a,14),dp(a,12),dp(a,14),dp(a,12));return v;
 }
 private static ScrollView scroll(Activity a,View content){
  ScrollView s=new ScrollView(a);s.setFillViewport(false);s.addView(content);return s;
 }
 private static void toast(Activity a,String msg){Toast.makeText(a,msg,Toast.LENGTH_SHORT).show();}
 private static void openDeveloper(Activity a){
  try{
   a.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(DEVELOPER_URL)).addCategory(Intent.CATEGORY_BROWSABLE));
  }catch(ActivityNotFoundException ex){toast(a,"ブラウザーが見つかりません");}
 }
 static void setupHelp(Activity a){
  LinearLayout form=column(a);form.setBackgroundColor(RoseUi.PAGE);
  LinearLayout intro=RoseUi.card(form,14);
  helpStep(a,intro,"はじめに","Kickにログインし、開発者設定を開いてください。スマホでも直接開けます。表示されない場合はChromeの︙→PC版サイトをオン。二段階認証が未設定の場合は、ログインとセキュリティから有効化し、Google Authenticatorなどの認証アプリにQRコード／セットアップキーを登録、6桁コードを入力します。PC中継とは別のスマホ専用アプリを作成してください。");
  addButton(a,intro,"Kick開発者設定を開く",true,()->openDeveloper(a));
  guideStep(a,form,"1. 新規作成","Kickアプリの「＋新規作成」を押します。","01-create.webp","新規作成ボタンを赤枠で表示");
  guideStep(a,form,"2. アプリ情報を入力","アプリケーション名は Bouyomichan（空白なし）と入力します。説明は任意です（例：棒読みちゃんによる読み上げをします。）。リダイレクトURLは https://docs.kick.com/。WebhookはまだOFFのままで構いません。","02-details.webp","アプリ名、説明、リダイレクトURLの3欄を赤枠で表示");
  guideStep(a,form,"3. 権限を選択","追加するのは「チャンネル情報を表示する」と「イベントに登録する」の2つだけ。ストリームキーやチャット書き込みなどは不要です。","03-permissions.webp","チャンネル情報を表示する、イベントに登録するの2項目を赤枠で表示");
  guideStep(a,form,"4. アプリを作成","画面を下へスクロールし、利用規約を確認して「アプリ作成」を押します。","04-submit.webp","アプリ作成ボタンを赤枠で表示");
  guideStep(a,form,"5. 作成したアプリを開く","一覧で、作成したアプリの「表示する」を押します。","05-view.webp","表示するボタンを赤枠で表示");
  guideStep(a,form,"6. ID・Secretをコピー","2つのコピーアイコンを使い、こちらのスマホ中継の連携設定へそれぞれ貼り付けて暗号化保存します。画像の値は伏せています。Secretを第三者に送らないでください。","06-credentials.webp","クライアントIDとシークレットのコピーアイコン、編集ボタンを赤枠で表示");
  LinearLayout relay=RoseUi.card(form,14);
  helpStep(a,relay,"7. 公開中継を開始","配信者IDを入力して「読み上げ開始」を押し、配信確認後の「公開中継を開始」を押します。公開には同意が必要です。一時的なHTTPS URLが発行されます。DNSの反映を最大15分待つことがあります。");
  guideStep(a,form,"8. Webhookを保存","発行されたWebhook URLをコピー。Kick開発者設定で先ほどのアプリを「表示する」→「編集」。WebhookをONにしてコピーしたURLを貼ります（画像の https://webhookurl.com は入力例です。そのまま使わないでください）。","07-webhook.webp","Webhook有効化スイッチとURL欄を赤枠で表示");
  LinearLayout end=RoseUi.card(form,14);
  helpStep(a,end,"9. 保存して戻る","Kickの画面を下へスクロールして保存。「棒読みちゃんマニア」に戻り、「webhook を保存したらここを押す」を押して購読登録を確認します。公開URLの取得・購読登録と実際の新着コメント受信は別です。配送遅延の場合は少し待ってください。");
  helpStep(a,end,"停止・次回の再開","ホーム画面に戻る・他アプリを使う・画面ロックだけなら、同じ中継が続く限りURLの変更は不要です。停止・配信終了・アプリを終了すると中継も終了し、次回は新しいURLを保存します。一時的な通信断は同じ配信を確認するまで読み上げを保留します。公開URLが終了して新しく発行し直した場合だけWebhookを更新します。WebhookをOFFにすると開発者アプリの全購読が解除されるため、通常はこのアプリの停止を使ってください。Quick Tunnelは無料の開発・試験用です。");
  AlertDialog guide=new AlertDialog.Builder(a).setTitle("スマホ中継の設定手順").setView(scroll(a,form)).setPositiveButton("閉じる",null).create();
  guide.show();
 }
 private static void guideStep(Activity a,LinearLayout form,String title,String content,String asset,String description){
  LinearLayout card=RoseUi.card(form,12);helpStep(a,card,title,content);
  try(java.io.InputStream in=a.getAssets().open("kick-guide/"+asset)){
   Bitmap bitmap=BitmapFactory.decodeStream(in);
   if(bitmap!=null){ImageView image=new ImageView(a);image.setImageBitmap(bitmap);image.setAdjustViewBounds(true);image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setContentDescription(description);RoseUi.add(card,image,5,3);}
  }catch(java.io.IOException ignored){}
 }
 private static void helpStep(Activity a,LinearLayout form,String title,String content){
  TextView head=RoseUi.text(a,title,17,true);head.setTextColor(RoseUi.FOCUS);RoseUi.add(form,head,4,5);
  TextView body=RoseUi.text(a,content,14,false);body.setTextIsSelectable(true);RoseUi.add(form,body,0,5);
 }

 static void credentialDialog(Activity a,Runnable changed){
  if(ReadingState.active()){toast(a,"読み上げを停止してから連携設定を変更してください");return;}
  KickPhoneCredentials saved=KickPhoneCredentials.get(a);
  // Retain only the displayed identifier in the dialog callback, never the decrypted secret.
  final String savedId=saved==null?null:saved.id;
  saved=null;
  LinearLayout form=column(a);
  form.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
  TextView intro=text(a,"スマホ専用のKick開発者アプリのClient IDとClient Secretを入力してください。PC中継とは別に設定し、秘密情報は端末内に暗号化保存します。",14);form.addView(intro);
  addButton(a,form,"設定手順を見る",()->setupHelp(a));
  addButton(a,form,"Kick開発者設定を開く",()->openDeveloper(a));
  form.addView(text(a,"Client ID",14));
  EditText id=new EditText(a);id.setSingleLine(true);id.setHint("Client ID");
  id.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
  id.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_ACTION_NEXT);
  RoseUi.field(id);id.setSaveEnabled(false);id.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
  if(savedId!=null)id.setText(savedId);form.addView(id);
  form.addView(text(a,"Client Secret",14));
  EditText secret=new EditText(a);secret.setSingleLine(true);
  secret.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
  secret.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_ACTION_DONE);
  RoseUi.field(secret);secret.setSaveEnabled(false);secret.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
  secret.setHint(savedId==null?"Client Secret":"保存済み（変更する場合のみ入力）");form.addView(secret);
  form.addView(text(a,savedId==null?"連携情報：未保存":"連携情報：端末内に暗号化保存済み",14));

  AlertDialog dialog=new AlertDialog.Builder(a).setTitle("スマホ中継の連携設定").setView(scroll(a,form))
   .setNegativeButton("キャンセル",null)
   .setNeutralButton("削除",null).setPositiveButton("暗号化して保存",null).create();
  if(dialog.getWindow()!=null)dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
  dialog.setOnDismissListener(d->{id.setText("");secret.setText("");});
  dialog.setOnShowListener(d->{
   if(dialog.getWindow()!=null)dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
   Button delete=dialog.getButton(AlertDialog.BUTTON_NEUTRAL);delete.setFilterTouchesWhenObscured(true);
   delete.setEnabled(savedId!=null);
   delete.setOnClickListener(v->{
    if(ReadingState.active()){toast(a,"読み上げを停止してから設定を削除してください");return;}
    new AlertDialog.Builder(a).setTitle("本当に削除しますか？")
     .setMessage("スマホ中継の端末内設定のみ削除します。Kick側の購読やPC中継は変更しません。")
     .setNegativeButton("キャンセル",null).setPositiveButton("削除",(x,w)->{
      if(ReadingState.active()){toast(a,"読み上げを停止してから設定を削除してください");return;}
      try{KickPhoneCredentials.clear(a);dialog.dismiss();if(changed!=null)changed.run();}
      catch(Exception ex){toast(a,"設定を削除できませんでした");}
     }).show();
   });
   Button save=dialog.getButton(AlertDialog.BUTTON_POSITIVE);save.setFilterTouchesWhenObscured(true);
   save.setOnClickListener(v->{
    if(ReadingState.active()){toast(a,"読み上げを停止してから設定を保存してください");return;}
    String i=id.getText().toString().strip(),s=secret.getText().toString().strip();
    if(s.isEmpty()&&savedId!=null&&savedId.equals(i)){
     // Do not re-encrypt or erase the unchanged saved secret.
     if(KickPhoneCredentials.get(a)==null){secret.setError("保存情報を読み込めません。再入力してください");return;}
     dialog.dismiss();if(changed!=null)changed.run();return;
    }
    if(s.isEmpty()){secret.setError("Client Secretを入力してください（IDを変更した場合は必須）");return;}
    if(!KickPhoneCredentials.valid(i,s)){secret.setError("Client IDとClient Secretを確認してください");return;}
    try{KickPhoneCredentials.save(a,i,s);dialog.dismiss();if(changed!=null)changed.run();}
    catch(Exception ex){secret.setError("端末内に安全に保存できませんでした");}
   });
  });
  dialog.show();
 }

 private void button(String title,Runnable action){addButton(activity,actions,title,false,action);}
 private void primary(String title,Runnable action){addButton(activity,actions,title,true,action);}
 private void instruction(String msg){RoseUi.add(actions,RoseUi.text(activity,msg,14,false),6,1);}
 private boolean current(String nonce){
  return ReadingState.active()&&ReadingState.get().target.startsWith("Kick ")&&nonce!=null&&!nonce.isEmpty()&&nonce.equals(KickPhoneSession.state().id);
 }
 private void action(String suffix,String nonce){
  if(!current(nonce))return;
  activity.startService(new Intent(activity,SingleService.class).setAction("PHONE_"+suffix).putExtra("phone_session",nonce));
 }
 private void confirm(String title,String msg,String label,Runnable work){
  AlertDialog d=new AlertDialog.Builder(activity).setTitle(title).setMessage(msg)
   .setNegativeButton("キャンセル",null).setPositiveButton(label,(x,w)->work.run()).create();
  d.setOnShowListener(v->d.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true));d.show();
 }
 private void publicStart(String nonce){
  if(!current(nonce))return;
  confirm("公開中継を開始しますか？","Cloudflare Quick Tunnelで一時的なHTTPSのコメント受信専用Webhookを公開します。無料の開発・試験用で、連続稼働や即時配送の保証はありません。DNS登録が遅い場合は同じURLで最大15分待機します（起動確認は最大約1分）。いつでも停止できます。端末のDNS設定は変更しません。","公開中継を開始",()->action("TUNNEL",nonce));
 }
 private void copyUrl(String nonce,String url){
  if(!current(nonce)||url==null||url.isEmpty()||!url.equals(KickPhoneSession.state().url))return;
  ClipboardManager cm=(ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE);
  if(cm==null){toast(activity,"URLをコピーできませんでした");return;}
  ClipData clip=ClipData.newPlainText("Webhook URL",url);
  PersistableBundle extras=new PersistableBundle();extras.putBoolean("android.content.extra.IS_SENSITIVE",true);
  clip.getDescription().setExtras(extras);cm.setPrimaryClip(clip);
  toast(activity,"Webhook URLをコピーしました");
 }
 void refresh(boolean visible){
  box.setVisibility(visible?View.VISIBLE:View.GONE);
  if(!visible){last="";return;}
  KickPhoneSession.State s=KickPhoneSession.state();
  boolean active=ReadingState.active()&&ReadingState.get().target.startsWith("Kick ");
  String indicator=active&&s.phase==KickPhoneSession.Phase.READY?KickPhoneSession.chatIndicator():"";
  if(indicator==null)indicator="";
  if(!indicator.contentEquals(delivery.getText()))delivery.setText(indicator);
  delivery.setVisibility(indicator.isEmpty()?View.GONE:View.VISIBLE);
  String next=active?s.id+"|"+s.phase+"|"+s.message+"|"+s.url:"idle";
  if(last.equals(next))return;
  last=next;actions.removeAllViews();
  if(!active){summary.setText("");summary.setVisibility(View.GONE);return;}
  // The parent status badge already displays the session message. Keep action immediately under it.
  boolean showUrl=s.phase==KickPhoneSession.Phase.WEBHOOK&&!s.url.isEmpty();
  summary.setText(showUrl?s.url:"");summary.setVisibility(showUrl?View.VISIBLE:View.GONE);
  switch(s.phase){
   case VERIFIED:case EXPIRED:
    primary("公開中継を開始",()->publicStart(s.id));break;
   case WEBHOOK:
    instruction("1. 今回発行したURLをコピーしてください。");
    primary("Webhook URLをコピー",()->copyUrl(s.id,s.url));
    instruction("2. Kick開発者設定で先ほどのアプリを編集し、WebhookをON → URLを貼り付け → 画面下で保存。");
    button("Kick開発者設定を開く",()->openDeveloper(activity));
    instruction("3. Kickで保存後、このアプリに戻って押してください。");
    primary("webhook を保存したらここを押す",()->action("WEBHOOK",s.id));break;
   case CONFIRM:
    primary("購読登録を確認",()->confirm("コメント購読の登録",
     ReadingState.get().target+" のコメント受信用イベント（chat.message.sent v1）"+(KickPhoneSession.wantsGift()?"とギフト受信用イベント（kicks.gifted v1）":"")+(KickPhoneSession.wantsPoints()?"とチャンネルポイント受信用イベント（channel.reward.redemption.updated v1）":"")+"を登録します。Kick開発者設定で今回のWebhook URLを保存し、有効になっていることを確認してください。登録してよいですか？",
     "登録する",()->action("SUBSCRIBE",s.id)));
    if(KickPhoneSession.wantsGift()||KickPhoneSession.wantsPoints())button("通常コメントのみ登録・開始",()->confirm("通常コメントのみ登録", "ギフト・チャンネルポイント購読は登録せず、コメントのみ読み上げます。", "登録する",()->action("SUBSCRIBE_CHAT_ONLY",s.id)));break;
   case READY:
    button("購読状態を再確認",()->action("CHECK_SUBSCRIPTION",s.id));break;
   default:
    break;
  }
 }
}
