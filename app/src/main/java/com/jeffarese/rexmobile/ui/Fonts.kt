package com.jeffarese.rexmobile.ui

import android.content.Context
import android.content.res.Resources
import android.graphics.Typeface
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.res.ResourcesCompat
import com.jeffarese.rexmobile.R
import com.jeffarese.rexmobile.model.CjkFontStyle
import java.util.concurrent.ConcurrentHashMap

/**
 * The monospace font of the terminal and of the app's terminal text: JetBrainsMono Nerd Font Mono, then
 * Noto's symbol fonts for what it lacks, such as Claude Code's ⏵ ⏸ ⏺ ⎿ ✻ ◐. Android's own fonts draw
 * those as boxes, or as color emoji, where macOS has fonts for them all.
 *
 * Fallback fonts of the app's own need Android 10. Before that, Android's fallback follows the Nerd Font.
 * Built on first use, or ahead of it by [prewarm]; anything that fails to load falls back rather than
 * failing the app. Each is built once, whichever thread asks first, while the others wait for it.
 */
object RexFonts {
    private val SYMBOLS = intArrayOf(R.font.noto_sans_symbols2, R.font.noto_sans_symbols, R.font.noto_sans_math)

    @Volatile private var app: Context? = null
    /** The font files, read once for all typefaces: together they come to about 42 MB (including Maple Mono CN). */
    private val files by lazy { if (Build.VERSION.SDK_INT >= 29) loadFiles() else null }
    private val terminal by lazy { build(bold = false) ?: plain() ?: Typeface.MONOSPACE }
    private val terminalBold by lazy { buildBoldOnly() }
    private val mono by lazy { build(bold = true) }

    /** Remember the app, to load the fonts from when they are first wanted. */
    fun init(context: Context) {
        app = context.applicationContext
    }

    /** Build the fonts now, off the main thread, so the first terminal or screen of them doesn't wait. */
    fun prewarm() {
        terminal
        terminalBold
        mono
    }

    private val terminalCache = ConcurrentHashMap<CjkFontStyle, Typeface>()
    private val terminalBoldCache = ConcurrentHashMap<CjkFontStyle, Typeface>()

    /** For the terminal regular weight, honoring the selected [style]. */
    fun terminal(context: Context, style: CjkFontStyle = CjkFontStyle.MAPLE_MONO_CN): Typeface {
        if (app == null) init(context)
        if (style == CjkFontStyle.MAPLE_MONO_CN) return terminal
        return terminalCache.getOrPut(style) { build(bold = false, style = style) ?: plain() ?: Typeface.MONOSPACE }
    }

    /** For the terminal bold weight (real bold glyphs for both Latin and CJK, avoiding blurry fake bold). */
    fun terminalBold(context: Context, style: CjkFontStyle = CjkFontStyle.MAPLE_MONO_CN): Typeface? {
        if (app == null) init(context)
        if (style == CjkFontStyle.MAPLE_MONO_CN) return terminalBold
        return terminalBoldCache[style] ?: buildBoldOnly(style)?.also { terminalBoldCache[style] = it }
    }

    /** For Compose: regular and bold, with the symbol fonts when there are custom fallbacks. */
    fun monoFamily(): FontFamily = mono?.let { FontFamily(it) }
        ?: FontFamily(Font(R.font.jetbrains_mono), Font(R.font.jetbrains_mono_bold, FontWeight.Bold))

    private fun plain(): Typeface? = app?.let { ctx -> runCatching { ResourcesCompat.getFont(ctx, R.font.jetbrains_mono) }.getOrNull() }

    private fun build(bold: Boolean, style: CjkFontStyle = CjkFontStyle.MAPLE_MONO_CN): Typeface? {
        if (Build.VERSION.SDK_INT < 29) return null
        // Throwable: some environments, such as unit tests, can't load fonts at all.
        return try {
            files?.typeface(bold, style)
        } catch (e: Throwable) {
            null
        }
    }

    private fun buildBoldOnly(style: CjkFontStyle = CjkFontStyle.MAPLE_MONO_CN): Typeface? {
        if (Build.VERSION.SDK_INT < 29) return null
        return try {
            files?.boldTypeface(style)
        } catch (e: Throwable) {
            null
        }
    }

    @RequiresApi(29)
    private fun loadFiles(): Files? {
        val res = app?.resources ?: return null
        return try {
            Files(res)
        } catch (e: Throwable) {
            null
        }
    }

    /** The fonts, shared by the typefaces built from them. */
    @RequiresApi(29)
    private class Files(res: Resources) {
        private fun font(res: Resources, id: Int, weight: Int = 400) = android.graphics.fonts.Font.Builder(res, id).setWeight(weight).build()

        private val regular = font(res, R.font.jetbrains_mono)
        private val bold = font(res, R.font.jetbrains_mono_bold, 700)
        private val cjkRegular = font(res, R.font.maple_mono_cn)
        private val cjkBold = font(res, R.font.maple_mono_cn_bold, 700)
        private val symbols = SYMBOLS.map { android.graphics.fonts.FontFamily.Builder(font(res, it)).build() }

        fun typeface(withBold: Boolean, style: CjkFontStyle = CjkFontStyle.MAPLE_MONO_CN): Typeface {
            val main = android.graphics.fonts.FontFamily.Builder(regular)
            if (withBold) main.addFont(bold)
            val builder = Typeface.CustomFallbackBuilder(main.build())
            for (family in symbols) builder.addCustomFallback(family)
            if (style == CjkFontStyle.MAPLE_MONO_CN) {
                val cjk = android.graphics.fonts.FontFamily.Builder(cjkRegular)
                if (withBold) cjk.addFont(cjkBold)
                builder.addCustomFallback(cjk.build())
            }
            val fallback = if (style == CjkFontStyle.SYSTEM_MONO) "monospace" else "sans-serif"
            return builder.setSystemFallback(fallback).build()
        }

        fun boldTypeface(style: CjkFontStyle = CjkFontStyle.MAPLE_MONO_CN): Typeface {
            val main = android.graphics.fonts.FontFamily.Builder(bold).build()
            val builder = Typeface.CustomFallbackBuilder(main)
            for (family in symbols) builder.addCustomFallback(family)
            if (style == CjkFontStyle.MAPLE_MONO_CN) {
                val cjk = android.graphics.fonts.FontFamily.Builder(cjkBold).build()
                builder.addCustomFallback(cjk)
            }
            val fallback = if (style == CjkFontStyle.SYSTEM_MONO) "monospace" else "sans-serif"
            return builder
                .setStyle(android.graphics.fonts.FontStyle(android.graphics.fonts.FontStyle.FONT_WEIGHT_BOLD, android.graphics.fonts.FontStyle.FONT_SLANT_UPRIGHT))
                .setSystemFallback(fallback)
                .build()
        }
    }
}
