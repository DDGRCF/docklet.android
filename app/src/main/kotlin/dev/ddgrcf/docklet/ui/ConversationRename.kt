package dev.ddgrcf.docklet.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.core.store.conversationName
import dev.ddgrcf.docklet.data.metadata.MetadataKey
import dev.ddgrcf.docklet.data.metadata.MetadataSync
import dev.ddgrcf.docklet.data.metadata.titleKey
import dev.ddgrcf.docklet.data.metadata.validField
import dev.ddgrcf.docklet.i18n.tr

internal data class RenameConversation(
    val key: MetadataKey, val tool: String, val id: String, val sid: String?, val cwd: String, val name: String,
)

@Composable
internal fun RenameConversationAction(
    tool: String, convId: String?, sid: String?, cwd: String, name: String, edit: (RenameConversation) -> Unit,
) {
    val key = titleKey(tool, convId) ?: return
    SheetActionRow(Icons.Rounded.Edit, tr(R.string.docklet_rename)) {
        edit(RenameConversation(key, tool, convId.orEmpty(), sid, cwd, name))
    }
}

@Composable
internal fun RenameConversationSheet(bridgeId: String, target: RenameConversation, dismiss: () -> Unit) {
    val sync = MetadataSync.forBridge(LocalContext.current, bridgeId)
    val original = remember(sync, target.key) { sync.values.value[target.key] }
    var text by rememberSaveable(bridgeId, target.key.id) { mutableStateOf(original ?: target.name) }
    val trimmed = text.trim()
    val valid = if (trimmed.isEmpty()) original != null else trimmed.validField() &&
        trimmed.conversationName(target.tool, target.cwd, target.sid, target.id) != null &&
        trimmed != (original ?: target.name)
    fun save() {
        if (!valid) return
        sync.edit(mapOf(target.key to trimmed.ifEmpty { null }))
        dismiss()
    }
    ConversationEditSheet(tr(R.string.docklet_rename_conversation), dismiss, ::save, valid) {
        OutlinedTextField(text, { text = it.filterNot { c -> c.isISOControl() }.take(160).dropLastWhile { c -> c.isHighSurrogate() } }, Modifier.fillMaxWidth(),
            singleLine = true, label = { Text(tr(R.string.docklet_conversation_name)) },
            supportingText = { Text(tr(R.string.docklet_conversation_name_reset)) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }))
    }
}
