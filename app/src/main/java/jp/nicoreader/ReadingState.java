package jp.nicoreader;

final class ReadingState {
 static final class Snapshot {
  final String target,phase,program,detail;
  final long received,played;
  Snapshot(String t,String p,String id,String d,long r,long s){target=t;phase=p;program=id;detail=d;received=r;played=s;}
 }
 private static String api="", current="";
 private static ProgramInfo info;
 private static int pending;
 static synchronized String current(){return current;}
 static synchronized int pending(){return pending;}
 static synchronized ProgramInfo info(){return info;}
 static synchronized void info(ProgramInfo v){if(v.id.equals(value.program))info=v;}
 static synchronized void kickInfo(ProgramInfo v){if(active&&value.target.startsWith("Kick "))info=v;}
 static synchronized void speaking(String text){current=text;}
 static synchronized void pending(int n){pending=n;}
 static synchronized void cleared(String note){current="";pending=0;outcome(false,note); }
 private static boolean active;
 static synchronized boolean active(){return active;}
 static synchronized void stop(String phase){active=false;current="";pending=0;phase(phase);}
 static synchronized String api(){return api;}
 static synchronized void api(String value){api=value;}
 private static Snapshot value=new Snapshot("","停止中","","",0,0);
 static synchronized Snapshot get(){return value;}
 static synchronized void start(String target){active=true;api="";current="";pending=0;info=null;value=new Snapshot(target,"接続を開始しています","","",0,0);}
 static synchronized void phase(String phase){value=new Snapshot(value.target,phase,value.program,value.detail,value.received,value.played);}
 static synchronized void program(String program){if(!program.equals(value.program))info=null;value=new Snapshot(value.target,value.phase,program,value.detail,value.received,value.played);}
 static synchronized void incoming(){value=new Snapshot(value.target,value.phase,value.program,value.detail,value.received+1,value.played);}
 static synchronized void outcome(boolean played,String detail){value=new Snapshot(value.target,value.phase,value.program,detail,value.received,value.played+(played?1:0));}
}
