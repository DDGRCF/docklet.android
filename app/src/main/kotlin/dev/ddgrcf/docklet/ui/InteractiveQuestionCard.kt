package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.ui.runtime.QuestionDetailHoverDialog
import dev.ddgrcf.docklet.ui.runtime.QuestionHoverPreview
import dev.ddgrcf.docklet.ui.runtime.RequestCardButtonMinHeight
import dev.ddgrcf.docklet.ui.runtime.RequestCardButtonShape
import dev.ddgrcf.docklet.ui.runtime.RequestCardIconBadge
import dev.ddgrcf.docklet.ui.runtime.RequestCardShape
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun InteractiveQuestionCard(
    prompt: ChatQuestionPrompt,
    canSelect: Boolean,
    onSelectOption: (Int, ChatQuestionOption) -> Unit,
) {
    // Selection and submission are separate steps (B): tapping an option only marks it, the answer
    // goes out when the reader confirms. The custom row is a first-class choice, not a fallback, so
    // "其他…" is picked exactly like a listed option and carries free-form text.
    val answered = prompt.answered
    var selectedIdx by remember(prompt.callId, prompt.question) { mutableIntStateOf(-1) }
    var pickedCustom by remember(prompt.callId, prompt.question) { mutableStateOf(false) }
    var customText by remember(prompt.callId, prompt.question) { mutableStateOf("") }
    var submitted by remember(prompt.callId, prompt.question) { mutableStateOf(false) }
    var hoverPreview by remember { mutableStateOf<QuestionHoverPreview?>(null) }
    val locked = answered || submitted
    val customTrimmed = customText.trim()
    val canConfirm = !locked && when {
        pickedCustom -> customTrimmed.isNotEmpty()
        selectedIdx >= 0 -> true
        else -> false
    }
    val extras = DockletThemeExtras.colors
    val haptic = LocalHapticFeedback.current
    val hasLongContent = remember(prompt) {
        prompt.question.length > 60 || prompt.options.any { o ->
            o.label.length > 48 || o.description.isNotBlank()
        }
    }
    // Read through the state holders inside the callback instead of closing over the values
    // composed into `submit()`: a local function captures the frame it was created in, so a
    // lambda built on the first composition kept seeing `canConfirm == false` and silently
    // dropped every confirm tap.
    val submitNow = {
        if (!locked && (pickedCustom || selectedIdx >= 0)) {
            submitted = true
            if (pickedCustom) {
                onSelectOption(-1, ChatQuestionOption(customText.trim()))
            } else {
                onSelectOption(selectedIdx, prompt.options[selectedIdx])
            }
        }
    }
    hoverPreview?.let { preview ->
        QuestionDetailHoverDialog(
            preview = preview,
            onDismiss = { hoverPreview = null },
        )
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("interactive_question_card"),
        shape = RequestCardShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extras.hairline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RequestCardIconBadge(
                    icon = if (locked) Icons.Rounded.Check else Icons.Rounded.QuestionAnswer,
                    tint = MaterialTheme.colorScheme.primary,
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                )
                Text(
                    text = prompt.header.ifBlank { tr(R.string.docklet_please_answer) },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (locked || canConfirm) {
                    Text(
                        if (locked) tr(R.string.docklet_answered) else tr(R.string.docklet_awaiting_confirmation),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
                                header = prompt.header,
                                question = prompt.question,
                            )
                        },
                    ),
            ) {
                MarkdownContent(
                    md = prompt.question,
                    textColor = MaterialTheme.colorScheme.onSurface,
                    onCopyCode = {},
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                prompt.options.forEachIndexed { idx, opt ->
                    val isPicked = !pickedCustom && selectedIdx == idx
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("interactive_question_option_$idx")
                            .clip(RoundedCornerShape(12.dp))
                            .combinedClickable(
                                enabled = canSelect || hasLongContent,
                                onClick = {
                                    if (canSelect && !locked) {
                                        selectedIdx = idx
                                        pickedCustom = false
                                    }
                                },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    hoverPreview = QuestionHoverPreview(
                                        header = prompt.header,
                                        question = prompt.question,
                                        optionIndex = idx,
                                        optionLabel = opt.label,
                                        optionDescription = opt.description,
                                        canSelect = canSelect && !locked,
                                        isSelected = isPicked,
                                        onSelect = {
                                            selectedIdx = idx
                                            pickedCustom = false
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
                                imageVector = if (isPicked) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked,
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
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = opt.label,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = if (isPicked) FontWeight.SemiBold else FontWeight.Medium,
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
                            }
                        }
                    }
                }
            }
            // Free-form answer, reachable even when the agent listed options: some questions have
            // no correct choice in the list, and forcing one of them would be a wrong answer.
            if (canSelect && !locked) {
                val customActive = pickedCustom
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .testTag("interactive_question_option_custom")
                        .clickable {
                            pickedCustom = true
                            selectedIdx = -1
                        },
                    shape = RoundedCornerShape(12.dp),
                    color = if (customActive) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    border = BorderStroke(
                        width = if (customActive) 1.dp else 0.5.dp,
                        color = if (customActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else extras.hairline,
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
                            tint = if (customActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = tr(R.string.docklet_other_enter_your_own),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (customActive) FontWeight.SemiBold else FontWeight.Medium,
                            ),
                            color = if (customActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                AnimatedVisibility(visible = customActive) {
                    OutlinedTextField(
                        value = customText,
                        onValueChange = { customText = it },
                        placeholder = {
                            Text(
                                text = tr(R.string.docklet_enter_your_answer),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        textStyle = MaterialTheme.typography.bodyMedium,
                        shape = RoundedCornerShape(10.dp),
                        minLines = 1,
                        maxLines = 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .sessionEditor(keepVisible = true)
                            .testTag("interactive_question_custom_field"),
                    )
                }
            }
            if (canSelect && !locked) {
                Surface(
                    shape = RequestCardButtonShape,
                    color = if (canConfirm) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = RequestCardButtonMinHeight)
                        .clip(RequestCardButtonShape)
                        .testTag("interactive_question_confirm")
                        .clickable(enabled = canConfirm) { submitNow() },
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tr(R.string.docklet_submit_answer),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = if (canConfirm) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
            if (locked && prompt.answerSummary.isNotBlank()) {
                Text(
                    text = prompt.answerSummary.take(180),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (locked && pickedCustom) {
                Text(
                    text = customTrimmed.take(180),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
