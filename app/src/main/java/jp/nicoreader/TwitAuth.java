package jp.nicoreader;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

final class TwitAuth {
 static final String SCHEME="jp.nicoreader.bouyomisingle";
 private static final String CLIENT_ID="cchokusen.b9f54b04fc22aca16fd9555bb8034180164bda56555d27a59a96f3727f0397e3";
 private static final String ALIAS="twitcasting-read-token-v1";
 private static final long FLOW_TIMEOUT=300000;
 private static final SecureRandom RANDOM=new SecureRandom();
 private static SharedPreferences prefs(Context c){return c.getSharedPreferences("twit-auth",Context.MODE_PRIVATE);}
 private static String b64(byte[] b){return Base64.encodeToString(b,Base64.NO_WRAP|Base64.URL_SAFE|Base64.NO_PADDING);}
 static final class Pending {
  final String state;
  final Uri url;
  Pending(String s){
   state=s;
   url=Uri.parse(TwitComments.API+"/oauth2/authorize").buildUpon()
    .appendQueryParameter("client_id",CLIENT_ID).appendQueryParameter("response_type","token")
    .appendQueryParameter("state",s).build();
  }
 }
 static Pending prepare(Context c){
  byte[] nonce=new byte[32];RANDOM.nextBytes(nonce);
  Pending p=new Pending(b64(nonce));
  if(!prefs(c).edit().putString("state",p.state).putLong("pendingUntil",System.currentTimeMillis()+FLOW_TIMEOUT).commit())
    throw new IllegalStateException("Could not save authorization state");
  return p;
 }
 static void browser(Activity a){
  Pending p=prepare(a);
  a.startActivity(new Intent(Intent.ACTION_VIEW,p.url).addCategory(Intent.CATEGORY_BROWSABLE));
 }
 enum Result { OK,INVALID }
 static Result finish(Context c,Uri uri){
  if(uri==null||!SCHEME.equals(uri.getScheme())||!"oauth".equals(uri.getEncodedAuthority())
       ||!"/twitcasting".equals(uri.getEncodedPath())||uri.getEncodedQuery()!=null) return Result.INVALID;
  String frag=uri.getEncodedFragment();
  if(frag==null||frag.length()>8192)return Result.INVALID;
  String state=prefs(c).getString("state","");
  if(state.isEmpty()||prefs(c).getLong("pendingUntil",0)<System.currentTimeMillis())return Result.INVALID;
  Map<String,String> params=new HashMap<>();
  for(String part:frag.split("&",-1)){
   int eq=part.indexOf('=');
   if(eq<1)return Result.INVALID;
   if(params.put(Uri.decode(part.substring(0,eq)),Uri.decode(part.substring(eq+1)))!=null)return Result.INVALID;
  }
  if(!MessageDigest.isEqual(state.getBytes(StandardCharsets.US_ASCII),params.getOrDefault("state","").getBytes(StandardCharsets.UTF_8)))
   return Result.INVALID;
  String token=params.getOrDefault("access_token","");
  if(!params.getOrDefault("token_type","").equalsIgnoreCase("bearer")||!token.matches("[A-Za-z0-9._~+/-]{16,4096}={0,2}"))return Result.INVALID;
  try{
   long seconds=Long.parseLong(params.getOrDefault("expires_in","0"));
   if(seconds<=0||seconds>31536000)return Result.INVALID;
   if(!prefs(c).edit().remove("state").remove("pendingUntil").commit())return Result.INVALID;
   store(c,token,System.currentTimeMillis()+seconds*1000L);
   return Result.OK;
  }catch(Exception e){return Result.INVALID;}
 }
 private static SecretKey key(boolean create) throws Exception{
  KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
  Key current=store.getKey(ALIAS,null);
  if(current instanceof SecretKey)return (SecretKey)current;
  if(!create)throw new GeneralSecurityException("Missing token key");
  KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
  generator.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
   .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
   .setKeySize(256).build());
  return generator.generateKey();
 }
 private static void store(Context c,String value,long until)throws Exception{
  Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key(true));
  byte[] encrypted=cipher.doFinal(value.getBytes(StandardCharsets.US_ASCII));
  if(!prefs(c).edit().putString("iv",b64(cipher.getIV())).putString("box",b64(encrypted)).putLong("until",until).commit())
   throw new IllegalStateException("Could not save access token");
 }
 static String token(Context c){
  if(prefs(c).getLong("until",0)<=System.currentTimeMillis())return null;
  try{
   Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
   int flags=Base64.URL_SAFE|Base64.NO_WRAP|Base64.NO_PADDING;
   byte[] iv=Base64.decode(prefs(c).getString("iv",""),flags);
   cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,iv));
   return new String(cipher.doFinal(Base64.decode(prefs(c).getString("box",""),flags)),StandardCharsets.US_ASCII);
  }catch(Exception e){return null;}
 }
 static void clear(Context c){prefs(c).edit().clear().commit();}
}
