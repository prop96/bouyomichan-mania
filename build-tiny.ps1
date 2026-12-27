$ErrorActionPreference='Stop'
if(!$env:ANDROID_HOME){throw 'Set ANDROID_HOME first'}
$root=$PSScriptRoot
$clang=Join-Path $env:ANDROID_HOME 'ndk\28.2.13676358\toolchains\llvm\prebuilt\windows-x86_64\bin\clang.exe'
foreach($abi in 'x86_64','arm64-v8a') {
  $platform=if($abi -eq 'arm64-v8a'){'aarch64-linux-android29'}else{'x86_64-linux-android29'}
  $out=Join-Path $root "app\src\main\jniLibs\$abi"
  New-Item -ItemType Directory -Force $out|Out-Null
  & $clang "--target=$platform" -std=gnu11 -O2 "-ffile-prefix-map=$root=." "-fmacro-prefix-map=$root=." -DI386_ENABLE_FPU -DI386_ENABLE_SSE -fPIC -shared "$root\native\engine-tiny.c" "$root\native\cpu-voice.c" "$root\native\fpu-voice.c" -llog -lm '-Wl,--no-undefined' '-Wl,-z,max-page-size=16384' -o "$out\libsinglesynth.so"
  if($LASTEXITCODE){throw "Tiny386 build failure: $abi"}
}
