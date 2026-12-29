# AI Conference

**Do not install 0.1.4.** It was signed with a key that was committed to this public repo, so anyone could sign an update to it. If it is on the phone, uninstall it. From 0.1.5 on, the signing key is private and not in the repo; see [Signing](#signing).

**Install on the phone:** builds are not committed to the repo. Each run of the **Build** workflow attaches the app. Sign in to GitHub, open the repo's **Actions** tab, pick the latest **Build** run, and download the `ai-conference-debug` artifact. Unzip it and install `ai-conference-debug.apk`. Allow installs from the browser if Android asks. The run's summary says which key signed the build. Only builds signed with the private key install over each other and keep the logins.

**Signing in:** tap **Sign in** on the Gemini tile and sign in to Google once. The app then opens ChatGPT, Claude, and Grok in turn; on each, tap **Continue with Google** and pick the account. No password after the first time, and no browser.

A conference-call-style Android app that puts **ChatGPT, Gemini, Claude, Grok, and your own camera** on one screen — up to six tiles — with no API keys. Each AI tile is that service's own web app running in an embedded WebView; your camera/mic tile is the fifth participant. Built for OnePlus / OxygenOS, works on stock Android too.

## How it works

- **One-activity grid (primary mode).** Android does not allow embedding other apps' windows, so the grid is built from WebViews inside a single activity. This also means the OxygenOS flexible-window limit never applies to the grid itself.
- **Pop-out (focus mode).** Any AI tile can be popped out into its own task, which OxygenOS can show as a flexible/freeform window. Stock OxygenOS renders only one flexible window, so popping out a second tile automatically returns the first to the grid. The WebView is *reparented*, not reloaded — the session and any ongoing voice chat continue.
- **Native apps.** The add-participant sheet can also launch the installed ChatGPT/Gemini/Claude/Grok app in a freeform window (they can never appear inside the grid — OS limitation).
- **Audio.** Every tile can speak at the same time, and every tile can hear. The microphone is opened with echo cancellation and noise suppression off, so one AI can hear another AI playing on the speaker. The mic icon on a tile stops only that tile. The bottom-bar mic mutes all of them. Mute is done by wrapping `getUserMedia` and by muting media elements, with no page reload.
- **Text.** The header's Text mode hides the tiles. One typed message is sent to ChatGPT, Gemini, Grok, and Claude, and each reply comes back into the same thread tagged by who sent it.
- **Turns.** Turns mode lets one tile speak at a time. The order can be rearranged, or shuffled each round. The next speaker waits until the current reply goes quiet.

## Docs

- [agent.md](agent.md) — the full briefing: what the app is for, what the phone has shown, and how to change it
- [claud.md](claud.md) — the Claude tile, and notes for a Claude coding session
- [architecture.md](architecture.md) — how the grid, WebViews, audio, and sign-in fit together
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
2. Sign in to Google once. Tap **Sign in** on the Gemini tile; Google's own page opens full screen inside the app. Every tile shares that Google account, so when Gemini is in, the app opens the next tile that still needs an account: tap **Continue with Google** there and pick the account. Starting from any other tile works the same way. Sessions stay on the phone and survive updates signed with the same key.
3. Optional, for multiple simultaneous pop-out windows: enable Developer options → *Enable freeform windows*, or run `adb shell settings put global enable_freeform_support 1` and reboot. Without it, pop-out works as a single-window focus mode.
4. Recommended: exclude the app from battery optimization so OxygenOS doesn't kill the session in the background (a foreground service with camera/mic/media types is used, but OxygenOS is aggressive).

## Known limitations

- **The apps already on the phone cannot lend their logins.** Android keeps each app's session private to that app, and Chrome's too. The tiles need one sign-in of their own; after that they stay signed in.
- **Google can still refuse the sign-in.** It decides per account and per device whether an in-app browser is acceptable. When it refuses, the tile says so and offers the service's email login instead (Gemini: Chrome, or the Gemini app). A magic-link email that opens in another app can be pasted back, or the code from that email typed into the page.
- **Passkeys do not work in a tile.** Android only hands passkeys to browsers it trusts. On Google's page choose **Try another way** and use the password or the "Yes, it's me" prompt.
- **Cloudflare challenges** can appear on claude.ai / grok.com; solve them manually in the tile.
- **Gemini Live is not on the Gemini website.** Google's help page says Live is in the Gemini Android app, not in the Gemini web app. The Gemini tile is the website, so it has no Live button. The tile offers to open the Gemini app, which leaves the grid.
- **On the speaker, each AI can hear the others and itself.** That is the conference. An AI may answer its own voice.
- **Memory:** four live WebViews plus the camera is heavy; mute/remove tiles you aren't using.
- File uploads inside tiles (attachment pickers) are not wired up yet.
