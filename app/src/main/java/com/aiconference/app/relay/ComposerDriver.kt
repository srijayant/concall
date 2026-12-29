package com.aiconference.app.relay

/**
 * The shared sequence every adapter runs inside its WebView.
 * Locators come from the adapter. This file is the driver, not a scraper of one site.
 */
object ComposerDriver {

    fun sendScript(adapter: SiteAdapter, text: String): String {
        val payload = JsStrings.quote(text)
        return """
            (function() {
              ${helpers(adapter)}
              var composer = first(composers);
              if (!composer) return JSON.stringify({ ok: false, error: "composer not found" });
              var before = assistantText();
              typeInto(composer, $payload);
              var send = first(sendButtons);
              if (send) send.click();
              else composer.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));
              return JSON.stringify({ ok: true, before: before });
            })();
        """.trimIndent()
    }

    fun probeScript(adapter: SiteAdapter, before: String): String {
        val baseline = JsStrings.quote(before)
        return """
            (function() {
              ${helpers(adapter)}
              var text = assistantText();
              var busy = busySignals.some(function(sel) { return !!document.querySelector(sel); });
              var changed = text.length > 0 && text !== $baseline;
              return JSON.stringify({ text: text, busy: busy, changed: changed });
            })();
        """.trimIndent()
    }

    private fun helpers(adapter: SiteAdapter): String {
        fun arr(values: List<String>) = values.joinToString(",", "[", "]") { JsStrings.quote(it) }
        return """
              var composers = ${arr(adapter.composers)};
              var sendButtons = ${arr(adapter.sendButtons)};
              var assistantSelectors = ${arr(adapter.assistantMessages)};
              var busySignals = ${arr(adapter.busySignals)};
              function first(list) {
                for (var i = 0; i < list.length; i++) {
                  var el = document.querySelector(list[i]);
                  if (el) return el;
                }
                return null;
              }
              function typeInto(el, text) {
                el.focus();
                if (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT') {
                  var proto = el.tagName === 'TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
                  var setter = Object.getOwnPropertyDescriptor(proto, 'value').set;
                  setter.call(el, text);
                  el.dispatchEvent(new Event('input', { bubbles: true }));
                } else {
                  el.textContent = text;
                  el.dispatchEvent(new InputEvent('input', { bubbles: true, data: text, inputType: 'insertText' }));
                }
              }
              function assistantText() {
                for (var i = 0; i < assistantSelectors.length; i++) {
                  var nodes = document.querySelectorAll(assistantSelectors[i]);
                  if (nodes.length) {
                    var last = nodes[nodes.length - 1];
                    var text = (last.innerText || last.textContent || '').trim();
                    if (text) return text;
                  }
                }
                return '';
              }
        """.trimIndent()
    }
}
