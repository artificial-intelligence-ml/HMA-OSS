package org.frknkrc44.hma_oss.ui.fragment

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dev.androidbroadcast.vbpd.viewBinding
import icu.nullptr.hidemyapplist.MyApp.Companion.hmaApp
import icu.nullptr.hidemyapplist.common.Constants.ENABLE_INTERNET_OFF
import icu.nullptr.hidemyapplist.common.Constants.ENABLE_INTERNET_ON
import icu.nullptr.hidemyapplist.common.Constants.ENABLE_INTERNET_UNKNOWN
import icu.nullptr.hidemyapplist.common.Constants.MANAGER_WORK_MODE_CRASHED
import icu.nullptr.hidemyapplist.common.Constants.MANAGER_WORK_MODE_LOADING
import icu.nullptr.hidemyapplist.common.Constants.MANAGER_WORK_MODE_NO_HOOKS
import icu.nullptr.hidemyapplist.common.Constants.MANAGER_WORK_MODE_UNKNOWN
import icu.nullptr.hidemyapplist.common.FilterHolder
import icu.nullptr.hidemyapplist.data.fetchLatestUpdate
import icu.nullptr.hidemyapplist.service.ConfigManager
import icu.nullptr.hidemyapplist.service.PrefManager
import icu.nullptr.hidemyapplist.service.ServiceClient
import icu.nullptr.hidemyapplist.ui.util.applyPageWindowInsets
import icu.nullptr.hidemyapplist.ui.util.dpToPx
import icu.nullptr.hidemyapplist.ui.util.isTestBuild
import icu.nullptr.hidemyapplist.ui.util.navigate
import icu.nullptr.hidemyapplist.ui.util.showToast
import icu.nullptr.hidemyapplist.util.PackageHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.frknkrc44.hma_oss.BuildConfig
import org.frknkrc44.hma_oss.R
import org.frknkrc44.hma_oss.databinding.FragmentHomeBinding
import org.frknkrc44.hma_oss.databinding.ViewGlassTileBinding
import org.frknkrc44.hma_oss.ui.activity.MainActivity
import org.frknkrc44.hma_oss.ui.glass.GlassDrawables
import org.frknkrc44.hma_oss.ui.glass.GlassPalette
import org.frknkrc44.hma_oss.ui.glass.GlassPanelDrawable
import org.frknkrc44.hma_oss.ui.glass.GlassStyle
import java.text.NumberFormat

class HomeFragment : Fragment(R.layout.fragment_home) {
    private val binding by viewBinding(FragmentHomeBinding::bind)
    private var serviceWaitJob: Job? = null
    private var statsBarJob: Job? = null
    private var dialogJob: Job? = null
    private var activeDialog: androidx.appcompat.app.AlertDialog? = null
    private var numberFormatInstance: NumberFormat? = null
    private val numberFormat: NumberFormat
        get() = numberFormatInstance ?: NumberFormat.getIntegerInstance().also { numberFormatInstance = it }

    private var heroPanel: GlassPanelDrawable? = null

    private val palette: GlassPalette
        get() = (activity as? MainActivity)?.glassPalette ?: GlassPalette.from(requireContext())

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        // Inherit the MainActivity window's GlassCanvasDrawable (or live wallpaper) to cut overdraw.
        binding.root.background = null

        val headerTop = binding.headerBar.paddingTop
        val headerLeft = binding.headerBar.paddingLeft
        val headerRight = binding.headerBar.paddingRight
        ViewCompat.setOnApplyWindowInsetsListener(binding.headerBar) { bar, insets ->
            val topBars = insets.getInsets(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout())
            bar.setPadding(
                headerLeft + topBars.left,
                headerTop + topBars.top,
                headerRight + topBars.right,
                bar.paddingBottom,
            )
            insets
        }
        binding.root.applyPageWindowInsets(binding.homeScroll)

        binding.versionPill.text = BuildConfig.VERSION_NAME
        applyGlassTheme(palette)
    }

    private fun applyGlassTheme(p: GlassPalette) {
        val ctx = requireContext()

        // Top header bar
        binding.headerTitle.setTextColor(p.textPrimary)
        binding.versionPill.background = GlassDrawables.panel(ctx, p, GlassStyle.PILL, 100f)
        binding.versionPill.setTextColor(p.textPrimary)
        binding.navSettings.background = GlassDrawables.panel(ctx, p, GlassStyle.ICON_BUTTON, 100f, ripple = true)
        binding.navSettingsIcon.imageTintList = ColorStateList.valueOf(p.textPrimary)

        // Hero panel + recessed inner metric capsule
        with(binding.statusCard) {
            val panel = GlassPanelDrawable(
                palette = p,
                style = GlassStyle.HERO,
                cornerRadiusPx = 30.dpToPx,
                density = resources.displayMetrics.density,
            )
            heroPanel = panel
            root.background = panel

            moduleStatus.setTextColor(p.textPrimary)
            serviceStatus.setTextColor(p.textSecondary)

            statsStrip.background = GlassDrawables.panel(ctx, p, GlassStyle.INSET_WELL, 18f)
            statsDivider1.setBackgroundColor(p.divider)
            statsDivider2.setBackgroundColor(p.divider)
            filterCount.setTextColor(p.textPrimary)
            protectedCount.setTextColor(p.textPrimary)
            templatesCount.setTextColor(p.textPrimary)
            filterCountLabel.setTextColor(p.textSecondary)
            protectedCountLabel.setTextColor(p.textSecondary)
            templatesCountLabel.setTextColor(p.textSecondary)
        }

        // Wide Filter logs pill + mini bar chart on left
        binding.navLogs.background = GlassDrawables.panel(ctx, p, GlassStyle.PILL, 22f, ripple = true)
        binding.navLogsTitle.setTextColor(p.textPrimary)
        binding.navLogsChevron.imageTintList = ColorStateList.valueOf(p.textSecondary)
        val barDrawableRadius = 4.dpToPx
        val barViews = arrayOf(binding.barPm, binding.barAl, binding.barSet, binding.barInst, binding.barOther)
        for (i in barViews.indices) {
            val barColor = if (i % 2 == 0) p.accent else p.accentSecondary
            barViews[i].background = GlassDrawables.miniBar(barColor, p.primary, barDrawableRadius)
        }
    }

    override fun onStart() {
        super.onStart()
        val p = palette

        bindTile(
            tile = binding.manageApps,
            palette = p,
            accent = p.accent,
            title = getString(R.string.title_app_manage),
            subtitle = getString(R.string.home_subtitle_apps),
            iconRes = R.drawable.outline_android_24,
        ) { navigate(R.id.nav_app_manage) }

        bindTile(
            tile = binding.manageTemplates,
            palette = p,
            accent = p.accentSecondary,
            title = getString(R.string.title_template_manage),
            subtitle = getString(R.string.home_subtitle_templates),
            iconRes = R.drawable.ic_outline_layers_24,
        ) { navigate(R.id.nav_template_manage) }

        bindTile(
            tile = binding.managePresets,
            palette = p,
            accent = p.accent,
            title = getString(R.string.title_preset_manage),
            subtitle = getString(R.string.home_subtitle_presets_short),
            iconRes = R.drawable.baseline_my_location_24,
        ) { navigate(R.id.nav_presets) }

        bindTile(
            tile = binding.navBulkConfigWizard,
            palette = p,
            accent = p.accentSecondary,
            title = getString(R.string.title_bulk_config_wizard),
            subtitle = getString(R.string.home_subtitle_wizard_short),
            iconRes = R.drawable.outline_storage_24,
        ) { navigate(R.id.nav_bulk_config_wizard) }

        binding.navLogs.setOnClickListener { navigate(R.id.nav_logs) }
        binding.navSettings.setOnClickListener { navigate(R.id.nav_settings) }

        with(binding.statusCard) {
            statBlockedTile.setOnClickListener { navigate(R.id.nav_logs) }
            statProtectedTile.setOnClickListener { navigate(R.id.nav_app_manage) }
            statTemplatesTile.setOnClickListener { navigate(R.id.nav_template_manage) }
        }

        waitForService()

        dialogJob?.cancel()
        dialogJob = viewLifecycleOwner.lifecycleScope.launch {
            loadDialogs()
        }
    }

    override fun onStop() {
        serviceWaitJob?.cancel()
        serviceWaitJob = null
        statsBarJob?.cancel()
        statsBarJob = null
        dialogJob?.cancel()
        dialogJob = null
        super.onStop()
    }

    private fun bindTile(
        tile: ViewGlassTileBinding,
        palette: GlassPalette,
        @ColorInt accent: Int,
        title: String,
        subtitle: String,
        @DrawableRes iconRes: Int,
        onClick: () -> Unit,
    ) {
        val ctx = requireContext()
        tile.root.background = GlassDrawables.panel(ctx, palette, GlassStyle.CARD, 24f, accentOverride = accent, ripple = true)
        tile.iconBadge.background = GlassDrawables.panel(ctx, palette, GlassStyle.CIRCLE_BADGE, 100f, accentOverride = accent)
        tile.icon.setImageResource(iconRes)
        val iconTint = if (palette.isNight || palette.isWallpaper) {
            androidx.core.graphics.ColorUtils.blendARGB(accent, 0xFFFFFFFF.toInt(), 0.30f)
        } else {
            accent
        }
        tile.icon.imageTintList = ColorStateList.valueOf(iconTint)
        tile.text1.text = title
        tile.text1.setTextColor(palette.textPrimary)
        tile.text2.text = subtitle
        tile.text2.setTextColor(palette.textSecondary)
        tile.root.setOnClickListener { onClick() }
    }

    private fun applyHeroAccent(p: GlassPalette, @ColorInt accent: Int, showLensRing: Boolean) {
        heroPanel?.setAccent(accent)
        with(binding.statusCard) {
            statusShieldEmblem.configure(accent, p.isNight || p.isWallpaper, showLensRing)
            statusIcon.imageTintList = ColorStateList.valueOf(accent)
            statusIcon.isVisible = !showLensRing
        }
    }

    private fun updateMiniStatsBars(isWorking: Boolean) {
        statsBarJob?.cancel()
        if (!isWorking) return

        statsBarJob = viewLifecycleOwner.lifecycleScope.launch {
            val totals = withContext(Dispatchers.IO) {
                val raw = runCatching { ServiceClient.detailedFilterStats }.getOrNull() ?: return@withContext null
                val holder = runCatching { FilterHolder.parse(raw) }.getOrNull() ?: return@withContext null
                var pm = 0
                var al = 0
                var settings = 0
                var installer = 0
                var others = 0
                for (entry in holder.filterCounts.values) {
                    pm += entry.packageManagerCount
                    al += entry.activityLaunchCount
                    settings += entry.settingsCount
                    installer += entry.installerCount
                    others += entry.othersCount
                }
                intArrayOf(pm, al, settings, installer, others)
            } ?: return@launch

            if (!isAdded || view == null) return@launch
            val max = totals.maxOrNull() ?: 0
            if (max <= 0) return@launch

            val minHeight = 5.dpToPx.toInt()
            val maxHeight = 22.dpToPx.toInt()
            val views = arrayOf(
                binding.barPm,
                binding.barAl,
                binding.barSet,
                binding.barInst,
                binding.barOther,
            )

            for (i in views.indices) {
                val targetHeight = minHeight + ((maxHeight - minHeight) * (totals[i].toFloat() / max)).toInt()
                val lp = views[i].layoutParams
                if (lp.height != targetHeight) {
                    lp.height = targetHeight
                    views[i].layoutParams = lp
                }
            }
        }
    }

    private fun waitForService() {
        serviceWaitJob?.cancel()
        var serviceVersion = ServiceClient.serviceVersion
        val workMode = ServiceClient.managerWorkMode
        loadEnabledIndicator(serviceVersion, workMode)
        if (serviceVersion > 0) return

        serviceWaitJob = viewLifecycleOwner.lifecycleScope.launch {
            var count = 0
            while (count++ < 100) {
                delay(100)
                serviceVersion = withContext(Dispatchers.IO) { ServiceClient.serviceVersion }
                if (serviceVersion > 0) {
                    val mode = withContext(Dispatchers.IO) { ServiceClient.managerWorkMode }
                    if (isAdded && view != null) {
                        loadEnabledIndicator(serviceVersion, mode)
                    }
                    break
                }
            }
        }
    }

    private fun loadEnabledIndicator(serviceVersion: Int, workMode: Int) {
        hmaApp.loadConfiguration()
        val p = palette

        val isWorking = serviceVersion > 0 && workMode != MANAGER_WORK_MODE_UNKNOWN
        val isCrashed = workMode == MANAGER_WORK_MODE_CRASHED
        val isNoHooks = isCrashed || workMode == MANAGER_WORK_MODE_NO_HOOKS
        val isVersionMismatch = isWorking && ServiceClient.serviceVersionName != BuildConfig.VERSION_NAME
        val isHooks = !isNoHooks && isWorking

        val accent = when {
            !isWorking -> p.statusOffline
            isNoHooks -> p.statusWarning
            isVersionMismatch -> p.statusError
            workMode == MANAGER_WORK_MODE_LOADING -> p.statusLoading
            else -> p.statusActive
        }
        val showLensRing = isWorking && !isNoHooks && !isVersionMismatch && workMode != MANAGER_WORK_MODE_LOADING
        applyHeroAccent(p, accent, showLensRing)

        with(binding.statusCard) {
            root.setOnLongClickListener(null)
            migrateBtn.isVisible = false
            statsStrip.isVisible = isHooks

            if (isWorking) {
                if (isNoHooks) {
                    statusIcon.setImageResource(R.drawable.sick_24px)
                    moduleStatus.setText(R.string.sick_mode_title)
                    serviceStatus.setText(R.string.sick_mode_description)

                    migrateBtn.isVisible = !isCrashed
                    @Suppress("DEPRECATION")
                    migrateBtn.setOnClickListener { navigate(R.id.nav_fix_issue) }
                } else {
                    val iconRes = when {
                        isVersionMismatch -> R.drawable.sentiment_worried_24px
                        workMode == MANAGER_WORK_MODE_LOADING -> R.drawable.sentiment_stressed_24px
                        else -> R.drawable.outline_shield_24
                    }
                    val titleRes = when {
                        isVersionMismatch -> R.string.home_protection_mismatch
                        workMode == MANAGER_WORK_MODE_LOADING -> R.string.home_protection_loading
                        else -> R.string.home_protection_active
                    }
                    statusIcon.setImageResource(iconRes)
                    moduleStatus.setText(titleRes)

                    val versionText = if (isVersionMismatch) {
                        "${ServiceClient.serviceVersionName} / ${BuildConfig.VERSION_NAME}"
                    } else {
                        ServiceClient.serviceVersionName
                    }
                    serviceStatus.text = getString(R.string.home_xposed_service_on, serviceVersion) + " · $versionText"

                    filterCount.text = numberFormat.format(ServiceClient.filterCount)
                    protectedCount.text = numberFormat.format(ConfigManager.scopeCount)
                    templatesCount.text = numberFormat.format(ConfigManager.templateCount)

                    root.setOnLongClickListener {
                        ServiceClient.reloadConfigFromFile()
                        showToast(android.R.string.ok)
                        true
                    }
                }
            } else {
                statusIcon.setImageResource(R.drawable.sentiment_very_dissatisfied_24px)
                moduleStatus.setText(R.string.home_xposed_not_activated)
                serviceStatus.setText(R.string.home_xposed_service_off)
            }
        }

        if (isHooks) {
            if (!PackageHelper.hasNonEmptyCache() && !PackageHelper.refreshing) {
                PackageHelper.invalidateCache()
            }
            val scopeCount = ConfigManager.scopeCount
            val templateCount = ConfigManager.templateCount
            binding.manageApps.text2.text = if (scopeCount > 0) {
                getString(R.string.home_subtitle_apps_count, scopeCount)
            } else {
                getString(R.string.home_subtitle_apps)
            }
            binding.manageTemplates.text2.text = if (templateCount > 0) {
                getString(R.string.home_subtitle_templates_saved, templateCount)
            } else {
                getString(R.string.home_subtitle_templates)
            }
        }

        binding.gridActions.isVisible = isHooks
        binding.navLogs.isVisible = isWorking
        binding.navSettings.isVisible = isWorking

        updateMiniStatsBars(isWorking)
    }

    private suspend fun loadDialogs() {
        if (activeDialog?.isShowing == true) return
        if (PrefManager.enableInternet == ENABLE_INTERNET_UNKNOWN) {
            loadEnableInternetDialog()
            return
        }

        loadUpdateDialog()
    }

    private fun loadEnableInternetDialog() {
        if (!isAdded || !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return
        if (activeDialog?.isShowing == true) return
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setCancelable(false)
            .setTitle(R.string.settings_enable_internet)
            .setMessage(R.string.settings_enable_internet_summary)
            .setPositiveButton(R.string.yes) { _, _ ->
                PrefManager.enableInternet = ENABLE_INTERNET_ON
                dialogJob?.cancel()
                dialogJob = viewLifecycleOwner.lifecycleScope.launch {
                    loadUpdateDialog()
                }
            }
            .setNegativeButton(R.string.no) { _, _ ->
                PrefManager.enableInternet = ENABLE_INTERNET_OFF
            }
            .setOnDismissListener { activeDialog = null }
            .create()
        activeDialog = dialog
        dialog.show()
    }

    private suspend fun loadUpdateDialog() {
        if (PrefManager.enableInternet != ENABLE_INTERNET_ON ||
            hmaApp.updateDialogSkipped || PrefManager.disableUpdate || isTestBuild) {
            return
        }

        val updateInfo = fetchLatestUpdate() ?: return
        if (updateInfo.versionName != BuildConfig.VERSION_NAME) {
            if (!isAdded || context == null || !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return
            if (activeDialog?.isShowing == true) return
            val dialog = MaterialAlertDialogBuilder(requireContext())
                .setCancelable(false)
                .setTitle(getString(R.string.home_new_update, updateInfo.versionName))
                .setMessage(updateInfo.content)
                .setPositiveButton(getString(R.string.home_update, updateInfo.versionName)) { _, _ ->
                    startActivity(
                        Intent(
                            Intent.ACTION_VIEW,
                            updateInfo.downloadUrl.toUri()
                        )
                    )
                }
                .setNegativeButton(android.R.string.cancel, null)
                .setOnDismissListener {
                    activeDialog = null
                    hmaApp.updateDialogSkipped = true
                }
                .create()
            activeDialog = dialog
            dialog.show()
        }
    }
}
