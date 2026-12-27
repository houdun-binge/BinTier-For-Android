package dev.bintier.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 应用私有数据的加解密。
 *
 * 所有含密钥的内容（网络配置、邀请链接）都过这一层：AES-GCM + Android Keystore，
 * 密钥不出硬件，备份文件或 root 拿到的只是密文。
 */
object Secure {
    private const val ALIAS = "bintier_config_key"
    private const val IV_LEN = 12

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv + body, Base64.NO_WRAP)
    }

    fun decrypt(blob: String): String? = runCatching {
        val all = Base64.decode(blob, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, all.copyOfRange(0, IV_LEN)))
        String(cipher.doFinal(all.copyOfRange(IV_LEN, all.size)), Charsets.UTF_8)
    }.getOrNull()
}

data class ServiceItem(val id: String, val name: String, val url: String, val note: String, val type: String = "auto")
data class MemberItem(val id: String, val name: String, val role: String)
data class ServerItem(val id: String, val uri: String, val note: String)

/** 服务、成员、地址簿这类本地数据。桌面端是 TOML 文件，手机端统一存一份加密 JSON。 */
object AppStore {
    private const val PREFS = "bintier_app"
    private const val KEY = "app_data"
    private const val KEY_ONBOARDED = "onboarded"
    private const val KEY_THEME = "theme_mode"
    private const val KEY_LANGUAGE = "language"

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun read(ctx: Context): JSONObject {
        val blob = prefs(ctx).getString(KEY, null) ?: return JSONObject()
        val raw = Secure.decrypt(blob) ?: return JSONObject()
        return runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
    }

    private fun write(ctx: Context, obj: JSONObject) {
        prefs(ctx).edit().putString(KEY, Secure.encrypt(obj.toString())).apply()
    }

    fun onboardingDone(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_ONBOARDED, false)

    fun markOnboarded(ctx: Context) {
        prefs(ctx).edit().putBoolean(KEY_ONBOARDED, true).apply()
    }

    /** 外观模式：system（跟随系统）/ light / dark。 */
    fun themeMode(ctx: Context): String = prefs(ctx).getString(KEY_THEME, "system") ?: "system"

    fun setThemeMode(ctx: Context, mode: String) {
        prefs(ctx).edit().putString(KEY_THEME, mode).apply()
    }

    /** 应用内语言：zh（默认）/ en，不跟随系统语言。 */
    fun language(ctx: Context): String =
        AppLanguage.normalize(prefs(ctx).getString(KEY_LANGUAGE, null))

    fun setLanguage(ctx: Context, language: String) {
        prefs(ctx).edit().putString(KEY_LANGUAGE, AppLanguage.normalize(language)).apply()
    }

    private fun arr(root: JSONObject, name: String): JSONArray = root.optJSONArray(name) ?: JSONArray()

    fun services(ctx: Context): List<ServiceItem> {
        val a = arr(read(ctx), "services")
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            ServiceItem(
                o.optString("id"),
                o.optString("name"),
                o.optString("url"),
                o.optString("note"),
                o.optString("type", "auto"),
            )
        }
    }

    fun addService(ctx: Context, name: String, url: String, note: String = "", type: String = "auto") {
        val root = read(ctx)
        val a = arr(root, "services")
        a.put(
            JSONObject()
                .put("id", System.currentTimeMillis().toString())
                .put("name", name)
                .put("url", url)
                .put("note", note)
                .put("type", type),
        )
        root.put("services", a)
        write(ctx, root)
    }

    fun removeService(ctx: Context, id: String) {
        val root = read(ctx)
        val a = arr(root, "services")
        val kept = JSONArray()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            if (o.optString("id") != id) kept.put(o)
        }
        root.put("services", kept)
        write(ctx, root)
    }

    fun members(ctx: Context): List<MemberItem> {
        val a = arr(read(ctx), "members")
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            MemberItem(o.optString("id"), o.optString("name"), o.optString("role"))
        }
    }

    fun addMember(ctx: Context, name: String, role: String) {
        val root = read(ctx)
        val a = arr(root, "members")
        a.put(JSONObject().put("id", System.currentTimeMillis().toString()).put("name", name).put("role", role))
        root.put("members", a)
        write(ctx, root)
    }

    fun removeMember(ctx: Context, id: String) {
        val root = read(ctx)
        val a = arr(root, "members")
        val kept = JSONArray()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            if (o.optString("id") != id) kept.put(o)
        }
        root.put("members", kept)
        write(ctx, root)
    }

    fun servers(ctx: Context): List<ServerItem> {
        val a = arr(read(ctx), "servers")
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            ServerItem(o.optString("id"), o.optString("uri"), o.optString("note"))
        }
    }

    fun addServer(ctx: Context, uri: String, note: String = "") {
        val root = read(ctx)
        val a = arr(root, "servers")
        a.put(JSONObject().put("id", System.currentTimeMillis().toString()).put("uri", uri).put("note", note))
        root.put("servers", a)
        write(ctx, root)
    }

    fun removeServer(ctx: Context, id: String) {
        val root = read(ctx)
        val a = arr(root, "servers")
        val kept = JSONArray()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            if (o.optString("id") != id) kept.put(o)
        }
        root.put("servers", kept)
        write(ctx, root)
    }

    /** 撤销删除：把地址簿条目插回原位置（默认追加到末尾）。 */
    fun restoreServer(ctx: Context, item: ServerItem, index: Int = Int.MAX_VALUE) {
        val root = read(ctx)
        val a = arr(root, "servers")
        val items = ArrayList<JSONObject>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            if (o.optString("id") != item.id) items.add(o)
        }
        items.add(
            index.coerceIn(0, items.size),
            JSONObject().put("id", item.id).put("uri", item.uri).put("note", item.note),
        )
        val out = JSONArray()
        items.forEach { out.put(it) }
        root.put("servers", out)
        write(ctx, root)
    }

    // ---- 分应用代理：mode = "all" 全部应用 / "selected" 仅选中的应用 ----
    fun perAppMode(ctx: Context): String = read(ctx).optString("perAppMode", "all")

    fun allowedApps(ctx: Context): Set<String> {
        val a = arr(read(ctx), "allowed")
        return (0 until a.length()).mapNotNull { a.optString(it).takeIf { s -> s.isNotEmpty() } }.toSet()
    }

    fun setPerApp(ctx: Context, mode: String, allowed: Set<String>) {
        val root = read(ctx)
        root.put("perAppMode", mode)
        val a = JSONArray()
        allowed.forEach { a.put(it) }
        root.put("allowed", a)
        write(ctx, root)
    }

    // ---- 远程桌面查看器偏好：只保存画质设置，不保存地址与访问口令 ----
    fun remoteDesktopPrefs(ctx: Context): RemoteDesktopPrefs {
        val o = read(ctx).optJSONObject("remoteDesktopPrefs")
        return RemoteDesktopPrefs.normalized(
            fpsCap = o?.optInt("fpsCap", 0) ?: 0,
            dataSaver = o?.optBoolean("dataSaver", false) ?: false,
        )
    }

    fun setRemoteDesktopPrefs(ctx: Context, prefs: RemoteDesktopPrefs) {
        val normalized = RemoteDesktopPrefs.normalized(prefs.fpsCap, prefs.dataSaver)
        val root = read(ctx)
        root.put(
            "remoteDesktopPrefs",
            JSONObject()
                .put("fpsCap", normalized.fpsCap)
                .put("dataSaver", normalized.dataSaver),
        )
        write(ctx, root)
    }
}
