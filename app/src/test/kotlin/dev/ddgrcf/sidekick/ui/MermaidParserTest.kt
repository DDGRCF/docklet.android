package dev.ddgrcf.sidekick.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MermaidParserTest {
    @Test fun parsesFlowchartWithShapesLabelsAndSubgraph() {
        val raw = """
            %% sample flow
            flowchart LR
                subgraph API["服务端"]
                    A([开始]) --> B{"校验通过?"}
                    B -->|是| C[写入数据]
                    B -.->|否| D((返回错误))
                end
                C ==> E["完成<br/>通知"]
        """.trimIndent()
        val parsed = parseMermaid(raw) as? MermaidDiagram.Flowchart
        assertNotNull(parsed)
        parsed!!
        assertEquals(FlowDirection.LR, parsed.direction)
        assertEquals(5, parsed.nodes.size)
        assertEquals(FlowShape.Stadium, parsed.nodes.first { it.id == "A" }.shape)
        assertEquals(FlowShape.Diamond, parsed.nodes.first { it.id == "B" }.shape)
        assertEquals(FlowShape.Circle, parsed.nodes.first { it.id == "D" }.shape)
        assertEquals("完成\n通知", parsed.nodes.first { it.id == "E" }.label)
        assertEquals(4, parsed.edges.size)
        assertEquals("是", parsed.edges[1].label)
        assertEquals(FlowEdgeStyle.Dashed, parsed.edges[2].style)
        assertEquals(FlowEdgeStyle.Thick, parsed.edges[3].style)
        assertEquals(1, parsed.subgraphs.size)
        assertEquals("服务端", parsed.subgraphs[0].title)
        assertEquals(setOf("A", "B", "C", "D"), parsed.subgraphs[0].nodeIds)
    }

    @Test fun parsesChainedEdgesAndInlineLabels() {
        val raw = """
            graph TD
                A[输入] -- 校验 --> B(处理) --> C[输出]
        """.trimIndent()
        val parsed = parseMermaid(raw) as? MermaidDiagram.Flowchart
        assertNotNull(parsed)
        parsed!!
        assertEquals(3, parsed.nodes.size)
        assertEquals(2, parsed.edges.size)
        assertEquals("校验", parsed.edges[0].label)
        assertEquals("A", parsed.edges[0].from)
        assertEquals("B", parsed.edges[0].to)
        assertEquals("C", parsed.edges[1].to)
    }

    @Test fun parsesSequenceDiagramWithNotesAndAltBlock() {
        val raw = """
            sequenceDiagram
                participant App as 手机端
                participant Bridge
                App->>Bridge: 发送请求
                alt 在线
                    Bridge-->>App: 返回结果
                else 离线
                    Note over App,Bridge: 进入重试
                end
        """.trimIndent()
        val parsed = parseMermaid(raw) as? MermaidDiagram.Sequence
        assertNotNull(parsed)
        parsed!!
        assertEquals(2, parsed.participants.size)
        assertEquals("手机端", parsed.participants[0].label)
        assertEquals("Bridge", parsed.participants[1].label)
        assertEquals(6, parsed.events.size)
        val first = parsed.events[0] as SeqEvent.Message
        assertEquals("App", first.from)
        assertEquals("Bridge", first.to)
        assertEquals("发送请求", first.text)
        assertTrue(!first.dashed)
        assertTrue(parsed.events[1] is SeqEvent.BlockStart)
        val reply = parsed.events[2] as SeqEvent.Message
        assertTrue(reply.dashed)
        assertTrue(parsed.events[3] is SeqEvent.BlockDivider)
        assertTrue(parsed.events[4] is SeqEvent.Note)
        assertTrue(parsed.events[5] is SeqEvent.BlockEnd)
    }

    @Test fun parsesStateDiagramV2() {
        val raw = """
            stateDiagram-v2
                direction LR
                [*] --> Idle
                Idle --> Running : start
                Running --> [*] : done
        """.trimIndent()
        val parsed = parseMermaid(raw) as? MermaidDiagram.Flowchart
        assertNotNull(parsed)
        parsed!!
        assertTrue(parsed.isStateDiagram)
        assertEquals(FlowDirection.LR, parsed.direction)
        assertEquals(4, parsed.nodes.size)
        assertTrue(parsed.nodes.any { it.shape == FlowShape.StartPoint })
        assertTrue(parsed.nodes.any { it.shape == FlowShape.EndPoint })
        assertEquals(3, parsed.edges.size)
        assertEquals("start", parsed.edges[1].label)
    }

    @Test fun parsesFlowchartDatabaseCylinderAndBidirectionalEdges() {
        val raw = """
            flowchart TD
                API[/请求/] <--> DB[(PostgreSQL)]
                DB --> Done(((结束)))
                API ~~~ Done
        """.trimIndent()
        val parsed = parseMermaid(raw) as? MermaidDiagram.Flowchart
        assertNotNull(parsed)
        parsed!!
        assertEquals(FlowShape.Parallelogram, parsed.nodes.first { it.id == "API" }.shape)
        assertEquals(FlowShape.Cylinder, parsed.nodes.first { it.id == "DB" }.shape)
        assertEquals(FlowShape.DoubleCircle, parsed.nodes.first { it.id == "Done" }.shape)
        assertTrue(parsed.edges[0].hasArrow && parsed.edges[0].hasStartArrow)
        assertEquals(FlowEdgeStyle.Invisible, parsed.edges[2].style)
    }

    @Test fun parsesClassDiagramWithMembersAndRelations() {
        val raw = """
            classDiagram
                class Session {
                    <<interface>>
                    +String id
                    +send(text)
                }
                class CodexSession {
                    -int pid
                    +send(text)
                }
                Session <|.. CodexSession : implements
        """.trimIndent()
        val parsed = parseMermaid(raw) as? MermaidDiagram.ClassDiagram
        assertNotNull(parsed)
        parsed!!
        assertEquals(2, parsed.classes.size)
        val iface = parsed.classes.first { it.id == "Session" }
        assertEquals("<<interface>>", iface.stereotype)
        assertEquals(listOf("+String id"), iface.fields)
        assertEquals(listOf("+send(text)"), iface.methods)
        assertEquals(1, parsed.relations.size)
        assertEquals(ClassRelationKind.Realization, parsed.relations[0].kind)
        assertTrue(parsed.relations[0].dashed)
        assertEquals("implements", parsed.relations[0].label)
    }

    @Test fun parsesErDiagramEntitiesAndRelationships() {
        val raw = """
            erDiagram
                USER ||--o{ ORDER : places
                USER {
                    string id PK
                    string name
                }
        """.trimIndent()
        val parsed = parseMermaid(raw) as? MermaidDiagram.ErDiagram
        assertNotNull(parsed)
        parsed!!
        assertEquals(2, parsed.entities.size)
        assertEquals(listOf("string id PK", "string name"), parsed.entities.first { it.id == "USER" }.attributes)
        assertEquals(1, parsed.relations.size)
        assertEquals("places", parsed.relations[0].label)
        assertEquals("||", parsed.relations[0].leftCard)
        assertEquals("o{", parsed.relations[0].rightCard)
    }

    @Test fun parsesPieChartWithTitleAndSlices() {
        val raw = """
            pie showData
                title 模块占比
                "Android" : 45
                "Server" : 35.5
                "iOS" : 19.5
        """.trimIndent()
        val parsed = parseMermaid(raw) as? MermaidDiagram.Pie
        assertNotNull(parsed)
        parsed!!
        assertTrue(parsed.showData)
        assertEquals("模块占比", parsed.title)
        assertEquals(3, parsed.slices.size)
        assertEquals(45.0, parsed.slices[0].value, 0.001)
    }

    @Test fun parsesMindmapTree() {
        val raw = """
            mindmap
              root((Docklet))
                移动端
                  Android
                  iOS
                服务端
                  Bridge
                  Relay
        """.trimIndent()
        val parsed = parseMermaid(raw) as? MermaidDiagram.Mindmap
        assertNotNull(parsed)
        parsed!!
        assertEquals("Docklet", parsed.root.label)
        assertEquals(2, parsed.root.children.size)
        assertEquals("移动端", parsed.root.children[0].label)
        assertEquals(listOf("Android", "iOS"), parsed.root.children[0].children.map { it.label })
    }

    @Test fun unsupportedDiagramReturnsNullForGracefulFallback() {
        val raw = """
            gantt
                title Demo
                section A
                Task 1 :a1, 2026-01-01, 5d
        """.trimIndent()
        assertNull(parseMermaid(raw))
        assertNull(parseMermaid(""))
        assertNull(parseMermaid("flowchart TD\n"))
    }
}
