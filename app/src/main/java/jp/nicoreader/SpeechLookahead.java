package jp.nicoreader;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
/** One cancellable speculative job. Never let its renderer overlap the ordinary renderer. */
final class SpeechLookahead<J,K,V> implements AutoCloseable {
 interface Work<V>{V prepare(BooleanSupplier cancelled)throws Exception;}
 private final Object state=new Object(), renderer=new Object();
 private final ThreadPoolExecutor executor=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(1),r->{
  Thread t=new Thread(r,"speech-lookahead");t.setDaemon(true);t.setPriority(Thread.NORM_PRIORITY-1);return t;
 });
 private final class Entry {
  final J job;final K key;volatile boolean invalid;final FutureTask<V> task;
  Entry(J j,K k,BooleanSupplier active,Work<V> work){
   job=j;key=k;task=new FutureTask<>(()->{
    synchronized(renderer){
     if(invalid||!active.getAsBoolean())return null;
     return work.prepare(()->invalid||!active.getAsBoolean()||Thread.currentThread().isInterrupted());
    }
   });
  }
 }
 private Entry entry;private boolean closed;
 boolean offer(J job,K key,BooleanSupplier active,Work<V> work){
  synchronized(state){
   if(closed||entry!=null||!active.getAsBoolean())return false;
   Entry next=new Entry(job,key,active,work);entry=next;
   try{executor.execute(next.task);return true;}
   catch(RejectedExecutionException unavailable){cancelLocked(next);return false;}
  }
 }
 // The ordinary worker must call take before touching the speech engine, even after a clear.
 // Future.cancel does not wait for a native call; the renderer barrier does. The UI never waits.
 V take(J job,K key,BooleanSupplier active)throws InterruptedException{
  Entry next;
  synchronized(state){
   next=entry;
   if(next!=null&&(next.job!=job||!next.key.equals(key)||!active.getAsBoolean())){cancelLocked(next);next=null;}
  }
  if(next==null){idle();return null;}
  V result=null;
  try{
   result=next.task.get();
  }catch(CancellationException|ExecutionException unavailable){}
  catch(InterruptedException interrupted){
   synchronized(state){cancelLocked(next);}throw interrupted;
  }finally{
   synchronized(state){if(entry==next)entry=null;}
   idle();
  }
  return !next.invalid&&active.getAsBoolean()?result:null;
 }
 private void idle(){synchronized(renderer){/* await renderer exit, including native cancellation */}}
 private void cancelLocked(Entry e){
  e.invalid=true;if(entry==e)entry=null;e.task.cancel(true);executor.remove(e.task);
 }
 // Revalidation can do bounded queue arithmetic outside our lock; cancellation never waits for rendering.
 boolean invalidateIf(java.util.function.BiPredicate<J,K> stale){
  Entry next;synchronized(state){next=entry;}
  if(next==null||!stale.test(next.job,next.key))return false;
  synchronized(state){if(entry!=next)return false;cancelLocked(next);return true;}
 }
 void cancel(){synchronized(state){if(entry!=null)cancelLocked(entry);}}
 @Override public void close(){synchronized(state){closed=true;if(entry!=null)cancelLocked(entry);executor.shutdownNow();}}
}
