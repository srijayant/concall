# Architecture

One Android process. One grid. No server.

```
MainActivity
  ConferenceScreen          Compose UI: grid, text thread, turns, sign-in, add sheet
  TileManager               tile list, WebView pool, mode, which mic is live
    TileWebViewFactory      one WebView per AI tile
    CameraTile              CameraX preview, not a WebView
    RelaySession            types one message into each hidden tile and reads the reply
    TurnOrder, SilenceGate  who speaks, and when that reply has gone quiet
  AudioController           speaker vs earpiece for the mixed output
  CallGridService           foreground service so OxygenOS does not kill the call
  PopOutActivity            reparents one WebView into its own task
  ChromeSignIn              Custom Tab, the fallback when Google refuses
```

Package `com.aiconference.app`. `minSdk` 26, `targetSdk` 35. Version is in `app/build.gradle.kts`.

## Grid

`ConferenceApp` creates one `TileManager` for the process. On startup the manager adds the camera tile and one web tile per `AiService` entry: ChatGPT, Gemini, Claude, Grok. The cap is six tiles (`TileManager.MAX_TILES`).

A tile is either `WEB` or `CAMERA`. Web tiles never hold a second WebView. `TileManager.webViews` creates the view on first use and keeps it across recomposition, rotation (`configChanges` is set), and pop-out.

`WebViewHost` moves that view between parents. The view was built with a `MutableContextWrapper`, so the base context swaps to the current activity and back to the application when detached. That is what lets a Claude or ChatGPT session keep its scroll position and voice chat when it pops out.

`PopOutActivity` is a separate task (`documentLaunchMode=always`, its own affinity). Stock OxygenOS shows one flexible window, so opening a second pop-out finishes the first. The grid cell then shows "bring back".

Native ChatGPT / Gemini / Claude / Grok apps are launched beside the grid, never inside it. `FreeformLauncher` asks for freeform bounds and `LAUNCH_ADJACENT`. OxygenOS usually opens them full screen anyway. The user turns that into a floating window from Recents.

## WebView

`TileWebViewFactory` enables JavaScript, DOM storage, third-party cookies, and autofill. All tiles use the default WebView profile, so they share one cookie store. A Google account signed in on one tile is signed in on all of them. Builds before 0.1.4 used one profile per service; those are deleted at startup.

`BrowserIdentity` makes the WebView describe itself as the Chromium it is built from: Chromium's reduced User-Agent, and the WebView's own client hints without the "Android WebView" brand. The tile's script (mic gate, output mute) is added only on the service's own hosts (`AiService.appHosts`). Account pages load with no script of ours.

The first URL is `emailLoginUrl` when the service has one, otherwise `url`. A saved session redirects into the product. Gemini has no login page of its own, so it loads `https://gemini.google.com/app`.

Navigation stays in the tile. `http`/`https` load normally. `intent:` and `android-app:` are rewritten to an https fallback or dropped. `target=_blank` links are forced into the same view. A `window.open` call gets a real second WebView, held in `TileManager.popups` and drawn over the tile by `WebTile`, because an account chooser returns its answer through `window.opener`. It closes when the page closes it, or from the **Close window** control. Downloads are ignored. File uploads are not implemented.

## Sign-in

`LoginUrls` decides three things from a URL: login wall, signed-in app, and a sign-in Google refused. Google, Apple, and Microsoft account pages count as a login wall for every service. Gemini counts as one until the cookie store holds a Google session, since Gemini opens signed out rather than redirecting.

The grid shows **Sign in** on a login wall. That reparents the same WebView into a full-screen page and, unless a login page is already showing, loads `AiService.signInUrl`: the service's login page, or Google's for Gemini. An account window opened from the grid switches to the full-screen page by itself.

The state is recomputed on page start, page finish, and history updates. The last one matters: a single-page app can finish a login with a client-side route change and no page load. After a login wall has been seen, a signed-in URL ends the sign-in. The return is posted, not done inside the callback. `TileManager.onSignedIn` then reloads a Gemini tile that was waiting for Google and opens the next tile still on a login wall, skipping tiles the person already backed out of.

If Google answers with `/signin/rejected` or an OAuth error page, the tile shows that and offers the service's email login, or Chrome and the native app for Gemini.

## Audio

Every tile plays into the app's audio session, so the others are heard together. Chromium asks for exclusive audio focus per WebView, and the next tile to speak pauses the one already talking. `ConferenceApp` answers WebView's audio-focus calls with `MixingAudioManager`, which grants focus and does not deliver a later loss, so Android mixes the streams. `MixingAudioManager` is compiled against `hidden-stubs/` because the platform constructor is hidden from the SDK.

Every web tile may capture while the global mic is open. An injected script wraps `getUserMedia`, turns echo cancellation and noise suppression off, and toggles track `enabled`. It also mutes `<audio>` / `<video>` for output mute. That avoids reloading the page. Echo cancellation stays off because it subtracts the speaker from the microphone, which is exactly the sound of the other tiles. A page that asks for the microphone is granted it. If that tile was muted, the request unmutes it. Denying the request made the sites report a blocked microphone. If Android has not granted the microphone yet, the request waits while `MainActivity` asks. A tile's mic icon mutes only that tile.

`AudioController` keeps the device in normal mode and picks the output device: built-in speaker, or clear it for the earpiece. Communication mode would turn echo cancellation back on. It does not mute a tile.

## Process lifetime

`CallGridService` is a foreground service of type camera, microphone, and media playback, limited to the permissions actually granted. It exists because OxygenOS kills a background WebView that is playing or listening. The notification brings `MainActivity` back.

Camera preview is CameraX in `CameraTile`, front camera by default. It is a participant tile, not the AI's camera.

## Modes

The header switches **Grid**, **Text**, and **Turns**. Grid is the tile conference. Text covers the tiles with one thread: `RelaySession` drives the ChatGPT, Gemini, Grok, and Claude WebViews through `SiteAdapters` and `ComposerDriver`, then tags each reply. The WebViews stay attached behind the thread so the sessions keep running. Turns leaves the tiles visible. Only the current speaker's microphone and speaker are on. `SilenceGate` advances only after that tile's playback has been heard and then quiet. **Next** is the fallback when no level arrives. The order sheet can drag-reorder the four speakers, and random mode reshuffles each new round.

## What is not here

No accounts of our own, no tokens, no Firebase, no websocket between the AIs. They hear each other only through the room speaker and the phone microphone. Gemini Live is not part of that: Google does not ship Live in the Gemini web app. Chrome's cookie jar is not the WebView's cookie jar, and neither is any native app's session. Being signed in to Chrome or to the ChatGPT app does not sign a tile in.
