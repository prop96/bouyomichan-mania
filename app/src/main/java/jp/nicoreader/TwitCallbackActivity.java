package jp.nicoreader;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

public final class TwitCallbackActivity extends Activity {
 @Override public void onCreate(Bundle state){
  super.onCreate(state);
  Intent in=getIntent();
  boolean good=Intent.ACTION_VIEW.equals(in.getAction())&&TwitAuth.finish(this,in.getData())==TwitAuth.Result.OK;
  setIntent(new Intent());
  Toast.makeText(this,good?"ツイキャスの連携情報を保存しました。":"ツイキャスの連携を確認できませんでした。",Toast.LENGTH_LONG).show();
  if(good)startActivity(new Intent(this,SingleActivity.class)
    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP));
  finish();
 }
}
