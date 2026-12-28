package jp.nicoreader;

import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** Session-scoped, bounded CPU wake lease. No background starts or transport changes. */
final class ReadingAwakeController {
 static final long TIMEOUT_MS=180000, RENEW_MS=120000, CHECK_MS=60000;
 interface Lease {void take(long timeoutMs);boolean held();void drop();}
 private final Supplier<Lease> factory;
 private final LongSupplier elapsed;
 private Lease lock;
 private long acquiredAt;
 private int session;
 private boolean active,verified,enabled=true,failed,releaseFault;

 ReadingAwakeController(Supplier<Lease> factory,LongSupplier elapsed){
  this.factory=factory;this.elapsed=elapsed;
 }
 synchronized void begin(int generation,boolean enabled){
  if(active&&session==generation)return;
  release();
  session=generation;active=true;verified=false;failed=false;this.enabled=enabled;
 }
 synchronized void verified(int generation,boolean ready){
  if(!active||session!=generation)return;
  if(verified!=ready)failed=false;
  verified=ready;
  if(!ready){release();return;}
  ensure();
 }
 synchronized void enabled(int generation,boolean on){
  if(!active||session!=generation)return;
  if(enabled!=on)failed=false;
  enabled=on;
  if(!on){release();return;}
  ensure();
 }
 synchronized void pulse(int generation){
  if(active&&session==generation)ensure();
 }
 synchronized boolean shouldPulse(int generation){return active&&session==generation&&verified&&enabled&&!failed&&!releaseFault&&lock!=null;}
 synchronized void end(int generation){
  if(active&&session==generation)endAll();
 }
 synchronized void endAll(){
  active=false;verified=false;failed=false;release();
 }
 private void ensure(){
  if(!active||!verified||!enabled||failed||releaseFault)return;
  if(lock!=null){
   try{if(lock.held()&&elapsed.getAsLong()-acquiredAt<RENEW_MS)return;}
   catch(RuntimeException bad){release();failed=true;return;}
   // A bounded new lease, not stacked/reference-counted renewals.
   if(!release()){failed=true;return;}
  }
  try{
   lock=factory.get();
   if(lock==null)throw new IllegalStateException("No CPU lease");
   lock.take(TIMEOUT_MS);
   if(!lock.held())throw new IllegalStateException("CPU lease unavailable");
   acquiredAt=elapsed.getAsLong();
  }catch(RuntimeException unavailable){release();failed=true;}
 }
 /** A platform release failure cannot crash speech. A timed lock expires even then. */
 private boolean release(){
  Lease old=lock;lock=null;
  if(old==null)return true;
  try{if(old.held())old.drop();return true;}
  catch(RuntimeException unavailable){releaseFault=true;return false;}
 }
}
