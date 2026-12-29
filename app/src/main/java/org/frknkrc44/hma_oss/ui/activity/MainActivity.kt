package org.frknkrc44.hma_oss.ui.activity

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowInsetsControllerCompat
import androidx.navigation.findNavController
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.DynamicColorsOptions
import icu.nullptr.hidemyapplist.MyApp.Companion.hmaApp
import icu.nullptr.hidemyapplist.service.PrefManager
import icu.nullptr.hidemyapplist.service.ServiceClient
import icu.nullptr.hidemyapplist.ui.util.ThemeUtils
import icu.nullptr.hidemyapplist.util.ConfigUtils
import org.frknkrc44.hma_oss.BuildConfig
import org.frknkrc44.hma_oss.R
import org.frknkrc44.hma_oss.databinding.ActivityMainBinding
import org.frknkrc44.hma_oss.ui.glass.GlassCanvasDrawable
import org.frknkrc44.hma_oss.ui.glass.GlassPalette

class MainActivity : AppCompatActivity() {
    var readyToKill: Boolean = true
    var currentConfiguration: Configuration? = null

    private var cachedPalette: GlassPalette? = null

    val glassPalette: GlassPalette
        get() = cachedPalette ?: GlassPalette.from(this).also { cachedPalette = it }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()

        // I add this manually because the E2E code is not working like I want
        // They should give us a separate method to set it for enableEdgeToEdge
        // Source: https://github.com/androidx/androidx/blob/c0f9aabcf6f32029249ac7647711744b68e2a003/activity/activity/src/main/java/androidx/activity/EdgeToEdge.kt#L299
        window.isNavigationBarContrastEnforced = !PrefManager.systemWallpaper

        if (DynamicColors.isDynamicColorAvailable()) {
            DynamicColors.applyToActivityIfAvailable(
                this,
                DynamicColorsOptions.Builder().also {
                    if (!ThemeUtils.isSystemAccent) {
                        it.setThemeOverlay(ThemeUtils.getColorThemeStyleRes(this))
                    }
                }.build(),
            )
        } else {
            theme.applyStyle(ThemeUtils.getColorThemeStyleRes(this), true)
        }

        // Re-resolve GlassPalette after DynamicColors / Settings color theme overlay is applied
        cachedPalette = GlassPalette.from(this)
        applyWallpaperBackgroundColor()

        currentConfiguration = resources.configuration

        val binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val useLightSystemBars = !glassPalette.isNight && !PrefManager.systemWallpaper
        WindowInsetsControllerCompat(window, binding.root).apply {
            isAppearanceLightStatusBars = useLightSystemBars
            isAppearanceLightNavigationBars = useLightSystemBars
        }
    }

    override fun onApplyThemeResource(theme: Resources.Theme, resid: Int, first: Boolean) {
        super.onApplyThemeResource(theme, resid, first)

        theme.applyStyle(ThemeUtils.getOverlayThemeStyleRes(this), true)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)

        if (isNightModeEnabled(currentConfiguration) != isNightModeEnabled(newConfig)) {
            readyToKill = false
            recreate()
        }

        currentConfiguration = newConfig
    }

    override fun onSupportNavigateUp(): Boolean {
        val navController = this.findNavController(R.id.nav_host_fragment)
        return navController.navigateUp() || super.onSupportNavigateUp()
    }

    override fun attachBaseContext(newBase: Context?) {
        super.attachBaseContext(getLocaleAppliedContext(newBase))
    }

    override fun onDestroy() {
        if (readyToKill) {
            ServiceClient.forceStop(BuildConfig.APPLICATION_ID)
        } else {
            readyToKill = true
        }

        super.onDestroy()
    }

    fun applyWallpaperBackgroundColor(value: Int = PrefManager.systemWallpaperAlpha) {
        if (PrefManager.systemWallpaper) {
            val alpha = value.coerceIn(0x40, 0xE8)
            val baseRgb = if (glassPalette.isBlack) 0x000000 else 0x060A14
            val color = (alpha shl 24) or baseRgb
            window.setBackgroundDrawable(color.toDrawable())
        } else {
            window.setBackgroundDrawable(GlassCanvasDrawable(glassPalette))
        }
    }

    private fun getLocaleAppliedContext(context: Context?): Context? {
        val config = Configuration(context?.resources?.configuration ?: hmaApp.resources.configuration)
        config.setLocale(ConfigUtils.getLocale())

        return context?.createConfigurationContext(config)
    }

    private fun isNightModeEnabled(config: Configuration?) = config?.uiMode?.and(Configuration.UI_MODE_NIGHT_MASK)
}
