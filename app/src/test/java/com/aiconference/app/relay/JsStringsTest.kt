package com.aiconference.app.relay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JsStringsTest {
    @Test
    fun quotesAndNewlinesCannotBreakOutOfTheScript() {
        val quoted = JsStrings.quote("say \"hi\"\n</script>")
        assertEquals("\"say \\\"hi\\\"\\n\\u003c/script>\"", quoted)
    }

    @Test
    fun everyAdapterHasAComposerAndAReplyLocator() {
        SiteAdapters.all.forEach { adapter ->
            assertTrue(adapter.service.label, adapter.composers.isNotEmpty())
            assertTrue(adapter.service.label, adapter.sendButtons.isNotEmpty())
            assertTrue(adapter.service.label, adapter.assistantMessages.isNotEmpty())
        }
        assertEquals(4, SiteAdapters.all.size)
    }
}
