package org.frknkrc44.hma_oss.ui.fragment

import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DividerItemDecoration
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
        StatAdapter {
            viewLifecycleOwner.lifecycleScope.launch {
                PackageHelper.isRefreshing
                    .flowWithLifecycle(viewLifecycleOwner.lifecycle)
                    .collect { isRefreshing ->
                        if (!isRefreshing && it.wasRefreshing) {
                            it.wasRefreshing = false
                            updateStats()
                        }
                    }
            }
        }
    }

    private fun updateStats() {
        binding.loadingIndicator.isVisible = PackageHelper.refreshing

        viewLifecycleOwner.lifecycleScope.launch {
            val statCache = runCatching { ServiceClient.detailedFilterStats }.getOrNull()
            if (statCache == null) {
                binding.serviceOff.visibility = View.VISIBLE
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
                ServiceClient.clearFilterStats()
                showToast(android.R.string.ok)
                updateStats()
            }
            R.id.menu_info -> {
                startActivity(Intent(Intent.ACTION_VIEW).apply {
                    data = WikiUtils.filterCategoriesURL
                })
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
        binding.list.addItemDecoration(DividerItemDecoration(requireContext(), DividerItemDecoration.VERTICAL))
        binding.root.applyPageWindowInsets(binding.list)

        updateStats()
    }
}
