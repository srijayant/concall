# Agent guide

AI Conference is an Android app. It shows ChatGPT, Gemini, Claude, Grok, and the phone camera as tiles in one grid. There is no backend and no API key. Each AI tile is that service's own website in a WebView.

Read [architecture.md](architecture.md) and [learnings.md](learnings.md) before changing behavior. [claud.md](claud.md) is the Claude tile.

## Build and test

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

JDK 17+ and Android SDK platform 35. The debug apk lands at `app/build/outputs/apk/debug/app-debug.apk`. `local.properties` is gitignored. Do not commit it.

The signing key is not in the repo and must never be. The repo is public, and a committed key lets anyone sign an update to an app that holds the person's logins. Do not commit a keystore, a signing password, or a file that holds one, and do not print them in logs or messages. 0.1.4 did commit one; that key is retired and `app/build.gradle.kts` refuses to sign with it.

The build reads the key from `CONCALL_KEYSTORE_FILE`, `CONCALL_KEYSTORE_PASSWORD`, `CONCALL_KEY_ALIAS`, and `CONCALL_KEY_PASSWORD`, or from `keystore.properties` in the repo root (gitignored). README.md, "Signing", has the details. Without the key the build is signed with the machine's own debug key. That is fine for tests, but the result cannot install over the app on the phone, and replacing the app wipes every login. Say which key signed a build when you hand it over.

Login URL rules live in `app/src/main/java/com/aiconference/app/web/LoginUrls.kt` and are covered by `app/src/test/java/com/aiconference/app/web/LoginUrlsTest.kt`. Extend those tests when a host or path changes. `BrowserIdentityTest` covers the User-Agent.

## Shipping a build the phone can install

Builds are not committed. `dist/`, `*.apk`, and `*.aab` are gitignored.

When the app binary changes:

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Push. The **Build** workflow (`.github/workflows/build.yml`) runs the tests and attaches the apk to the run as the `ai-conference-debug` artifact.
3. Read the run summary. It says whether the build was signed with the private key or a throwaway one. Only a build signed with the private key installs over the app on the phone.
4. Tell the person which run holds the artifact. Do not commit an apk or a zip of one. GitHub's file page also hangs on a phone, because it malware-scans the apk.

## Rules that are easy to get wrong

- Google's sign-in page loads in the tile. Keep the WebView's identity plain and consistent: `BrowserIdentity` sends Chromium's reduced User-Agent and the WebView's own client hints minus the "Android WebView" brand, and that is all. Do not claim the "Google Chrome" brand, patch `navigator`, invent `window.chrome`, or run any script on an account provider's page. The build that did those was refused. The tile's script is limited to `AiService.appHosts`.
- All tiles share one cookie store. That is what makes one Google sign-in serve four tiles. Do not give tiles separate WebView profiles again.
- A page that calls `window.open` gets a real second WebView (`TileManager.popups`). An account chooser answers through `window.opener`, so do not fold that window back into the tile's own WebView.
- Google can still refuse. `LoginUrls.isRefused` detects it, and the tile then offers email, Chrome, or the native app. Keep that fallback working.
- Do not put another app inside a tile. Android will not embed a foreign window. `FreeformLauncher` can only ask for a freeform window, and OxygenOS usually ignores that and opens full screen.
- Do not add API keys, a proxy, or a login server. The product is the services' own sites.
- Every tile may listen in Grid mode. `TileManager` applies the global mute and each tile's own mute. Do not mute a tile by denying its microphone request: the site then reports a blocked microphone. Grant the request, and switch that tile's tracks off when it is muted. Output mute is injected JavaScript, not a reload. Text mode mutes every tile. Turns mode leaves only the current speaker's microphone and speaker on.
- Text relay drives the signed-in page: find the composer, type, send, read the assistant message. Locators live in `SiteAdapters`. Do not add a fifth service there, and do not put an API key behind the relay.
- Leave echo cancellation and noise suppression off in the tile's `getUserMedia` wrapper, and leave the device in normal audio mode. Turning either back on removes the other tiles from the microphone, and the AIs stop hearing each other.
- Tiles must be able to speak at the same time. Chromium pauses the previous WebView when the next one takes audio focus. `MixingAudioManager` is what stops that. Do not send WebView back to the platform `AudioManager` for focus. The class is compiled against `hidden-stubs/` and is not an ordinary app source, because the SDK hides `AudioManager(Context)`.
- Do not look for Gemini Live on `gemini.google.com`. Google does not put Live in the web app. The tile can open the Gemini app, and that app cannot be drawn inside the grid.
- The WebView for a tile is one object, pooled in `TileManager` and reparented by `WebViewHost`. Do not create a second WebView to "refresh" a session.
- Do not destroy or detach a WebView inside `onPageFinished`. Post that work.
- Call `CookieManager.flush()` when sign-in ends and in `MainActivity.onPause`. Without the flush, a process kill drops the login.
- A pasted sign-in link may only load on that service's own hosts (`AiService.signInLinkHosts`).
- File attachments inside tiles are not wired. The download listener is intentionally empty. Do not half-enable either without a real picker and a real save path.

## Where to edit

| Change | File |
| --- | --- |
| Which site a tile opens, native package, paste hosts | `tiles/AiService.kt` |
| Login, signed-in, and refused URL rules | `web/LoginUrls.kt` |
| User-Agent and client hints | `web/BrowserIdentity.kt` |
| WebView, account windows, autofill, cookies | `web/TileWebView.kt` |
| Sign-in screen and the grid | `ui/ConferenceScreen.kt` |
| Open Chrome or the native app | `web/ChromeSignIn.kt`, `ui/MainActivity.kt` |
| Mic, tile list, sign-in order, paste a link, mode | `tiles/TileManager.kt` |
| Text relay adapters and the driver | `relay/SiteAdapter.kt`, `relay/ComposerDriver.kt`, `relay/RelaySession.kt` |
| Turn order and silence endpoint | `turns/TurnOrder.kt`, `turns/SilenceGate.kt` |
| Speaker route | `audio/AudioController.kt` |
| Several tiles speaking at once | `audio/SharedPlayback.kt`, `src/hidden/java/.../MixingAudioManager.java` |
| Pop-out window | `popout/PopOutActivity.kt`, `popout/FreeformLauncher.kt` |
| Keep the session alive | `service/CallGridService.kt` |
