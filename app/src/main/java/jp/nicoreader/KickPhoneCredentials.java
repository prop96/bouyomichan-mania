package jp.nicoreader;
import android.content.*;
import android.security.keystore.*;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONObject;

/** Separate, non-exportable AndroidKeyStore credential store, no backups. */
final class KickPhoneCredentials {
 private static final String PREF="kick-phone-credentials-v1", ALIAS="kick-phone-aes-v1";
 private static final byte[] AAD="KickPhone.credentials.v1".getBytes(StandardCharsets.US_ASCII);
 final String id,secret;
 private KickPhoneCredentials(String id,String secret){this.id=id;this.secret=secret;}
 static boolean valid(String id,String secret){return id!=null&&id.matches("[A-Za-z0-9._~-]{1,512}")&&secret!=null&&secret.matches("[A-Za-z0-9._~+/=-]{1,1024}");}
 private static SharedPreferences p(Context c){return c.getSharedPreferences(PREF,0);}
 private static SecretKey key(boolean create)throws Exception{
  KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
  Key k=ks.getKey(ALIAS,null);if(k instanceof SecretKey)return (SecretKey)k;
  if(!create)throw new GeneralSecurityException("missing key");
  KeyGenerator g=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
  g.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
   .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
   .setRandomizedEncryptionRequired(true).setKeySize(256).build());
  return g.generateKey();
 }
 static void save(Context c,String id,String secret)throws Exception{
  if(!valid(id,secret))throw new IllegalArgumentException("invalid credentials");
  Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key(true));cipher.updateAAD(AAD);
  byte[] raw=new JSONObject().put("id",id).put("secret",secret).toString().getBytes(StandardCharsets.UTF_8);
  byte[] encrypted;
  try{encrypted=cipher.doFinal(raw);}finally{java.util.Arrays.fill(raw,(byte)0);}
  if(!p(c).edit().putString("iv",Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP))
   .putString("cipher",Base64.encodeToString(encrypted,Base64.NO_WRAP)).commit())throw new GeneralSecurityException("save failed");
 }
 static KickPhoneCredentials get(Context c){
  try{
   Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,Base64.decode(p(c).getString("iv",""),Base64.NO_WRAP)));cipher.updateAAD(AAD);
   byte[] raw=cipher.doFinal(Base64.decode(p(c).getString("cipher",""),Base64.NO_WRAP));
   try{JSONObject v=new JSONObject(new String(raw,StandardCharsets.UTF_8));String id=v.getString("id"),secret=v.getString("secret");return valid(id,secret)?new KickPhoneCredentials(id,secret):null;}finally{java.util.Arrays.fill(raw,(byte)0);}
  }catch(Exception ignored){return null;}
 }
 static void clear(Context c)throws Exception{
  if(!p(c).edit().clear().commit())throw new GeneralSecurityException("clear failed");
  KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);if(ks.containsAlias(ALIAS))ks.deleteEntry(ALIAS);
 }
}