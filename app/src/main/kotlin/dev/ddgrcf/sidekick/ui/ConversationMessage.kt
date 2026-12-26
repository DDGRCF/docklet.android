package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras

internal val ReplyIconSize = 22.dp
internal val ReplyAvatarSize = 30.dp

@Composable
internal fun ConversationAuthor(
    name: String,
    avatar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    nameModifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        avatar()
        Text(name, modifier = nameModifier.weight(1f, fill = false),
            style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold),
            maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onBackground)
        trailing()
    }
}

@Composable
internal fun ConversationUserBubble(
    modifier: Modifier = Modifier, hasQuote: Boolean = false, content: @Composable ColumnScope.() -> Unit,
) {
    val extras = SidekickThemeExtras.colors
    Surface(Modifier.widthIn(max = 320.dp), shape = RoundedCornerShape(22.dp), color = extras.userBubble,
        border = BorderStroke(0.5.dp, extras.userBubbleBorder)) {
        Column(Modifier.then(if (hasQuote) Modifier.width(IntrinsicSize.Max) else Modifier).then(modifier)
            .padding(horizontal = if (hasQuote) 10.dp else 16.dp, vertical = if (hasQuote) 9.dp else 11.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp), content = content)
    }
}

@Composable
internal fun ConversationUserText(text: AnnotatedString, modifier: Modifier = Modifier) {
    Text(text = text, modifier = modifier, color = SidekickThemeExtras.colors.onUserBubble,
        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 23.sp))
}
