package dev.ddgrcf.docklet.service

import dev.ddgrcf.docklet.DockletApp
import dev.ddgrcf.docklet.core.relay.ConnectionState
import dev.ddgrcf.docklet.core.store.SecretPrefs
import dev.ddgrcf.docklet.data.SessionActivityState
import dev.ddgrcf.docklet.proto.v1.RuntimeRequest
import dev.ddgrcf.docklet.proto.v1.RuntimeRequestKind
import dev.ddgrcf.docklet.proto.v1.Session
import dev.ddgrcf.docklet.proto.v1.SessionActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
class AgentEventNotifierTest {
    @Test
    fun onlyUnseenCompletionsAreMarkedAndOpeningOneDoesNotClearAnother() {
        var viewing = false
        val registry = LiveSessionActivityRegistry { bridge, sid -> viewing && bridge == "b" && sid == "s" }
        val idle = Session(id = "s", tool = "codex", live = true, activity = SessionActivity.SESSION_ACTIVITY_IDLE)
        fun unseen(key: String) = registry.liveActivities.value.getValue(key).unseenCompletion
        registry.seedFromSessions("b", listOf(idle))
        assertFalse(unseen("b:s"))
        registry.onConfigUpdated("b:s", true)
        registry.onSessionUpdated("b:s", idle)
        registry.seedFromSessions("b", listOf(idle))
        assertTrue(unseen("b:s"))
        registry.onConfigUpdated("other:s", true)
        registry.onConfigUpdated("other:s", false)
        registry.markViewed("b:s")
        assertTrue(unseen("other:s"))
        assertFalse(unseen("b:s"))
        viewing = true
        registry.onConfigUpdated("b:s", true)
        registry.onConfigUpdated("b:s", false)
        assertFalse(unseen("b:s"))
        registry.onConfigUpdated("other:s", true)
        assertFalse(unseen("other:s"))
        registry.onConfigUpdatedRich("other:s", false, groupManaged = true)
        assertFalse(unseen("other:s"))
    }

    @Test
    fun lateNotificationFailureCannotReplaceAResolvedOrReplayedQuestion() {
        val registry = LiveSessionActivityRegistry()
        val key = "b:s"
        val question = RuntimeRequest(request_id = "q", kind = RuntimeRequestKind.RUNTIME_REQUEST_KIND_USER_INPUT)
        registry.onRuntimeRequest(key, question)
        registry.registerApprovalNotif(key, "q", 41)
        val first = checkNotNull(registry.notice(key, "q"))
        registry.startRequestSnapshot(key)
        registry.onRuntimeRequest(key, question)
        registry.registerApprovalNotif(key, "q", 41, deadlineMs = 100)
        val replay = checkNotNull(registry.notice(key, "q"))
        assertFalse(registry.canReportFailure(key, "q", first, 90))
        assertTrue(registry.canReportFailure(key, "q", replay, 90))
        assertFalse(registry.canReportFailure(key, "q", replay, 100))
        registry.onRuntimeRequest(key, question.copy(resolved = true))
        assertFalse(registry.canReportFailure(key, "q", replay, 90))
    }

    @Test
    fun reconnectDropsOnlyOldRequestNotificationsForThisSession() {
        val registry = LiveSessionActivityRegistry()
        val approval = RuntimeRequest(request_id = "p", kind = RuntimeRequestKind.RUNTIME_REQUEST_KIND_APPROVAL)
        for (key in listOf("b:s", "b:other")) {
            registry.onConfigUpdated(key, true)
            registry.onRuntimeRequest(key, approval)
        }
        registry.registerApprovalNotif("b:s", "p", 41)
        registry.registerApprovalNotif("b:other", "p", 42)
        assertEquals(listOf(41), registry.startRequestSnapshot("b:s"))
        assertEquals(SessionActivityState.WORKING, registry.liveActivities.value["b:s"]?.state)
        assertEquals(SessionActivityState.APPROVAL, registry.liveActivities.value["b:other"]?.state)
        assertEquals(42, registry.removeApprovalNotif("b:other", "p"))
        registry.onRuntimeRequest("b:s", approval)
        assertEquals(SessionActivityState.APPROVAL, registry.liveActivities.value["b:s"]?.state)
        registry.onRuntimeRequest("b:s", approval.copy(resolved = true))
        assertEquals(SessionActivityState.WORKING, registry.liveActivities.value["b:s"]?.state)
    }

    @Test
    fun requestTitleShowsStatusWithoutLeakingOrRepeatingSession() {
        assertEquals("待回答 · 排查超时", eventTitle("待回答", "排查超时", "pi", true))
        assertEquals("待审批", eventTitle("待审批", "私密项目", "codex", false))
        assertEquals("已完成", eventTitle("已完成", "Codex", "codex", true))
        assertEquals("已完成 · docklet", eventTitle("已完成", "codex · docklet", "codex", true))
        assertEquals("排查掉帧", "Pi · 排查掉帧".notificationTitle("pi", "运行中"))
        assertEquals("Codex 登录失败", "Codex 登录失败".notificationTitle("codex", "运行中"))
        assertEquals("Pi · 登录失败", "Pi · 登录失败".notificationTitle("codex", "运行中"))
    }

    @Test
    fun liveNotificationShowsOneTitleAndRespectsPreviewPreference() {
        val row = LiveSessionHeadline("b:s", "b", "s", "pi", "/repo", "修复投屏", "读取文件", SessionActivityState.WORKING, 1)
        val summary = LiveWorkSummary(workingCount = 1, sessions = listOf(row))
        assertEquals("修复投屏" to "读取文件", summary.notificationCopy(true))
        assertEquals("运行中" to "点按查看会话", summary.notificationCopy(false))
        val approval = row.copy(state = SessionActivityState.APPROVAL, statusText = "读取文件")
        assertEquals("2 个任务" to "修复投屏 · 待审批 · 读取文件",
            summary.copy(approvalCount = 1, sessions = listOf(approval, row)).notificationCopy(true))
        assertEquals("", mapOf("b" to "电脑").notificationHost("b"))
        assertEquals("电脑", mapOf("b" to "电脑", "a" to "笔记本").notificationHost("b"))
    }

    @Test
    fun confirmedTurnSurvivesDraftEndAndMetadataButOnlyCompletesOnce() {
        val registry = LiveSessionActivityRegistry()
        val key = "b:s"
        registry.onConfigUpdated(key, true)
        registry.onDraft(key, true, "执行中")
        registry.onDraft(key, false, "")
        assertEquals(SessionActivityState.WORKING, registry.liveActivities.value[key]?.state)
        assertFalse(registry.onSessionUpdated(key, Session(id = "s", title = "标题")))
        assertTrue(registry.onConfigUpdated(key, false))
        assertFalse(registry.onSessionUpdated(key, Session(id = "s", activity = SessionActivity.SESSION_ACTIVITY_IDLE)))
    }

    @Test
    fun groupOwnershipMutesBothCompletionPathsUntilDetached() {
        val registry = LiveSessionActivityRegistry()
        val key = "b:s"
        val idle = Session(id = "s", activity = SessionActivity.SESSION_ACTIVITY_IDLE, group_managed = true)
        for (text in listOf("NO_REPLY", "NO_REPLY_END", "已核对", "")) {
            registry.onConfigUpdatedRich(key, true, groupManaged = true)
            val update = registry.onSessionUpdatedRich(key, idle.copy(last_reply_preview = text))
            assertTrue(update.turnCompleted)
            assertFalse(update.notifyCompletion)
            assertEquals(SessionActivityState.IDLE, registry.liveActivities.value[key]?.state)
            assertFalse(registry.onConfigUpdatedRich(key, false, groupManaged = true).notifyCompletion)
        }
        registry.onConfigUpdatedRich(key, true, groupManaged = true)
        assertFalse(registry.onConfigUpdatedRich(key, false, groupManaged = true).notifyCompletion)
        assertFalse(registry.onSessionUpdatedRich(key, idle).notifyCompletion)

        // 解除最后一个群关联后继续复用同一订阅，不追发以前的结束事件。
        assertFalse(registry.onConfigUpdatedRich(key, false, groupManaged = false).notifyCompletion)
        registry.onConfigUpdated(key, true)
        assertTrue(registry.onSessionUpdatedRich(key, idle.copy(
            group_managed = false, last_reply_preview = "讨论 NO_REPLY 的含义",
        )).notifyCompletion)
        assertFalse(registry.onConfigUpdatedRich(key, false).notifyCompletion)
        registry.onConfigUpdated(key, true)
        assertTrue(registry.onConfigUpdatedRich(key, false).notifyCompletion)
    }

    @Test
    fun groupOwnershipHidesIndividualWorkButPreservesRequestsAndOtherBridges() {
        val registry = LiveSessionActivityRegistry()
        val key = "b:s"
        val member = Session(
            id = "s", tool = "pi", live = true, group_managed = true,
            activity = SessionActivity.SESSION_ACTIVITY_WORKING,
        )
        registry.seedFromSessions("b", listOf(member))
        assertTrue(registry.suppressOfflineAlert(key, "pi", "turn_completed"))
        assertFalse(registry.suppressOfflineAlert(key, "codex", "turn_completed"))
        assertFalse(registry.suppressOfflineAlert(key, "pi", "approval"))
        assertFalse(registry.suppressOfflineAlert(key, "pi", "question"))
        registry.onConfigUpdated("other:s", true)
        assertEquals("other:s", registry.liveWorkSummary().primarySession?.key)
        assertEquals(1, registry.liveWorkSummary().workingCount)
        assertEquals(SessionActivityState.WORKING, registry.liveActivities.value[key]?.state)
        val approval = RuntimeRequest(request_id = "r", kind = RuntimeRequestKind.RUNTIME_REQUEST_KIND_APPROVAL)
        registry.onRuntimeRequest(key, approval)
        assertEquals(1, registry.liveWorkSummary().approvalCount)
        registry.onRuntimeRequest(key, approval.copy(resolved = true))
        val question = RuntimeRequest(request_id = "q", kind = RuntimeRequestKind.RUNTIME_REQUEST_KIND_USER_INPUT)
        registry.onRuntimeRequest(key, question)
        assertEquals(1, registry.liveWorkSummary().inputCount)
        registry.onRuntimeRequest(key, question.copy(resolved = true))
        val error = registry.onSessionUpdatedRich(key, member.copy(activity = SessionActivity.SESSION_ACTIVITY_ERROR))
        assertTrue(error.enteredError)
        assertFalse(error.notifyError)
        assertEquals(0, registry.liveWorkSummary().errorCount)
        registry.onSessionUpdatedRich(key, member.copy(group_managed = false))
        assertFalse(registry.suppressOfflineAlert(key, "pi", "turn_completed"))
        assertEquals(2, registry.liveWorkSummary().workingCount)
    }

    @Test
    fun offlinePreferencesAndWorkLockFollowState() {
        val prefs = SecretPrefs(notifyTurnSilent = true, notifyApprovals = false)
        assertEquals(DockletApp.CHANNEL_AGENT_TURN_SILENT, prefs.offlineChannel("turn_completed"))
        assertEquals(DockletApp.CHANNEL_AGENT_ERROR, prefs.offlineChannel("error"))
        assertNull(prefs.offlineChannel("question"))
        assertNull(prefs.offlineChannel("approval"))
        assertNull(prefs.copy(notifyErrors = false).offlineChannel("error"))
        assertNull(prefs.copy(notifyTurnCompleted = false).offlineChannel("turn_completed"))
        assertFalse(needsWorkLock(ConnectionState.CONNECTED, 0))
        assertFalse(needsWorkLock(ConnectionState.OFFLINE, 2))
        assertTrue(needsWorkLock(ConnectionState.CONNECTED, 1))
    }

    @Test
    fun expandedRowsPrioritizeRequestsAndKeepFullCounts() {
        val registry = LiveSessionActivityRegistry()
        repeat(8) { registry.onConfigUpdated("b:s$it", true) }
        registry.onRuntimeRequest("b:s0", RuntimeRequest(request_id = "r", kind = RuntimeRequestKind.RUNTIME_REQUEST_KIND_APPROVAL))
        val summary = registry.liveWorkSummary()
        assertEquals(4, summary.sessions.size)
        assertEquals(7, summary.workingCount)
        assertEquals("b:s0", summary.primarySession?.key)
    }

    @Test
    fun foregroundCountsAndStaleApprovalsStayScopedToBridge() {
        val registry = LiveSessionActivityRegistry()
        registry.onConfigUpdated("b2:s", true)
        registry.onConfigUpdated("b1:s", true)
        registry.onRuntimeRequest("b1:s", RuntimeRequest(request_id = "r", kind = RuntimeRequestKind.RUNTIME_REQUEST_KIND_APPROVAL))
        registry.registerApprovalNotif("b1:s", "r", 42)
        assertEquals("1 待审批 · 1 运行中", registry.liveWorkSummary().countLabel())
        assertEquals(listOf(42), registry.seedFromSessions("b1", emptyList())["b1:s"])
        assertEquals("b2:s", registry.liveWorkSummary().primarySession?.key)
    }

    @Test
    fun sessionUpdatedIdleClearsStuckRunningState() {
        val registry = LiveSessionActivityRegistry()
        registry.seedFromSessions(
            "b1",
            listOf(
                Session(
                    id = "agy:1",
                    tool = "agy",
                    cwd = "/repo/docklet",
                    live = true,
                    activity = SessionActivity.SESSION_ACTIVITY_WORKING,
                    status_text = "运行 bash",
                ),
            ),
        )
        assertEquals(
            SessionActivityState.WORKING,
            registry.liveActivities.value["b1:agy:1"]?.state,
        )

        val outcome = registry.onSessionUpdatedRich(
            "b1:agy:1",
            Session(
                id = "agy:1",
                tool = "agy",
                live = true,
                activity = SessionActivity.SESSION_ACTIVITY_IDLE,
                status_text = "",
                last_reply_preview = "已完成全部单测验证",
            ),
        )
        assertTrue(outcome.turnCompleted)
        assertEquals("已完成全部单测验证", outcome.lastReplyPreview)
        assertEquals("/repo/docklet", outcome.cwd)
        val after = registry.liveActivities.value["b1:agy:1"]
        assertEquals(SessionActivityState.IDLE, after?.state)
        assertEquals("", after?.statusText)
    }

    @Test
    fun draftActiveAndInactiveTransitionsUpdateExternalActivityImmediately() {
        val registry = LiveSessionActivityRegistry()
        registry.seedFromSessions(
            "b1",
            listOf(
                Session(
                    id = "claude:1",
                    tool = "claude",
                    live = true,
                    activity = SessionActivity.SESSION_ACTIVITY_IDLE,
                ),
            ),
        )
        assertEquals(
            SessionActivityState.IDLE,
            registry.liveActivities.value["b1:claude:1"]?.state,
        )

        registry.onDraft("b1:claude:1", active = true, status = "正在运行 edit_file…")
        val working = registry.liveActivities.value["b1:claude:1"]
        assertEquals(SessionActivityState.WORKING, working?.state)
        assertEquals("正在运行 edit_file…", working?.statusText)

        registry.onDraft("b1:claude:1", active = false, status = "")
        val idle = registry.liveActivities.value["b1:claude:1"]
        assertEquals(SessionActivityState.IDLE, idle?.state)
        assertEquals("", idle?.statusText)

        assertFalse(
            registry.onSessionUpdated(
                "b1:claude:1",
                Session(id = "claude:1", live = true, activity = SessionActivity.SESSION_ACTIVITY_IDLE),
            ),
        )
    }

    @Test
    fun errorEdgeOnlyFiresAfterSessionInitializedAndSummaryPrioritizesApproval() {
        val registry = LiveSessionActivityRegistry()
        // Initial replay already in ERROR must not trigger a fresh alert edge.
        val initialErr = registry.onSessionUpdatedRich(
            "b1:codex:1",
            Session(
                id = "codex:1",
                tool = "codex",
                live = true,
                activity = SessionActivity.SESSION_ACTIVITY_ERROR,
                status_text = "旧异常",
            ),
        )
        assertFalse(initialErr.enteredError)

        // Transitioning IDLE -> ERROR must emit enteredError.
        registry.onSessionUpdatedRich(
            "b1:codex:1",
            Session(
                id = "codex:1",
                tool = "codex",
                live = true,
                activity = SessionActivity.SESSION_ACTIVITY_WORKING,
            ),
        )
        val freshErr = registry.onSessionUpdatedRich(
            "b1:codex:1",
            Session(
                id = "codex:1",
                tool = "codex",
                live = true,
                activity = SessionActivity.SESSION_ACTIVITY_ERROR,
                status_text = "进程意外退出",
            ),
        )
        assertTrue(freshErr.enteredError)
        assertEquals("进程意外退出", freshErr.errorDetail)

        // Repeated ERROR update must not re-fire.
        val dupErr = registry.onSessionUpdatedRich(
            "b1:codex:1",
            Session(
                id = "codex:1",
                tool = "codex",
                live = true,
                activity = SessionActivity.SESSION_ACTIVITY_ERROR,
                status_text = "进程意外退出",
            ),
        )
        assertFalse(dupErr.enteredError)

        // 即使工具相同，也只按 Bridge 确认的请求编号移除。
        registry.seedFromSessions(
            "b1",
            listOf(
                Session(id = "codex:1", tool = "codex", live = true, activity = SessionActivity.SESSION_ACTIVITY_ERROR),
                Session(id = "agy:2", tool = "agy", live = true, activity = SessionActivity.SESSION_ACTIVITY_WORKING),
            ),
        )
        val req1 = RuntimeRequest(request_id = "r1", kind = RuntimeRequestKind.RUNTIME_REQUEST_KIND_APPROVAL, tool_name = "command", title = "Run ls")
        val req2 = RuntimeRequest(request_id = "r2", kind = RuntimeRequestKind.RUNTIME_REQUEST_KIND_APPROVAL, tool_name = "command", title = "Run pwd")
        registry.onRuntimeRequest("b1:agy:2", req1)
        registry.registerApprovalNotif("b1:agy:2", "r1", 2001)
        registry.onRuntimeRequest("b1:agy:2", req2)
        registry.registerApprovalNotif("b1:agy:2", "r2", 2002)

        val summary = registry.liveWorkSummary()
        assertEquals(1, summary.approvalCount)
        assertEquals(1, summary.errorCount)
        assertEquals("b1:agy:2", summary.primarySession?.key)

        registry.onRuntimeRequest("b1:agy:2", req1.copy(resolved = true))
        assertEquals(2001, registry.removeApprovalNotif("b1:agy:2", "r1"))
        assertEquals(SessionActivityState.APPROVAL, registry.liveActivities.value["b1:agy:2"]?.state)
        assertEquals(2002, registry.removeApprovalNotif("b1:agy:2", "r2"))
        registry.onRuntimeRequest("b1:agy:2", req2.copy(resolved = true))
        assertEquals(SessionActivityState.WORKING, registry.liveActivities.value["b1:agy:2"]?.state)
    }

    @Test
    fun offlinePushPayloadParsingHandlesValidAndFallbackInputs() {
        val parsed = UnifiedPushReceiver.parseOfflinePushPayload(
            """{"v":1,"kind":"approval","bridge_id":"b-1","bridge_name":"linux-box","sid":"codex:9","tool":"codex","ts":1760000000,"extra":"ignored"}""",
        )
        assertEquals(1, parsed.v)
        assertEquals("approval", parsed.kind)
        assertEquals("b-1", parsed.bridge_id)
        assertEquals("linux-box", parsed.bridge_name)
        assertEquals("codex:9", parsed.sid)
        assertEquals("codex", parsed.tool)
        assertEquals(1760000000L, parsed.ts)

        val plainText = UnifiedPushReceiver.parseOfflinePushPayload("plain wakeup")
        assertEquals("turn_completed", plainText.kind)
        assertEquals("", plainText.bridge_id)

        val brokenJson = UnifiedPushReceiver.parseOfflinePushPayload("{not valid json")
        assertEquals("turn_completed", brokenJson.kind)
    }

    @Test
    fun ntfyStreamLineYieldsEnvelopeAndSkipsNonMessages() {
        val message = NtfySubscriber.parseNtfyLine(
            """{"id":"ABC123","time":1760000000,"event":"message","topic":"t","message":"{\"v\":1,\"kind\":\"approval\",\"bridge_id\":\"b-1\",\"bridge_name\":\"linux-box\",\"sid\":\"codex:9\",\"tool\":\"codex\",\"ts\":1760000000}"}""",
        )
        assertNotNull(message)
        assertEquals("ABC123", message!!.id)
        assertEquals("approval", message.payload.kind)
        assertEquals("b-1", message.payload.bridge_id)
        assertEquals("codex:9", message.payload.sid)

        // Control events must not raise an alert nor advance the cursor.
        assertNull(NtfySubscriber.parseNtfyLine("""{"id":"K1","event":"keepalive","topic":"t"}"""))
        assertNull(NtfySubscriber.parseNtfyLine("""{"id":"O1","event":"open","topic":"t"}"""))
        assertNull(NtfySubscriber.parseNtfyLine("""{"id":"C1","event":"message_clear","topic":"t","sequence_id":"x"}"""))
        // A hand-published human message on the same topic is not our envelope.
        assertNull(NtfySubscriber.parseNtfyLine("""{"id":"M1","event":"message","topic":"t","message":"hello"}"""))
        assertNull(NtfySubscriber.parseNtfyLine("not json"))
    }
}
