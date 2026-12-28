# Learnings

These are the failures already paid for. Do not repeat them.

## The phone cannot download the build from the GitHub file page

A `.apk` committed to the repo sits in GitHub's malware scan. On a phone that scan hangs and the download never starts. Wrapping the apk in `dist/ai-conference-debug.zip` was necessary and not sufficient: opening that zip from the repository file view still hangs, because the zip contains an apk.

What does download:

- `https://raw.githubusercontent.com/.../dist/ai-conference-debug.zip` returns `application/zip` directly. Confirmed for 0.1.3, 18,028,487 bytes, zip magic `PK`.
- A Gofile share page also works on the phone. The 0.1.2 build was installed from one. The 0.1.3 page is linked from the README.

Tell the user the direct URL. Do not tell them to open the file on github.com.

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

This has not been run on a phone. The build machine has no hardware virtualization; the Android emulator boot-looped under software emulation (API 35 and 36). Google also scores sign-ins per account and device, so a pass for one person is not a pass for all. That is why the refusal path stays: `LoginUrls.isRefused` catches `/signin/rejected` and the OAuth error page, and the tile offers email, Chrome, or the native app.

If Google still refuses on a phone, the next step is evidence, not another guess: run the app on an emulator with `/dev/kvm`, type a nonexistent address on Google's page, and compare identities. Google checks the browser before it looks the account up, so "Couldn't find your Google Account" means the browser passed and `/signin/rejected` means it did not. Swapping the engine for GeckoView is the fallback after that; it adds tens of megabytes to the apk and means rewriting the mic script as a WebExtension.

## An account chooser needs a real window

Forcing `window.open` into the tile's own WebView loses `window.opener`. A chooser that answers with `postMessage` then has nobody to answer, and the login page waits forever. `onCreateWindow` now returns a second WebView, drawn over the tile.

## A login can finish without a page load

A single-page app can move from its login route to the app with `history.pushState`. `onPageFinished` never fires for that, so the sign-in screen would stay open over a signed-in tile. `doUpdateVisitedHistory` does fire, and the login state is recomputed there too.

## Email login has to be large, and the link has to come back

Typing a password in a quarter-screen tile fails in practice. The **Sign in** control reparents the same WebView to full screen so autofill can attach. Autofill does not reliably fire in the small cell.

Claude's mail link, opened from Gmail, lands in Chrome. Claude then shows a code for the original browser. The code can be typed into the page that is still open, and the paste control on the sign-in screen loads an `https` URL only if the host is on that service's allow list. Anything else is rejected. Email is now the fallback for when Google refuses, not the main path.

## A new signing key wipes every login

Each build machine generated its own debug key, so no build could install over the previous one. The person had to uninstall first, and uninstalling deletes the cookies. Every update meant signing in to everything again. `debug.keystore` is now in the repo and `app/build.gradle.kts` signs debug builds with it. 0.1.4 is the last build that needs an uninstall.

## Cookies die if they are not flushed

WebView cookies are not guaranteed to hit disk when the process is killed. `CookieManager.flush()` runs when sign-in finishes and in `onPause`. Skipping it looks like "I logged in and it forgot".

## OxygenOS will not put another app in the grid

The grid is WebViews in one activity on purpose. That sidesteps the one-flexible-window limit, which only applies to real other windows. Pop-out of our own WebView works as a single focus window. Launching the ChatGPT or Gemini app requests freeform and is usually ignored. The recovery is Recents → long-press → Floating window. A long dialog before the launch made that path feel harder. The sign-in button launches immediately and uses a toast for the Recents hint.

## Voice

Four open mics plus the speaker means each model hears the others. Only the selected tile may capture. Headphones are the real fix for crosstalk. Output mute is a DOM mute, not `AudioManager` per tile, because the tiles share one audio session.

## Other traps

- Detaching the WebView inside `onPageFinished` crashes or blanks the tile. Post the return-to-grid.
- Four live WebViews plus CameraX is enough to get the process killed. The foreground service is required, and tiles the user is not using should be removable.
- claude.ai and grok.com sometimes serve a Cloudflare challenge. The person solves it by hand.
- `setDownloadListener` is empty and file choosers are not attached. Attachment buttons in the sites do nothing. Wiring them is a real feature, not a one-line flag.
