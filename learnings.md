# Learnings

These are the failures already paid for. Do not repeat them.

## The phone cannot download a build from the GitHub file page

A `.apk` committed to the repo sits in GitHub's malware scan. On a phone that scan hangs and the download never starts. Wrapping the apk in a zip did not help on the repository file view, because the zip contains an apk. The `raw.githubusercontent.com` URL of that zip did download, and so did a Gofile share page.

Builds are no longer committed at all; the signing section below says why. The **Build** workflow attaches the apk to its run as an artifact. Downloading that artifact on the phone has not been tried. If it fails there, share a build signed with the private key through an upload page instead.

## Nothing on the phone can lend its login

"The ChatGPT app is already signed in, use that" is not available to any app. Android keeps each app's session inside that app.

- Auth Tab and Custom Tabs cannot hand a session back. Those APIs return the redirect URL only for a scheme or host we own, verified with Digital Asset Links. We do not own chatgpt.com, claude.ai, grok.com, or google.com. Changing `redirect_uri` fails Google's client check.
- Chrome's cookies cannot be read from the app, and should not be.
- `AccountManager.getAuthToken(account, "weblogin:…")` used to turn the phone's Google account into a signed-in WebView. Google closed that to third-party apps years ago; the returned URL carries `uberauth=WILL_NOT_SIGN_IN`.
- Passkeys reach a WebView only if the site lists the app in its asset links, or the credential provider trusts the app as a browser. Neither applies.
- Credential Manager's "Sign in with Google" returns a token for our own client ID. ChatGPT, Claude, and Grok accept tokens for theirs.

So the tiles need one sign-in of their own. The design goal is that it is one: a Google account entered once, in a cookie store every tile shares.

## Google sign-in in a tile: what the refused build did wrong

Builds up to 0.1.3 were refused by Google ("This browser or app may not be secure") and ended up cancelling every navigation to `accounts.google.com`. That build's identity contradicted itself in four ways:

- The User-Agent dropped `; wv` and `Version/4.0` but kept the device model and the `Build/…` token. Chrome no longer sends either.
- The client hints claimed the brand "Google Chrome".
- A script defined `navigator.webdriver` as an own property of `navigator`. Hiding it that way is itself what automation does.
- A script invented `window.chrome`, wrapped `getUserMedia`, and replaced `window.open`, on Google's page as on every other.

0.1.4 follows what a WebView-based browser does instead. DuckDuckGo for Android is open source and is a WebView: it sends Chromium's reduced User-Agent (`Linux; Android 10; K`, `Chrome/<major>.0.0.0`), keeps the WebView's own client hints, and swaps only the "Android WebView" brand. `BrowserIdentity` does the same and drops that brand. Published measurements from an Electron browser point the same way: Google passed its honest Chromium identity and rejected the same engine when it claimed to be Google Chrome. No script runs on account pages.

A later phone run signed in to ChatGPT, Gemini, and Claude inside the tiles. Google still scores sign-ins per account and device, so a pass for one person is not a pass for all. That is why the refusal path stays: `LoginUrls.isRefused` catches `/signin/rejected` and the OAuth error page, and the tile offers email, Chrome, or the native app. The build machine has no hardware virtualization; the Android emulator boot-looped under software emulation (API 35 and 36).

If Google still refuses on a phone, the next step is evidence, not another guess: run the app on an emulator with `/dev/kvm`, type a nonexistent address on Google's page, and compare identities. Google checks the browser before it looks the account up, so "Couldn't find your Google Account" means the browser passed and `/signin/rejected` means it did not. Swapping the engine for GeckoView is the fallback after that; it adds tens of megabytes to the apk and means rewriting the mic script as a WebExtension.

## An account chooser needs a real window

Forcing `window.open` into the tile's own WebView loses `window.opener`. A chooser that answers with `postMessage` then has nobody to answer, and the login page waits forever. `onCreateWindow` now returns a second WebView, drawn over the tile.

## A login can finish without a page load

A single-page app can move from its login route to the app with `history.pushState`. `onPageFinished` never fires for that, so the sign-in screen would stay open over a signed-in tile. `doUpdateVisitedHistory` does fire, and the login state is recomputed there too.

## Email login has to be large, and the link has to come back

Typing a password in a quarter-screen tile fails in practice. The **Sign in** control reparents the same WebView to full screen so autofill can attach. Autofill does not reliably fire in the small cell.

Claude's mail link, opened from Gmail, lands in Chrome. Claude then shows a code for the original browser. The code can be typed into the page that is still open, and the paste control on the sign-in screen loads an `https` URL only if the host is on that service's allow list. Anything else is rejected. Email is now the fallback for when Google refuses, not the main path.

## A new signing key wipes every login, and a public one gives the app away

Each build machine generated its own debug key, so no build could install over the previous one. The person had to uninstall first, and uninstalling deletes the cookies. Every update meant signing in to everything again.

0.1.4 fixed that the wrong way. It committed `debug.keystore` and its passwords, and this repo is public. Anyone could then sign an apk that Android accepts as an update to the installed app, and that app holds the Google and AI-service sessions. 0.1.4 was also committed as `dist/ai-conference-debug.zip` and uploaded to a Gofile page.

That key is retired. It is still in the git history, so it stays public. The build refuses to sign with it, 0.1.4 must not be installed, and a phone that has 0.1.4 must uninstall it.

The fix that keeps both properties is one private key outside the repo: `keystore.properties` or environment variables on a build machine, repository secrets in GitHub Actions. README.md, "Signing", has the steps. A machine without the key still builds, with its own debug key.

## Cookies die if they are not flushed

WebView cookies are not guaranteed to hit disk when the process is killed. `CookieManager.flush()` runs when sign-in finishes and in `onPause`. Skipping it looks like "I logged in and it forgot".

## OxygenOS will not put another app in the grid

The grid is WebViews in one activity on purpose. That sidesteps the one-flexible-window limit, which only applies to real other windows. Pop-out of our own WebView works as a single focus window. Launching the ChatGPT or Gemini app requests freeform and is usually ignored. The recovery is Recents → long-press → Floating window. A long dialog before the launch made that path feel harder. The sign-in button launches immediately and uses a toast for the Recents hint.

## Voice

On the phone, ChatGPT and Grok could talk, and only one of them was audible at a time. Each WebView asks Android for exclusive audio focus. The next tile to speak pauses the one already talking. Chromium's `AudioFocusDelegate` says two instances cannot hold focus together. `MixingAudioManager` grants each request and does not pass a later loss back to the WebView, so both keep playing and the phone mixes them. A later phone run confirmed the person could hear more than one tile at once.

The single-mic rule also meant the AIs could not hear each other. Every tile may listen now. On the speaker an AI hears the others and itself. Output mute is a DOM mute, not `AudioManager` per tile, because the tiles share one audio session.

Opening every mic was not enough. On the phone the person could hear every tile and talk to every tile, and the tiles still could not hear each other. Voice capture turns on echo cancellation, which subtracts whatever the speaker is playing from the microphone. The other AIs are exactly that sound. The tile's `getUserMedia` wrapper now asks for `echoCancellation: false` and `noiseSuppression: false`. `AudioController` stays in normal mode, because communication mode turns echo cancellation back on. Headphones make this worse, not better: they keep the other voices out of the microphone. Whether the AIs hear each other after that change has not been confirmed on the phone.

## Pressing send in the same script as typing misses the button

The first relay typed and looked for the send button in one script. ChatGPT shows that button only after it has noticed the text, so there was nothing to press. The driver now types, then tries the button every 300 ms, and falls back to the Enter key. This follows from how the script ran, not from a phone run.

## What the first phone run of the text relay showed

0.2.1, 29 December 2026. All four sign-ins worked and Gemini's answer was read. ChatGPT's page stayed empty: the message was never typed or sent. Grok answered, but the answer was not read. Claude's answer began with a heading meant only for screen readers.

0.2.2 answers each of these. The driver takes only visible elements, because ChatGPT's page can hold a hidden decoy text box. It checks that the box holds the text before pressing send and tries another way of typing if not. It reads a message without hidden headings and buttons, and it falls back to what the page looks like when a locator misses. The new locators come from public code, and the driver was tested on mock pages, not on the live sites.

## Grok only keeps nearby messages in the page

0.2.3 on the phone: ChatGPT, Gemini and Claude answered and replied to each other. Grok got each message, but its answer was still not read. Public notes from people who inspected grok.com in December 2026 say it draws the chat as a recycled list, with only the rows near the visible part present. A long message on a phone screen pushes the answer out of that part, so there was nothing to find. 0.2.4 scrolls to the end before each read, orders messages by position, and compares message ids, because two answers can have the same words. The old driver fails and the new one passes on a mock page built that way. This is not confirmed on the live site.

## A hidden label can look like the answer

0.2.5 on the phone: ChatGPT's bubble said only "ChatGPT said:", or stayed on "is writing" after the page had finished. The locator `[data-conversation-role='assistant']` matches a hidden heading, not the reply. 0.2.4 had also added a fallback that read hidden text, which turned that heading into an answer. 0.2.6 uses the reply bodies of the page versions reported in December 2026, never that heading, and waits longer for the text to settle when the page gave no sign of writing. Claude's line about what it is thinking was read as part of its answer and is now skipped. Tested on mock pages only.

## Voice turns are not phone-tested

0.1.8 added Turns mode. It has not been run on a phone. A site redesign can hide the composer, and voice that plays only through Web Audio may never produce a playback level. Until a signed-in phone run says otherwise, treat the adapter locators and the silence gate as unproven.

Enforcing the old rule by denying the page's microphone request failed on the phone. Nobody tapped the tile's voice icon first; they pressed the mic button in ChatGPT and Claude, the request was denied, and the sites said "microphone access wasn't granted". The request is granted. Denying it is still the wrong way to mute a tile.

## Gemini Live is not on the website

Google's Android help page says Gemini Live is not available in the Gemini web app. The tile loads `gemini.google.com`, so there is no Live button to turn on. Live stays in the Gemini app, which Android will not draw inside a tile.

## Other traps

- Detaching the WebView inside `onPageFinished` crashes or blanks the tile. Post the return-to-grid.
- Four live WebViews plus CameraX is enough to get the process killed. The foreground service is required, and tiles the user is not using should be removable.
- claude.ai and grok.com sometimes serve a Cloudflare challenge. The person solves it by hand.
- `setDownloadListener` is empty and file choosers are not attached. Attachment buttons in the sites do nothing. Wiring them is a real feature, not a one-line flag.
