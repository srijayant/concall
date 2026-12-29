# AI Con Call

**Do not install 0.1.4.** It was signed with a key that was committed to this public repo, so anyone could sign an update to it. If it is on the phone, uninstall it. From 0.1.5 on, the signing key is private and not in the repo; see [Signing](#signing).

**Install on the phone:** builds are not committed to the repo. Each run of the **Build** workflow attaches the app. Sign in to GitHub, open the repo's **Actions** tab, pick the latest **Build** run, and download the `ai-conference-debug` artifact. Unzip it and install `ai-conference-debug.apk`. Allow installs from the browser if Android asks. The run's summary says which key signed the build. Only builds signed with the private key install over each other and keep the logins.

**Signing in:** the app opens on a list of the four AIs. Tap **Sign in** beside Gemini and sign in to Google once. The app then opens ChatGPT, Claude, and Grok in turn; on each, tap **Continue with Google** and pick the account.

An Android group chat and conference call with **ChatGPT, Gemini, Claude, and Grok**, with no API keys. Each AI is that service's own website running inside the app. Built for OnePlus / OxygenOS, works on stock Android too.

## How it works

- **Group chat.** Type once and every AI answers in the same thread. Tap a name at the top to leave someone out. Tap an answer to read all of it.
- **End discussion and New chat.** Ending a discussion saves it as a `.md` file in Downloads, in the folder AI Con Call.
- **Let them talk to each other.** A small switch, off until you turn it on, that stays as you set it. While it is on, the AIs keep answering each other until they have nothing to add, and you can write in at any time.
- **Call.** Take turns, one voice at a time in an order you choose, or let everyone talk at once. The microphone is opened with echo cancellation off, so one AI can hear another on the speaker. Gemini's website has no voice mode, so it sits out.
- **Each AI's own page** is a tap away: from its name in the call, or from its answer. Mute, reload, and the floating window are there.

## Docs

- [agent.md](agent.md) — the full briefing: what the app is for, what the phone has shown, and how to change it
- [claud.md](claud.md) — the Claude tile, and notes for a Claude coding session
- [architecture.md](architecture.md) — how the screens, WebViews, audio, and sign-in fit together
- [learnings.md](learnings.md) — what already failed, and what to do instead

## Building

```bash
./gradlew :app:assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

Requires JDK 17+ and the Android SDK (platform 35).

## Signing

Android installs an update only if it is signed with the same key as the app already on the phone. With any other key the app has to be uninstalled first, and that deletes every login. So every build meant for the phone is signed with one private key.

That key is never in the repo. The repo is public, and whoever holds the key can sign an update to the app that holds the logins. Keystores, `keystore.properties`, and built apps are gitignored.

Without the key the build still works. It is signed with the building machine's own debug key, and it cannot install over a build signed with the private key.

### Create the key once

On any computer with a JDK:

```bash
mkdir -p ~/keys
keytool -genkeypair -v -keystore ~/keys/ai-conference.jks -storetype PKCS12 \
  -alias ai-conference -keyalg RSA -keysize 2048 -validity 10000 \
  -dname "CN=AI Conference"
```

`keytool` asks for a new password. Keep the file outside the repo, and back up the file and the password together, for example in a password manager. If either is lost, the next build needs an uninstall first.

### Build on your own machine

Create `keystore.properties` in the repo root:

```properties
storeFile=/absolute/path/to/ai-conference.jks
storePassword=<the keystore password>
keyAlias=ai-conference
keyPassword=<the keystore password>
```

Or set `CONCALL_KEYSTORE_FILE`, `CONCALL_KEYSTORE_PASSWORD`, `CONCALL_KEY_ALIAS`, and `CONCALL_KEY_PASSWORD` in the environment; they win over the file. Set all four values or none. The build prints the SHA-256 of the certificate it signs with, and that value stays the same from build to build.

### Build on GitHub Actions

`.github/workflows/build.yml` runs the tests and builds the app for every pull request and every push to `main`. It signs with the private key when these repository secrets exist (**Settings → Secrets and variables → Actions → New repository secret**):

| Secret | Value |
| --- | --- |
| `CONCALL_KEYSTORE_BASE64` | The keystore as one line of base64: `base64 -w0 ~/keys/ai-conference.jks` (macOS: `base64 -i ~/keys/ai-conference.jks`) |
| `CONCALL_KEYSTORE_PASSWORD` | The keystore password |
| `CONCALL_KEY_ALIAS` | `ai-conference` |
| `CONCALL_KEY_PASSWORD` | The keystore password again |

Until the secrets exist, and for pull requests from forks, which never receive secrets, the workflow signs with a throwaway key and says so in the run summary.

## On-device setup (OnePlus / OxygenOS)

1. Grant camera, microphone, and notification permissions on first launch.
2. Sign in to Google once. Tap **Sign in** beside Gemini; Google's own page opens full screen inside the app. Every tile shares that Google account, so when Gemini is in, the app opens the next tile that still needs an account: tap **Continue with Google** there and pick the account. Starting from any other tile works the same way. Sessions stay on the phone and survive updates signed with the same key.
3. Optional, for multiple simultaneous pop-out windows: enable Developer options → *Enable freeform windows*, or run `adb shell settings put global enable_freeform_support 1` and reboot. Without it, pop-out works as a single-window focus mode.
4. Recommended: exclude the app from battery optimization so OxygenOS doesn't kill the session in the background (a foreground service with camera/mic/media types is used, but OxygenOS is aggressive).

## Known limitations

- **The apps already on the phone cannot lend their logins.** Android keeps each app's session private to that app, and Chrome's too. The tiles need one sign-in of their own; after that they stay signed in.
- **Google can still refuse the sign-in.** It decides per account and per device whether an in-app browser is acceptable. When it refuses, the tile says so and offers the service's email login instead (Gemini: Chrome, or the Gemini app). A magic-link email that opens in another app can be pasted back, or the code from that email typed into the page.
- **Passkeys do not work in a tile.** Android only hands passkeys to browsers it trusts. On Google's page choose **Try another way** and use the password or the "Yes, it's me" prompt.
- **Cloudflare challenges** can appear on claude.ai / grok.com; solve them manually in the tile.
- **Gemini Live is not on the Gemini website.** Google's help page says Live is in the Gemini Android app, not in the Gemini web app. The Gemini tile is the website, so it has no Live button. Its page offers to open the Gemini app.
- **On the speaker, each AI can hear the others and itself.** That is the conference. An AI may answer its own voice.
- **Memory:** four live WebViews plus the camera is heavy.
- File uploads inside tiles (attachment pickers) are not wired up yet.
