package jp.nicoreader;
import android.content.*;
import android.security.keystore.*;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import okhttp3.HttpUrl;

final class KickRelayConfig {
 private static final String PREF="kick-relay-v1",ALIAS="kick-relay-token-v1";
 final HttpUrl origin;final String token;
 private KickRelayConfig(HttpUrl origin,String token){this.origin=origin;this.token=token;}
 private static SharedPreferences prefs(Context c){return c.getSharedPreferences(PREF,Context.MODE_PRIVATE);}
 static HttpUrl parseOrigin(String s){
  HttpUrl u=HttpUrl.parse(s.strip());
  if(u==null||!u.username().isEmpty()||!u.password().isEmpty()||u.query()!=null||u.fragment()!=null||!u.encodedPath().equals("/"))return null;
  boolean local=BuildConfig.LOCAL_FIXTURE&&u.scheme().equals("http")&&u.host().equals("127.0.0.1")&&u.port()==18755;
  return u.isHttps()||local?u:null;
 }
 static boolean validToken(String s){return s!=null&&s.matches("[A-Za-z0-9._~-]{16,256}");}
 private static SecretKey key(boolean create)throws Exception{
  KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
  Key k=ks.getKey(ALIAS,null);if(k instanceof SecretKey)return (SecretKey)k;
  if(!create)throw new GeneralSecurityException("missing key");
  KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
  gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
   .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());
  return gen.generateKey();
 }
 static synchronized void save(Context c,String address,String token)throws Exception{
  HttpUrl origin=parseOrigin(address);
  if(origin==null||!validToken(token))throw new IllegalArgumentException("invalid relay settings");
  String normalized=origin.toString();
  Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.ENCRYPT_MODE,key(true));
  cipher.updateAAD(normalized.getBytes(StandardCharsets.UTF_8));
  byte[] data=cipher.doFinal(token.getBytes(StandardCharsets.US_ASCII));
  // Old session ownership cannot follow a different URL or different token.
  KickRelayConfig previous=get(c);
  SharedPreferences.Editor editor=prefs(c).edit().putString("origin",normalized).putString("iv",Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP))
    .putString("cipher",Base64.encodeToString(data,Base64.NO_WRAP));
  if(previous==null||!previous.origin.equals(origin)||!previous.token.equals(token))editor.remove("owned_session");
  if(!editor.commit())throw new IllegalStateException("could not save relay settings");
 }
 static String address(Context c){return prefs(c).getString("origin","");}
 static synchronized KickRelayConfig get(Context c){
  try{
   HttpUrl origin=parseOrigin(address(c));if(origin==null)return null;
   Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,Base64.decode(prefs(c).getString("iv",""),Base64.NO_WRAP)));
   cipher.updateAAD(origin.toString().getBytes(StandardCharsets.UTF_8));
   String token=new String(cipher.doFinal(Base64.decode(prefs(c).getString("cipher",""),Base64.NO_WRAP)),StandardCharsets.US_ASCII);
   return validToken(token)?new KickRelayConfig(origin,token):null;
  }catch(Exception e){return null;}
 }
 // A nonce identifies only our own session, not an authorization secret. All
 // access is scoped to the still-current locally stored encrypted token and origin.
 private static boolean same(Context c,KickRelayConfig expected){
  KickRelayConfig saved=get(c);
  return saved!=null&&saved.origin.equals(expected.origin)&&saved.token.equals(expected.token);
 }
 private static boolean validSession(String nonce){return nonce!=null&&nonce.matches("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}");}
 static synchronized String previousSession(Context c,KickRelayConfig expected)throws GeneralSecurityException{
  if(!same(c,expected))throw new GeneralSecurityException("relay settings changed");
  String session=prefs(c).getString("owned_session",null);
  return validSession(session)?session:null;
 }
 static synchronized boolean rememberSession(Context c,KickRelayConfig expected,String nonce){
  return validSession(nonce)&&same(c,expected)&&prefs(c).edit().putString("owned_session",nonce).commit();
 }
 static synchronized boolean forgetSession(Context c,KickRelayConfig expected,String nonce){
  // Compare nonce too: a delayed Stop acknowledgment must not forget a newer Start.
  return same(c,expected)&&validSession(nonce)&&nonce.equals(prefs(c).getString("owned_session",null))&&prefs(c).edit().remove("owned_session").commit();
 }
 static synchronized void clear(Context c){prefs(c).edit().clear().commit();}
}

