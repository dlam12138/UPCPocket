package com.upcpocket.app.data.prefs

import android.annotation.SuppressLint
import android.content.Context
import com.upcpocket.app.account.api.AccountGeneration
import com.upcpocket.app.account.api.SchoolAccountId
import com.upcpocket.app.data.library.LibraryUser
import com.upcpocket.app.platform.AccountMask
import com.upcpocket.app.platform.crypto.KeystoreSessionCrypto
import com.upcpocket.app.platform.crypto.SessionCrypto
import org.json.JSONObject

/** 本机兼容数据与清理；校内在线协议已闭源。 */
class SchoolSessionStore(
    context: Context,
    /**
     * 加解密实现。生产环境固定用 Android Keystore（默认值）；
     * 只有单元测试会换掉它 —— Robolectric 没有可用的 AndroidKeyStore 软件实现，
     * 而“换号隔离/失效清理”这些行为必须真的读写一遍密文才算验证过。
     */
    private val crypto: SessionCrypto = KeystoreSessionCrypto,
) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    data class SavedLibrarySession(
        val token: String,
        val user: LibraryUser,
        val savedAt: Long,
        val accountId: SchoolAccountId,
        val credentialGeneration: AccountGeneration,
    )

    /** 本机兼容数据与清理；校内在线协议已闭源。 */
    data class SavedPowerForm(
        val viewState: String,
        val viewStateGenerator: String,
        val eventValidation: String,
        val savedAt: Long,
    )

    // ── 图书馆 ────────────────────────────────────────────────────────────

    @Synchronized
    @SuppressLint("ApplySharedPref")
    fun saveLibrary(
        token: String,
        user: LibraryUser,
        accountId: SchoolAccountId,
        credentialGeneration: AccountGeneration,
    ): Boolean {
        if (token.isBlank()) return false
        val payload = JSONObject()
            .put("token", token)
            .put("id", user.id)
            .put("username", user.username)
            .put("name", user.name)
            .put("savedAt", System.currentTimeMillis())
            .put("accountId", accountId.value)
            .put("credentialGeneration", credentialGeneration.value)
            .toString()
        return runCatching { prefs.edit().putString(KEY_LIBRARY, encrypt(payload)).commit() }
            .getOrDefault(false)
            .also { saved ->
                if (!saved) prefs.edit().remove(KEY_LIBRARY).apply()
            }
    }

    /**
     * 只有会话仍然属于当前 accountId 与凭据代次时才返回；旧格式、旧账号、旧代次
     * 都直接删除，绝不允许换号后恢复上一位用户的 token。
     */
    @Synchronized
    fun loadLibrary(
        expectedAccountId: SchoolAccountId,
        expectedCredentialGeneration: AccountGeneration,
    ): SavedLibrarySession? {
        val stored = prefs.getString(KEY_LIBRARY, null) ?: return null
        return runCatching {
            val json = JSONObject(decrypt(stored))
            val token = json.optString("token")
            val accountId = SchoolAccountId(json.optString("accountId"))
            val generation = AccountGeneration(json.optLong("credentialGeneration"))
            if (token.isBlank() ||
                accountId != expectedAccountId ||
                generation != expectedCredentialGeneration
            ) {
                return dropLibrary()
            }
            SavedLibrarySession(
                token = token,
                user = LibraryUser(
                    id = json.optString("id"),
                    username = json.optString("username"),
                    name = json.optString("name").ifBlank { json.optString("username") },
                ),
                savedAt = json.optLong("savedAt"),
                accountId = accountId,
                credentialGeneration = generation,
            )
        }.getOrElse { dropLibrary() }
    }

    @Synchronized
    @SuppressLint("ApplySharedPref")
    fun clearLibrary(): Boolean = prefs.edit().remove(KEY_LIBRARY).commit()

    // ── 唐岛湾电费会话表单 ────────────────────────────────────────────────

    @Synchronized
    fun savePowerForm(form: SavedPowerForm) {
        if (form.viewState.isBlank() || form.eventValidation.isBlank()) return
        val payload = JSONObject()
            .put("vs", form.viewState)
            .put("vg", form.viewStateGenerator)
            .put("ev", form.eventValidation)
            .put("savedAt", form.savedAt)
            .toString()
        runCatching { prefs.edit().putString(KEY_POWER_FORM, encrypt(payload)).apply() }
            .onFailure { prefs.edit().remove(KEY_POWER_FORM).apply() }
    }

    @Synchronized
    fun loadPowerForm(): SavedPowerForm? {
        val stored = prefs.getString(KEY_POWER_FORM, null) ?: return null
        return runCatching {
            val json = JSONObject(decrypt(stored))
            val vs = json.optString("vs")
            val ev = json.optString("ev")
            if (vs.isBlank() || ev.isBlank()) return dropPowerForm()
            SavedPowerForm(
                viewState = vs,
                viewStateGenerator = json.optString("vg"),
                eventValidation = ev,
                savedAt = json.optLong("savedAt"),
            )
        }.getOrElse { dropPowerForm() }
    }

    @Synchronized
    fun clearPowerForm() {
        prefs.edit().remove(KEY_POWER_FORM).apply()
    }

    // ── 整体清理 ──────────────────────────────────────────────────────────

    /** 只清某个业务，不影响其他系统已经建立的会话。 */
    @Synchronized
    @SuppressLint("ApplySharedPref")
    fun clearAll() {
        prefs.edit().clear().commit()
    }

    /**
     * 清掉**全部**持久化会话（退出学校登录 / 关闭“记住登录”时用）。
     *
     * 图书馆单业务退出请用 [clearLibrary]，否则会把仍有效的会话一起踢掉。
     * 返回 false 表示磁盘提交失败；账号失效协调必须据此保持“清理中”。
     */
    @Synchronized
    @SuppressLint("ApplySharedPref")
    fun clear(): Boolean = prefs.edit().clear().commit()

    @SuppressLint("ApplySharedPref")
    private fun dropLibrary(): SavedLibrarySession? {
        prefs.edit().remove(KEY_LIBRARY).commit()
        return null
    }

    @SuppressLint("ApplySharedPref")
    private fun dropPowerForm(): SavedPowerForm? {
        prefs.edit().remove(KEY_POWER_FORM).commit()
        return null
    }

    private fun encrypt(plain: String): String = crypto.encrypt(plain)

    private fun decrypt(stored: String): String = crypto.decrypt(stored)

    companion object {
        /**
         * 账号的展示用摘要：只保留首尾字符，中间打码。
         *
         * 目的是让用户能核对“现在登录的是不是我”，而不是把学工号完整写进界面或日志。
         */
        fun maskAccount(raw: String): String = AccountMask.mask(raw)

        private const val PREFS_NAME = "school_session"
        private const val KEY_LIBRARY = "library"
        private const val KEY_POWER_FORM = "power_form"
    }
}
