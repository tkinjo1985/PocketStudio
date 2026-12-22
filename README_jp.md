# Pocket Studio

[English](README.md) · **日本語**

Android スマホで「タップすると数字が増えるカウンターを作って」と依頼し、生成したアプリを同じスマホでビルドして試せる開発ツールです。

**実験版 · Android 9 以上 · MIT**　初期導入には Linux または WSL の PC を使います。導入後はスマホとインターネット接続で利用できます。

## 使い方

1. 「＋ 新規」でアプリ名を決め、専用チャットに作りたいものを入力します。
2. ビルドに成功したら「インストール」をタップし、Android のパッケージインストーラで内容を確認します。
3. 「開く」で動作を試し、同じチャットで「リセットボタンを追加して」などと依頼します。

アプリごとに会話、Codex セッション、パッケージ名、コード、署名済み APK を保存します。「履歴」から過去の APK を選べます。Android の制限で古い版を上書きできない場合があります。

一覧の項目を左にスワイプして削除すると、プロジェクトを Debian の `~/PocketStudio/trash/` に退避します。インストール済みのアプリは残ります。

## 仕組みと制約

- Kotlin の UI が端末内の HTTPS サーバー（`127.0.0.1:18762`）に接続します。Termux の Debian 上で Python が Codex CLI を呼び出し、Java ソースを受け取ります。
- 生成対象は Java 8 の Activity 1つです。API 16 のコンパイル用スタブ、固定のマニフェスト、追加権限なしで、外部ライブラリや複数画面には対応していません。
- Debian で javac、D8、aapt、zipalign、apksigner を実行します。複数の依頼は順に処理します。
- 開発時の動作確認環境は Android 14、ARM64、Termux、Debian 13、Codex CLI 0.179.0 です。端末やバージョンによって動かない場合があります。OpenAI 公式アプリではありません。

## 初期設定

### 1. スマホ

[Termux](https://github.com/termux/termux-app) と [proot-distro](https://github.com/termux/proot-distro) を用意します。既存の Debian がある場合はインストールを省略してください。

```sh
# Termux
pkg install proot-distro openssh
proot-distro install debian
proot-distro login debian
```

```sh
# Debian 13
apt update
apt install python3 curl ca-certificates openssl openjdk-21-jdk-headless aapt zipalign apksigner
```

Debian に [Codex CLI](https://github.com/openai/codex) を導入し、ログインしてください。`codex login status` と `codex exec --help` が通ることを確認します。CLI の導入と認証はこのリポジトリに含まれません。

### 2. PC とスマホを接続

Linux / WSL に JDK 17、Android SDK（Platform 35、Build Tools 34.0.0 と 35.0.0、Platform Tools）、OpenSSH、OpenSSL を用意し、`JAVA_HOME` と `ANDROID_HOME` を設定します。USB デバッグを許可し、`adb devices` で対象の端末を確認します。

次の例は Termux の `~/.ssh/authorized_keys` に PC の公開鍵を登録済みであることが前提です。Termux で `whoami` の出力を確認し、以下を実行します。

```sh
# Termux
sshd -p 8022 -o ListenAddress=127.0.0.1 -o PasswordAuthentication=no -o AuthenticationMethods=publickey
```

PC で `adb forward tcp:18022 tcp:8022` を実行します。PC の `~/.ssh/config` に次のように設定します。ユーザー名と鍵のパスは自分のものに置き換えてください。

```sshconfig
Host phone-termux
    HostName 127.0.0.1
    Port 18022
    User YOUR_TERMUX_USER
    IdentityFile ~/.ssh/id_ed25519
    IdentitiesOnly yes
```

`ssh phone-termux` が Termux のシェルに接続し、`proot-distro login debian -- bash -lc 'codex login status'` が成功することを確認します。

### 3. 配置と起動

```sh
# PC
git clone https://github.com/tkinjo1985/PocketStudio.git
cd PocketStudio
./deploy.sh phone-termux --setup
ssh phone-termux '~/start-studio'
```

初回はアプリを開いた直後に未接続と表示されることがあります。サーバー起動後に自動で再接続します。スマホ再起動後は Termux で `~/start-studio` を実行してください。起動ログは Termux の `~/studio.log` です。

- `--setup` は Debian の `~/PocketStudio/` にサーバーを配置し、必要な JAR を取得して SHA-256 を確認します。鍵とトークンは初回に生成します。既存のサーバーファイルと Termux の `~/start-studio` は更新されます。
- UI だけの更新には `./deploy.sh phone-termux` を使います。端末専用の公開証明書を取り込んだ後は `./gradlew assembleDebug` でもビルドできます。
- デバッグ版専用です。ADB の run-as で接続トークンをアプリの内部領域に配置するため、APK 単体では利用できません。

## プライバシーと安全性

入力内容、アプリ名、直近の会話、現在の Java ソースは Codex に送信されます。利用には対応するアカウントが必要で、利用条件や料金は契約に従います。秘密情報を入力しないでください。

生成されたコードは信頼できるとは限りません。インストール前に Debian の `~/PocketStudio/projects/<ID>/` で該当バージョンの Java ファイルを確認してください。生成アプリの署名鍵は全プロジェクトで共通です。

`token`、`key.pem`、`studio.jks`、`signpass`、Codex 認証情報、会話履歴は公開しないでください。署名鍵とパスワードを紛失すると、既存アプリを上書き更新できません。チャットの削除は完全消去ではありません。

## ライセンス

Pocket Studio のコードは [MIT License](LICENSE) で公開しています。Gradle Wrapper、Android SDK、Codex CLI などの外部ツールには各提供元のライセンスや利用条件が適用されます。
