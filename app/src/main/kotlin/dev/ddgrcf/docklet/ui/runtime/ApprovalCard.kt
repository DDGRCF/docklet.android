package dev.ddgrcf.docklet.ui.runtime

import dev.ddgrcf.docklet.ui.ActionIcons
import dev.ddgrcf.docklet.ui.CompactRippleTarget
import dev.ddgrcf.docklet.ui.DockletHaptics
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import dev.ddgrcf.docklet.vm.RuntimeRequestUi
import kotlinx.coroutines.delay

@Composable
fun DockedApprovalCard(
    request: RuntimeRequestUi,
    onDecision: (decision: String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenBtw: (() -> Unit)? = null,
) {
    val extras = DockletThemeExtras.colors
    val view = LocalView.current
    val title = request.title.ifBlank { tr(R.string.docklet_tool_execution_requested) }
    var collapsed by rememberSaveable(request.requestId) { mutableStateOf(false) }
    var detailExpanded by rememberSaveable(request.requestId) { mutableStateOf(false) }
    var copiedDetail by remember(request.requestId) { mutableStateOf(false) }
    LaunchedEffect(copiedDetail) {
        if (copiedDetail) {
            delay(1500)
            copiedDetail = false
        }
    }
    val clipboard = LocalClipboardManager.current
    val actions = request.approvalOptions.associate { it.id to it.label }
    val scopes = listOf("acceptForSession", "acceptAlways").filter { it in actions }
    var showScopes by remember(request.requestId) { mutableStateOf(false) }
    var confirmAlways by remember(request.requestId) { mutableStateOf(false) }
    fun label(id: String, fallback: String) = actions[id]?.takeIf { it.isNotBlank() && it != id } ?: fallback
    fun decide(id: String) {
        if (id !in actions) return
        if (id == "decline") DockletHaptics.heavy(view) else DockletHaptics.click(view)
        onDecision(id)
    }

    if (confirmAlways && "acceptAlways" in actions) {
        AlertDialog(
            onDismissRequest = { confirmAlways = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(tr(R.string.docklet_always_allow)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(title, style = MaterialTheme.typography.bodyMedium)
                    if (request.detail.isNotBlank()) {
                        Surface(
                            Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = extras.codeBg,
                            border = BorderStroke(0.5.dp, extras.codeBorder),
                        ) {
                            Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp)) {
                                SelectionContainer {
                                    Text(
                                        request.detail,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            lineHeight = 18.sp,
                                        ),
                                        color = extras.codeText,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { confirmAlways = false; decide("acceptAlways") }) {
                    Text(label("acceptAlways", tr(R.string.docklet_always_allow_2)))
                }
            },
            dismissButton = { TextButton(onClick = { confirmAlways = false }) { Text(tr(R.string.docklet_cancel)) } },
        )
    }
    val headerLabel = request.toolName.takeUnless { it.isBlank() || title.contains(it, ignoreCase = true) }
        ?: tr(R.string.docklet_permission_confirmation)

    if (collapsed) {
        Surface(
            onClick = {
                DockletHaptics.tick(view)
                collapsed = false
            },
            modifier = modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .testTag("pending_approval_pill"),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(0.5.dp, extras.warning.copy(alpha = 0.45f)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 13.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                RequestCardIconBadge(Icons.Rounded.Shield, extras.warning, extras.warningContainer)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        color = extras.warning,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val summary = request.detail.trim().lineSequence().firstOrNull().orEmpty()
                    if (summary.isNotBlank()) {
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                RequestCountdown(request.deadlineMs, warningTone = true)
                Icon(
                    imageVector = Icons.Rounded.ExpandLess,
                    contentDescription = tr(R.string.docklet_expand_approval_card),
                    tint = extras.warning,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        return
    }

    Surface(
        modifier = modifier.fillMaxWidth().testTag("pending_approval_card"),
        shape = RequestCardShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extras.hairline),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                RequestCardIconBadge(Icons.Rounded.Shield, extras.warning, extras.warningContainer)
                Text(
                    text = headerLabel,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = extras.warning,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                RequestCountdown(request.deadlineMs, warningTone = true)
                if (onOpenBtw != null) {
                    DockedCardBtwPill(onClick = onOpenBtw, modifier = Modifier.testTag("approval_btw_button"))
                }
                RequestHeaderIconButton(
                    icon = Icons.Rounded.ExpandMore,
                    contentDescription = tr(R.string.docklet_collapse_approval_card),
                    onClick = {
                        DockletHaptics.tick(view)
                        collapsed = true
                    },
                )
            }
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.heightIn(max = 80.dp).verticalScroll(rememberScrollState()),
            )
            if (request.detail.isNotBlank()) {
                val scrollModifier = if (detailExpanded) {
                    Modifier
                        .heightIn(max = 140.dp)
                        .verticalScroll(rememberScrollState())
                } else {
                    Modifier
                }
                val likelyLong = request.detail.contains('\n') || request.detail.length > 72
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = extras.codeBg,
                    border = BorderStroke(0.5.dp, extras.codeBorder),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .clickable(onClickLabel = if (detailExpanded) tr(R.string.docklet_collapse_details) else tr(R.string.docklet_expand_details)) {
                                DockletHaptics.tick(view)
                                detailExpanded = !detailExpanded
                            }
                            .padding(start = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = request.detail,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, lineHeight = 18.sp),
                            color = extras.codeText,
                            maxLines = if (detailExpanded) Int.MAX_VALUE else 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(vertical = 8.dp).then(scrollModifier),
                        )
                        if (likelyLong) {
                            Icon(
                                if (detailExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 2.dp).size(17.dp),
                            )
                        }
                        CompactRippleTarget(
                            onClick = {
                                clipboard.setText(AnnotatedString(request.detail))
                                DockletHaptics.tick(view)
                                copiedDetail = true
                            },
                            modifier = Modifier.defaultMinSize(minWidth = 34.dp, minHeight = 34.dp),
                            role = Role.Button,
                            rippleShape = RoundedCornerShape(8.dp),
                            ripplePadding = PaddingValues(6.dp),
                        ) {
                            Icon(
                                if (copiedDetail) Icons.Rounded.Check else ActionIcons.Copy,
                                tr(R.string.docklet_copy_approval_details),
                                Modifier.size(16.dp),
                                tint = if (copiedDetail) extras.runningDot else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val shape = RequestCardButtonShape
                if ("decline" in actions) {
                    RequestCardSecondaryButton(
                        label = label("decline", tr(R.string.docklet_deny)),
                        onClick = { decide("decline") },
                        contentColor = MaterialTheme.colorScheme.error,
                        containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                        borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.26f),
                        modifier = Modifier.weight(0.55f),
                    )
                }
                if ("accept" in actions) {
                    Button(
                        onClick = { decide("accept") },
                        shape = shape,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = RequestCardButtonMinHeight),
                    ) {
                        Icon(Icons.Rounded.Check, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(label("accept", tr(R.string.docklet_allow_once)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (scopes.isNotEmpty()) {
                    Box {
                        Surface(
                            onClick = { showScopes = true },
                            shape = shape,
                            color = Color.Transparent,
                            border = BorderStroke(0.5.dp, extras.hairline),
                            modifier = Modifier.size(RequestCardButtonMinHeight),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.MoreHoriz,
                                    tr(R.string.docklet_more_authorization_options),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showScopes,
                            onDismissRequest = { showScopes = false },
                            shape = RoundedCornerShape(16.dp),
                            containerColor = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.5.dp, extras.hairline),
                        ) {
                            val menuColors = MenuDefaults.itemColors(
                                leadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            scopes.forEach { id ->
                                val isAlways = id == "acceptAlways"
                                DropdownMenuItem(
                                    colors = menuColors,
                                    leadingIcon = {
                                        Icon(
                                            if (isAlways) Icons.Rounded.AllInclusive else Icons.Rounded.VerifiedUser,
                                            null,
                                            Modifier.size(19.dp),
                                        )
                                    },
                                    text = { Text(label(id, if (isAlways) tr(R.string.docklet_always_allow_2) else tr(R.string.docklet_allow_for_this_session))) },
                                    onClick = {
                                        showScopes = false
                                        if (isAlways) confirmAlways = true else decide(id)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
