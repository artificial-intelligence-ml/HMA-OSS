package org.frknkrc44.hma_oss.ui.fragment

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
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
import icu.nullptr.hidemyapplist.ui.util.ThemeUtils.themeColor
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
import org.frknkrc44.hma_oss.databinding.ViewM3eRowBinding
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
        setupControlRows()
    }

    override fun onStart() {
        super.onStart()
        binding.navSettings.setOnClickListener { navigate(R.id.nav_settings) }

        with(binding.statusCard) {
            statBlockedPill.setOnClickListener { navigate(R.id.nav_logs) }
            statProtectedPill.setOnClickListener { navigate(R.id.nav_app_manage) }
            statTemplatesPill.setOnClickListener { navigate(R.id.nav_template_manage) }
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

    private fun setupControlRows() {
        val ctx = requireContext()
        val colorPrimary = ctx.themeColor(androidx.appcompat.R.attr.colorPrimary)
        val colorOnPrimary = ctx.themeColor(com.google.android.material.R.attr.colorOnPrimary)

        bindRow(
            row = binding.manageApps,
            bgRes = R.drawable.bg_m3e_group_top,
            badgeBg = colorPrimary,
            badgeFg = colorOnPrimary,
            iconRes = R.drawable.ic_m3e_apps,
            title = getString(R.string.title_app_manage),
            subtitle = getString(R.string.home_subtitle_apps),
        ) { navigate(R.id.nav_app_manage) }

        bindRow(
            row = binding.manageTemplates,
            bgRes = R.drawable.bg_m3e_group_middle,
            badgeBg = ctx.getColor(R.color.m3e_badge_templates_bg),
            badgeFg = ctx.getColor(R.color.m3e_badge_templates_fg),
            iconRes = R.drawable.ic_m3e_templates,
            title = getString(R.string.title_template_manage),
            subtitle = getString(R.string.home_subtitle_templates),
        ) { navigate(R.id.nav_template_manage) }

        bindRow(
            row = binding.managePresets,
            bgRes = R.drawable.bg_m3e_group_middle,
            badgeBg = ctx.getColor(R.color.m3e_badge_presets_bg),
            badgeFg = ctx.getColor(R.color.m3e_badge_presets_fg),
            iconRes = R.drawable.ic_m3e_presets,
            title = getString(R.string.title_preset_manage),
            subtitle = getString(R.string.home_subtitle_presets_short),
        ) { navigate(R.id.nav_presets) }

        bindRow(
            row = binding.navBulkConfigWizard,
            bgRes = R.drawable.bg_m3e_group_middle,
            badgeBg = ctx.getColor(R.color.m3e_badge_wizard_bg),
            badgeFg = ctx.getColor(R.color.m3e_badge_wizard_fg),
            iconRes = R.drawable.ic_m3e_wand,
            title = getString(R.string.title_bulk_config_wizard),
            subtitle = getString(R.string.home_subtitle_wizard_short),
        ) { navigate(R.id.nav_bulk_config_wizard) }

        bindRow(
            row = binding.navLogs,
            bgRes = R.drawable.bg_m3e_group_bottom,
            badgeBg = ctx.getColor(R.color.m3e_badge_logs_bg),
            badgeFg = ctx.getColor(R.color.m3e_badge_logs_fg),
            iconRes = R.drawable.ic_m3e_filter,
            title = getString(R.string.title_filter_logs),
            subtitle = getString(R.string.home_subtitle_logs_short),
        ) { navigate(R.id.nav_logs) }
        binding.navLogs.miniBars.isVisible = true
    }

    private fun bindRow(
        row: ViewM3eRowBinding,
        @DrawableRes bgRes: Int,
        @ColorInt badgeBg: Int,
        @ColorInt badgeFg: Int,
        @DrawableRes iconRes: Int,
        title: String,
        subtitle: String,
        onClick: () -> Unit,
    ) {
        row.root.setBackgroundResource(bgRes)
        row.iconBadge.backgroundTintList = ColorStateList.valueOf(badgeBg)
        row.icon.setImageResource(iconRes)
        row.icon.imageTintList = ColorStateList.valueOf(badgeFg)
        row.text1.text = title
        row.text2.text = subtitle
        row.root.setOnClickListener { onClick() }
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

            val minHeight = 5.dpToPx.toInt()
            val maxHeight = 20.dpToPx.toInt()
            val views = arrayOf(
                binding.navLogs.bar1,
                binding.navLogs.bar2,
                binding.navLogs.bar3,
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
        when {
            !isWorking -> {
                badgeBg = ctx.getColor(R.color.m3e_status_offline_bg)
                badgeFg = ctx.getColor(R.color.m3e_status_offline_fg)
            }
            isNoHooks -> {
                badgeBg = ctx.getColor(R.color.m3e_status_warning_bg)
                badgeFg = ctx.getColor(R.color.m3e_status_warning_fg)
            }
            isVersionMismatch -> {
                badgeBg = ctx.getColor(R.color.m3e_status_error_bg)
                badgeFg = ctx.getColor(R.color.m3e_status_error_fg)
            }
            workMode == MANAGER_WORK_MODE_LOADING -> {
                badgeBg = ctx.getColor(R.color.m3e_status_loading_bg)
                badgeFg = ctx.getColor(R.color.m3e_status_loading_fg)
            }
            else -> {
                badgeBg = ctx.themeColor(com.google.android.material.R.attr.colorPrimaryContainer)
                badgeFg = ctx.themeColor(androidx.appcompat.R.attr.colorPrimary)
            }
        }

        with(binding.statusCard) {
            statusBadgeShape.imageTintList = ColorStateList.valueOf(badgeBg)
            statusIcon.imageTintList = ColorStateList.valueOf(badgeFg)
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
                        else -> R.drawable.ic_m3e_shield_split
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
                        getString(R.string.home_service_running_short, serviceVersion)
                    }

                    val blockedStr = numberFormat.format(ServiceClient.filterCount)
                    val appsStr = numberFormat.format(ConfigManager.scopeCount)
                    val templatesStr = numberFormat.format(ConfigManager.templateCount)
                    statBlockedPill.text = "$blockedStr ${getString(R.string.home_stat_blocked)}"
                    statProtectedPill.text = "$appsStr ${getString(R.string.home_stat_apps)}"
                    statTemplatesPill.text = "$templatesStr ${getString(R.string.home_stat_templates)}"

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
            binding.manageApps.countPill.text = numberFormat.format(scopeCount)
            binding.manageApps.countPill.isVisible = true
            binding.manageTemplates.text2.text = if (templateCount > 0) {
                getString(R.string.home_subtitle_templates_saved, templateCount)
            } else {
                getString(R.string.home_subtitle_templates)
            }
        }

        binding.controlsLabel.isVisible = isWorking
        binding.controlsGroup.isVisible = isWorking
        binding.controlsHooksGroup.isVisible = isHooks
        binding.navLogs.root.setBackgroundResource(
            if (isHooks) R.drawable.bg_m3e_group_bottom else R.drawable.bg_m3e_group_single
        )
        (binding.navLogs.root.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            val targetTop = if (isHooks) 3.dpToPx.toInt() else 0
            if (lp.topMargin != targetTop) {
                lp.topMargin = targetTop
                binding.navLogs.root.layoutParams = lp
            }
        }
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
