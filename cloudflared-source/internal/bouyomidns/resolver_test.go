package bouyomidns

import(
 "context"
 "net"
 "strconv"
 "testing"
 "time"
 "golang.org/x/net/dns/dnsmessage"
)

func TestBridgeUDPAndCapturedResolver(t *testing.T){
 r:=net.DefaultResolver // equivalent to upstream's early captured reference
 srv:=r.LookupSRV
 packet,err:=net.ListenPacket("udp4","127.0.0.1:0");if err!=nil{t.Fatal(err)};defer packet.Close()
 t.Setenv("BOUYOMI_ANDROID_DNS_PORT",strconv.Itoa(packet.LocalAddr().(*net.UDPAddr).Port))
 if err=Configure();err!=nil{t.Fatal(err)}
 go func(){
  buf:=make([]byte,4096)
  for{n,addr,err:=packet.ReadFrom(buf);if err!=nil{return}
   var q dnsmessage.Message;if q.Unpack(buf[:n])!=nil||len(q.Questions)!=1{continue}
   question:=q.Questions[0]
   reply:=dnsmessage.Message{Header:dnsmessage.Header{ID:q.ID,Response:true,RecursionAvailable:true,RecursionDesired:q.RecursionDesired},Questions:q.Questions}
   h:=dnsmessage.ResourceHeader{Name:question.Name,Type:question.Type,Class:dnsmessage.ClassINET,TTL:5}
   switch question.Type {
   case dnsmessage.TypeSRV: reply.Answers=[]dnsmessage.Resource{{Header:h,Body:&dnsmessage.SRVResource{Priority:0,Weight:1,Port:7844,Target:dnsmessage.MustNewName("edge.fixture.test.")}}}
   case dnsmessage.TypeA: reply.Answers=[]dnsmessage.Resource{{Header:h,Body:&dnsmessage.AResource{A:[4]byte{192,0,2,42}}}}
   case dnsmessage.TypeTXT: reply.Answers=[]dnsmessage.Resource{{Header:h,Body:&dnsmessage.TXTResource{TXT:[]string{"fixture"}}}}
   }
   b,err:=reply.Pack();if err==nil{_,_=packet.WriteTo(b,addr)}
  }
 }()
 ctx,c:=context.WithTimeout(context.Background(),4*time.Second);defer c()
 _,rows,err:=srv(ctx,"bouyomi","tcp","fixture.test.");if err!=nil||len(rows)!=1||rows[0].Port!=7844{t.Fatalf("SRV %v %v",rows,err)}
 ip,err:=r.LookupIPAddr(ctx,"edge.fixture.test.");if err!=nil||len(ip)!=1||ip[0].IP.String()!="192.0.2.42"{t.Fatalf("ip %v %v",ip,err)}
 txt,err:=r.LookupTXT(ctx,"features.fixture.test.");if err!=nil||len(txt)!=1||txt[0]!="fixture"{t.Fatalf("txt %v %v",txt,err)}
}
func TestBadPort(t *testing.T){for _,bad:=range []string{"","127.0.0.1:53","53","65536","8.8.8.8"}{t.Setenv("BOUYOMI_ANDROID_DNS_PORT",bad);if Configure()==nil{t.Fatalf("accepted %q",bad)}}}
