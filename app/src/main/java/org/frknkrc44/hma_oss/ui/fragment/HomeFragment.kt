package org.frknkrc44.hma_oss.ui.fragment

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.View
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.core.graphics.ColorUtils
import androidx.core.net.toUri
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
import icu.nullptr.hidemyapplist.ui.util.ThemeUtils.getColor
import icu.nullptr.hidemyapplist.ui.util.applyPageWindowInsets
import icu.nullptr.hidemyapplist.ui.util.dpToPx
import icu.nullptr.hidemyapplist.ui.util.isTestBuild
import icu.nullptr.hidemyapplist.ui.util.navigate
import icu.nullptr.hidemyapplist.ui.util.showToast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.frknkrc44.hma_oss.BuildConfig
import org.frknkrc44.hma_oss.R
import org.frknkrc44.hma_oss.databinding.FragmentHomeBinding
import org.frknkrc44.hma_oss.databinding.ViewGlassTileBinding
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
    private var prevLightStatusBars: Boolean? = null
    private var prevLightNavBars: Boolean? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        // Keep the live wallpaper visible when enabled; otherwise draw the rich obsidian/aurora canvas.
        if (PrefManager.systemWallpaper) {
            binding.root.background = null
        } else {
            binding.root.setBackgroundResource(R.drawable.bg_glass_canvas)
        }

        binding.root.applyPageWindowInsets(binding.bottomDockContainer)

        binding.versionPill.text = BuildConfig.VERSION_NAME
        binding.versionPill.setOnClickListener { navigate(R.id.nav_about) }
    }

    override fun onStart() {
        super.onStart()

        // Home uses the dark obsidian Liquid Glass canvas in both system themes,
        // so keep status/navigation bar icons crisp white while Home is visible.
        view?.let { v ->
            val window = activity?.window ?: return@let
            val controller = androidx.core.view.WindowInsetsControllerCompat(window, v)
            prevLightStatusBars = controller.isAppearanceLightStatusBars
            prevLightNavBars = controller.isAppearanceLightNavigationBars
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        }

        bindTile(
            tile = binding.manageApps,
            title = getString(R.string.title_app_manage),
            subtitle = getString(R.string.home_subtitle_apps),
            iconRes = R.drawable.outline_android_24,
        ) { navigate(R.id.nav_app_manage) }

        bindTile(
            tile = binding.manageTemplates,
            title = getString(R.string.title_template_manage),
            subtitle = getString(R.string.home_subtitle_templates),
            iconRes = R.drawable.ic_outline_layers_24,
        ) { navigate(R.id.nav_template_manage) }

        bindTile(
            tile = binding.managePresets,
            title = getString(R.string.title_preset_manage),
            subtitle = getString(R.string.home_subtitle_presets_short),
            iconRes = R.drawable.baseline_my_location_24,
        ) { navigate(R.id.nav_presets) }

        bindTile(
            tile = binding.navBulkConfigWizard,
            title = getString(R.string.title_bulk_config_wizard),
            subtitle = getString(R.string.home_subtitle_wizard_short),
            iconRes = R.drawable.outline_storage_24,
        ) { navigate(R.id.nav_bulk_config_wizard) }

        binding.navLogs.setOnClickListener { navigate(R.id.nav_logs) }
        binding.navSettings.setOnClickListener { navigate(R.id.nav_settings) }
        binding.navAbout.setOnClickListener { navigate(R.id.nav_about) }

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
        view?.let { v ->
            val window = activity?.window ?: return@let
            val controller = androidx.core.view.WindowInsetsControllerCompat(window, v)
            prevLightStatusBars?.let { controller.isAppearanceLightStatusBars = it }
            prevLightNavBars?.let { controller.isAppearanceLightNavigationBars = it }
        }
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
        title: String,
        subtitle: String,
        @DrawableRes iconRes: Int,
        onClick: () -> Unit,
    ) {
        tile.text1.text = title
        tile.text2.text = subtitle
        tile.icon.setImageResource(iconRes)
        tile.root.setOnClickListener { onClick() }
    }

    private fun findLayer(drawable: android.graphics.drawable.Drawable?, @androidx.annotation.IdRes id: Int): GradientDrawable? {
        val mutated = drawable?.mutate() ?: return null
        return if (mutated is android.graphics.drawable.LayerDrawable) {
            mutated.findDrawableByLayerId(id) as? GradientDrawable
        } else {
            mutated as? GradientDrawable
        }
    }

    private fun applyRingAccent(@ColorInt accent: Int) {
        val strokePx = (1.2f * resources.displayMetrics.density).toInt().coerceAtLeast(1)
        val innerStrokePx = (1.8f * resources.displayMetrics.density).toInt().coerceAtLeast(1)

        with(binding.statusCard) {
            statusIcon.imageTintList = ColorStateList.valueOf(accent)
            findLayer(statusRingOuter.background, R.id.glass_ring_outer_glow)?.colors = intArrayOf(
                ColorUtils.setAlphaComponent(accent, 0x48),
                android.graphics.Color.TRANSPARENT,
            )
            findLayer(statusRingOuter.background, R.id.glass_ring_outer_stroke)?.apply {
                setColor(ColorUtils.setAlphaComponent(accent, 0x1C))
                setStroke(strokePx, ColorUtils.setAlphaComponent(accent, 0x66))
            }
            findLayer(statusRingInner.background, R.id.glass_ring_inner_stroke)?.apply {
                setColor(ColorUtils.setAlphaComponent(accent, 0x2E))
                setStroke(innerStrokePx, accent)
            }
            findLayer(root.background, R.id.glass_hero_glow_layer)?.colors = intArrayOf(
                ColorUtils.setAlphaComponent(accent, 0x48),
                android.graphics.Color.TRANSPARENT,
            )
            findLayer(root.background, R.id.glass_hero_border)?.colors = intArrayOf(
                ColorUtils.setAlphaComponent(accent, 0x80),
                0x2AFFFFFF,
                ColorUtils.setAlphaComponent(accent, 0x50),
            )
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

        val isWorking = serviceVersion > 0 && workMode != MANAGER_WORK_MODE_UNKNOWN
        val isCrashed = workMode == MANAGER_WORK_MODE_CRASHED
        val isNoHooks = isCrashed || workMode == MANAGER_WORK_MODE_NO_HOOKS
        val isVersionMismatch = isWorking && ServiceClient.serviceVersionName != BuildConfig.VERSION_NAME
        val isHooks = !isNoHooks && isWorking

        val accent = when {
            !isWorking -> getColor(R.color.glass_status_offline)
            isNoHooks -> getColor(R.color.glass_status_sick)
            isVersionMismatch -> getColor(R.color.glass_status_mismatch)
            workMode == MANAGER_WORK_MODE_LOADING -> getColor(R.color.glass_status_loading)
            else -> getColor(R.color.glass_accent)
        }
        applyRingAccent(accent)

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
            if (!icu.nullptr.hidemyapplist.util.PackageHelper.hasNonEmptyCache() &&
                !icu.nullptr.hidemyapplist.util.PackageHelper.refreshing
            ) {
                icu.nullptr.hidemyapplist.util.PackageHelper.invalidateCache()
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
        binding.navAbout.isVisible = true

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
