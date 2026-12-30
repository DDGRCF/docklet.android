package dev.ddgrcf.docklet.ui

import dev.ddgrcf.docklet.R
import dev.ddgrcf.docklet.i18n.tr
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ddgrcf.docklet.ui.theme.DockletThemeExtras
import dev.ddgrcf.docklet.vm.AuthNavEvent
import dev.ddgrcf.docklet.vm.AuthViewModel
import kotlin.math.roundToInt

@Composable
fun LoginScreen(
    vm: AuthViewModel,
    onLoggedIn: () -> Unit,
    onRequireTotp: (ticket: String, enrolled: Boolean) -> Unit,
    onDemoPreview: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val relayUrl by vm.relayUrl.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val navEvent by vm.navEvent.collectAsStateWithLifecycle()

    LaunchedEffect(navEvent) {
        when (val ev = navEvent) {
            is AuthNavEvent.LoggedIn -> {
                vm.consumeNavEvent()
                onLoggedIn()
            }
            is AuthNavEvent.RequireTotp -> {
                vm.consumeNavEvent()
                onRequireTotp(ev.mfaTicket, ev.totpEnrolled)
            }
            AuthNavEvent.Idle -> Unit
        }
    }

    LoginContent(
        relayUrl = relayUrl,
        loading = loading,
        error = error,
        onRelayUrlChange = vm::setRelayUrl,
        onConnect = if (dev.ddgrcf.docklet.BuildConfig.OFFICIAL) {
            { _ -> CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(vm.buildGitHubStartUrl())) }
        } else vm::loginLab,
        onDemoPreviewClick = onDemoPreview,
    )
}

@Composable
fun LoginContent(
    relayUrl: String,
    loading: Boolean,
    error: String?,
    onRelayUrlChange: (String) -> Unit,
    onConnect: (String) -> Unit,
    onDemoPreviewClick: (() -> Unit)? = null,
) {
    val official = dev.ddgrcf.docklet.BuildConfig.OFFICIAL
    val colors = MaterialTheme.colorScheme
    val extras = DockletThemeExtras.colors
    val haloTint = colors.primary.copy(alpha = if (extras.isDark) 0.22f else 0.14f)
    val dotTint = colors.primary.copy(alpha = if (extras.isDark) 0.16f else 0.11f)
    val relayHost = remember(relayUrl) {
        relayUrl.trim().removePrefix("https://").removePrefix("http://").trimEnd('/')
    }
    val ctaContainer = if (extras.isDark) Color(0xFFF3F4F8) else Color(0xFF171923)
    val ctaContent = if (extras.isDark) Color(0xFF12141C) else Color.White

    Scaffold(containerColor = colors.background) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
        ) {
            val minViewportHeight = maxHeight
            // 顶部背景延伸至状态栏下方（Edge-to-Edge），消除状态栏底部的色差硬切线
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(minViewportHeight * 0.58f),
            ) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(haloTint, Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.28f),
                        radius = size.maxDimension * 0.68f,
                    ),
                )
                val step = 18.dp.toPx()
                val radius = 1.dp.toPx()
                val cols = (size.width / step).toInt()
                val rows = (size.height * 0.86f / step).toInt()
                for (r in 0..rows) {
                    val fade = (1f - r.toFloat() / rows.coerceAtLeast(1)).coerceIn(0f, 1f)
                    val alpha = dotTint.alpha * fade * fade
                    if (alpha <= 0.004f) continue
                    val c = dotTint.copy(alpha = alpha)
                    val y = r * step + step * 0.5f
                    for (col in 0..cols) {
                        drawCircle(color = c, radius = radius, center = Offset(col * step + step * 0.5f, y))
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = minViewportHeight)
                    .padding(padding)
                    .padding(horizontal = 26.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .heightIn(min = if (official) 250.dp else 180.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    LoginEditorialStage(compact = !official)
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    text = androidx.compose.ui.res.stringResource(dev.ddgrcf.docklet.R.string.app_name).uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.6.sp,
                    ),
                    color = colors.primary,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = tr(R.string.docklet_login_headline),
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontSize = 30.sp,
                        lineHeight = 36.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.6).sp,
                    ),
                    color = colors.onBackground,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = if (official) tr(R.string.docklet_login_subtitle) else tr(R.string.docklet_enter_a_one_time_connection_code),
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                    color = colors.onSurfaceVariant,
                )

                Spacer(Modifier.height(26.dp))

                var code by remember { mutableStateOf("") }
                if (!official) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it.trim().take(32) },
                        singleLine = true,
                        label = { Text(tr(R.string.docklet_one_time_connection_code)) },
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (!loading && code.isNotEmpty()) onConnect(code)
                            },
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                }

                Button(
                    onClick = { onConnect(code) },
                    enabled = !loading && (official || code.isNotEmpty()),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ctaContainer,
                        contentColor = ctaContent,
                        disabledContainerColor = ctaContainer.copy(alpha = 0.38f),
                        disabledContentColor = ctaContent.copy(alpha = 0.72f),
                    ),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp, pressedElevation = 0.dp),
                ) {
                    if (loading) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp),
                            color = ctaContent,
                        )
                    } else {
                        Text(
                            text = if (official) tr(R.string.docklet_sign_in_with_github) else tr(R.string.docklet_connect_to_workstation),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        )
                    }
                }

                if (!error.isNullOrBlank()) {
                    Spacer(Modifier.height(14.dp))
                    ErrorBanner(error)
                }

                if (onDemoPreviewClick != null || relayHost.isNotBlank()) {
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        if (onDemoPreviewClick != null) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = onDemoPreviewClick)
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = tr(R.string.docklet_offline_preview),
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = colors.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        } else {
                            Spacer(Modifier.size(1.dp))
                        }
                        if (relayHost.isNotBlank()) {
                            Text(
                                text = relayHost,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = colors.onSurfaceVariant.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 12.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LoginEditorialStage(compact: Boolean) {
    val colors = MaterialTheme.colorScheme
    val extras = DockletThemeExtras.colors
    val cardW = if (compact) 186.dp else 224.dp
    val cardH = if (compact) 116.dp else 140.dp
    val badgeSize = if (compact) 96.dp else 118.dp
    val barTint = if (extras.isDark) colors.onSurface.copy(alpha = 0.11f) else Color(0xFFE7E6DF)
    val accentBarTint = colors.primary.copy(alpha = if (extras.isDark) 0.28f else 0.18f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (compact) 170.dp else 220.dp),
        contentAlignment = Alignment.Center,
    ) {
        // 底层轻微倾斜的抽象工作站终端卡
        Surface(
            modifier = Modifier
                .offset(x = (-24).dp, y = (-20).dp)
                .rotate(-5f)
                .size(cardW, cardH),
            shape = RoundedCornerShape(18.dp),
            color = if (extras.isDark) colors.surfaceContainerLow.copy(alpha = 0.85f) else colors.surface.copy(alpha = 0.76f),
            border = BorderStroke(0.75.dp, colors.primary.copy(alpha = if (extras.isDark) 0.22f else 0.14f)),
            shadowElevation = if (extras.isDark) 0.dp else 4.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(3) {
                        Box(
                            Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(colors.onSurfaceVariant.copy(alpha = 0.22f)),
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Box(Modifier.fillMaxWidth(0.72f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(accentBarTint))
                Box(Modifier.fillMaxWidth(0.92f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(barTint))
                Box(Modifier.fillMaxWidth(0.56f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(barTint))
                Box(Modifier.fillMaxWidth(0.80f).height(6.dp).clip(RoundedCornerShape(3.dp)).background(barTint))
            }
        }

        // 前景景深大徽章 + 右上角轻角标
        Box(
            modifier = Modifier.offset(x = 24.dp, y = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.size(badgeSize),
                shape = RoundedCornerShape(if (compact) 26.dp else 30.dp),
                color = if (extras.isDark) colors.surfaceContainerHigh else colors.surface,
                border = BorderStroke(0.75.dp, colors.primary.copy(alpha = if (extras.isDark) 0.28f else 0.14f)),
                shadowElevation = if (extras.isDark) 4.dp else 10.dp,
            ) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(if (compact) 11.dp else 13.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    OmsMark(Modifier.fillMaxSize())
                }
            }
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 18.dp, y = (-10).dp),
                shape = RoundedCornerShape(50),
                color = if (extras.isDark) colors.surfaceContainerHighest else colors.surface,
                border = BorderStroke(0.75.dp, extras.hairline),
                shadowElevation = if (extras.isDark) 2.dp else 4.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(extras.runningDot),
                    )
                    Text(
                        text = tr(R.string.docklet_login_e2e_badge),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = extras.runningDot,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun TotpScreen(
    mfaTicket: String,
    totpEnrolled: Boolean,
    vm: AuthViewModel,
    onLoggedIn: () -> Unit,
) {
    val loading by vm.loading.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val navEvent by vm.navEvent.collectAsStateWithLifecycle()

    LaunchedEffect(navEvent) {
        if (navEvent is AuthNavEvent.LoggedIn) {
            vm.consumeNavEvent()
            onLoggedIn()
        }
    }

    TotpContent(
        totpEnrolled = totpEnrolled,
        loading = loading,
        error = error,
        onVerify = { code -> vm.verifyTotp(mfaTicket, code) },
    )
}

@Composable
fun TotpContent(
    totpEnrolled: Boolean,
    loading: Boolean,
    error: String?,
    onVerify: (String) -> Unit,
) {
    var code by rememberSaveable { mutableStateOf("") }
    var useRecovery by rememberSaveable { mutableStateOf(false) }
    val shake = remember { Animatable(0f) }

    LaunchedEffect(error) {
        if (!error.isNullOrBlank()) {
            shake.animateTo(
                targetValue = 0f,
                animationSpec = keyframes {
                    durationMillis = 320
                    (-18f) at 50
                    18f at 110
                    (-12f) at 170
                    12f at 230
                    0f at 320
                },
            )
        }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp),
            )
            Spacer(Modifier.height(12.dp))
            Text(tr(R.string.docklet_two_step_verification), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(6.dp))
            Text(
                text = when {
                    !totpEnrolled -> tr(R.string.docklet_first_set_up_totp_on_the)
                    useRecovery -> tr(R.string.docklet_enter_a_10_digit_one_time)
                    else -> tr(R.string.docklet_enter_the_6_digit_code_from)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(shake.value.roundToInt(), 0) },
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (!useRecovery) {
                    OtpDigitsInput(
                        value = code,
                        onValueChange = { raw ->
                            val next = raw.filter { it.isDigit() }.take(6)
                            val reachedSix = next.length == 6 && code.length < 6
                            code = next
                            if (reachedSix && !loading) {
                                onVerify(next)
                            }
                        },
                        onDone = {
                            if (!loading && code.length == 6) onVerify(code)
                        },
                    )
                } else {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it },
                        label = { Text(tr(R.string.docklet_recovery_code)) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Ascii,
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (!loading && code.isNotBlank()) onVerify(code)
                            },
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Button(
                    onClick = { onVerify(code) },
                    enabled = !loading && code.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp),
                ) {
                    if (loading) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Text(tr(R.string.docklet_verify))
                    }
                }

                TextButton(
                    onClick = {
                        useRecovery = !useRecovery
                        code = ""
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(if (useRecovery) tr(R.string.docklet_use_a_6_digit_totp_code) else tr(R.string.docklet_use_a_recovery_code))
                }

                if (!error.isNullOrBlank()) {
                    ErrorBanner(error)
                }
            }
        }
    }
}

@Composable
internal fun OtpDigitsInput(
    value: String,
    onValueChange: (String) -> Unit,
    onDone: () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    val extras = DockletThemeExtras.colors
    val colors = MaterialTheme.colorScheme

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        cursorBrush = SolidColor(colors.primary),
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused },
        decorationBox = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                repeat(6) { idx ->
                    val char = value.getOrNull(idx)?.toString() ?: ""
                    val isCurrent = focused && (idx == value.length || (value.length == 6 && idx == 5))
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 52.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = if (isCurrent) colors.surface else colors.surfaceContainerLow,
                        border = BorderStroke(
                            width = if (isCurrent) 2.dp else 1.dp,
                            color = when {
                                isCurrent -> colors.primary
                                char.isNotEmpty() -> colors.primary.copy(alpha = 0.45f)
                                else -> extras.hairline
                            },
                        ),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = char,
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = colors.onSurface,
                            )
                        }
                    }
                }
            }
        },
    )
}
