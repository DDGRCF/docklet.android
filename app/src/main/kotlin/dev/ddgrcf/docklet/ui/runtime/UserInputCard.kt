package dev.ddgrcf.docklet.ui.runtime

import dev.ddgrcf.docklet.ui.DockletHaptics
import dev.ddgrcf.docklet.ui.DockletMotion
import dev.ddgrcf.docklet.ui.DockletSheet
import dev.ddgrcf.docklet.ui.MarkdownContent
import dev.ddgrcf.docklet.ui.sessionEditor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import dev.ddgrcf.docklet.vm.RuntimeAnswerInput
import dev.ddgrcf.docklet.vm.RuntimeRequestUi

internal data class QuestionHoverPreview(
    val header: String = "",
    val question: String = "",
    val optionIndex: Int? = null,
    val optionLabel: String? = null,
    val optionDescription: String? = null,
    val optionPreview: String? = null,
    val canSelect: Boolean = false,
    val isSelected: Boolean = false,
    val onSelect: (() -> Unit)? = null,
)

@Composable
internal fun QuestionDetailHoverDialog(
    preview: QuestionHoverPreview,
    onDismiss: () -> Unit,
    onCopyCode: (String) -> Unit = {},
) {
    val extras = DockletThemeExtras.colors
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = 540.dp)
                .testTag("question_hover_preview_dialog"),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(0.5.dp, extras.hairline),
            shadowElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val badgeText = when {
                        preview.optionIndex != null -> tr(R.string.docklet_option, preview.optionIndex + 1)
                        preview.header.isNotBlank() -> preview.header.trim()
                        else -> tr(R.string.docklet_question_details)
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    if (preview.optionIndex != null && preview.header.isNotBlank()) {
                        Text(
                            text = preview.header.trim(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }

                SelectionContainer(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (!preview.optionLabel.isNullOrBlank()) {
                            Text(
                                text = preview.optionLabel,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontSize = 15.sp,
                                    lineHeight = 22.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        if (!preview.optionDescription.isNullOrBlank()) {
                            Text(
                                text = preview.optionDescription,
                                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (!preview.optionPreview.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(0.5.dp, extras.hairline),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = preview.optionPreview,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        lineHeight = 18.sp,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                        if (preview.question.isNotBlank()) {
                            if (!preview.optionLabel.isNullOrBlank()) {
                                HorizontalDivider(thickness = 0.5.dp, color = extras.hairline)
                                Text(
                                    text = tr(R.string.docklet_related_question),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            MarkdownContent(
                                md = preview.question,
                                textColor = if (preview.optionLabel.isNullOrBlank()) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                onCopyCode = onCopyCode,
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spacer(Modifier.weight(1f))
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                    ) {
                        Text(tr(R.string.docklet_close))
                    }
                    if (preview.canSelect && preview.onSelect != null) {
                        FilledTonalButton(
                            onClick = {
                                preview.onSelect.invoke()
                                onDismiss()
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                        ) {
                            Text(if (preview.isSelected) tr(R.string.docklet_selected) else tr(R.string.docklet_select_this_option))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun DockedUserInputCard(
    request: RuntimeRequestUi,
    onSubmit: (answers: List<RuntimeAnswerInput>, cancelled: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    expandSignal: Int = 0,
    inTimeline: Boolean = false,
    onOpenBtw: (() -> Unit)? = null,
) {
    val extras = DockletThemeExtras.colors
    val haptic = LocalHapticFeedback.current
    val view = LocalView.current
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val maxListHeight = (screenHeightDp * 0.42f).dp.coerceIn(140.dp, 360.dp)

    val compact = inTimeline && (request.questions.size > 2 || request.questions.any {
        it.options.size > 5 || it.question.length > 200
    })
    var collapsed by rememberSaveable(request.requestId) { mutableStateOf(compact) }
    var lastSignal by rememberSaveable(request.requestId) { mutableStateOf(expandSignal) }
    fun submit(cancel: Boolean) {
        onSubmit(if (cancel) emptyList() else request.answers(), cancel)
    }
    var expandedSheet by rememberSaveable(request.requestId) { mutableStateOf(false) }
    var hoverPreview by remember(request.requestId) { mutableStateOf<QuestionHoverPreview?>(null) }

    val cardTitle = request.title.takeUnless {
        it.isBlank() || it == request.questions.firstOrNull()?.question || it == "是否允许使用该工具？"
    } ?: if (request.blocking) tr(R.string.docklet_please_answer) else tr(R.string.docklet_optional_questions)
    val selectedMap = request.selections
    val customMap = request.custom
    val customExpandedMap = remember(request.requestId) { mutableStateMapOf<String, Boolean>() }
    val answeredCount = request.questions.count { q ->
        !selectedMap[q.id].isNullOrEmpty() || !customMap[q.id].isNullOrBlank()
    }
    val canSubmit = request.validAnswers(request.answers())
    var page by rememberSaveable(request.requestId) { mutableStateOf(0) }
    val index = page.coerceIn(0, request.questions.lastIndex.coerceAtLeast(0))
    val current = request.questions.getOrNull(index)
    val currentAnswered = current != null &&
        (!selectedMap[current.id].isNullOrEmpty() || !customMap[current.id].isNullOrBlank())

    LaunchedEffect(request.requestId, collapsed) {
        dev.ddgrcf.docklet.util.ChatTrace.i("question.card", "collapsed=$collapsed count=${request.questions.size} options=${request.questions.sumOf { it.options.size }}")
    }
    LaunchedEffect(expandSignal) {
        if (expandSignal != lastSignal) {
            lastSignal = expandSignal
            if (compact) expandedSheet = true else collapsed = false
        }
    }

    hoverPreview?.let { preview ->
        QuestionDetailHoverDialog(
            preview = preview,
            onDismiss = { hoverPreview = null },
        )
    }

    @Composable
    fun QuestionsListBody(listModifier: Modifier, allQuestions: Boolean = false) {
        LazyColumn(
            modifier = listModifier,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(
                if (allQuestions) request.questions else listOfNotNull(current),
                key = { position, _ -> if (allQuestions) position else index },
            ) { position, q ->
                val fieldIndex = if (allQuestions) position else index
                val prompt = q.question
                val multiple = q.multiSelect
                val choices = q.options
                val inputLabel = when {
                    q.options.isEmpty() -> tr(R.string.docklet_enter_an_answer)
                    q.allowCustomAnswer -> tr(R.string.docklet_other_answer)
                    else -> null
                }
                val chosen = selectedMap[q.id].orEmpty()
                val customText = customMap[q.id].orEmpty()
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (allQuestions) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                q.header.ifBlank { tr(R.string.docklet_question, position + 1) },
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.weight(1f),
                            )
                            if (multiple) Text(tr(R.string.docklet_multiple_choice), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .combinedClickable(
                                onClick = {},
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    hoverPreview = QuestionHoverPreview(
                                        header = q.header,
                                        question = prompt,
                                    )
                                },
                            ),
                    ) {
                        MarkdownContent(
                            md = prompt,
                            textColor = MaterialTheme.colorScheme.onSurface,
                            onCopyCode = {},
                        )
                    }
                    choices.forEachIndexed { optIdx, opt ->
                        val value = opt.id.ifBlank { opt.label }
                        val isPicked = value in chosen
                        val pickOption = {
                            DockletHaptics.tick(view)
                            selectedMap[q.id] = if (multiple) {
                                if (isPicked) chosen - value else chosen + value
                            } else {
                                setOf(value)
                            }
                            if (!multiple) {
                                customMap.remove(q.id)
                                customExpandedMap[q.id] = false
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("docked_question_option_$optIdx")
                                .semantics { selected = isPicked; role = if (multiple) Role.Checkbox else Role.RadioButton }
                                .clip(RoundedCornerShape(12.dp))
                                .combinedClickable(
                                    onClick = pickOption,
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        hoverPreview = QuestionHoverPreview(
                                            header = q.header,
                                            question = prompt,
                                            optionIndex = optIdx,
                                            optionLabel = opt.label,
                                            optionDescription = opt.description,
                                            optionPreview = opt.preview,
                                            canSelect = true,
                                            isSelected = isPicked,
                                            onSelect = {
                                                if (!isPicked || !multiple) {
                                                    pickOption()
                                                }
                                            },
                                        )
                                    },
                                ),
                            shape = RoundedCornerShape(12.dp),
                            color = if (isPicked) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            border = BorderStroke(
                                width = if (isPicked) 1.dp else 0.5.dp,
                                color = if (isPicked) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else extras.hairline,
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
                                        multiple && isPicked -> Icons.Rounded.CheckBox
                                        multiple -> Icons.Rounded.CheckBoxOutlineBlank
                                        isPicked -> Icons.Rounded.RadioButtonChecked
                                        else -> Icons.Rounded.RadioButtonUnchecked
                                    },
                                    contentDescription = null,
                                    tint = if (isPicked) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                    },
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        text = opt.label,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (isPicked) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                        color = if (isPicked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (opt.description.isNotBlank()) {
                                        Text(
                                            text = opt.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (opt.preview.isNotBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            border = BorderStroke(0.5.dp, extras.hairline),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text(
                                                text = opt.preview,
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontFamily = FontFamily.Monospace,
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 3,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (inputLabel != null) {
                        if (choices.isEmpty()) {
                            OutlinedTextField(
                                value = customText,
                                onValueChange = {
                                    customMap[q.id] = it
                                },
                                leadingIcon = { Icon(Icons.Rounded.Edit, null, Modifier.size(17.dp)) },
                                placeholder = { Text(inputLabel) },
                                maxLines = 4,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().sessionEditor(keepVisible = true).testTag("answer_field_$fieldIndex"),
                            )
                        } else {
                            val customOpen = customExpandedMap[q.id] == true || customText.isNotEmpty()
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .testTag("docked_question_custom_option_$fieldIndex")
                                    .clickable {
                                        DockletHaptics.tick(view)
                                        val next = !customOpen
                                        customExpandedMap[q.id] = next
                                        if (next && !multiple) {
                                            selectedMap.remove(q.id)
                                        } else if (!next) {
                                            customMap.remove(q.id)
                                        }
                                    },
                                shape = RoundedCornerShape(12.dp),
                                color = if (customOpen) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                border = BorderStroke(
                                    width = if (customOpen) 1.dp else 0.5.dp,
                                    color = if (customOpen) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else extras.hairline,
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
                                        Icons.Rounded.Edit,
                                        null,
                                        Modifier.size(17.dp),
                                        tint = if (customOpen) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = tr(R.string.docklet_other_enter_your_own),
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (customOpen) FontWeight.SemiBold else FontWeight.Medium,
                                        ),
                                        color = if (customOpen) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                            AnimatedVisibility(visible = customOpen) {
                                OutlinedTextField(
                                    value = customText,
                                    onValueChange = {
                                        customMap[q.id] = it
                                        if (!multiple && it.isNotBlank()) {
                                            selectedMap.remove(q.id)
                                        }
                                    },
                                    placeholder = { Text(inputLabel) },
                                    maxLines = 4,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth().sessionEditor(keepVisible = true).testTag("answer_field_$fieldIndex"),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun ActionBar(allQuestions: Boolean = false) {
        val hasNext = !allQuestions && index < request.questions.lastIndex
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (request.dismissible) {
                RequestCardSecondaryButton(
                    label = tr(R.string.docklet_cancel),
                    onClick = {
                        DockletHaptics.tick(view)
                        submit(true)
                    },
                )
            }
            if (!allQuestions && index > 0) {
                RequestCardSecondaryButton(
                    label = tr(R.string.docklet_previous_2),
                    onClick = {
                        DockletHaptics.tick(view)
                        page = index - 1
                    },
                )
            }
            Button(
                enabled = if (hasNext) currentAnswered else canSubmit,
                onClick = {
                    DockletHaptics.click(view)
                    if (hasNext) page = index + 1 else submit(false)
                },
                shape = RequestCardButtonShape,
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = RequestCardButtonMinHeight),
            ) {
                Text(if (hasNext) tr(R.string.docklet_next_steps) else tr(R.string.docklet_submit_answer))
            }
        }
    }

    if (expandedSheet) {
        DockletSheet(onDismissRequest = { expandedSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(18.dp)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)),
                    )
                    Text(
                        text = cardTitle,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    RequestCountdown(request.deadlineMs)
                    if (request.questions.size > 1) {
                        Text(
                            text = "$answeredCount / ${request.questions.size}",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = {
                            DockletHaptics.tick(view)
                            expandedSheet = false
                        },
                        modifier = Modifier.testTag("close_answer_sheet").defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = tr(R.string.docklet_collapse_full_screen_answers))
                    }
                }
                QuestionsListBody(
                    listModifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    allQuestions = true,
                )
                ActionBar(allQuestions = true)
            }
        }
    }

    if (collapsed) {
        Surface(
            onClick = {
                DockletHaptics.tick(view)
                if (compact) expandedSheet = true else collapsed = false
            },
            modifier = modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("pending_user_input_pill"),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 13.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                RequestCardIconBadge(
                    icon = Icons.Rounded.QuestionAnswer,
                    tint = MaterialTheme.colorScheme.primary,
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (compact) {
                        Text(
                            request.questions.first().question.ifBlank { cardTitle },
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        if (compact && answeredCount == 0) tr(R.string.chat_open_form, request.questions.size)
                        else tr(R.string.docklet_continue_answering_completed, answeredCount, request.questions.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                RequestCountdown(request.deadlineMs)
                Icon(
                    imageVector = Icons.Rounded.ExpandLess,
                    contentDescription = tr(R.string.docklet_expand_question_card),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        return
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("pending_user_input_card"),
        shape = RequestCardShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extras.hairline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                RequestCardIconBadge(
                    icon = Icons.Rounded.QuestionAnswer,
                    tint = MaterialTheme.colorScheme.primary,
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                )
                Text(
                    text = (current?.header?.takeIf { it.isNotBlank() } ?: cardTitle) +
                        if (current?.multiSelect == true) tr(R.string.docklet_multiple_choice_2) else "",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                if (request.questions.size > 1) {
                    Text(
                        text = "${index + 1}/${request.questions.size}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                RequestCountdown(request.deadlineMs)
                if (onOpenBtw != null) {
                    DockedCardBtwPill(
                        onClick = onOpenBtw,
                        modifier = Modifier.testTag("user_input_btw_button"),
                    )
                }
                RequestHeaderIconButton(
                    icon = Icons.Rounded.OpenInFull,
                    contentDescription = tr(R.string.docklet_expand_answers_full_screen),
                    onClick = {
                        DockletHaptics.tick(view)
                        expandedSheet = true
                    },
                )
                RequestHeaderIconButton(
                    icon = Icons.Rounded.ExpandMore,
                    contentDescription = tr(R.string.docklet_collapse_question_card),
                    onClick = {
                        DockletHaptics.tick(view)
                        collapsed = true
                    },
                )
            }
            if (request.questions.size > 1) {
                val questionProgress by animateFloatAsState(
                    targetValue = (index + 1).toFloat() / request.questions.size,
                    animationSpec = tween(DockletMotion.Control),
                    label = "questionProgress",
                )
                LinearProgressIndicator(
                    progress = { questionProgress },
                    modifier = Modifier.fillMaxWidth().height(2.dp).clip(RoundedCornerShape(50)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = extras.hairline,
                    drawStopIndicator = {},
                )
            }

            androidx.compose.runtime.key(request.requestId, index) {
                QuestionsListBody(
                    listModifier = Modifier
                        .fillMaxWidth()
                        .then(if (inTimeline) Modifier.weight(1f, fill = false) else Modifier)
                        .heightIn(max = maxListHeight)
                        .testTag("user_input_questions_list"),
                )
            }

            ActionBar()
        }
    }
}
