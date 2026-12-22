package dev.auralink.data

/** v0.23 功能/插件预设：五档（互斥），仅控制 App 侧卡片可见性；不改宿主能力门控。 */
enum class FeaturePreset(val key: String, val label: String) {
    NATIVE("native", "原生"),
    INITIAL("initial", "初始"),
    PRESET("preset", "预设"),
    ALL_ON("all_on", "全部开启"),
    CUSTOM("custom", "自定义");

    companion object {
        val DEFAULT = INITIAL
        fun byKey(k: String?): FeaturePreset = entries.firstOrNull { it.key == k } ?: DEFAULT
    }
}

/** 可预设的 App 功能卡：id、显示名、关联能力键（用于置灰原因；null=不依赖宿主能力）。 */
data class FeatureItem(val id: String, val label: String, val capability: String? = null)

object FeatureCatalog {
    val ITEMS: List<FeatureItem> = listOf(
        FeatureItem("chats", "对话", "chats"),
        FeatureItem("notifications", "通知", "notifications"),
        FeatureItem("feedback", "反馈", "feedback"),
        FeatureItem("knowledge", "知识库", "knowledge"),
        FeatureItem("plugins", "插件", "plugins"),
        FeatureItem("backups", "备份", "backup"),
        FeatureItem("security", "安全", "security"),
        FeatureItem("agents_projects", "智能体 / 项目", "agents"),
        FeatureItem("maintenance", "服务状态", "maintenance"),
        FeatureItem("models", "模型与用量", "models"),
        FeatureItem("park", "外部应用", null)
    )
    val ALL_IDS: Set<String> = ITEMS.map { it.id }.toSet()
    /** 预设档常用子集。 */
    val PRESET_IDS: Set<String> = setOf("chats", "notifications", "feedback", "knowledge", "agents_projects", "models")

    /** 由档位+自定义集合求可见项集合。 */
    fun resolve(preset: FeaturePreset, custom: Set<String>): Set<String> = when (preset) {
        FeaturePreset.NATIVE -> emptySet()
        FeaturePreset.INITIAL -> ALL_IDS
        FeaturePreset.PRESET -> PRESET_IDS
        FeaturePreset.ALL_ON -> ALL_IDS
        FeaturePreset.CUSTOM -> custom
    }
}