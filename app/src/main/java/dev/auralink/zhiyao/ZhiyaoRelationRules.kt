package dev.auralink.zhiyao

/** 关系变化规则：只允许事件驱动，单事件单维度位移封顶，状态钳制在 0..1。 */
object ZhiyaoRelationRules {
    const val MAX_DELTA_PER_EVENT = 0.05
    const val BASELINE_VALUE = 0.5

    fun baseline(now: Long): ZhiyaoRelationState = ZhiyaoRelationState(
        values = ZhiyaoRelationDimension.entries.associateWith { BASELINE_VALUE },
        updatedAt = now,
        version = 1
    )

    fun applyImpact(
        state: ZhiyaoRelationState,
        impact: Map<ZhiyaoRelationDimension, Double>,
        now: Long
    ): ZhiyaoRelationState {
        require(impact.isNotEmpty()) { "关系事件必须带影响维度" }
        val next = state.values.toMutableMap()
        for ((dimension, delta) in impact) {
            require(delta.isFinite()) { "影响值必须是有限数：" + dimension.key }
            val capped = delta.coerceIn(-MAX_DELTA_PER_EVENT, MAX_DELTA_PER_EVENT)
            next[dimension] = (next.getValue(dimension) + capped).coerceIn(0.0, 1.0)
        }
        return state.copy(values = next, updatedAt = now, version = state.version + 1)
    }
}
