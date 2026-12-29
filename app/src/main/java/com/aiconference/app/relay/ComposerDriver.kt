package com.aiconference.app.relay

/**
 * The script every adapter runs inside its page. The adapter's locators are
 * tried first. When a site has renamed something, the script falls back to
 * what a person would look for: the text box at the bottom, the button that
 * says send, and the words that follow the message.
 */
object ComposerDriver {

    /** Ways to put text in a box. Editors differ in which one they notice. */
    enum class Way { PASTE, LINES, RAW }

    /** Some sites turn a long paste into an attachment, so long text is entered by line first. */
    private const val LONG_PASTE = 2500

    fun waysFor(text: String): List<Way> =
        if (text.length <= LONG_PASTE) listOf(Way.PASTE, Way.LINES, Way.RAW)
        else listOf(Way.LINES, Way.RAW, Way.PASTE)

    /** What is on the page before sending: `{n, text}` of the newest answer, and how many messages are the person's. */
    fun beforeScript(adapter: SiteAdapter, text: String) = script(adapter, text, "before()")

    /** Types without sending. `{state}` is "typed" or "none" when there is no text box. */
    fun typeScript(adapter: SiteAdapter, text: String, way: Way) =
        script(adapter, text, "type(${JsStrings.quote(way.name)})")

    /**
     * Presses send if the text is in the box. `{state}` is "pressed", "held"
     * (no button is ready), "empty" (the text is not in the box), or "none".
     */
    fun pressScript(adapter: SiteAdapter, text: String, orEnter: Boolean) =
        script(adapter, text, "press($orEnter)")

    /** The newest answer: `{text, busy, changed, sent}`. */
    fun probeScript(adapter: SiteAdapter, text: String, before: String) =
        script(adapter, text, "probe($before)")

    /** Presses the page's own stop button, if it is writing. */
    fun stopScript(adapter: SiteAdapter) = script(adapter, "", "stop()")

    /** The page's structure around the text box, with no conversation text, for finding out why a send failed. */
    fun describeScript(adapter: SiteAdapter) = script(adapter, "", "describe()")

    private fun script(adapter: SiteAdapter, text: String, call: String): String {
        fun arr(values: List<String>) = values.joinToString(",", "[", "]") { JsStrings.quote(it) }
        return """
            (function() {
              var composers = ${arr(adapter.composers)};
              var sendButtons = ${arr(adapter.sendButtons)};
              var assistantSelectors = ${arr(adapter.assistantMessages)};
              var userSelectors = ${arr(adapter.userMessages)};
              var busySignals = ${arr(adapter.busySignals)};
              var notTheAnswer = ${arr(adapter.notTheAnswer)};
              var message = ${JsStrings.quote(text)};
              $LIBRARY
              return JSON.stringify($call);
            })();
        """.trimIndent()
    }

    private const val LIBRARY = """
              function squash(s) { return (s || '').replace(/[\s\u200b\ufeff]+/g, ''); }
              var wanted = squash(message);
              function visible(el) {
                var r = el.getBoundingClientRect();
                if (r.width < 2 || r.height < 2) return false;
                var s = getComputedStyle(el);
                return s.visibility !== 'hidden' && s.display !== 'none';
              }
              function all(sel) {
                try { return Array.prototype.slice.call(document.querySelectorAll(sel)); } catch (e) { return []; }
              }
              function pick(list, ok) {
                for (var i = 0; i < list.length; i++) {
                  var found = all(list[i]).filter(function(el) { return visible(el) && (!ok || ok(el)); });
                  if (found.length) return found[0];
                }
                return null;
              }
              function editable(el) { return el.tagName === 'TEXTAREA' || el.tagName === 'INPUT' || el.isContentEditable; }
              function composer() {
                var named = pick(composers, editable);
                if (named) return named;
                var boxes = all('textarea,[contenteditable="true"]').filter(visible);
                boxes.sort(function(a, b) { return b.getBoundingClientRect().bottom - a.getBoundingClientRect().bottom; });
                return boxes[0] || null;
              }
              function isField(el) { return el.tagName === 'TEXTAREA' || el.tagName === 'INPUT'; }
              function boxText(el) { return isField(el) ? el.value : el.innerText; }
              function holds(el) {
                var has = squash(boxText(el));
                return wanted.length > 0 && has.length >= wanted.length * 0.9 && has.indexOf(wanted.slice(0, 40)) >= 0;
              }
              function selectAll(el) {
                var range = document.createRange();
                range.selectNodeContents(el);
                var sel = window.getSelection();
                sel.removeAllRanges();
                sel.addRange(range);
              }
              function type(way) {
                var el = composer();
                if (!el) return { state: 'none' };
                if (holds(el)) return { state: 'typed' };
                el.focus();
                if (isField(el)) {
                  var proto = el.tagName === 'TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
                  Object.getOwnPropertyDescriptor(proto, 'value').set.call(el, message);
                  el.dispatchEvent(new InputEvent('input', { bubbles: true, data: message, inputType: 'insertText' }));
                  el.dispatchEvent(new Event('change', { bubbles: true }));
                  return { state: 'typed' };
                }
                selectAll(el);
                if (way === 'PASTE') {
                  var data = new DataTransfer();
                  data.setData('text/plain', message);
                  el.dispatchEvent(new ClipboardEvent('paste', { clipboardData: data, bubbles: true, cancelable: true }));
                } else if (way === 'LINES') {
                  message.split('\n').forEach(function(line, i) {
                    if (i > 0) document.execCommand('insertLineBreak');
                    if (line) document.execCommand('insertText', false, line);
                  });
                } else {
                  el.textContent = message;
                  el.dispatchEvent(new InputEvent('input', { bubbles: true, data: message, inputType: 'insertText' }));
                }
                return { state: 'typed' };
              }
              function label(el) {
                return ((el.getAttribute('aria-label') || '') + ' ' + (el.getAttribute('data-testid') || '') + ' ' + (el.title || '')).toLowerCase();
              }
              function enabled(el) { return !el.disabled && el.getAttribute('aria-disabled') !== 'true'; }
              function sendButton(box) {
                var named = pick(sendButtons, function(el) { return enabled(el) && !/stop|voice|dictat/.test(label(el)); });
                if (named) return named;
                for (var up = box.parentElement, i = 0; up && i < 6; up = up.parentElement, i++) {
                  var found = Array.prototype.slice.call(up.querySelectorAll('button')).filter(function(el) {
                    return visible(el) && enabled(el) && /\b(send|submit)\b/.test(label(el).replace(/-/g, ' '));
                  });
                  if (found.length) return found[found.length - 1];
                }
                return null;
              }
              function press(orEnter) {
                var box = composer();
                if (!box) return { state: 'none' };
                if (!holds(box)) return { state: 'empty' };
                var button = sendButton(box);
                if (button) { button.click(); return { state: 'pressed' }; }
                if (!orEnter) return { state: 'held' };
                box.focus();
                ['keydown', 'keypress', 'keyup'].forEach(function(kind) {
                  box.dispatchEvent(new KeyboardEvent(kind, { key: 'Enter', code: 'Enter', keyCode: 13, which: 13, bubbles: true, cancelable: true }));
                });
                return { state: 'pressed' };
              }

              // Reads a message the way it looks: no buttons, no screen-reader-only
              // headings, and line breaks where the page has them.
              function hidden(el, style) {
                if (el.getAttribute('aria-hidden') === 'true' || style.display === 'none' || style.visibility === 'hidden') return true;
                if (/(^|\s)(sr-only|visually-hidden|cdk-visually-hidden)(\s|$)/.test(el.getAttribute('class') || '')) return true;
                if (style.position !== 'absolute') return false;
                var r = el.getBoundingClientRect();
                return r.width <= 1.5 && r.height <= 1.5;
              }
              function readInto(node, out, pre) {
                if (node.nodeType === 3) {
                  out.push(pre ? node.nodeValue : node.nodeValue.replace(/\s+/g, ' '));
                  return;
                }
                if (node.nodeType !== 1) return;
                var tag = node.tagName.toUpperCase();
                if (/^(BUTTON|SCRIPT|STYLE|SVG|TEXTAREA|INPUT|NOSCRIPT|TEMPLATE)$/.test(tag)) return;
                if (/^(button|status)$/.test(node.getAttribute('role') || '') || node.isContentEditable) return;
                if (notTheAnswer.some(function(sel) { return node.matches(sel); })) return;
                if (tag === 'BR') { out.push('\n'); return; }
                var style = getComputedStyle(node);
                if (hidden(node, style)) return;
                var gap = /^(P|H[1-6]|PRE|UL|OL|TABLE|BLOCKQUOTE)$/.test(tag) ? '\n\n' : (/^(block|flex|grid|list-item|table-row)$/.test(style.display) ? '\n' : '');
                out.push(gap);
                if (tag === 'LI') {
                  var list = node.parentElement;
                  out.push(list && list.tagName === 'OL'
                    ? (Array.prototype.indexOf.call(list.children, node) + (list.start || 1)) + '. ' : '• ');
                }
                var before = out.length;
                for (var c = node.firstChild; c; c = c.nextSibling) readInto(c, out, pre || tag === 'PRE');
                if (tag === 'LI') while (before < out.length && /^\s*$/.test(out[before])) out[before++] = '';
                if (tag === 'TD' || tag === 'TH') out.push('  ');
                out.push(gap);
              }
              function read(el) {
                var out = [];
                readInto(el, out, false);
                // Some pages animate the words in a way that looks hidden. Then take what the browser shows.
                var text = out.join('');
                if (/^[•\s]*$/.test(text)) text = '';
                // Not when it holds a heading or a label: those are often there before the answer is.
                if (!text.trim() && !el.closest('.sr-only') && !el.querySelector('.sr-only,h1,h2,h3,h4,h5,h6') &&
                    !notTheAnswer.some(function(sel) { return el.matches(sel) || el.querySelector(sel); })) text = el.innerText || '';
                return text.replace(/[ \t]+\n/g, '\n')
                  .replace(/\n{3,}/g, '\n\n').trim();
              }

              function mine() { return userSelectors.reduce(function(n, sel) { return Math.max(n, all(sel).length); }, 0); }
              function answers() {
                for (var i = 0; i < assistantSelectors.length; i++) {
                  var found = all(assistantSelectors[i]).filter(function(el) {
                    if (userSelectors.some(function(u) { try { return !!el.closest(u); } catch (e) { return false; } })) return false;
                    var t = squash(read(el));
                    return t.length > 0 && (!wanted || t !== wanted);
                  });
                  var shown = found.filter(visible);
                  if (shown.length) found = shown;
                  // Pages that recycle rows do not keep them in reading order.
                  if (found.length) return found.sort(function(a, b) { return a.getBoundingClientRect().top - b.getBoundingClientRect().top; });
                }
                return [];
              }
              // Which message this is, where the page says so.
              function idOf(el) {
                for (var up = el, i = 0; up && i < 8; up = up.parentElement, i++) {
                  var id = up.getAttribute('data-message-id') || up.getAttribute('data-chatgpt-selection-message-id') || up.getAttribute('data-turn-key') || up.getAttribute('data-plane-row') || (/^response-/.test(up.id) ? up.id : '');
                  if (id) return id;
                }
                return '';
              }
              // Long chats only keep the messages near the visible part in the page.
              function toEnd() {
                var from = null;
                userSelectors.concat(assistantSelectors).some(function(sel) { var f = all(sel); from = f[f.length - 1] || null; return !!from; });
                for (var up = from || document.querySelector('[data-testid="chat-transcript-scroller"]'); up && up !== document.body; up = up.parentElement) {
                  if (up.scrollHeight > up.clientHeight + 4 && /auto|scroll/.test(getComputedStyle(up).overflowY)) {
                    up.scrollTop = up.scrollHeight;
                    return;
                  }
                }
              }
              function myTop() {
                var tops = [];
                if (wanted) userSelectors.forEach(function(sel) {
                  all(sel).forEach(function(el) {
                    if (squash(el.textContent).indexOf(wanted.slice(0, 200)) >= 0) tops.push(el.getBoundingClientRect().top);
                  });
                });
                return tops.length ? Math.max.apply(null, tops) : null;
              }
              function stop() {
                var button = pick(busySignals, function(el) { return el.tagName === 'BUTTON'; }) || all('button').filter(function(el) {
                  return /^stop\b/.test((el.getAttribute('aria-label') || '').toLowerCase()) && visible(el);
                })[0];
                if (button) button.click();
                return { state: button ? 'stopped' : 'idle' };
              }
              // No locator matched: whatever comes after the person's own message.
              function afterMine() {
                if (!wanted) return '';
                var box = composer(), last = null;
                all('main *, body *').forEach(function(el) {
                  if (box && (el.contains(box) || box.contains(el))) return;
                  if (el.closest('nav,aside,button,a')) return;
                  if (el.textContent.length > message.length * 2 + 200) return;
                  if (squash(el.textContent) === wanted && visible(el)) last = el;
                });
                for (var up = last; up && up !== document.body; up = up.parentElement) {
                  var text = '';
                  for (var s = up.nextElementSibling; s; s = s.nextElementSibling) {
                    if (box && s.contains(box)) break;
                    text += '\n' + read(s);
                  }
                  if (text.trim()) return text.trim();
                }
                return '';
              }
              function before() {
                toEnd();
                var found = answers();
                var newest = found[found.length - 1];
                return { n: found.length, text: found.length ? read(found[found.length - 1]) : '', mine: mine(), id: newest ? idOf(newest) : '', follow: found.length ? '' : afterMine() };
              }
              function probe(was) {
                toEnd();
                var found = answers();
                var text = '', changed = false;
                if (found.length) {
                  var newest = found[found.length - 1], id = idOf(newest), top = myTop();
                  text = read(newest);
                  changed = found.length > was.n || text !== was.text || (!!id && !!was.id && id !== was.id);
                  // An answer above my message is an old one.
                  if (top !== null && newest.getBoundingClientRect().top < top) changed = false;
                }
                if (!changed) {
                  var follow = found.length ? '' : afterMine();
                  if (follow && follow !== was.follow) { text = follow; changed = true; }
                }
                var busy = !!pick(busySignals) || all('button').some(function(el) {
                  return /^stop\b/.test((el.getAttribute('aria-label') || '').toLowerCase()) && visible(el);
                });
                var box = composer();
                return { text: text, busy: busy, changed: changed, sent: mine() > was.mine || !box || !holds(box) };
              }
              function describe() {
                function sketch(el) {
                  var r = el.getBoundingClientRect(), names = [];
                  for (var i = 0; i < el.attributes.length; i++) if (/^data-/.test(el.attributes[i].name)) names.push(el.attributes[i].name);
                  return el.tagName.toLowerCase() + (el.id ? '#' + el.id : '') + ' .' + (el.getAttribute('class') || '').slice(0, 60)
                    + ' [' + names.slice(0, 6).join(' ') + '] testid=' + el.getAttribute('data-testid')
                    + ' ' + Math.round(r.width) + 'x' + Math.round(r.height) + (visible(el) ? '' : ' hidden');
                }
                var box = composer(), near = box;
                for (var i = 0; near && near.parentElement && i < 5; i++) near = near.parentElement;
                var ids = {};
                all('[data-testid]').forEach(function(el) {
                  var id = el.getAttribute('data-testid').replace(/[0-9a-f-]{8,}|\d+/g, '*');
                  ids[id] = (ids[id] || 0) + 1;
                });
                return {
                  path: location.hostname + location.pathname.replace(/[0-9a-f-]{8,}/g, '*'),
                  boxes: all('textarea,[contenteditable="true"]').map(sketch),
                  buttons: near ? Array.prototype.slice.call(near.querySelectorAll('button')).map(function(el) {
                    return sketch(el) + ' label=' + el.getAttribute('aria-label') + (enabled(el) ? '' : ' disabled');
                  }) : [],
                  answers: assistantSelectors.map(function(sel) { return sel + ' = ' + all(sel).length; }),
                  mine: userSelectors.map(function(sel) { return sel + ' = ' + all(sel).length; }),
                  testids: ids
                };
              }
    """
}
