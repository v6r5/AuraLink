package dev.auralink.data

/**
 * 大肥鱼皮肤清单（UI-REDESIGN-SHELL §10.6.7 / §11）。
 *
 * 只登记已核实的 id、署名与许可；是否把 llm-pet 素材内置进 APK 尚未拍板，
 * 因此两套大肥鱼皮肤当前为 PENDING_DECISION，不下载、不打包、不伪造预览。
 */
enum class PetSkinAssetState {
    /** 系统自带几何化身，不涉及第三方素材。 */
    DEFAULT_GEOMETRY,
    /** 已核实来源与许可，但素材内置/按需下载方式待用户确认。 */
    PENDING_DECISION
}

data class PetSkin(
    val id: String,
    val displayName: String,
    val description: String,
    val assetState: PetSkinAssetState,
    val attribution: String? = null,
    val license: String? = null,
    val sourceUrl: String? = null
) {
    val selectable: Boolean
        get() = assetState == PetSkinAssetState.DEFAULT_GEOMETRY

    /** 不可选时的稳定原因码，UI 直接展示，不冒充已安装素材。 */
    val unavailableReason: String?
        get() = when (assetState) {
            PetSkinAssetState.DEFAULT_GEOMETRY -> null
            PetSkinAssetState.PENDING_DECISION -> "SKIN_ASSET_PENDING_DECISION"
        }
}

object PetSkinCatalog {
    const val DEFAULT_ID = "default"
    const val DEEPSEEK_STANDARD_ID = "deepseek-standard"
    const val DEEPSEEK_CHIBI_ID = "deepseek-chibi"

    val Default = PetSkin(
        id = DEFAULT_ID,
        displayName = "默认几何化身",
        description = "系统自带占位几何形；蓝色大肥鱼素材未内置时不冒充已安装皮肤。",
        assetState = PetSkinAssetState.DEFAULT_GEOMETRY
    )

    val DeepseekStandard = PetSkin(
        id = DEEPSEEK_STANDARD_ID,
        displayName = "DeepSeek 蓝色大肥鱼 · 标准版",
        description = "蓝发、鲸鳍与鲸尾的海洋主题桌宠。",
        assetState = PetSkinAssetState.PENDING_DECISION,
        attribution = "ZipZipPipe / 上善",
        license = "CC BY-NC-SA 4.0（仅限非商业；须署名；相同方式共享）",
        sourceUrl = "https://github.com/savanna0425/llm-pet"
    )

    val DeepseekChibi = PetSkin(
        id = DEEPSEEK_CHIBI_ID,
        displayName = "DeepSeek 蓝色大肥鱼 · Q 版",
        description = "蓝发、鲸鳍与鲸尾的 Q 版海洋主题桌宠。",
        assetState = PetSkinAssetState.PENDING_DECISION,
        attribution = "ZipZipPipe / 上善",
        license = "CC BY-NC-SA 4.0（仅限非商业；须署名；相同方式共享）",
        sourceUrl = "https://github.com/savanna0425/llm-pet"
    )

    val all: List<PetSkin> = listOf(Default, DeepseekStandard, DeepseekChibi)

    fun byIdOrNull(id: String?): PetSkin? = all.firstOrNull { it.id == id }

    /** 未知 id 一律回退到默认几何化身，避免旧偏好导致崩溃。 */
    fun byId(id: String?): PetSkin = byIdOrNull(id) ?: Default

    /** 当前实际可选的皮肤；大肥鱼素材在用户决定前不可选。 */
    val selectable: List<PetSkin> get() = all.filter { it.selectable }
}
