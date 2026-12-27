// Android relay experiment (new file; Cloudflare upstream source remains unchanged).
// SPDX-License-Identifier: Apache-2.0
package bouyomidns

import (
 "context"
 "fmt"
 "net"
 "os"
 "strconv"
 "time"
)

// Configure redirects the process Go resolver to the Android app's loopback DNS
// bridge, which uses Android DnsResolver.rawQuery on its default network.
// Never contact a hardcoded external DNS server; fail closed if absent/invalid.
func Configure() error {
 raw:=os.Getenv("BOUYOMI_ANDROID_DNS_PORT")
 port,err:=strconv.Atoi(raw)
 if err!=nil||port<1024||port>65535 {return fmt.Errorf("Android DNS bridge port unavailable")}
 // Mutate the existing Resolver, since upstream packages capture bound method
 // values of net.DefaultResolver before main.init (edgediscovery and features).
 net.DefaultResolver.PreferGo=true
 net.DefaultResolver.StrictErrors=false
 net.DefaultResolver.Dial=func(ctx context.Context, network,address string)(net.Conn,error){
  if network!="udp"&&network!="tcp"&&network!="udp4"&&network!="tcp4" {return nil,fmt.Errorf("unexpected DNS network")}
  d:=net.Dialer{Timeout:3*time.Second}
  return d.DialContext(ctx, network, net.JoinHostPort("127.0.0.1",strconv.Itoa(port)))
 }
 return nil
}
