package dev.ddgrcf.sidekick.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import dev.ddgrcf.sidekick.ui.theme.SidekickTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "zh-rCN-w360dp-h720dp")
class MermaidRendererTest {
    @get:Rule val compose = createComposeRule()

    @Test fun rendersSupportedMermaidAndTogglesSourceAndFullscreen() {
        var copied: String? = null
        val md = """
            ```mermaid
            flowchart TD
                A[开始] --> B{检查}
                B -->|通过| C[(数据库)]
            ```
        """.trimIndent()
        compose.setContent {
            SidekickTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize()) {
                    MarkdownContent(
                        md = md,
                        textColor = MaterialTheme.colorScheme.onBackground,
                        onCopyCode = { copied = it },
                        cacheDocument = false,
                    )
                }
            }
        }
        compose.onNodeWithText("mermaid").assertIsDisplayed()
        compose.onNodeWithText("复制源码").performClick()
        assertEquals(md.lines().drop(1).dropLast(1).joinToString("\n"), copied?.trimEnd())
        // 两种模式共用同一位置。通过语义动作切换，避免连续触摸触发正文双击选词。
        compose.onNodeWithText("源码").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("预览").assertIsDisplayed()
        compose.onNodeWithText("A[开始]", substring = true).assertIsDisplayed()
        compose.onNodeWithText("预览").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithText("预览").assertDoesNotExist()
        compose.onNodeWithText("全屏预览").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("关闭预览").assertIsDisplayed().performClick()
    }

    @Test fun rendersAllNewMermaidFamiliesInDarkThemeWithoutCrashing() {
        val samples = listOf(
            """
            ```mermaid
            sequenceDiagram
                actor U as 用户
                participant B as Bridge
                U->>B: 发送消息
                B-->>U: 返回结果
            ```
            """.trimIndent(),
            """
            ```mermaid
            classDiagram
                class App { +start() }
                class Bridge { +sync() }
                App --> Bridge : connects
            ```
            """.trimIndent(),
            """
            ```mermaid
            erDiagram
                USER ||--o{ SESSION : owns
                USER { string id PK }
            ```
            """.trimIndent(),
            """
            ```mermaid
            pie showData
                title 分布
                "A" : 60
                "B" : 40
            ```
            """.trimIndent(),
            """
            ```mermaid
            mindmap
              root((中心))
                分支一
                  叶子
                分支二
            ```
            """.trimIndent(),
        )
        val combined = samples.joinToString("\n\n")
        compose.setContent {
            SidekickTheme(darkTheme = true) {
                MarkdownContent(
                    md = combined,
                    textColor = MaterialTheme.colorScheme.onBackground,
                    onCopyCode = {},
                    cacheDocument = false,
                )
            }
        }
        compose.waitForIdle()
    }

    @Test fun unsupportedMermaidFallsBackToPlainCodeBlock() {
        var copied: String? = null
        val md = """
            ```mermaid
            gantt
                title 计划
                section 阶段一
                任务A :a1, 2026-01-01, 3d
            ```
        """.trimIndent()
        compose.setContent {
            SidekickTheme(darkTheme = false) {
                MarkdownContent(
                    md = md,
                    textColor = MaterialTheme.colorScheme.onBackground,
                    onCopyCode = { copied = it },
                    cacheDocument = false,
                )
            }
        }
        compose.onNodeWithText("源码").assertDoesNotExist()
        compose.onNodeWithText("复制代码").assertIsDisplayed().performClick()
        assertEquals(md.lines().drop(1).dropLast(1).joinToString("\n"), copied?.trimEnd())
        compose.onNodeWithText("gantt", substring = true).assertIsDisplayed()
    }
}
