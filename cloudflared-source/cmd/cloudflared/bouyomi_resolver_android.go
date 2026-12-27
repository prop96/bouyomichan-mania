//go:build android

// Android relay experiment (new file). Apache-2.0.
package main

import (
 "fmt"
 "os"
 "github.com/cloudflare/cloudflared/internal/bouyomidns"
)

func init(){
 if err:=bouyomidns.Configure();err!=nil{
  fmt.Fprintln(os.Stderr,err)
  os.Exit(64)
 }
}
