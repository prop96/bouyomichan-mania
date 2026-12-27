package jp.nicoreader;

import java.util.Locale;

/** Process-local binding to the exact live session the user confirmed. */
final class KickStreamGuard {
 static final long MAX_AGE_MS=30000;
 enum State {LEGACY,LIVE,OFFLINE,UNKNOWN}
 enum Decision {READ,WAIT,STOP}
 static final class Snapshot {
  final State state;final String id;
  Snapshot(State state,String id){this.state=state;this.id=id;}
 }
 static boolean validId(String id){return id!=null&&id.matches("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");}
 static Snapshot snapshot(boolean versionPresent,int version,String state,String id,long age){
  if(!versionPresent)return new Snapshot(State.LEGACY,"");
  if(version!=1||age<0||age>MAX_AGE_MS)return new Snapshot(State.UNKNOWN,"");
  if("live".equals(state)&&validId(id))return new Snapshot(State.LIVE,id.toLowerCase(Locale.ROOT));
  if("offline".equals(state))return new Snapshot(State.OFFLINE,"");
  return new Snapshot(State.UNKNOWN,"");
 }
 private final String expected;
 KickStreamGuard(String expected){if(expected==null||!expected.isEmpty()&&!validId(expected))throw new IllegalArgumentException();this.expected=expected.toLowerCase(Locale.ROOT);}
 boolean legacy(){return expected.isEmpty();}
 boolean rowMatches(String id){return legacy()||expected.equalsIgnoreCase(id);}
 Decision check(Snapshot s){
  if(legacy())return s.state==State.LEGACY?Decision.READ:Decision.STOP;
  if(s.state==State.UNKNOWN||s.state==State.LEGACY)return Decision.WAIT;
  if(s.state==State.OFFLINE)return Decision.STOP;
  return expected.equals(s.id)?Decision.READ:Decision.STOP;
 }
}
