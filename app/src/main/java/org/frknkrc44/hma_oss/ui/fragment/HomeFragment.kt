package org.frknkrc44.hma_oss.ui.fragment

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import androidx.annotation.DrawableRes
import androidx.core.graphics.ColorUtils
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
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
import icu.nullptr.hidemyapplist.ui.util.ThemeUtils
import icu.nullptr.hidemyapplist.ui.util.ThemeUtils.calmAccentColor
import icu.nullptr.hidemyapplist.ui.util.ThemeUtils.calmBadgeBgColor
import icu.nullptr.hidemyapplist.ui.util.ThemeUtils.calmCardColor
import icu.nullptr.hidemyapplist.ui.util.ThemeUtils.calmStrokeColor
import icu.nullptr.hidemyapplist.ui.util.ThemeUtils.calmTextPrimaryColor
import icu.nullptr.hidemyapplist.ui.util.ThemeUtils.calmTextSecondaryColor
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
import org.frknkrc44.hma_oss.databinding.ViewWorkspaceTileBinding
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

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.root.background = null

        val headerTop = binding.headerBar.paddingTop
        ViewCompat.setOnApplyWindowInsetsListener(binding.headerBar) { bar, insets ->
            val topBars = insets.getInsets(WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout())
            bar.setPadding(
                bar.paddingLeft,
                headerTop + topBars.top,
                bar.paddingRight,
                bar.paddingBottom,
            )
            insets
        }
        binding.root.applyPageWindowInsets(binding.homeScroll)

        styleCards()
        setupWorkspaceTiles()
    }

    override fun onStart() {
        super.onStart()
        binding.statusPill.setOnClickListener {
            Snackbar.make(
                binding.root,
                "${getString(R.string.app_name)} · ${BuildConfig.VERSION_NAME}",
                Snackbar.LENGTH_SHORT,
            ).show()
        }

        with(binding.statusCard) {
            kpiBlocked.setOnClickListener { navigate(R.id.nav_logs) }
            kpiProtected.setOnClickListener { navigate(R.id.nav_app_manage) }
            kpiTemplates.setOnClickListener { navigate(R.id.nav_template_manage) }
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

    private fun styleCards() {
        val ctx = requireContext()
        val isNight = ThemeUtils.isNightMode(ctx)
        val rawSurface = ctx.calmCardColor()
        val surfaceColor = if (PrefManager.systemWallpaper) {
            ColorUtils.setAlphaComponent(rawSurface, 0xCC)
        } else {
            rawSurface
        }
        val strokeColor = ctx.calmStrokeColor()
        val badgeBg = ctx.calmBadgeBgColor()
        val accentFg = ctx.calmAccentColor()
        val textPrimary = ctx.calmTextPrimaryColor()
        val textSecondary = ctx.calmTextSecondaryColor()
        val elevationPx = if (isNight || PrefManager.systemWallpaper) 0f else 1.5f * 1.dpToPx

        binding.headerTitle.setTextColor(textPrimary)
        binding.workspaceLabel.setTextColor(textSecondary)

        val badgeTint = ColorStateList.valueOf(badgeBg)
        val iconTint = ColorStateList.valueOf(accentFg)

        binding.statusPill.backgroundTintList = badgeTint
        binding.statusDot.backgroundTintList = iconTint
        binding.statusLabel.setTextColor(accentFg)

        with(binding.statusCard) {
            heroDivider.setBackgroundColor(strokeColor)
            statusBadgeCircle.backgroundTintList = badgeTint
            statusIcon.imageTintList = iconTint
            moduleStatus.setTextColor(textPrimary)
            serviceStatus.setTextColor(textSecondary)
            kpiBlockedValue.setTextColor(textPrimary)
            kpiProtectedValue.setTextColor(textPrimary)
            kpiTemplatesValue.setTextColor(textPrimary)
            kpiBlockedLabel.setTextColor(textSecondary)
            kpiProtectedLabel.setTextColor(textSecondary)
            kpiTemplatesLabel.setTextColor(textSecondary)
        }

        val cards = listOf<MaterialCardView>(
            binding.statusCard.cardRoot,
            binding.tileManageApps.tileRoot,
            binding.tileTemplates.tileRoot,
            binding.tilePresets.tileRoot,
            binding.tileBulkWizard.tileRoot,
            binding.tileFilterStats.tileRoot,
            binding.tileSettings.tileRoot,
        )
        for (card in cards) {
            card.setCardBackgroundColor(surfaceColor)
            card.strokeColor = strokeColor
            card.cardElevation = elevationPx
        }

        val tiles = listOf(
            binding.tileManageApps,
            binding.tileTemplates,
            binding.tilePresets,
            binding.tileBulkWizard,
            binding.tileFilterStats,
            binding.tileSettings,
        )
        for (tile in tiles) {
            tile.iconBadge.backgroundTintList = badgeTint
            tile.icon.imageTintList = iconTint
            tile.title.setTextColor(textPrimary)
            tile.subtitle.setTextColor(textSecondary)
        }

        binding.tileFilterStats.bar1.backgroundTintList = iconTint
        binding.tileFilterStats.bar2.backgroundTintList = iconTint
        binding.tileFilterStats.bar3.backgroundTintList = iconTint
    }

    private fun setupWorkspaceTiles() {
        bindTile(
            tile = binding.tileManageApps,
            iconRes = R.drawable.ic_tile_apps,
            title = getString(R.string.home_tile_manage_apps),
            subtitle = getString(R.string.home_subtitle_apps),
        ) { navigate(R.id.nav_app_manage) }

        bindTile(
            tile = binding.tileTemplates,
            iconRes = R.drawable.ic_tile_templates,
            title = getString(R.string.home_tile_templates),
            subtitle = getString(R.string.home_subtitle_templates),
        ) { navigate(R.id.nav_template_manage) }

        bindTile(
            tile = binding.tilePresets,
            iconRes = R.drawable.ic_tile_presets,
            title = getString(R.string.home_tile_presets),
            subtitle = getString(R.string.home_subtitle_presets_short),
        ) { navigate(R.id.nav_presets) }

        bindTile(
            tile = binding.tileBulkWizard,
            iconRes = R.drawable.ic_tile_wizard,
            title = getString(R.string.home_tile_bulk_wizard),
            subtitle = getString(R.string.home_subtitle_wizard_short),
        ) { navigate(R.id.nav_bulk_config_wizard) }

        bindTile(
            tile = binding.tileFilterStats,
            iconRes = R.drawable.ic_tile_stats,
            title = getString(R.string.home_tile_filter_stats),
            subtitle = getString(R.string.home_subtitle_logs_short),
        ) { navigate(R.id.nav_logs) }
        binding.tileFilterStats.miniBars.isVisible = true

        bindTile(
            tile = binding.tileSettings,
            iconRes = R.drawable.ic_tile_settings,
            title = getString(R.string.home_tile_settings),
            subtitle = getString(R.string.home_subtitle_settings),
        ) { navigate(R.id.nav_settings) }
    }

    private fun bindTile(
        tile: ViewWorkspaceTileBinding,
        @DrawableRes iconRes: Int,
        title: String,
        subtitle: String,
        onClick: () -> Unit,
    ) {
        tile.icon.setImageResource(iconRes)
        tile.title.text = title
        tile.subtitle.text = subtitle
        tile.tileRoot.setOnClickListener { onClick() }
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
                var others = 0
                for (entry in holder.filterCounts.values) {
                    pm += entry.packageManagerCount
                    al += entry.activityLaunchCount
                    others += entry.settingsCount + entry.installerCount + entry.othersCount
                }
                intArrayOf(al, pm, others)
            } ?: return@launch

            if (!isAdded || view == null) return@launch
            val max = totals.maxOrNull() ?: 0
            if (max <= 0) return@launch

            val minHeight = 3.dpToPx.toInt()
            val maxHeight = 12.dpToPx.toInt()
            val views = arrayOf(
                binding.tileFilterStats.bar1,
                binding.tileFilterStats.bar2,
                binding.tileFilterStats.bar3,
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
        val ctx = requireContext()

        val isWorking = serviceVersion > 0 && workMode != MANAGER_WORK_MODE_UNKNOWN
        val isCrashed = workMode == MANAGER_WORK_MODE_CRASHED
        val isNoHooks = isCrashed || workMode == MANAGER_WORK_MODE_NO_HOOKS
        val isVersionMismatch = isWorking && ServiceClient.serviceVersionName != BuildConfig.VERSION_NAME
        val isHooks = !isNoHooks && isWorking

        val badgeBg: Int
        val badgeFg: Int
        val dotColor: Int
        val pillLabelRes: Int
        when {
            !isWorking -> {
                badgeBg = ctx.getColor(R.color.status_offline_bg)
                badgeFg = ctx.getColor(R.color.status_offline_fg)
                dotColor = badgeFg
                pillLabelRes = R.string.home_badge_offline
            }
            isNoHooks -> {
                badgeBg = ctx.getColor(R.color.status_warning_bg)
                badgeFg = ctx.getColor(R.color.status_warning_fg)
                dotColor = badgeFg
                pillLabelRes = R.string.home_badge_sick
            }
            isVersionMismatch -> {
                badgeBg = ctx.getColor(R.color.status_error_bg)
                badgeFg = ctx.getColor(R.color.status_error_fg)
                dotColor = badgeFg
                pillLabelRes = R.string.home_badge_mismatch
            }
            workMode == MANAGER_WORK_MODE_LOADING -> {
                badgeBg = ctx.getColor(R.color.status_loading_bg)
                badgeFg = ctx.getColor(R.color.status_loading_fg)
                dotColor = badgeFg
                pillLabelRes = R.string.home_badge_loading
            }
            else -> {
                badgeBg = ctx.calmBadgeBgColor()
                badgeFg = ctx.calmAccentColor()
                dotColor = badgeFg
                pillLabelRes = R.string.home_badge_active
            }
        }

        // Sync top-right status pill
        binding.statusPill.backgroundTintList = ColorStateList.valueOf(badgeBg)
        binding.statusDot.backgroundTintList = ColorStateList.valueOf(dotColor)
        binding.statusLabel.setTextColor(badgeFg)
        binding.statusLabel.setText(pillLabelRes)

        with(binding.statusCard) {
            statusBadgeCircle.backgroundTintList = ColorStateList.valueOf(badgeBg)
            statusIcon.imageTintList = ColorStateList.valueOf(badgeFg)
            cardRoot.setOnLongClickListener(null)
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
                        else -> R.drawable.ic_shield_check
                    }
                    val titleRes = when {
                        isVersionMismatch -> R.string.home_protection_mismatch
                        workMode == MANAGER_WORK_MODE_LOADING -> R.string.home_protection_loading
                        else -> R.string.home_protection_active
                    }
                    statusIcon.setImageResource(iconRes)
                    moduleStatus.setText(titleRes)

                    serviceStatus.text = if (isVersionMismatch) {
                        getString(
                            R.string.home_service_mismatch_short,
                            ServiceClient.serviceVersionName,
                            BuildConfig.VERSION_NAME,
                        )
                    } else {
                        getString(R.string.home_service_running_short, BuildConfig.VERSION_NAME)
                    }

                    kpiBlockedValue.text = numberFormat.format(ServiceClient.filterCount)
                    kpiProtectedValue.text = numberFormat.format(ConfigManager.scopeCount)
                    kpiTemplatesValue.text = numberFormat.format(ConfigManager.templateCount)

                    cardRoot.setOnLongClickListener {
                        viewLifecycleOwner.lifecycleScope.launch {
                            withContext(Dispatchers.IO) { ServiceClient.reloadConfigFromFile() }
                            if (isAdded && view != null) showToast(android.R.string.ok)
                        }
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
            binding.tileManageApps.subtitle.text = if (scopeCount > 0) {
                getString(R.string.home_subtitle_apps_count, scopeCount)
            } else {
                getString(R.string.home_subtitle_apps)
            }
            binding.tileTemplates.subtitle.text = if (templateCount > 0) {
                getString(R.string.home_subtitle_templates_saved, templateCount)
            } else {
                getString(R.string.home_subtitle_templates)
            }
        }

        binding.workspaceHooksRow1.isVisible = isHooks
        binding.workspaceHooksRow2.isVisible = isHooks
        binding.tileFilterStats.tileRoot.isVisible = isWorking
        binding.row3Spacer.isVisible = isWorking
        binding.workspaceRow3.isVisible = true
        binding.workspaceLabel.isVisible = true
        binding.workspaceGrid.isVisible = true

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
        if (!isAdded || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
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
            hmaApp.updateDialogSkipped || PrefManager.disableUpdate || isTestBuild
        ) {
            return
        }

        val updateInfo = fetchLatestUpdate() ?: return
        if (updateInfo.versionName != BuildConfig.VERSION_NAME) {
            if (!isAdded || context == null || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
            if (activeDialog?.isShowing == true) return
            val dialog = MaterialAlertDialogBuilder(requireContext())
                .setCancelable(false)
                .setTitle(getString(R.string.home_new_update, updateInfo.versionName))
                .setMessage(updateInfo.content)
                .setPositiveButton(getString(R.string.home_update, updateInfo.versionName)) { _, _ ->
                    try {
                        startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                updateInfo.downloadUrl.toUri()
                            )
                        )
                    } catch (_: android.content.ActivityNotFoundException) {
                    }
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
