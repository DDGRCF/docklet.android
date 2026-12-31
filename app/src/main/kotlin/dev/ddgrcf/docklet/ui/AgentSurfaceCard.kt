package dev.ddgrcf.docklet.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.ui.runtime.RequestCardButtonMinHeight
import dev.ddgrcf.docklet.ui.runtime.RequestCardButtonShape
import dev.ddgrcf.docklet.ui.runtime.RequestCardIconBadge
import dev.ddgrcf.docklet.ui.runtime.RequestCardSecondaryButton
import dev.ddgrcf.docklet.ui.runtime.RequestCardShape
import dev.ddgrcf.docklet.ui.runtime.RequestCountdown
import dev.ddgrcf.docklet.ui.runtime.RequestHeaderIconButton
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import dev.ddgrcf.docklet.vm.RuntimeAnswerInput
import dev.ddgrcf.docklet.vm.RuntimeQuestionUi
import dev.ddgrcf.docklet.vm.RuntimeRequestUi

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AgentSurfaceCard(
    request: RuntimeRequestUi,
    modifier: Modifier,
    submit: (List<RuntimeAnswerInput>, Boolean) -> Unit,
    expandSignal: Int = 0,
) {
    val form = remember(request) { A2uiForm.parse(request) }
    val colors = MaterialTheme.colorScheme
    val extras = DockletThemeExtras.colors
    val view = LocalView.current

    var collapsed by rememberSaveable(request.requestId) { mutableStateOf(false) }
    var expandedSheet by rememberSaveable(request.requestId) { mutableStateOf(false) }
    var lastSignal by rememberSaveable(request.requestId) { mutableStateOf(expandSignal) }

    LaunchedEffect(expandSignal) {
        if (expandSignal != lastSignal) {
            lastSignal = expandSignal
            collapsed = false
        }
    }

    val fields = remember(request, form) {
        if (form == null) emptyList() else request.questions.dropLast(1)
    }
    val filledCount = fields.count { q ->
        !request.selections[q.id].isNullOrEmpty() || !request.custom[q.id].isNullOrBlank()
    }
    val summaryTitle = remember(request, form) {
        form?.ordered
            ?.firstOrNull { it.type == "Text" && it.properties["variant"] == "h2" }
            ?.properties?.get("text")?.toString()
            ?.takeIf { it.isNotBlank() }
            ?: request.title.takeIf { it.isNotBlank() }
            ?: ""
    }.ifBlank { tr(R.string.chat_interactive_form) }

    @Composable
    fun FormBody(bodyModifier: Modifier) {
        val currentForm = form ?: return
        val bodyNodes = remember(currentForm) { currentForm.ordered.filter { it.type != "Button" } }
        Column(
            modifier = bodyModifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
        ) {
            bodyNodes.forEachIndexed { index, node ->
                if (index > 0) {
                    val prev = bodyNodes[index - 1]
                    val tightTitlePair = prev.type == "Text" &&
                        prev.properties["variant"] == "h2" &&
                        node.type == "Text" &&
                        node.properties["variant"] != "h2"
                    Spacer(Modifier.height(if (tightTitlePair) 4.dp else 14.dp))
                }
                when (node.type) {
                    "Text" -> {
                        val variant = node.properties["variant"]
                        Text(
                            text = node.properties["text"].toString(),
                            style = when (variant) {
                                "h2" -> MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = (-0.2).sp,
                                )
                                "caption" -> MaterialTheme.typography.bodySmall
                                else -> MaterialTheme.typography.bodyMedium
                            },
                            color = if (variant == "caption") colors.onSurfaceVariant else colors.onSurface,
                        )
                    }
                    "Divider" -> HorizontalDivider(thickness = 0.5.dp, color = extras.hairline)
                    "TextField", "ChoicePicker" -> AgentField(request, request.questions.first { it.id == node.id })
                }
            }
        }
    }

    @Composable
    fun FormFooter(footerModifier: Modifier = Modifier) {
        val currentForm = form
        if (currentForm == null) {
            if (!request.dismissible) return
            HorizontalDivider(thickness = 0.5.dp, color = extras.hairline)
            Row(
                modifier = footerModifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RequestCardSecondaryButton(
                    label = tr(R.string.docklet_cancel),
                    onClick = {
                        DockletHaptics.tick(view)
                        submit(emptyList(), true)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            return
        }

        val actionNodes = remember(currentForm) { currentForm.ordered.filter { it.type == "Button" } }
        if (actionNodes.isEmpty() && !request.dismissible) return

        val actionOptions = request.questions.last().options
        fun triggerAction(nodeId: String, primary: Boolean) {
            val now = System.currentTimeMillis()
            currentForm.event(nodeId, now)?.let { event ->
                if (primary) DockletHaptics.click(view) else DockletHaptics.tick(view)
                currentForm.respond(event, now, submit)
            }
        }

        HorizontalDivider(thickness = 0.5.dp, color = extras.hairline)
        if (actionNodes.size <= 2) {
            Row(
                modifier = footerModifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (request.dismissible) {
                    TextButton(
                        onClick = {
                            DockletHaptics.tick(view)
                            submit(emptyList(), true)
                        },
                        shape = RequestCardButtonShape,
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier.defaultMinSize(minHeight = RequestCardButtonMinHeight),
                    ) {
                        Text(
                            text = tr(R.string.docklet_cancel),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                if (actionNodes.size == 2) {
                    val secondary = actionNodes[1]
                    val button = actionOptions.first { it.id == secondary.id }
                    val enabled = request.validAnswers(currentForm.answers(secondary.id))
                    RequestCardSecondaryButton(
                        label = button.label,
                        enabled = enabled,
                        onClick = { triggerAction(secondary.id, primary = false) },
                        modifier = Modifier
                            .weight(0.78f)
                            .testTag("agent_action_${secondary.id}"),
                    )
                }
                if (actionNodes.isNotEmpty()) {
                    val primary = actionNodes[0]
                    val button = actionOptions.first { it.id == primary.id }
                    val enabled = request.validAnswers(currentForm.answers(primary.id))
                    Button(
                        onClick = { triggerAction(primary.id, primary = true) },
                        enabled = enabled,
                        shape = RequestCardButtonShape,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = RequestCardButtonMinHeight)
                            .testTag("agent_action_${primary.id}"),
                    ) {
                        Text(button.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        } else {
            val primary = actionNodes[0]
            val secondaries = actionNodes.drop(1)
            Column(
                modifier = footerModifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    secondaries.forEach { node ->
                        val button = actionOptions.first { it.id == node.id }
                        val enabled = request.validAnswers(currentForm.answers(node.id))
                        RequestCardSecondaryButton(
                            label = button.label,
                            enabled = enabled,
                            onClick = { triggerAction(node.id, primary = false) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("agent_action_${node.id}"),
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (request.dismissible) {
                        TextButton(
                            onClick = {
                                DockletHaptics.tick(view)
                                submit(emptyList(), true)
                            },
                            shape = RequestCardButtonShape,
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            modifier = Modifier.defaultMinSize(minHeight = RequestCardButtonMinHeight),
                        ) {
                            Text(
                                text = tr(R.string.docklet_cancel),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                    val button = actionOptions.first { it.id == primary.id }
                    val enabled = request.validAnswers(currentForm.answers(primary.id))
                    Button(
                        onClick = { triggerAction(primary.id, primary = true) },
                        enabled = enabled,
                        shape = RequestCardButtonShape,
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = RequestCardButtonMinHeight)
                            .testTag("agent_action_${primary.id}"),
                    ) {
                        Text(button.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    if (expandedSheet && form != null) {
        DockletSheet(onDismissRequest = { expandedSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RequestCardIconBadge(
                        icon = Icons.Rounded.Tune,
                        tint = colors.primary,
                        containerColor = colors.primaryContainer.copy(alpha = 0.7f),
                    )
                    Text(
                        text = tr(R.string.chat_interactive_form),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    RequestCountdown(request.deadlineMs)
                    RequestHeaderIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = tr(R.string.docklet_close),
                        onClick = {
                            DockletHaptics.tick(view)
                            expandedSheet = false
                        },
                        modifier = Modifier.testTag("close_agent_surface_sheet"),
                    )
                }
                FormBody(bodyModifier = Modifier.weight(1f, fill = false))
                FormFooter(footerModifier = Modifier.padding(bottom = 8.dp))
            }
        }
    }

    if (collapsed && form != null) {
        Surface(
            onClick = {
                DockletHaptics.tick(view)
                collapsed = false
            },
            modifier = modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("agent_surface_collapsed_pill"),
            shape = RoundedCornerShape(14.dp),
            color = colors.surfaceContainerLow,
            border = BorderStroke(0.5.dp, colors.primary.copy(alpha = 0.65f)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 13.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                RequestCardIconBadge(
                    icon = Icons.Rounded.Tune,
                    tint = colors.primary,
                    containerColor = colors.primaryContainer.copy(alpha = 0.7f),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = summaryTitle,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = if (fields.isNotEmpty()) {
                            tr(R.string.chat_form_progress_tap_to_continue, filledCount, fields.size)
                        } else {
                            tr(R.string.chat_form_tap_to_expand)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                RequestCountdown(request.deadlineMs)
                Icon(
                    imageVector = Icons.Rounded.ExpandLess,
                    contentDescription = tr(R.string.chat_expand_form_card),
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        return
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("agent_surface"),
        shape = RequestCardShape,
        color = colors.surface,
        border = BorderStroke(1.dp, extras.hairline),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                RequestCardIconBadge(
                    icon = Icons.Rounded.Tune,
                    tint = colors.primary,
                    containerColor = colors.primaryContainer.copy(alpha = 0.7f),
                )
                Text(
                    text = tr(R.string.chat_interactive_form),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                RequestCountdown(request.deadlineMs)
                if (form != null) {
                    RequestHeaderIconButton(
                        icon = Icons.Rounded.OpenInFull,
                        contentDescription = tr(R.string.chat_expand_form_full_screen),
                        onClick = {
                            DockletHaptics.tick(view)
                            expandedSheet = true
                        },
                        modifier = Modifier.testTag("agent_surface_expand"),
                    )
                    RequestHeaderIconButton(
                        icon = Icons.Rounded.ExpandMore,
                        contentDescription = tr(R.string.chat_collapse_form_card),
                        onClick = {
                            DockletHaptics.tick(view)
                            collapsed = true
                        },
                        modifier = Modifier.testTag("agent_surface_collapse"),
                    )
                }
            }

            if (form == null) {
                Text(
                    text = tr(R.string.chat_invalid_surface),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                )
                FormFooter()
                return@Column
            }

            FormBody(bodyModifier = Modifier.weight(1f, fill = false))
            FormFooter()
        }
    }
}

@Composable
private fun AgentField(request: RuntimeRequestUi, question: RuntimeQuestionUi) {
    val id = question.id
    val colors = MaterialTheme.colorScheme
    val extras = DockletThemeExtras.colors
    val view = LocalView.current

    if (question.options.isEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(
                text = question.question,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurfaceVariant,
            )
            OutlinedTextField(
                value = request.custom[id].orEmpty(),
                onValueChange = { if (it.toByteArray().size <= 4096) request.custom[id] = it },
                placeholder = {
                    Text(
                        text = tr(R.string.docklet_enter_an_answer),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant.copy(alpha = 0.65f),
                    )
                },
                textStyle = MaterialTheme.typography.bodyMedium,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colors.surface,
                    unfocusedContainerColor = colors.surfaceContainerLow,
                    focusedBorderColor = colors.primary,
                    unfocusedBorderColor = extras.hairline,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .sessionEditor(keepVisible = true)
                    .testTag("agent_field_$id"),
                maxLines = 4,
            )
        }
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = question.question,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (question.multiSelect) {
                Text(
                    text = tr(R.string.docklet_multiple_choice),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant.copy(alpha = 0.72f),
                )
            }
        }
        val picked = request.selections[id].orEmpty()
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            question.options.forEach { option ->
                val selected = option.id in picked
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) colors.primaryContainer else Color.Transparent,
                    border = BorderStroke(
                        width = if (selected) 1.dp else 0.5.dp,
                        color = if (selected) colors.primary.copy(alpha = 0.45f) else extras.hairline,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .selectable(
                            selected = selected,
                            role = if (question.multiSelect) Role.Checkbox else Role.RadioButton,
                            onClick = {
                                DockletHaptics.tick(view)
                                request.selections[id] = when {
                                    !question.multiSelect -> setOf(option.id)
                                    selected -> picked - option.id
                                    else -> picked + option.id
                                }
                            },
                        ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = when {
                                question.multiSelect && selected -> Icons.Rounded.CheckBox
                                question.multiSelect -> Icons.Rounded.CheckBoxOutlineBlank
                                selected -> Icons.Rounded.RadioButtonChecked
                                else -> Icons.Rounded.RadioButtonUnchecked
                            },
                            contentDescription = null,
                            tint = if (selected) {
                                colors.onPrimaryContainer
                            } else {
                                colors.onSurfaceVariant.copy(alpha = 0.7f)
                            },
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                        )
                    }
                }
            }
        }
    }
}
