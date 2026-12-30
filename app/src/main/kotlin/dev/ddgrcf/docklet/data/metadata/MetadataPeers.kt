package dev.ddgrcf.docklet.data.metadata

import dev.ddgrcf.docklet.core.relay.ConnectionState
import dev.ddgrcf.docklet.core.relay.RelayDevice
import dev.ddgrcf.docklet.core.store.SecretPrefs
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** 按工作站增减在线任务。单台电脑掉线或取消配对不会中断其他电脑在途的请求。 */
internal suspend fun watchMetadataPeers(
    connection: Flow<ConnectionState>,
    bridges: Flow<List<RelayDevice>>,
    preferences: Flow<SecretPrefs>,
    sync: suspend (String) -> Unit,
) = coroutineScope {
    val workers = mutableMapOf<String, Job>()
    combine(connection, bridges, preferences) { state, devices, prefs ->
        if (state != ConnectionState.CONNECTED) emptySet() else devices.asSequence()
            .filter { it.kind == "bridge" && it.online && it.id.isNotBlank() && it.id in prefs.peerPins }
            .map { it.id }
            .toSet()
    }.distinctUntilChanged().collect { online ->
        for (id in workers.keys - online) workers.remove(id)?.cancel()
        for (id in online - workers.keys) workers[id] = launch { sync(id) }
    }
}
