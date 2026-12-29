# Agent guide

This is the briefing for anyone changing AI Conference. Read it before editing. [architecture.md](architecture.md) is how the pieces fit. [learnings.md](learnings.md) is what already failed. [claud.md](claud.md) is the Claude tile. [README.md](README.md) is the person's install and signing steps.

## What this project is

AI Conference is an Android app for a phone conference with ChatGPT, Gemini, Claude, and Grok, plus the person's own camera. The person talks, or types once, and the AIs answer. There is no backend, no account of our own, and no API key. Each AI is that service's own website, loaded in a WebView on the phone.

The phone this is built for is a OnePlus on OxygenOS. It also has to work on stock Android. Package `com.aiconference.app`. `minSdk` 26, `targetSdk` 35. The version is in `app/build.gradle.kts`. The current build is **0.1.8** (`versionCode` 9).

The work lives on pull request **#3**, branch `cursor/seamless-login-f230`, based on `cursor/easier-login-4bab`. `main` is still the initial commit. Do not merge, and do not rewrite history: the retired signing key is still in that history, and rewriting it would not un-publish it.

## What the person asked for, in order

1. **Seamless login.** The ChatGPT, Gemini, Claude, and Grok apps are already signed in on the phone. The person should not have to open a browser and log into each site again. Android will not lend those app sessions, or Chrome's, to this app. The closest thing that works is one Google sign-in inside this app, in a cookie store every tile shares. After that, each tile's "Continue with Google" is an account pick.
2. **A real conference.** Every tile should be able to hear the person and the other tiles, and more than one tile should be audible at once.
3. **Text relay.** One WhatsApp-style thread. The person types one message. The app sends it to ChatGPT, Gemini, Grok, and Claude behind the scenes, and each reply lands in that same thread, tagged by who sent it. The tiles are plumbing in this mode. Adapters exist only for those four sites.
4. **Turn-taking.** The app owns the microphone and the speaker. Only one AI's voice is active at a time. The person can set or drag-reorder who goes first, second, third, and fourth. The order is a fixed round-robin, with an optional random shuffle each round. The next AI starts only after the current reply has ended. Silence detection decides that. The app does not wait for an AI to yield politely.

## What is true on the phone, and what is not

Phone runs, reported by the person:

- Sign-in inside the tiles worked for ChatGPT, Gemini, and Claude.
- The person can talk to ChatGPT, Claude, and Grok.
- After the audio-focus fix, the person can hear more than one tile at once.
- Gemini's website has no Live mode. Google's help page says Gemini Live is app-only.

Not confirmed:

- Whether the AIs can hear each other after 0.1.7 turned echo cancellation off. The person said they still could not, on the build before that.
- Text mode and Turns mode. 0.1.8 has not been run on a phone. The build machine cannot run an Android emulator: there is no `/dev/kvm`, and software emulation boot-looped.

Do not treat a passing unit test as a phone result. Site composers, voice buttons, and playback metering have to be checked on a signed-in phone.

## Hard limits

These are not bugs to "fix" by working around the platform.

- **No borrowed logins.** The native apps, Chrome, Auth Tab, Custom Tabs, `AccountManager`, passkeys, and Credential Manager cannot hand this app a ChatGPT, Claude, Grok, or Google web session. See [learnings.md](learnings.md).
- **No other app inside a tile.** Android will not embed ChatGPT or Gemini. `FreeformLauncher` can ask for a floating window. OxygenOS usually opens the other app full screen. The person can float it from Recents.
- **Gemini Live is not on `gemini.google.com`.** The tile is that website. It can offer to open the Gemini app, and that app stays outside the grid.
- **No API keys, proxy, or login server.** The product is the four websites. Do not add a fifth relay adapter.
- **The repo is public.** A signing key, a keystore password, or a built apk must never be committed. 0.1.4 did commit a debug key. That key is retired. The build refuses to sign with certificate SHA-256 `c906b6b243061fb626bbb04b6d1ff5242a796c7be021c3c4435f7079ab4c14ac`. A phone that has 0.1.4 must uninstall it. Do not install 0.1.4.

## How the app is put together

One process. `ConferenceApp` owns one `TileManager`.

On startup the manager adds the camera tile and one web tile each for ChatGPT, Gemini, Claude, and Grok. The cap is six tiles. A web tile's WebView is created once, kept in the manager, and moved between the grid, the full-screen sign-in page, and the pop-out window by `WebViewHost`. Reloading or recreating that WebView drops the session.

All tiles share the default WebView cookie store. One Google sign-in is then visible to every tile. Builds before 0.1.4 used a separate profile per service; those profiles are deleted at startup. Do not bring them back.

`BrowserIdentity` makes the WebView describe itself as the Chromium it is built from: Chromium's reduced User-Agent, and the WebView's own client hints without the "Android WebView" brand. The tile script runs only on `AiService.appHosts`. Account pages load with no script of ours. The earlier build that claimed to be Google Chrome, patched `navigator`, and injected script on Google's page was refused.

A page that calls `window.open` gets a real second WebView, because an account chooser answers through `window.opener`. Downloads are ignored. File pickers are not wired.

`CallGridService` is a foreground service so OxygenOS does not kill a WebView that is listening or playing. `AudioController` keeps the phone in normal audio mode and chooses speaker or earpiece.

## The three modes

The header switches **Grid**, **Text**, and **Turns**. `TileManager.switchMode` is the only place that changes mode.

**Grid** is the conference. Every web tile may listen while the global mic is open. A tile's own mic icon mutes only that tile. Every tile may speak. `MixingAudioManager` grants each WebView's audio-focus request and does not pass a later loss back, so Chromium does not pause the tile that was already talking.

**Text** covers the tiles with `RelayScreen`. The four WebViews stay attached behind the thread, full size, so the sessions keep running. A typed message goes through `RelaySession` to the ChatGPT, Gemini, Grok, and Claude adapters. Each adapter finds the composer, types, sends, and reads the assistant message once it stops changing. Locators live in `SiteAdapters`. The shared script is `ComposerDriver`. There is no agent-browser and no MCP in this repo; driving the signed-in page is the access path. In Text mode every tile's microphone and speaker are muted, so a hidden tile does not start talking. A tile still on a login page cannot relay. The thread says so, and the person signs in from Grid.

**Turns** keeps the tiles visible. Only the current speaker's microphone and speaker are on. Default order is ChatGPT, Gemini, Grok, Claude. `TurnOrderSheet` can drag-reorder that list, or move a row with Up and Down, and can shuffle the order at the start of each new round. `SilenceGate` advances only after that tile's playback has been loud enough, for long enough, and then quiet. A tile that has not started speaking is not skipped. **Next** is the fallback when no playback level arrives. The level meter uses `captureStream` on `<audio>` and `<video>`. Voice that plays only through Web Audio may never show a level, and the turn then waits. Starting a site's voice session is a best-effort click on a button whose label mentions voice, talk, or live.

## Sign-in

Tap **Sign in** on a tile that is on a login wall. The same WebView moves to a full-screen page. Gemini opens Google's sign-in. The other services open their own login page, which has Continue with Google. After one tile finishes, the app opens the next tile that is still on a login wall, unless the person already backed out of that tile.

`LoginUrls` decides login wall, signed-in app, and a sign-in Google refused. Recompute that on page start, page finish, and history updates. A single-page app can finish login with no page load. If Google shows `/signin/rejected` or an OAuth error, the tile offers the service's email login, or Chrome and the Gemini app for Gemini. A pasted magic link may load only on that service's `signInLinkHosts`.

Flush cookies when sign-in ends and when `MainActivity` pauses. Without the flush, a killed process forgets the login.

## Audio rules

- Grant a page's microphone request. If Android has not granted the mic yet, wait while `MainActivity` asks. Denying the request makes the site say the microphone was not granted.
- Mute a tile by switching its captured tracks off, and by muting its media elements. Do not mute by denying the request, and do not reload the page to mute.
- In Grid, leave echo cancellation and noise suppression off, and leave the phone in normal audio mode. Echo cancellation subtracts the speaker from the microphone, and the other tiles are that sound. Communication mode turns echo cancellation back on.
- Do not send WebView audio focus back to the platform `AudioManager`. `MixingAudioManager` is compiled against `hidden-stubs/` because the SDK hides `AudioManager(Context)`.
- On the speaker, an AI can hear the other AIs and itself. That is the conference. Headphones keep the other voices out of the microphone.

## Relay blockers

These are known, and a redesign of a site can add more.

- **ChatGPT.** The composer id and send button change without notice. A login wall or a voice screen hides the text composer.
- **Gemini.** The composer is a custom element. The relay is text only, because Live is not on the website.
- **Grok.** The markup is not stable. The adapter may read the wrong message block until the locators are checked on a signed-in phone.
- **Claude.** The adapter talks to whichever model the signed-in chat already has. It does not switch the model to Claude 4. That picker is not a stable control.
- **Every adapter.** A Cloudflare check on claude.ai or grok.com has to be solved by the person. The reply wait gives up after 45 seconds and shows the adapter's blocker text.

When a locator breaks, change only that adapter in `relay/SiteAdapter.kt`. Keep the driver shared.

## Build and test

```bash
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

JDK 17+ and Android SDK platform 35. The debug apk lands at `app/build/outputs/apk/debug/app-debug.apk`. `local.properties` is gitignored. Do not commit it.

Unit tests cover login URLs, the User-Agent, shared playback, JavaScript string quoting, the four relay adapters, turn order, and the silence gate. Extend the matching test when those rules change.

The signing key is not in the repo and must never be. Do not commit a keystore, a signing password, or a file that holds one, and do not print them in logs or messages. The build reads the key from `CONCALL_KEYSTORE_FILE`, `CONCALL_KEYSTORE_PASSWORD`, `CONCALL_KEY_ALIAS`, and `CONCALL_KEY_PASSWORD`, or from `keystore.properties` in the repo root. README.md, "Signing", has the steps. Without the key the build uses the machine's own debug key. Say which key signed a build when you hand it over. An update installs only when the new apk is signed with the same key as the app already on the phone. Any other key means uninstalling first, and uninstalling deletes every login.

## Shipping a build the phone can install

Builds are not committed. `dist/`, `*.apk`, and `*.aab` are gitignored.

When the app binary changes:

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Push. The **Build** workflow (`.github/workflows/build.yml`) runs the tests and attaches the apk as the `ai-conference-debug` artifact.
3. Read the run summary. It says whether the private key or a throwaway key signed the build. Until the repository secrets exist, CI signs with a throwaway key. That artifact cannot install over the app on the phone.
4. Tell the person which run holds the artifact, and which key signed it. Do not commit an apk or a zip of one. GitHub's file page hangs on a phone, because it malware-scans the apk. A phone download that has worked is a zip on an upload page, signed with the same key as the app already installed.

## Rules that are easy to get wrong

- Keep the WebView identity plain. Do not claim the "Google Chrome" brand, patch `navigator`, invent `window.chrome`, or run any script on an account provider's page.
- Do not give tiles separate WebView profiles again.
- Do not fold an account window back into the tile's own WebView.
- Keep the Google-refusal fallback: email, Chrome, or the native app.
- Do not create a second WebView to refresh a session. Do not destroy or detach a WebView inside `onPageFinished`. Post that work.
- Do not look for Gemini Live on the Gemini website.
- Do not add a relay adapter for any site other than ChatGPT, Gemini, Grok, and Claude.
- In Turns, do not advance just because a tile might have something to say. Wait until the current reply has been heard and then gone quiet.
- Text mode must keep the hidden WebViews attached and resumed. Detaching them pauses the pages the relay is driving.
- File attachments inside tiles are not wired. The download listener is intentionally empty. Do not half-enable either without a real picker and a real save path.

## Where to edit

| Change | File |
| --- | --- |
| Which site a tile opens, native package, paste hosts | `tiles/AiService.kt` |
| Login, signed-in, and refused URL rules | `web/LoginUrls.kt` |
| User-Agent and client hints | `web/BrowserIdentity.kt` |
| WebView, account windows, mic script, playback level | `web/TileWebView.kt` |
| Grid, mode switch, sign-in screen | `ui/ConferenceScreen.kt` |
| The typed thread | `ui/RelayScreen.kt` |
| Turn order sheet | `ui/TurnOrderSheet.kt` |
| Open Chrome or the native app | `web/ChromeSignIn.kt`, `ui/MainActivity.kt` |
| Mic, tile list, sign-in order, paste a link, mode | `tiles/TileManager.kt` |
| Mode names | `ConferenceMode.kt` |
| Text relay adapters and the driver | `relay/SiteAdapter.kt`, `relay/ComposerDriver.kt`, `relay/RelaySession.kt` |
| Turn order and silence endpoint | `turns/TurnOrder.kt`, `turns/SilenceGate.kt` |
| Speaker route | `audio/AudioController.kt` |
| Several tiles speaking at once | `audio/SharedPlayback.kt`, `src/hidden/java/.../MixingAudioManager.java` |
| Pop-out window | `popout/PopOutActivity.kt`, `popout/FreeformLauncher.kt` |
| Keep the session alive | `service/CallGridService.kt` |

Paths in that table are under `app/src/main/java/com/aiconference/app/`, except `MixingAudioManager.java`, which is under `app/src/hidden/java/com/aiconference/app/audio/`.
