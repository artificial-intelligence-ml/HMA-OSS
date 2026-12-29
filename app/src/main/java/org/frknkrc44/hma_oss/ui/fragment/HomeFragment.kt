package org.frknkrc44.hma_oss.ui.fragment

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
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
import icu.nullptr.hidemyapplist.data.fetchLatestUpdate
import icu.nullptr.hidemyapplist.service.ConfigManager
import icu.nullptr.hidemyapplist.service.PrefManager
import icu.nullptr.hidemyapplist.service.ServiceClient
import icu.nullptr.hidemyapplist.ui.util.AccessibilityUtils
import icu.nullptr.hidemyapplist.ui.util.ThemeUtils.attrDrawable
import icu.nullptr.hidemyapplist.ui.util.ThemeUtils.getColor
import icu.nullptr.hidemyapplist.ui.util.ThemeUtils.homeItemBackgroundColor
import icu.nullptr.hidemyapplist.ui.util.ThemeUtils.themeColor
import icu.nullptr.hidemyapplist.ui.util.applyPageWindowInsets
import icu.nullptr.hidemyapplist.ui.util.dpToPx
import icu.nullptr.hidemyapplist.ui.util.isTestBuild
import icu.nullptr.hidemyapplist.ui.util.navigate
import icu.nullptr.hidemyapplist.ui.util.setupToolbar
import icu.nullptr.hidemyapplist.ui.util.showToast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.frknkrc44.hma_oss.BuildConfig
import org.frknkrc44.hma_oss.R
import org.frknkrc44.hma_oss.databinding.FragmentHomeBinding
import org.frknkrc44.hma_oss.databinding.ViewHomeItemBinding
import java.text.NumberFormat

class HomeFragment : Fragment(R.layout.fragment_home) {
    private val binding by viewBinding(FragmentHomeBinding::bind)
    private var serviceWaitJob: Job? = null
    private val numberFormat by lazy { NumberFormat.getIntegerInstance() }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        setupToolbar(
            toolbar = binding.toolbar,
            title = getString(R.string.app_name),
            menuRes = R.menu.menu_home,
            onMenuOptionSelected = {},
        )

        binding.root.applyPageWindowInsets(binding.homeScroll)

        if (savedInstanceState == null && AccessibilityUtils.isAnimationEnabled(requireContext().contentResolver)) {
            binding.homeContent.alpha = 0f
            binding.homeContent.translationY = 14.dpToPx
            binding.homeContent.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(260L)
                .start()
        }
    }

    override fun onStart() {
        super.onStart()

        val primaryContainer = themeColor(com.google.android.material.R.attr.colorPrimaryContainer)
        val onPrimaryContainer = themeColor(com.google.android.material.R.attr.colorOnPrimaryContainer)
        val secondaryContainer = themeColor(com.google.android.material.R.attr.colorSecondaryContainer)
        val onSecondaryContainer = themeColor(com.google.android.material.R.attr.colorOnSecondaryContainer)
        val tertiaryContainer = themeColor(com.google.android.material.R.attr.colorTertiaryContainer)
        val onTertiaryContainer = themeColor(com.google.android.material.R.attr.colorOnTertiaryContainer)
        val onSurface = themeColor(com.google.android.material.R.attr.colorOnSurface)

        bindHomeRow(
            item = binding.manageApps,
            title = getString(R.string.title_app_manage),
            subtitle = getString(R.string.home_subtitle_apps),
            iconRes = R.drawable.outline_android_24,
            textColor = onSurface,
            badgeBg = primaryContainer,
            badgeTint = onPrimaryContainer,
        ) { navigate(R.id.nav_app_manage) }

        bindHomeRow(
            item = binding.manageTemplates,
            title = getString(R.string.title_template_manage),
            subtitle = getString(R.string.home_subtitle_templates),
            iconRes = R.drawable.ic_outline_layers_24,
            textColor = onSurface,
            badgeBg = primaryContainer,
            badgeTint = onPrimaryContainer,
        ) { navigate(R.id.nav_template_manage) }

        bindHomeRow(
            item = binding.managePresets,
            title = getString(R.string.title_preset_manage),
            subtitle = getString(R.string.home_subtitle_presets),
            iconRes = R.drawable.baseline_my_location_24,
            textColor = onSurface,
            badgeBg = primaryContainer,
            badgeTint = onPrimaryContainer,
        ) { navigate(R.id.nav_presets) }

        bindHomeRow(
            item = binding.navBulkConfigWizard,
            title = getString(R.string.title_bulk_config_wizard),
            subtitle = getString(R.string.home_subtitle_wizard),
            iconRes = R.drawable.outline_storage_24,
            textColor = onSurface,
            badgeBg = secondaryContainer,
            badgeTint = onSecondaryContainer,
        ) { navigate(R.id.nav_bulk_config_wizard) }

        bindHomeRow(
            item = binding.navLogs,
            title = getString(R.string.title_filter_logs),
            subtitle = getString(R.string.home_subtitle_stats),
            iconRes = R.drawable.outline_assignment_24,
            textColor = onSurface,
            badgeBg = secondaryContainer,
            badgeTint = onSecondaryContainer,
        ) { navigate(R.id.nav_logs) }

        bindHomeRow(
            item = binding.navSettings,
            title = getString(R.string.title_settings),
            subtitle = getString(R.string.home_subtitle_settings),
            iconRes = R.drawable.outline_settings_24,
            textColor = onSurface,
            badgeBg = tertiaryContainer,
            badgeTint = onTertiaryContainer,
        ) { navigate(R.id.nav_settings) }

        bindHomeRow(
            item = binding.navAbout,
            title = getString(R.string.title_about),
            subtitle = getString(R.string.home_subtitle_about),
            iconRes = R.drawable.outline_info_24,
            textColor = onSurface,
            badgeBg = tertiaryContainer,
            badgeTint = onTertiaryContainer,
        ) { navigate(R.id.nav_about) }

        with(binding.backupConfig) {
            if (PrefManager.systemWallpaper) background?.mutate()?.alpha = 0xCC
            setOnClickListener {
                navigate(
                    R.id.nav_backup_restore,
                    BackupRestoreFragmentArgs(true).toBundle()
                )
            }
        }

        with(binding.restoreConfig) {
            if (PrefManager.systemWallpaper) background?.mutate()?.alpha = 0xCC
            setOnClickListener {
                navigate(
                    R.id.nav_backup_restore,
                    BackupRestoreFragmentArgs(false).toBundle()
                )
            }
        }

        binding.statusCard.statBlockedTile.setOnClickListener { navigate(R.id.nav_logs) }
        binding.statusCard.statProtectedTile.setOnClickListener { navigate(R.id.nav_app_manage) }

        waitForService()

        viewLifecycleOwner.lifecycleScope.launch {
            loadDialogs()
        }
    }

    override fun onStop() {
        serviceWaitJob?.cancel()
        serviceWaitJob = null
        super.onStop()
    }

    private fun bindHomeRow(
        item: ViewHomeItemBinding,
        title: String,
        subtitle: String,
        @DrawableRes iconRes: Int,
        @ColorInt textColor: Int,
        @ColorInt badgeBg: Int,
        @ColorInt badgeTint: Int,
        onClick: () -> Unit,
    ) {
        item.text1.text = title
        item.text1.setTextColor(textColor)
        item.text2.text = subtitle
        item.text2.isVisible = subtitle.isNotBlank()
        item.icon.setImageResource(iconRes)
        item.icon.imageTintList = ColorStateList.valueOf(badgeTint)
        item.iconContainer.backgroundTintList = ColorStateList.valueOf(badgeBg)
        item.root.setOnClickListener { onClick() }
    }

    private fun styleGroupedSection(group: ViewGroup, sectionLabel: View) {
        val visibleChildren = buildList {
            for (i in 0..<group.childCount) {
                val child = group.getChildAt(i)
                if (child.isVisible) add(child)
            }
        }

        val hasVisible = visibleChildren.isNotEmpty()
        group.isVisible = hasVisible
        sectionLabel.isVisible = hasVisible
        if (!hasVisible) return

        val outerCorner = 22.dpToPx
        val innerCorner = 6.dpToPx
        val horizontalMargin = 16.dpToPx.toInt()
        val gap = 2.dpToPx.toInt()
        val bgColor = homeItemBackgroundColor()

        visibleChildren.forEachIndexed { index, child ->
            val isFirst = index == 0
            val isLast = index == visibleChildren.lastIndex
            val top = if (isFirst) outerCorner else innerCorner
            val bottom = if (isLast) outerCorner else innerCorner

            (child.layoutParams as LinearLayout.LayoutParams).setMargins(
                horizontalMargin,
                if (isFirst) 0 else gap,
                horizontalMargin,
                0,
            )

            val backgroundDrawable = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadii = floatArrayOf(
                    top, top, top, top,
                    bottom, bottom, bottom, bottom,
                )
            }
            val ripple = attrDrawable(android.R.attr.selectableItemBackground)
            child.background = LayerDrawable(arrayOf(backgroundDrawable, ripple))
            child.clipToOutline = true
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

        val (rawBg, onBg) = when {
            !isWorking -> getColor(R.color.gray) to Color.WHITE
            isNoHooks -> getColor(R.color.invalid) to Color.WHITE
            isVersionMismatch -> themeColor(androidx.appcompat.R.attr.colorError) to
                themeColor(com.google.android.material.R.attr.colorOnError)
            else -> themeColor(androidx.appcompat.R.attr.colorPrimary) to
                themeColor(com.google.android.material.R.attr.colorOnPrimary)
        }

        val cardBg = if (PrefManager.systemWallpaper) {
            ColorUtils.setAlphaComponent(rawBg, 0xCC)
        } else {
            rawBg
        }
        val onBgTint = ColorStateList.valueOf(onBg)
        val overlayTint = ColorStateList.valueOf(ColorUtils.setAlphaComponent(onBg, 0x24))

        val isHooks = !isNoHooks && isWorking

        with(binding.statusCard) {
            root.setCardBackgroundColor(cardBg)
            root.setOnLongClickListener(null)

            moduleStatus.setTextColor(onBg)
            serviceStatus.setTextColor(onBg)
            statusBadge.setTextColor(onBg)
            statusBadge.backgroundTintList = overlayTint
            statusIcon.imageTintList = onBgTint
            statusIconContainer.backgroundTintList = overlayTint
            filterCount.setTextColor(onBg)
            filterCountLabel.setTextColor(onBg)
            protectedCount.setTextColor(onBg)
            protectedCountLabel.setTextColor(onBg)
            heroHint.setTextColor(onBg)
            statBlockedTile.backgroundTintList = overlayTint
            statProtectedTile.backgroundTintList = overlayTint
            migrateBtn.isVisible = false
            statsStrip.isVisible = isHooks
            heroHint.isVisible = isHooks

            if (isWorking) {
                if (isNoHooks) {
                    statusIcon.setImageResource(R.drawable.sick_24px)
                    statusBadge.setText(R.string.home_badge_sick)
                    moduleStatus.setText(R.string.sick_mode_title)
                    serviceStatus.setText(R.string.sick_mode_description)

                    migrateBtn.isVisible = !isCrashed
                    @Suppress("DEPRECATION")
                    migrateBtn.setOnClickListener {
                        navigate(R.id.nav_fix_issue)
                    }
                } else {
                    val iconRes = when {
                        isVersionMismatch -> R.drawable.sentiment_worried_24px
                        workMode == MANAGER_WORK_MODE_LOADING -> R.drawable.sentiment_stressed_24px
                        else -> R.drawable.outline_shield_24
                    }
                    val badgeRes = when {
                        isVersionMismatch -> R.string.home_badge_mismatch
                        workMode == MANAGER_WORK_MODE_LOADING -> R.string.home_badge_loading
                        else -> R.string.home_badge_active
                    }
                    statusIcon.setImageResource(iconRes)
                    statusBadge.setText(badgeRes)

                    val versionNameSimple = if (isVersionMismatch) {
                        "${ServiceClient.serviceVersionName} - ${BuildConfig.VERSION_NAME}"
                    } else {
                        ServiceClient.serviceVersionName
                    }
                    moduleStatus.text = getString(R.string.home_xposed_activated, versionNameSimple)
                    serviceStatus.text = getString(R.string.home_xposed_service_on, serviceVersion)

                    filterCount.text = numberFormat.format(ServiceClient.filterCount)
                    protectedCount.text = numberFormat.format(ConfigManager.scopeCount)

                    root.setOnLongClickListener {
                        ServiceClient.reloadConfigFromFile()
                        showToast(android.R.string.ok)
                        true
                    }
                }
            } else {
                statusIcon.setImageResource(R.drawable.sentiment_very_dissatisfied_24px)
                statusBadge.setText(R.string.home_badge_offline)
                moduleStatus.setText(R.string.home_xposed_not_activated)
                serviceStatus.setText(R.string.home_xposed_service_off)
            }
        }

        if (isHooks) {
            val scopeCount = ConfigManager.scopeCount
            val templateCount = ConfigManager.templateCount
            binding.manageApps.text2.text = if (scopeCount > 0) {
                getString(R.string.home_subtitle_apps_count, scopeCount)
            } else {
                getString(R.string.home_subtitle_apps)
            }
            binding.manageTemplates.text2.text = if (templateCount > 0) {
                getString(R.string.home_subtitle_templates_count, templateCount)
            } else {
                getString(R.string.home_subtitle_templates)
            }
        }

        binding.manageApps.root.isVisible = isHooks
        binding.manageTemplates.root.isVisible = isHooks
        binding.managePresets.root.isVisible = isHooks
        binding.navBulkConfigWizard.root.isVisible = isHooks
        binding.navLogs.root.isVisible = isWorking
        binding.navSettings.root.isVisible = isWorking
        binding.navAbout.root.isVisible = true
        binding.backupRestoreRow.isVisible = isHooks

        styleGroupedSection(binding.groupProtection, binding.sectionProtectionLabel)
        styleGroupedSection(binding.groupTools, binding.sectionToolsLabel)
        styleGroupedSection(binding.groupSystem, binding.sectionSystemLabel)
    }

    private fun loadDialogs() {
        if (PrefManager.enableInternet == ENABLE_INTERNET_UNKNOWN) {
            loadEnableInternetDialog()
            return
        }

        loadUpdateDialog()
    }

    private fun loadEnableInternetDialog() {
        MaterialAlertDialogBuilder(requireContext())
            .setCancelable(false)
            .setTitle(R.string.settings_enable_internet)
            .setMessage(R.string.settings_enable_internet_summary)
            .setPositiveButton(R.string.yes) { _, _ ->
                PrefManager.enableInternet = ENABLE_INTERNET_ON
                loadUpdateDialog()
            }
            .setNegativeButton(R.string.no) { _, _ ->
                PrefManager.enableInternet = ENABLE_INTERNET_OFF
            }
            .show()
    }

    private fun loadUpdateDialog() {
        if (PrefManager.enableInternet != ENABLE_INTERNET_ON ||
            hmaApp.updateDialogSkipped || PrefManager.disableUpdate || isTestBuild) {
            return
        }

        fetchLatestUpdate { updateInfo ->
            if (updateInfo.versionName != BuildConfig.VERSION_NAME) {
                withContext(Dispatchers.Main) {
                    if (!isAdded || context == null) return@withContext
                    MaterialAlertDialogBuilder(requireContext())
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
                            hmaApp.updateDialogSkipped = true
                        }
                        .show()
                }
            }
        }
    }

    companion object {
        @JvmStatic
        fun newInstance() = HomeFragment()
    }
}
