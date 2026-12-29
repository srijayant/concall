# Claude

Two different things share this name. The tile is the Claude website inside the app. A coding session in this repo should follow [agent.md](agent.md) and the lessons in [learnings.md](learnings.md).

## The Claude tile

| | |
| --- | --- |
| App after login | `https://claude.ai/new` |
| Sign-in page, with Continue with Google and email | `https://claude.ai/login` |
| Paste is allowed on | `claude.ai`, `anthropic.com` |
| Native app | `com.anthropic.claude` |
| Accent | `#D97757` |

`AiService.CLAUDE` holds those values. `LoginUrls` treats `/login` and `/magic` as the login wall, and `/new`, `/chat`, `/recents`, and `/project` as the signed-in app. The bare `https://claude.ai/` home is not treated as signed in, because a logged-out visit often stops there before redirecting.

"Continue with Google" is the intended path. Whether claude.ai redirects to Google or opens Google in a window of its own, the tile handles both: a redirect loads in the tile, and a window becomes a second WebView over it that can answer the page that opened it. The Google account is the one shared by every tile, so after the first tile this is an account pick, not a password.

If Claude finishes a login with a route change instead of a page load, `doUpdateVisitedHistory` is what notices `/new`.

Email is the fallback when Google refuses. Claude's email login sends a message from `@mail.anthropic.com`.

- If the link opens in this same WebView, the tile signs in.
- If the link opens in Gmail or Chrome, Claude treats that as another browser and shows a code. Type the code on the sign-in page that is still open here.
- Or copy the link and tap the paste control on the sign-in screen. The tile only navigates when the host is `claude.ai` or `anthropic.com`.

claude.ai sometimes shows a Cloudflare check. The person has to solve it in the tile. There is no bypass in this app.

Voice mode on the website is the sound-wave icon in the chat box. The tile has to be allowed to hear, and Claude's speech has to stay audible while another tile is talking. Both of those are app behavior, not something the Claude page can fix.

## A Claude coding session

- Change behavior in the files listed in [agent.md](agent.md). URL policy belongs in `LoginUrls`, with a unit test.
- Leave the browser identity to `BrowserIdentity`. Do not add scripts that patch `navigator` or `window.chrome`, and do not run the tile's script on an account page.
- Do not add an API key for Claude. This app does not call the Anthropic API. The tile is the website.
- Pop-out reparents the same WebView. A Claude voice chat should survive the move. Do not reload on pop-out.
