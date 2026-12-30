package org.frknkrc44.hma_oss.ui.fragment

import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import dev.androidbroadcast.vbpd.viewBinding
import icu.nullptr.hidemyapplist.common.FilterHolder
import icu.nullptr.hidemyapplist.service.ServiceClient
import icu.nullptr.hidemyapplist.ui.util.applyPageWindowInsets
import icu.nullptr.hidemyapplist.ui.util.navController
import icu.nullptr.hidemyapplist.ui.util.setupToolbar
import icu.nullptr.hidemyapplist.ui.util.showToast
import icu.nullptr.hidemyapplist.util.PackageHelper
import icu.nullptr.hidemyapplist.util.WikiUtils
import kotlinx.coroutines.launch
import org.frknkrc44.hma_oss.R
import org.frknkrc44.hma_oss.databinding.FragmentLogsBinding
import org.frknkrc44.hma_oss.ui.adapter.StatAdapter

class StatsFragment : Fragment(R.layout.fragment_logs) {

    private val binding by viewBinding(FragmentLogsBinding::bind)
    private val adapter by lazy {
        StatAdapter { }
    }

    private fun updateStats() {
        binding.loadingIndicator.isVisible = PackageHelper.refreshing

        viewLifecycleOwner.lifecycleScope.launch {
            val statCache = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { ServiceClient.detailedFilterStats }.getOrNull()
            }
            if (!isAdded || view == null) return@launch
            if (statCache == null) {
                binding.serviceOff.visibility = View.VISIBLE
                adapter.clearEntriesIfNotFound(emptyList())
                return@launch
            }

            binding.serviceOff.visibility = View.GONE
            val stats = runCatching { FilterHolder.parse(statCache) }.getOrNull() ?: return@launch
            val countsKeys = stats.filterCounts.entries
                .sortedByDescending { it.value.totalCount }
                .map { it.key }

            for (key in countsKeys) {
                stats.filterCounts[key]?.let { entry ->
                    adapter.addOrUpdateEntry(key, entry)
                }
            }
            adapter.clearEntriesIfNotFound(countsKeys)
        }
    }

    private fun onMenuOptionSelected(item: MenuItem) {
        when (item.itemId) {
            R.id.menu_refresh -> updateStats()
            R.id.menu_delete -> {
                viewLifecycleOwner.lifecycleScope.launch {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        ServiceClient.clearFilterStats()
                    }
                    if (!isAdded || view == null) return@launch
                    showToast(android.R.string.ok)
                    updateStats()
                }
            }
            R.id.menu_info -> {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW).apply {
                        data = WikiUtils.filterCategoriesURL
                    })
                } catch (_: android.content.ActivityNotFoundException) {
                }
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        setupToolbar(
            binding.toolbar,
            title = getString(R.string.title_filter_logs),
            navigationIcon = R.drawable.baseline_arrow_back_24,
            navigationOnClick = { navController.popBackStack() },
            menuRes = R.menu.menu_stats,
            onMenuOptionSelected = this::onMenuOptionSelected,
        )

        binding.list.layoutManager = LinearLayoutManager(context)
        binding.list.adapter = adapter
        binding.root.applyPageWindowInsets(binding.list)

        viewLifecycleOwner.lifecycleScope.launch {
            PackageHelper.isRefreshing
                .flowWithLifecycle(viewLifecycleOwner.lifecycle)
                .collect { isRefreshing ->
                    binding.loadingIndicator.isVisible = isRefreshing
                    if (!isRefreshing && adapter.wasRefreshing) {
                        adapter.wasRefreshing = false
                        updateStats()
                    }
                }
        }

        updateStats()
    }
}
