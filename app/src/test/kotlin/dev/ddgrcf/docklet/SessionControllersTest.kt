package dev.ddgrcf.docklet.vm

import dev.ddgrcf.docklet.proto.v1.FileEntry
import dev.ddgrcf.docklet.proto.v1.SlashCommand
import dev.ddgrcf.docklet.proto.v1.WorkspaceContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SessionControllersTest {
    private var route = SessionRoute("bridge", "one", "codex", "a", "a", "/work")

    @Test
    fun fileSearchDebouncesAndDropsResponsesAfterNavigation() = runTest {
        val queries = mutableListOf<String>()
        val suggestions = ComposerSuggestionsController(
            this, { route },
            listFiles = { _, query ->
                queries.add(query)
                route = route.copy(session = "two")
                listOf(FileEntry(rel_path = "stale"))
            },
            listCommands = { emptyList() },
            isRpc = { true },
        )
        suggestions.searchFiles("s")
        suggestions.searchFiles(" src ")
        advanceUntilIdle()
        assertEquals(listOf("src"), queries)
        assertTrue(suggestions.files.value.isEmpty())
    }

    @Test
    fun newerCommandListWinsEvenWhenTheFirstResponseArrivesLast() = runTest {
        val slow = CompletableDeferred<List<SlashCommand>>()
        var calls = 0
        val suggestions = ComposerSuggestionsController(
            this, { route },
            listFiles = { _, _ -> emptyList() },
            listCommands = { if (++calls == 1) slow.await() else listOf(SlashCommand(name = "latest")) },
            isRpc = { true },
            now = { 100L },
        )
        launch { suggestions.refreshCommands() }
        runCurrent()
        suggestions.refreshCommands()
        slow.complete(listOf(SlashCommand(name = "old")))
        suggestions.requestCommands()
        advanceUntilIdle()
        assertEquals(2, calls)
        assertEquals("latest", suggestions.commands.value.single().name)
    }

    @Test
    fun detailedWorkspaceRequestSupersedesSummaryAndSurvivesAnotherSummary() = runTest {
        val requests = mutableListOf<Boolean>()
        val result = CompletableDeferred<WorkspaceContext>()
        val controller = WorkspaceContextController(
            this,
            load = { _, diff ->
                requests.add(diff)
                result.await()
            },
            route = { route },
            onDirectory = { route = route.copy(cwd = it) },
        )
        controller.refresh(false)
        runCurrent()
        controller.refresh(true)
        runCurrent()
        controller.refresh(false)
        runCurrent()
        assertEquals(listOf(false, true), requests)
        assertTrue(controller.loading.value)
        result.complete(WorkspaceContext(cwd = "/repo", git_diff = "patch"))
        advanceUntilIdle()
        assertEquals("/repo", route.cwd)
        assertEquals("patch", controller.context.value?.gitDiff)
        assertFalse(controller.loading.value)
        controller.reset()
        assertNull(controller.context.value)
    }

    @Test
    fun previousSessionCannotReplaceCurrentDirectory() = runTest {
        val result = CompletableDeferred<WorkspaceContext>()
        val controller = WorkspaceContextController(
            this,
            load = { _, _ -> result.await() },
            route = { route },
            onDirectory = { error("Unexpected directory update") },
        )
        controller.refresh(false)
        runCurrent()
        route = route.copy(session = "two")
        result.complete(WorkspaceContext(cwd = "/old"))
        advanceUntilIdle()
        assertNull(controller.context.value)
        assertFalse(controller.loading.value)
    }

    @Test
    fun directoryChangeDuringLoadFetchesTheNewDirectoryWithoutPublishingTheOldOne() = runTest {
        val published = mutableListOf<String>()
        val controller = WorkspaceContextController(
            this,
            load = { target, _ ->
                if (target.cwd == "/work") route = route.copy(cwd = "/new")
                WorkspaceContext(cwd = target.cwd)
            },
            route = { route },
            onDirectory = { published.add(it) },
        )
        controller.refresh(false)
        advanceUntilIdle()
        assertEquals(listOf("/new"), published)
        assertEquals("/new", controller.context.value?.cwd)
        assertFalse(controller.loading.value)
    }
}
