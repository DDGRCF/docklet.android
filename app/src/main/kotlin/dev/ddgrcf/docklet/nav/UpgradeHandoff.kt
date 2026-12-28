package dev.ddgrcf.docklet.nav

import dev.ddgrcf.docklet.core.store.DockletDatabase
import java.security.MessageDigest

// Only match a locally cached thread under a pinned bridge. Never guess the latest chat.
internal fun matchesHandoff(expected: String, bridge: String, conversation: String): Boolean {
    if (expected.length != 64 || bridge.isBlank() || conversation.isBlank()) return false
    val bytes = MessageDigest.getInstance("SHA-256").digest("$bridge/$conversation".toByteArray())
    return bytes.toHexString() == expected
}

internal suspend fun findHandoff(
    db: DockletDatabase,
    bridges: Set<String>,
    expected: String,
): AppRoute.SessionRoute? {
    fun route(bridge: String, tool: String, id: String, cwd: String, title: String?): AppRoute.SessionRoute? {
        if (tool != "codex" || cwd.isBlank() || !matchesHandoff(expected, bridge, id)) return null
        return AppRoute.SessionRoute(
            bridgeId = bridge, sid = "_resume_$id", tool = tool, title = title ?: "Codex",
            convId = id, structuredHistory = true, pendingResume = true, resumeCwd = cwd,
        )
    }
    for (bridge in bridges) {
        for (s in db.sessionDao().listByBridge(bridge)) {
            route(bridge, s.tool, s.convId.orEmpty(), s.cwd, s.title)?.let { return it }
        }
        for (h in db.historyDao().listByBridge(bridge)) {
            route(bridge, h.tool, h.convId, h.cwd, h.title)?.let { return it }
        }
    }
    return null
}
