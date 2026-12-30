package dev.ddgrcf.docklet.data.metadata

import dev.ddgrcf.docklet.core.store.HistoryEntity
import dev.ddgrcf.docklet.core.store.SessionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ConversationNamesTest {
    @Test fun renameFollowsConversationAndResetRevealsLatestNativeName() {
        val key = requireNotNull(titleKey("codex", "42"))
        val live = SessionEntity("bridge", "sid", "codex", "/workspace", "原始", "42", true, 1, 1)
        val history = HistoryEntity("bridge", "42", "codex", "/workspace", "历史", null, 1, "sid")
        val renamed = ConversationNames(mapOf(key to "手机"))
        assertEquals("手机", renamed.apply(live.copy(sid = "new")).title)
        assertEquals("手机", renamed.apply(history).title)
        assertEquals("原始", renamed.apply(live.copy(tool = "pi")).title)
        assertEquals("历史", renamed.apply(history.copy(convId = "43")).title)
        val cleared = ConversationNames(mapOf(key to null))
        assertSame(live, cleared.apply(live))
        assertEquals("新原名", cleared.apply(history.copy(title = "新原名")).title)
    }

    @Test fun temporaryAndInvalidKeysNeverEnterSyncQueue() {
        for (id in listOf(null, "", "_pending_1", "id\n", "名".repeat(342))) {
            assertNull(titleKey("codex", id))
        }
        assertNull(titleKey("", "1"))
        assertEquals("5:codex:c:a:b", titleKey("codex", "a:b")?.id)
    }
}
