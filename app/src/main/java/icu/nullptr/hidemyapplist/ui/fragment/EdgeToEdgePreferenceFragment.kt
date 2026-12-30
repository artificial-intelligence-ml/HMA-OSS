package icu.nullptr.hidemyapplist.ui.fragment

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.graphics.Rect
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroupAdapter
import androidx.preference.PreferenceScreen
import androidx.preference.PreferenceViewHolder
import androidx.recyclerview.widget.RecyclerView
import icu.nullptr.hidemyapplist.ui.util.ThemeUtils.calmAccentColor
import icu.nullptr.hidemyapplist.ui.util.ThemeUtils.themeColor
import icu.nullptr.hidemyapplist.ui.util.applyBottomWindowInsets
import icu.nullptr.hidemyapplist.ui.util.dpToPx
import org.frknkrc44.hma_oss.R

abstract class EdgeToEdgePreferenceFragment : PreferenceFragmentCompat() {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val densityPadTop = 8.dpToPx.toInt()
        val horizontalGap = 16.dpToPx.toInt()
        val intraGroupGap = 3.dpToPx.toInt()
        val sectionEndGap = 6.dpToPx.toInt()
        val categoryTopGap = 18.dpToPx.toInt()
        val categoryBottomGap = 8.dpToPx.toInt()

        view.background = null
        listView.background = null
        listView.clipToPadding = false
        listView.overScrollMode = View.OVER_SCROLL_NEVER
        listView.setPadding(listView.paddingLeft, densityPadTop, listView.paddingRight, listView.paddingBottom)
        setDivider(null)
        setDividerHeight(0)

        listView.addItemDecoration(object : RecyclerView.ItemDecoration() {
            @SuppressLint("RestrictedApi")
            override fun getItemOffsets(
                outRect: Rect,
                itemView: View,
                parent: RecyclerView,
                state: RecyclerView.State,
            ) {
                val pos = parent.getChildAdapterPosition(itemView)
                val adapter = parent.adapter as? PreferenceGroupAdapter
                if (pos == RecyclerView.NO_POSITION || adapter == null) return
                val pref = adapter.getItem(pos)
                if (pref is PreferenceCategory) {
                    val top = if (pos == 0) 6.dpToPx.toInt() else categoryTopGap
                    outRect.set(horizontalGap, top, horizontalGap, categoryBottomGap)
                } else {
                    val isNextSameGroup = pos < adapter.itemCount - 1 && adapter.getItem(pos + 1) !is PreferenceCategory
                    val top = if (pos == 0) 6.dpToPx.toInt() else 0
                    val bottom = if (isNextSameGroup) intraGroupGap else sectionEndGap
                    outRect.set(horizontalGap, top, horizontalGap, bottom)
                }
            }
        })

        listView.applyBottomWindowInsets()
    }

    @SuppressLint("RestrictedApi")
    override fun onCreateAdapter(preferenceScreen: PreferenceScreen): RecyclerView.Adapter<*> {
        val ctx = requireContext()
        val colorPrimary = ctx.calmAccentColor()
        val colorOnSurface = ctx.themeColor(com.google.android.material.R.attr.colorOnSurface)
        val colorOnSurfaceVariant = ctx.themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant)

        return object : PreferenceGroupAdapter(preferenceScreen) {
            override fun onBindViewHolder(holder: PreferenceViewHolder, position: Int) {
                super.onBindViewHolder(holder, position)
                val pref = getItem(position)
                val itemView = holder.itemView
                val titleView = itemView.findViewById<View>(android.R.id.title) as? TextView
                val summaryView = itemView.findViewById<View>(android.R.id.summary) as? TextView
                val iconView = itemView.findViewById<View>(android.R.id.icon) as? ImageView

                if (pref is PreferenceCategory) {
                    itemView.background = null
                    itemView.clipToOutline = false
                    itemView.alpha = 1f
                    titleView?.apply {
                        setTextColor(colorPrimary)
                        alpha = 1f
                    }
                    summaryView?.setTextColor(colorOnSurfaceVariant)
                } else {
                    val isPrevSameGroup = position > 0 && getItem(position - 1) !is PreferenceCategory
                    val isNextSameGroup = position < itemCount - 1 && getItem(position + 1) !is PreferenceCategory
                    val bgRes = when {
                        isPrevSameGroup && isNextSameGroup -> R.drawable.bg_card_middle
                        !isPrevSameGroup && isNextSameGroup -> R.drawable.bg_card_top
                        isPrevSameGroup && !isNextSameGroup -> R.drawable.bg_card_bottom
                        else -> R.drawable.bg_card_single
                    }
                    val enabled = pref?.isEnabled != false
                    val contentAlpha = if (enabled) 1f else 0.45f
                    itemView.setBackgroundResource(bgRes)
                    itemView.clipToOutline = false
                    itemView.alpha = 1f
                    titleView?.apply {
                        setTextColor(colorOnSurface)
                        alpha = contentAlpha
                    }
                    summaryView?.apply {
                        setTextColor(colorOnSurfaceVariant)
                        alpha = contentAlpha
                    }
                    iconView?.apply {
                        imageTintList = ColorStateList.valueOf(colorPrimary)
                        alpha = contentAlpha
                    }
                }
            }
        }
    }
}
