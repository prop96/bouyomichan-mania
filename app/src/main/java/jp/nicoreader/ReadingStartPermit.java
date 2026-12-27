package jp.nicoreader;

/** Process-local, single-use authorization. Never saved to Intent history/preferences. */
final class ReadingStartPermit {
 static final String ACTION="jp.nicoreader.bouyomisingle.EXPLICIT_START";
 static final String EXTRA="explicit_start_permit";
 static final long TTL_MS=10000;
 private static String nonce="",key="";
 private static long until;
 static synchronized String issue(String target,long now){
  if(target==null||target.isEmpty())throw new IllegalArgumentException();
  nonce=java.util.UUID.randomUUID().toString();key=target;until=now+TTL_MS;return nonce;
 }
 static synchronized boolean consume(String proposed,String target,long now){
  boolean allowed=!nonce.isEmpty()&&nonce.equals(proposed)&&key.equals(target)&&now<=until;
  // A mismatched or expired intent must not cancel another legitimate outstanding launch.
  if(allowed||now>until)revoke();
  return allowed;
 }
 static synchronized boolean pending(long now){if(now>until)revoke();return !nonce.isEmpty();}
 static synchronized void revoke(){nonce="";key="";until=0;}
 static String key(String site,String target,String program){return site+"|"+target+"|"+(program==null?"":program);}
}
