# 棒読みちゃんマニア Android 1.0.2

このアプリは Windows 版「棒読みちゃん」β21 の読み上げを再現する独立した Android アプリです。対応端末：Android 10（API 29）以降、arm64-v8a / x86_64。ニコ生、ツイキャス、Kick に対応しています。Kick の PC 中継には別途配布する設定ツールが必要です。

## 1.0.2 の変更点

- 起動時の更新案内から、新しいバージョンの APK をダウンロードできます。
- 日本語の読み方、文の区切りや休止、長文の読み上げを改善しました。
- 一部の語の読みを修正し、読み上げの先読みと通常再生で同じ読みを使うようにしました。

## ソースからのビルド

JDK 21、Gradle 8.9、Android SDK Platform 35、Build Tools 35、NDK 28.2.13676358（r28c）を使用します。Gradleラッパーは同梱していません。JDK と Android SDK を準備し、`JAVA_HOME` と `ANDROID_HOME` を適切に設定して、このフォルダーから実行してください。

```powershell
gradle :app:assembleRelease
```

成果物は `app/build/outputs/apk/release/app-release-unsigned.apk` です。依存関係の取得には Google/Maven Central 等への通信が必要な場合があります。署名は別途ご自身の鍵で行ってください。配布用の署名鍵やパスワードは同梱しておらず、正式版の更新には同じ署名鍵が必要です。異なる鍵で署名したアプリは、公式版をそのまま上書きできません。

付属の2 ABIバイナリを通常ビルドで利用します。Tiny386を再コンパイルする場合は、Windows PowerShell で `./build-tiny.ps1` を実行してください。cloudflaredは公式2026.12.2（commit `73fc76dfd2d2af8e9714d0b31fbb81b95e4f40df`、Apache-2.0）をAndroid DNSブリッジ向けに改変したものです。変更ファイル・go.mod / go.sum・ビルド記録は `cloudflared-source/` にあります。未変更の上流全体は https://github.com/cloudflare/cloudflared/tree/73fc76dfd2d2af8e9714d0b31fbb81b95e4f40df から取得できます。改変ファイルを対応する上流パスへ上書きしてください（Go 1.27.5、NDK r28c）。このZIPには通常ビルドに必要な既存バイナリが含まれます。

## 利用条件・第三者ライセンス

- 本アプリ独自部分の利用条件は `LICENSE-ja.txt`。第三者のソフトウェア・資料には個別の条件が適用されます。
- Windows版「棒読みちゃん」β21 ZIP は利用者自身が作者公式ページから取得して、アプリで取り込んでください。https://chi.usamimi.info/Program/Application/BouyomiChan/  元ZIP、AquesTalk DLL、元の実行ファイルはこのソースにもAPKにも含みません。元の利用条件をご確認ください。
- 第三者の許諾原文・著作権表示は `app/src/main/assets/notices/`、個別ソースのLICENSE、`licenses/DEPENDENCY-PROVENANCE.json` を参照。Public Suffix List（MPL 2.0）の対応データは `licenses/publicsuffixes-okhttp-4.12.0-exact-rules.dat`。
- 文脈補正の重みデータは独立作成した中立例と、公開パブリックドメイン資料（Tanaka Corpus 2008）を使用した従来の重みです。原文のコメント履歴・学習用個別行・利用者識別子を同梱しません。

## 通信・更新確認

起動時に公開 GitHub リリースの公開メタデータを最大1回確認します。リリース確認のための通信はコメント・認証情報・個人設定を送信しません。新バージョンがあれば案内を表示し、利用者が「はい」を選んだ場合のみ公式APKのダウンロードを開始します。完了後に端末のダウンロード通知またはダウンロード一覧からAPKを開き、Android標準の確認画面で更新してください。自動インストールは行いません。接続先のサービスには通常の通信に伴うIPアドレスが伝わります。

各配信サービスと中継の設定・利用条件を確認の上ご利用ください。Cloudflare Quick Tunnelは開発・試験用であり、稼働・無料提供を保証するものではありません。
