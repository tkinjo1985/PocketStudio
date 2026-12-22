# Pocket Studio

**English** · [日本語](README_jp.md)

Build Android apps by chatting with Codex on your phone. Ask for a counter that increments with each tap, then build, install, and try it on the same device.

**Experimental · Android 9+ · MIT**
Initial setup requires a PC running Linux or WSL. After setup, you only need your phone and an internet connection.

## Using Pocket Studio

The interface and Codex replies are currently in Japanese.

1. Tap **＋ 新規** (New), name your app, and describe what you want in its chat.
2. When the build succeeds, tap **インストール** (Install) and review the Android package installer prompt.
3. Tap **開く** (Open) to try the app. Return to the same chat to request changes such as “Add a reset button.”

Each app has its own chat, Codex session, package name, source code, and signed APKs. Tap **履歴** (History) to select a previous build. Android may prevent you from installing an older version over a newer one.

Swipe left on an app in the list and confirm deletion to move its project to `~/PocketStudio/trash/` in Debian. The installed app stays on your phone.

## How it works

- The Kotlin app connects to an HTTPS server on the phone at `127.0.0.1:18762`. A Python service running in Debian under Termux calls Codex CLI to generate Java source code.
- Each generated app has a single Java 8 Activity, a fixed manifest, and no additional permissions. It compiles against Android API 16 stubs. External libraries and multiple screens are currently unsupported.
- Debian runs javac, D8, aapt, zipalign, and apksigner. Requests run one at a time.

Tested on Android 14 (ARM64) with Termux, Debian 13, and Codex CLI 0.179.0. Other devices and versions may behave differently. Pocket Studio is an independent project with no official affiliation with OpenAI.

## Setup

### 1. Prepare your phone

Install [Termux](https://github.com/termux/termux-app) and use [proot-distro](https://github.com/termux/proot-distro) to set up Debian. Skip the Debian installation command if you already have it installed.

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

Install [Codex CLI](https://github.com/openai/codex) in Debian and sign in. Check that `codex login status` and `codex exec --help` work. You need to install and authenticate the CLI separately.

### 2. Connect your PC to the phone

On Linux or WSL, install JDK 17, the Android SDK (Platform 35, Build Tools 34.0.0 and 35.0.0, and Platform Tools), OpenSSH, and OpenSSL. Set `JAVA_HOME` and `ANDROID_HOME`. Enable USB debugging on your phone and check that it appears in `adb devices`.

The following example assumes you have added your PC’s SSH public key to `~/.ssh/authorized_keys` in Termux. Run `whoami` in Termux to find your username, then start the SSH server in the Termux shell.

```sh
# Termux
sshd -p 8022 -o ListenAddress=127.0.0.1 -o PasswordAuthentication=no -o AuthenticationMethods=publickey
```

On your PC, run `adb forward tcp:18022 tcp:8022`. Add the following entry to `~/.ssh/config` on your PC, substituting your Termux username and private key path.

```sshconfig
Host phone-termux
    HostName 127.0.0.1
    Port 18022
    User YOUR_TERMUX_USER
    IdentityFile ~/.ssh/id_ed25519
    IdentitiesOnly yes
```

Check that `ssh phone-termux` opens a Termux shell. From that shell, run `proot-distro login debian -- bash -lc 'codex login status'` to verify that Debian can access your Codex login.

### 3. Deploy and start Pocket Studio

```sh
# PC
git clone https://github.com/tkinjo1985/PocketStudio.git
cd PocketStudio
./deploy.sh phone-termux --setup
ssh phone-termux '~/start-studio'
```

The app may briefly show a connection error on first launch. It reconnects automatically once the server starts. After rebooting your phone, run `~/start-studio` in Termux. Check `~/studio.log` in Termux for startup errors.

- `--setup` installs the server in `~/PocketStudio/` in Debian, downloads the required JARs, and verifies their SHA-256 checksums. It generates keys and a token on first use. Running it again updates the server files and the Termux launcher at `~/start-studio`.
- To update only the Android UI, run `./deploy.sh phone-termux`. Once the script has copied your device’s public certificate, you can also build the UI with `./gradlew assembleDebug`.
- Only debug builds are supported. Deployment uses ADB’s `run-as` to place the connection token in the app’s private storage. Installing the APK alone is insufficient.

## Privacy and security

Pocket Studio sends your prompt, app name, recent conversation, and current Java source to Codex. You need an account with Codex access. Your account’s terms and pricing apply. Keep secrets out of prompts and source code.

Review generated code before installing it. You can find the Java file for each build in `~/PocketStudio/projects/<ID>/` in Debian. All generated apps share one signing key.

Keep `token`, `key.pem`, `studio.jks`, `signpass`, Codex credentials, and chat history private. Losing the signing key or password prevents you from updating installed apps in place. Deleting a chat moves it to the trash and leaves its data on the device.

## License

Pocket Studio is available under the [MIT License](LICENSE). External tools, including the Gradle Wrapper, Android SDK, and Codex CLI, are subject to their respective licenses and terms.
