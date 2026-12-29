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
import icu.nullptr.hidemyapplist.ui.util.applyBottomWindowInsets
import icu.nullptr.hidemyapplist.ui.util.dpToPx
import org.frknkrc44.hma_oss.R

abstract class EdgeToEdgePreferenceFragment : PreferenceFragmentCompat() {
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val densityPadTop = 8.dpToPx.toInt()
        val horizontalGap = 14.dpToPx.toInt()
        val verticalGap = 4.dpToPx.toInt()
        val categoryTopGap = 10.dpToPx.toInt()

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
                val pref = if (pos != RecyclerView.NO_POSITION) adapter?.getItem(pos) else null
                if (pref is PreferenceCategory) {
                    outRect.set(horizontalGap, categoryTopGap, horizontalGap, verticalGap)
                } else {
                    outRect.set(horizontalGap, verticalGap, horizontalGap, verticalGap)
                }
            }
        })

        listView.applyBottomWindowInsets()
    }

    @SuppressLint("RestrictedApi")
    override fun onCreateAdapter(preferenceScreen: PreferenceScreen): RecyclerView.Adapter<*> {
        return object : PreferenceGroupAdapter(preferenceScreen) {
            override fun onBindViewHolder(holder: PreferenceViewHolder, position: Int) {
                super.onBindViewHolder(holder, position)
                val pref = getItem(position)
                val itemView = holder.itemView
                val ctx = itemView.context
                val titleView = itemView.findViewById<View>(android.R.id.title) as? TextView
                val summaryView = itemView.findViewById<View>(android.R.id.summary) as? TextView
                val iconView = itemView.findViewById<View>(android.R.id.icon) as? ImageView

                if (pref is PreferenceCategory) {
                    itemView.background = null
                    itemView.clipToOutline = false
                    itemView.alpha = 1f
                    titleView?.apply {
                        setTextColor(ctx.getColor(R.color.glass_accent))
                        alpha = 1f
                    }
                    summaryView?.setTextColor(ctx.getColor(R.color.glass_text_secondary))
                } else {
                    val enabled = pref?.isEnabled != false
                    val contentAlpha = if (enabled) 1f else 0.45f
                    itemView.setBackgroundResource(R.drawable.bg_glass_row)
                    itemView.clipToOutline = true
                    itemView.alpha = 1f
                    titleView?.apply {
                        setTextColor(ctx.getColor(R.color.glass_text_primary))
                        alpha = contentAlpha
                    }
                    summaryView?.apply {
                        setTextColor(ctx.getColor(R.color.glass_text_secondary))
                        alpha = contentAlpha
                    }
                    iconView?.apply {
                        imageTintList = ColorStateList.valueOf(ctx.getColor(R.color.glass_accent))
                        alpha = contentAlpha
                    }
                }
            }
        }
    }
}
