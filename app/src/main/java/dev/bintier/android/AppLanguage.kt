package dev.bintier.android

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.StringRes
import java.util.Locale

/**
 * 应用内语言：默认固定简体中文，不跟随系统语言；用户可在设置页切换 English。
 * 语言偏好由 [AppStore] 持久化，界面和用户可见文案统一通过这里解析资源。
 */
object AppLanguage {
    const val ZH = "zh"
    const val EN = "en"
    const val DEFAULT = ZH

    fun normalize(language: String?): String =
        if (language?.lowercase(Locale.ROOT)?.startsWith(EN) == true) EN else DEFAULT

    fun locale(language: String?): Locale =
        if (normalize(language) == EN) Locale.ENGLISH else Locale.SIMPLIFIED_CHINESE

    /** 用应用内选择的语言构造 Context，覆盖系统语言与系统 per-app locale。 */
    fun wrap(context: Context, language: String? = AppStore.language(context)): Context {
        val config = Configuration(context.resources.configuration)
        config.setLocale(locale(language))
        return context.createConfigurationContext(config)
    }
}

fun Context.appString(@StringRes resId: Int, vararg args: Any): String =
    AppLanguage.wrap(this).getString(resId, *args)
