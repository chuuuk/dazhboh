package ua.dazhboh.widget.ui

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

val LocalLocalizedContext = compositionLocalOf<Context?> { null }

@Composable
fun locString(@StringRes resId: Int): String {
    val ctx = LocalLocalizedContext.current ?: LocalContext.current
    return ctx.getString(resId)
}

@Composable
fun locString(@StringRes resId: Int, vararg formatArgs: Any): String {
    val ctx = LocalLocalizedContext.current ?: LocalContext.current
    return ctx.getString(resId, *formatArgs)
}

object LocaleHelper {

    fun getLocalizedContext(context: Context, languageCode: String): Context {
        val locale = resolveLocale(languageCode)
        val config = Configuration(context.resources.configuration)
        config.setLocale(locale)
        return context.createConfigurationContext(config)
    }

    fun getString(context: Context, @StringRes resId: Int, languageCode: String): String {
        val localizedCtx = getLocalizedContext(context, languageCode)
        return localizedCtx.getString(resId)
    }

    fun getString(
        context: Context,
        @StringRes resId: Int,
        languageCode: String,
        vararg formatArgs: Any
    ): String {
        val localizedCtx = getLocalizedContext(context, languageCode)
        return localizedCtx.getString(resId, *formatArgs)
    }

    fun isEnglish(context: Context, languageCode: String): Boolean {
        return when (languageCode.lowercase()) {
            "en" -> true
            "uk" -> false
            else -> resolveSystemLocale().language.equals("en", ignoreCase = true)
        }
    }

    private fun resolveLocale(languageCode: String): Locale {
        return when (languageCode.lowercase()) {
            "uk" -> Locale("uk")
            "en" -> Locale.ENGLISH
            else -> resolveSystemLocale()
        }
    }

    private fun resolveSystemLocale(): Locale {
        return Resources.getSystem().configuration.locales.get(0) ?: Locale.getDefault()
    }
}
