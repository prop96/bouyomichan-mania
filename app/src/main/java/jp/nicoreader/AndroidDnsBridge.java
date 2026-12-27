package jp.nicoreader;

import android.net.DnsResolver;
import android.os.CancellationSignal;
import android.content.Context;
import android.util.Log;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/** Android resolver bridge: Go's net.Resolver -> loopback -> Android system resolver. */
final class AndroidDnsBridge implements AutoCloseable {
 private static final int MAX=4096;
 private final ServerSocket tcp;
 private final DatagramSocket udp;
 private final Set<Socket> clients=ConcurrentHashMap.newKeySet();
 private final ExecutorService workers=new ThreadPoolExecutor(4,4,0L,TimeUnit.MILLISECONDS,new ArrayBlockingQueue<>(12));
 private volatile boolean closed;
 private final Thread receiveUdp,receiveTcp;
 AndroidDnsBridge()throws IOException{
  InetAddress loop=InetAddress.getByName("127.0.0.1");
  tcp=new ServerSocket();tcp.bind(new InetSocketAddress(loop,0),8);
  try{udp=new DatagramSocket(new InetSocketAddress(loop,tcp.getLocalPort()));}catch(IOException e){tcp.close();throw e;}
  receiveUdp=new Thread(this::udpLoop,"dns-bridge-udp");receiveTcp=new Thread(this::tcpLoop,"dns-bridge-tcp");
  receiveUdp.setDaemon(true);receiveTcp.setDaemon(true);
  receiveUdp.start();receiveTcp.start();
 }
 int port(){return tcp.getLocalPort();}
 private static final class Question{
  final String name;final int type,end;Question(String n,int t,int e){name=n;type=t;end=e;}
 }
 private static int u16(byte[] b,int at){return (b[at]&255)<<8|(b[at+1]&255);}
 private static Question question(byte[] b)throws Exception{
  if(b.length<17||b.length>MAX||(b[2]&0xf8)!=0||u16(b,4)!=1)throw new IOException("bad query");
  int at=12;StringBuilder name=new StringBuilder();
  while(true){
   if(at>=b.length)throw new IOException("short label");int n=b[at++]&255;
   if(n==0)break;if(n>63||at+n>b.length||name.length()+n>253)throw new IOException("bad label");
   String label=new String(b,at,n,StandardCharsets.US_ASCII).toLowerCase(Locale.ROOT);
   if(!label.matches("[a-z0-9_-]+"))throw new IOException("bad name");
   name.append(label).append('.');at+=n;
  }
  if(at+4>b.length||u16(b,at+2)!=1)throw new IOException("bad question");
  int type=u16(b,at);if(type!=1&&type!=28&&type!=33&&type!=16&&type!=5)throw new IOException("disallowed query type");
  return new Question(name.toString(),type,at+4);
 }
 private static boolean under(String q,String suffix){return q.equals(suffix)||q.endsWith("."+suffix);}
 private byte[] resolve(byte[] b)throws Exception{
  Question q=question(b);
  if(!under(q.name,"trycloudflare.com.")&&!under(q.name,"argotunnel.com.")&&!under(q.name,"cloudflare.com."))return null;
  CancellationSignal cancel=new CancellationSignal();
  CompletableFuture<byte[]> result=new CompletableFuture<>();
  DnsResolver.getInstance().rawQuery(null,b,DnsResolver.FLAG_EMPTY,Runnable::run,cancel,new DnsResolver.Callback<byte[]>(){
   @Override public void onAnswer(byte[] a,int rcode){result.complete(a);}
   @Override public void onError(DnsResolver.DnsException e){result.completeExceptionally(e);}
  });
  try{
   byte[] a=result.get(3,TimeUnit.SECONDS);
   if(a==null||a.length<12||a.length>MAX||(a[2]&128)==0)return null;
   // OS may use an internally allocated transaction ID.
   a=a.clone();a[0]=b[0];a[1]=b[1];return a;
  }finally{cancel.cancel();}
 }
 private void udpLoop(){
  while(!closed)try{
   byte[] buf=new byte[MAX+1];DatagramPacket p=new DatagramPacket(buf,buf.length);udp.receive(p);
   if(!p.getAddress().isLoopbackAddress()||p.getLength()>MAX)continue;
   byte[] b=Arrays.copyOfRange(p.getData(),p.getOffset(),p.getOffset()+p.getLength());SocketAddress addr=p.getSocketAddress();
   try{workers.execute(()->{try{byte[] a=resolve(b);     if(a!=null&&!closed)udp.send(new DatagramPacket(a,a.length,addr));}catch(Exception ignored){}});}catch(RejectedExecutionException ignored){}
  }catch(IOException e){if(closed)break;}
 }
 private void tcpLoop(){
  while(!closed)try{
   Socket s=tcp.accept();if(!s.getInetAddress().isLoopbackAddress()){s.close();continue;}
   clients.add(s);s.setSoTimeout(4000);
   try{workers.execute(()->{try(Socket x=s){
    DataInputStream in=new DataInputStream(x.getInputStream());DataOutputStream out=new DataOutputStream(x.getOutputStream());
    int n=in.readUnsignedShort();if(n>MAX||n<17)return;byte[] b=new byte[n];in.readFully(b);byte[] a=resolve(b);if(a!=null&&!closed){out.writeShort(a.length);out.write(a);out.flush();}
   }catch(Exception ignored){}finally{clients.remove(s);}});}
   catch(RejectedExecutionException rejected){clients.remove(s);s.close();}
  }catch(IOException e){if(closed)break;}
 }
 @Override public void close(){
  closed=true;udp.close();try{tcp.close();}catch(IOException ignored){}
  for(Socket s:clients)try{s.close();}catch(IOException ignored){}
  workers.shutdownNow();
 }
}
