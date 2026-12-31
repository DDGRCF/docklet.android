package dev.ddgrcf.docklet.groups

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

private fun mentionStyle(color: Color) = SpanStyle(color = color, fontWeight = FontWeight.SemiBold,
    background = color.copy(alpha = .09f))

/** 编辑态只改变样式，原始正文、选区、输入法组合区和发送内容都保持不变。 */
internal class DraftMentions(private val aliases: Map<String, String>, private val members: List<String>,
    color: Color) : VisualTransformation {
    private val style = mentionStyle(color)
    override fun filter(text: AnnotatedString): TransformedText {
        val visible = buildAnnotatedString {
            append(text)
            for (mark in mentionRanges(text.text, aliases, members)) {
                if (mark.tool in members) addStyle(style, mark.start, mark.end)
            }
        }
        return TransformedText(visible, OffsetMapping.Identity)
    }
}

/** 成员链接由结构化成员表生成，不把模型输出当成 URL 或新的点名请求。 */
internal class GroupMentions(
    private val aliases: Map<String, String>, private val names: Map<String, String>,
    color: Color, private val jump: (String) -> Unit,
) {
    private val style = mentionStyle(color)
    private val styles = TextLinkStyles(style = style,
        pressedStyle = style.copy(background = color.copy(alpha = .22f)))

    fun name(tool: String) = names[tool]

    fun body(text: String) = format(text, emptyList())

    fun format(text: String, tagged: List<String>): AnnotatedString {
        val marks = mentionRanges(text, aliases, names.keys).filter {
            it.tool in names && (tagged.isEmpty() || it.tool in tagged)
        }
        return buildAnnotatedString {
            // 选人栏产生的结构化点名放在气泡开头，手写过的名字保留原位置。
            for (tool in tagged.distinct()) {
                if (marks.any { it.tool == tool }) continue
                val start = length
                append("@")
                append(names[tool] ?: agentName(tool))
                mark(tool, start, length)
                if (text.isNotEmpty() || tool != tagged.last()) append(" ")
            }
            val offset = length
            append(text)
            for (item in marks) mark(item.tool, offset + item.start, offset + item.end)
        }
    }

    private fun AnnotatedString.Builder.mark(tool: String, start: Int, end: Int) {
        if (tool !in names) return
        addStyle(style, start, end)
        addLink(LinkAnnotation.Clickable("member:$tool", styles) { jump(tool) }, start, end)
    }
}
