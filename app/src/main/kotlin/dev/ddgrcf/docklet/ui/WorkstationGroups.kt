package dev.ddgrcf.docklet.ui

import android.content.ClipData
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import dev.ddgrcf.docklet.groups.GroupLayout
import dev.ddgrcf.docklet.groups.GroupMessages
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.groups.AgentGroups
import dev.ddgrcf.docklet.groups.GroupAttachments
import dev.ddgrcf.docklet.groups.GroupFileSuggestion
import dev.ddgrcf.docklet.groups.R as GroupR
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.proto.v1.AgentGroupRequest
import dev.ddgrcf.docklet.proto.v1.AgentGroupResponse
import dev.ddgrcf.docklet.proto.v1.AgentGroupSession
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

// 群组独立持有草稿，主应用注入附件传输和渲染能力。
@Composable
internal fun WorkstationGroups(
    bridge: String,
    request: suspend (AgentGroupRequest) -> AgentGroupResponse,
    attachments: (@Composable (String) -> GroupAttachments)? = null,
    searchFiles: (suspend (cwd: String, query: String) -> List<GroupFileSuggestion>)? = null,
    agentReferencesSupported: Boolean = false,
    openSession: (AgentGroupSession) -> Unit = {},
    projects: ConversationProjectsState = rememberConversationProjects(bridge),
    close: () -> Unit,
) {
    val identities = LocalAgentIdentities.current ?: rememberAgentIdentities(bridge)
    val avatars = remember(bridge, identities) { WorkstationGroupAvatars(bridge, identities) }
    val htmlSession = rememberHtmlSession(bridge)
    AgentGroups(
        bridge, request = { command ->
            val response = request(command)
            currentCoroutineContext().ensureActive()
            projects.accept(response, identities, listing = command.action == "list")
            response
        }, avatars = avatars,
        messages = remember(htmlSession) { WorkstationGroupMessages(htmlSession) },
        layout = GroupLayout(SessionHeaderHeight, ProjectInset, ProjectIconSlot, ProjectGap, DockletThemeExtras.colors.hairline),
        action = { running, ready, send, stop ->
            ComposerTrailingControls(
                isRunning = running, hasPayload = ready, onSend = send, onInterrupt = stop,
                actionDescription = tr(if (running) GroupR.string.group_stop else GroupR.string.group_send),
            )
        },
        rows = { expanded, leading, field, tools, trailing ->
            ComposerRows(expanded, leading, field, tools, trailing)
        },
        attachments = attachments,
        searchFiles = searchFiles,
        agentReferencesSupported = agentReferencesSupported,
        openSession = openSession,
        close = close,
    )
}

private class WorkstationGroupMessages(private val htmlSession: HtmlSession) : GroupMessages {
    override suspend fun scrollToEnd(list: LazyListState, lastIndex: Int) = smoothScrollToListEnd(list, lastIndex)

    @Composable
    override fun Question(text: AnnotatedString) {
        ConversationUserBubble { SelectionContainer { ConversationUserText(text) } }
    }

    @Composable
    override fun Author(name: String, nameModifier: Modifier, avatar: @Composable () -> Unit) {
        ConversationAuthor(name, avatar, nameModifier = nameModifier)
    }

    @Composable
    override fun Body(text: String, annotate: (String) -> AnnotatedString) {
        val scope = rememberCoroutineScope()
        val clipboard = LocalClipboard.current
        CompositionLocalProvider(LocalMarkdownInlineText provides annotate) {
            MarkdownContent(
                htmlSession = htmlSession, md = text, textColor = MaterialTheme.colorScheme.onBackground, cacheDocument = false,
                onCopyCode = { code ->
                    scope.launch {
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(tr(R.string.docklet_code), code)))
                    }
                },
            )
        }
    }

    @Composable
    override fun Actions(text: String, name: String, selected: Boolean, reply: (() -> Unit)?) {
        val scope = rememberCoroutineScope()
        val clipboard = LocalClipboard.current
        MessageActionRow(
            shareText = text,
            copyContentDescription = tr(R.string.docklet_copy_response),
            quoteContentDescription = tr(R.string.docklet_quote_reply),
            onCopy = {
                scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(name, text))) }
            },
            onQuote = null,
            afterCopy = {
                if (reply != null) MessageActionItem(
                    icon = Icons.Rounded.AlternateEmail, label = tr(GroupR.string.group_reply_short),
                    contentDescription = tr(GroupR.string.group_reply_member, name), highlighted = selected, onClick = reply,
                )
            },
        )
    }
}
