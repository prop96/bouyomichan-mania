package jp.nicoreader;

import java.util.function.*;
/** Monotonic retry policy; pure Java to exercise propagation delays without public networking. */
final class KickPhonePublicProbe {
 enum Kind { OK_HEADER,OK_BODY, HTTP,ORIGIN_MISMATCH,DNS,TLS,TIMEOUT,CONNECT,IO,REDIRECT,CANCELLED }
 static final class Result {
  final Kind kind;final int status;
  Result(Kind k,int s){kind=k;status=s>=100&&s<=599?s:0;}
  boolean ok(){return kind==Kind.OK_HEADER||kind==Kind.OK_BODY;}
  boolean terminal(){return ok()||kind==Kind.TLS||kind==Kind.REDIRECT||kind==Kind.CANCELLED||kind==Kind.HTTP&&(status==401||status==403||status==429);}
  String code(){return kind.name()+(status>0?"_"+status:"");}
 }
 static final class Observation {
  final int attempt;final long elapsed;final Result result;
  Observation(int n,long e,Result r){attempt=n;elapsed=e;result=r;}
 }
 interface Transport{Result attempt(int timeoutMs);}
 interface Sleeper{void sleep(long milliseconds)throws InterruptedException;}
 static Result run(long budgetMs,LongSupplier clock,Sleeper sleeper,BooleanSupplier active,Transport transport,Consumer<Observation> observed)throws InterruptedException{
  long started=clock.getAsLong(),deadline=started+budgetMs;int attempts=0;Result last=new Result(Kind.CANCELLED,0);
  while(active.getAsBoolean()&&clock.getAsLong()<deadline&&attempts<30){
   long left=deadline-clock.getAsLong();int timeout=(int)Math.min(5000,Math.max(1,left/2));
   last=transport.attempt(timeout);attempts++;
   observed.accept(new Observation(attempts,Math.max(0,clock.getAsLong()-started),last));
   if(last.terminal())return last;
   long remaining=deadline-clock.getAsLong();if(remaining<=0)break;
   long backoff=Math.min(5000,1500L+attempts*700L);sleeper.sleep(Math.min(backoff,remaining));
  }
  return active.getAsBoolean()?last:new Result(Kind.CANCELLED,0);
 }
}