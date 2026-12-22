package dev.auralink.data

import android.content.Context

/** 宠物外观/名称的 UI 状态（本机偏好，不是宿主宠物业务数据）。 */
data class PetUi(
    val name: String = PetPrefs.DEFAULT_PET_NAME,
    val skinId: String = PetSkinCatalog.DEFAULT_ID
)

/**
 * 宠物本机外观偏好（UI-REDESIGN-SHELL §10.6.7）。
 *
 * 仅保存名称与皮肤 id；不上传、不写日志。宿主宠物 provider 就绪后，
 * 真实名称/外观同步需另立 SPEC，不在本偏好文件里伪造业务数据。
 */
class PetPrefs(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("pet_prefs", Context.MODE_PRIVATE)

    fun name(): String {
        val name = prefs.getString(KEY_NAME, null)?.trim().orEmpty()
        return name.takeIf { it.isNotEmpty() }?.take(MAX_NAME_LENGTH) ?: DEFAULT_PET_NAME
    }

    fun setName(value: String) {
        val normalized = value.trim().take(MAX_NAME_LENGTH).ifBlank { DEFAULT_PET_NAME }
        prefs.edit().putString(KEY_NAME, normalized).apply()
    }

    fun skinId(): String = PetSkinCatalog.byId(prefs.getString(KEY_SKIN, null)).id

    fun setSkinId(id: String) {
        // 只持久化清单中存在且当前可选的皮肤；不可选素材不会被误写为当前皮肤。
        val skin = PetSkinCatalog.byIdOrNull(id) ?: return
        if (!skin.selectable) return
        prefs.edit().putString(KEY_SKIN, skin.id).apply()
    }

    companion object {
        const val DEFAULT_PET_NAME = "小蓝"
        const val MAX_NAME_LENGTH = 32
        private const val KEY_NAME = "pet_name"
        private const val KEY_SKIN = "pet_skin_id"
    }
}
