package dev.ddgrcf.docklet.data.metadata

/**
 * changes 是本次实际编辑。defaults 只在对应的主字段从未被记录时补齐，墓碑也算已知。
 * 等队列恢复后再做这个判断，避免拿本机工程快照覆盖后台已同步的名称或外观。
 */
internal data class MetadataEdit(
    val changes: Map<MetadataKey, String?> = emptyMap(),
    val defaults: Map<MetadataKey, Map<MetadataKey, String>> = emptyMap(),
) {
    operator fun plus(next: MetadataEdit) = MetadataEdit(changes + next.changes, defaults + next.defaults)

    fun resolve(known: Set<MetadataKey>): Map<MetadataKey, String?> {
        if (defaults.isEmpty()) return changes
        return buildMap {
            for ((primary, values) in defaults) {
                if (primary in known || (primary in changes && changes[primary] == null)) continue
                for ((key, value) in values) if (key !in known) put(key, value)
            }
            putAll(changes)
        }
    }
}
