# Shadow RDP for Mac

GitHub Actions ではブランチへの push で Apple Silicon 版（ARM64）、プルリクエストで Intel 版（X64）の DMG を作ります。DMG を開き、Shadow RDP.app 全体をアプリケーションにコピーしてください。接続画面は SwiftUI、認証・証明書の確認・リモート画面と入力は FreeRDP の SDL3 クライアントが担当します。Android 版と同じ FreeRDP サブモジュールを使います。

## ビルド

Xcode Command Line Tools と Homebrew を用意し、リポジトリのルートで実行してください。

```sh
git submodule update --init third_party/FreeRDP
brew install cmake ninja pkgconf openssl@3 sdl3 sdl3_ttf jansson dylibbundler
./macos/build.sh
open "macos/build/Shadow RDP.app"
```

ビルド時に libsmb2 7.0.0 を取得し、コミットを確認して静的にリンクします。設定テストに失敗した場合や FreeRDP で SMB が無効な場合はビルドを中止します。アプリには SDL、OpenSSL などの共有ライブラリを同梱し、ローカル署名します。実行用 Mac に Homebrew は不要です。Apple の公証は受けていません。

## Windows セッションを共有する

1. 管理権限のある Windows PC で `quser` を実行し、共有するユーザーの **ID** を確認します。再ログイン後は番号を確認し直してください。
2. Windows のリモート デスクトップ サービスのポリシーで、ユーザーの同意を求める閲覧または操作を許可します。信頼できる LAN または VPN 内で Mac から SMB（TCP 445）と Windows ファイアウォールの「Remote Desktop - Shadow (TCP-In)」の対象である RdpSa.exe に到達できる必要があります。SMB はインターネットに公開しないでください。
3. Mac で「閲覧のみ」か「操作を依頼」を選び、PC 名または IPv4 アドレス、セッション ID を入力します。必要に応じてユーザー名を `DOMAIN\user` の形式で指定します。
4. 「接続」を押し、SDL 画面で接続権限のあるアカウントの認証情報を入力します。証明書の確認を求められたら、接続先と指紋を照合してください。相手が承認すると同じ画面が表示されます。

「通常接続」は標準ポートの RDP 接続です。既存セッションの共有には使いません。共有を拒否された場合も通常接続には切り替わりません。

## 動作確認

- 閲覧で Windows 側の画面更新が見え、Mac の入力で相手の画面が変わらないことを確認します。
- 操作を依頼し、拒否で終了すること、再接続して承認された場合にキーボードとマウスが使えることを確認します。
- 「切断」後も相手のデスクトップが開いたままであることを確認します。

「切断」が表示されているのに認証画面が見えない場合は「SDL を表示」を押してください。接続に失敗したときは「エラーの詳細」で終了時のログを確認できます。ログはメモリ上だけに保持し、次の接続時に消去します。共有する場合は接続先やユーザー名を伏せてください。
