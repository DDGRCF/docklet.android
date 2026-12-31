package dev.ddgrcf.docklet.groups

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource as tr
import androidx.compose.ui.unit.dp
import dev.ddgrcf.docklet.proto.v1.AgentGroup
import dev.ddgrcf.docklet.proto.v1.AgentGroupSession
import dev.ddgrcf.docklet.proto.v1.SessionCompaction

internal data class MemberCompaction(val tool: String, val stats: SessionCompaction) {
    val alert get() = stats.frequent || stats.high_usage
}

internal fun AgentGroup.memberCompactions(sessions: List<AgentGroupSession>) = members.mapNotNull { tool ->
    val profile = profiles.singleOrNull { it.tool == tool } ?: return@mapNotNull null
    val stats = profile.sessionIn(sessions)?.compaction ?: return@mapNotNull null
    if (stats.auto_count == 0L && stats.manual_count == 0L) null else MemberCompaction(tool, stats)
}.sortedByDescending { it.alert }

@Composable
fun CompactionSummary(stats: SessionCompaction) {
    val total = stats.auto_count + stats.manual_count
    if (stats.frequent) Text(tr(R.string.team_compaction_frequent), color = MaterialTheme.colorScheme.error)
    if (stats.high_usage) Text(tr(R.string.team_compaction_high_usage), color = MaterialTheme.colorScheme.error)
    if (stats.capped) Text(tr(R.string.team_compaction_capped, total))
    Text(tr(R.string.team_compaction_counts, stats.auto_count, stats.manual_count))
    // 未上报和明确上报 0 token 是两种不同的情况。
    Text(when (stats.metered_count) {
        0L -> tr(R.string.team_compaction_unmetered)
        total -> tr(R.string.team_compaction_usage, stats.summary_tokens)
        else -> tr(R.string.team_compaction_partial, stats.summary_tokens, stats.metered_count, total)
    })
}

@Composable
internal fun CompactionCard(name: String, stats: SessionCompaction) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            CompactionSummary(stats)
            val unknown = tr(R.string.team_compaction_unknown)
            Text(tr(R.string.team_compaction_latest,
                stats.tokens_before.takeIf { it > 0 }?.toString() ?: unknown,
                stats.estimated_tokens_after.takeIf { it > 0 }?.toString() ?: unknown),
                style = MaterialTheme.typography.bodySmall)
        }
    }
}
