package org.frknkrc44.hma_oss.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import icu.nullptr.hidemyapplist.common.CollectionUtils.sync
import icu.nullptr.hidemyapplist.common.FilterHolder
import icu.nullptr.hidemyapplist.util.PackageHelper
import org.frknkrc44.hma_oss.R
import org.frknkrc44.hma_oss.databinding.StatItemViewBinding
import java.text.NumberFormat

class StatAdapter(private val onBeginWaitForRefresh: (StatAdapter) -> Unit) : RecyclerView.Adapter<StatAdapter.ViewHolder>() {

    data class StatItem(
        val packageName: String,
        val filterCount: FilterHolder.FilterCount,
        val refreshing: Boolean,
    ) {
        val totalCount get() = filterCount.totalCount
    }

    private val logs = mutableListOf<StatItem>()
    private val numberFormat = NumberFormat.getIntegerInstance()

    var wasRefreshing = false

    init {
        setHasStableIds(true)
    }

    internal fun addOrUpdateEntry(packageName: String, filterCount: FilterHolder.FilterCount) {
        val position = logs.indexOfFirst { it.packageName == packageName }
        val refreshing = PackageHelper.refreshing

        if (position < 0) {
            val insertIndex = logs.indexOfFirst { filterCount.totalCount > it.totalCount }
                .let { if (it < 0) logs.size else it }
            logs.add(insertIndex, StatItem(packageName, filterCount, refreshing))
            notifyItemInserted(insertIndex)
        } else {
            val item = logs[position]
            if (item.totalCount == filterCount.totalCount && item.refreshing == refreshing) return

            logs[position] = StatItem(packageName, filterCount, refreshing)

            val elements = logs.sortedByDescending { it.totalCount }
            val newIndex = elements.indexOfFirst { it.packageName == packageName }

            logs.sync(elements)

            if (newIndex != position) {
                notifyItemMoved(position, newIndex)
                notifyItemChanged(newIndex)
            } else {
                notifyItemChanged(position)
            }
        }

        if (!wasRefreshing && refreshing) {
            wasRefreshing = true
            onBeginWaitForRefresh(this)
        }
    }

    internal fun clearEntriesIfNotFound(packageNames: Iterable<String>) {
        val keysToKeep = packageNames.toSet()
        for (i in logs.indices.reversed()) {
            if (logs[i].packageName !in keysToKeep) {
                logs.removeAt(i)
                notifyItemRemoved(i)
            }
        }
    }

    class ViewHolder(
        private val binding: StatItemViewBinding,
        private val numberFormat: NumberFormat,
    ) : RecyclerView.ViewHolder(binding.root) {
        init {
            val ctx = binding.root.context
            val palette = org.frknkrc44.hma_oss.ui.glass.GlassPalette.from(ctx)
            binding.root.background = org.frknkrc44.hma_oss.ui.glass.GlassDrawables.panel(
                ctx, palette, org.frknkrc44.hma_oss.ui.glass.GlassStyle.CARD, 22f
            )
            binding.tag.setTextColor(palette.textPrimary)
            binding.packageName.setTextColor(palette.textSecondary)
            binding.totalCount.setTextColor(palette.accent)
            binding.totalCount.background = org.frknkrc44.hma_oss.ui.glass.GlassDrawables.panel(
                ctx, palette, org.frknkrc44.hma_oss.ui.glass.GlassStyle.PILL, 100f
            )
            val chipViews = arrayOf(
                binding.countPkgMgr,
                binding.countActLaunch,
                binding.countSettings,
                binding.countInstallers,
                binding.countOthers,
            )
            for (chip in chipViews) {
                chip.setTextColor(palette.textSecondary)
            }
        }

        fun bind(logItem: StatItem) {
            val context = binding.root.context
            if (logItem.refreshing) {
                binding.icon.setImageDrawable(null)
                binding.tag.text = logItem.packageName
                binding.packageName.isVisible = false
            } else {
                binding.icon.setImageDrawable(PackageHelper.loadAppIcon(logItem.packageName))
                val label = PackageHelper.loadAppLabel(logItem.packageName)
                binding.tag.text = label
                binding.packageName.text = logItem.packageName
                binding.packageName.isVisible = label != logItem.packageName
            }

            binding.totalCount.text = numberFormat.format(logItem.totalCount)
            binding.countPkgMgr.text = context.getString(R.string.stat_chip_pm, logItem.filterCount.packageManagerCount)
            binding.countActLaunch.text = context.getString(R.string.stat_chip_al, logItem.filterCount.activityLaunchCount)
            binding.countSettings.text = context.getString(R.string.stat_chip_set, logItem.filterCount.settingsCount)
            binding.countInstallers.text = context.getString(R.string.stat_chip_inst, logItem.filterCount.installerCount)
            binding.countOthers.text = context.getString(R.string.stat_chip_other, logItem.filterCount.othersCount)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = StatItemViewBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding, numberFormat)
    }

    override fun getItemCount() = logs.size

    override fun getItemId(position: Int) = logs[position].packageName.hashCode().toLong()

    override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(logs[position])
}
