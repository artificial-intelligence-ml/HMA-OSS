package icu.nullptr.hidemyapplist.ui.adapter

import android.view.ViewGroup
import icu.nullptr.hidemyapplist.ui.view.AppItemView

class AppScopeAdapter(
    private val checked: MutableSet<String>,
    hideMyself: Boolean,
    firstFilter: ((String) -> Boolean)?,
) : AppSelectAdapter(hideMyself, firstFilter) {

    private inline var String.isChecked
        get() = checked.contains(this)
        set(value) {
            if (value) checked.add(this) else checked.remove(this)
        }

    inner class ViewHolder(view: AppItemView) : AppSelectAdapter.ViewHolder(view) {
        init {
            view.setOnClickListener {
                val pos = absoluteAdapterPosition
                if (pos == androidx.recyclerview.widget.RecyclerView.NO_POSITION) return@setOnClickListener
                val packageName = filteredList.getOrNull(pos) ?: return@setOnClickListener
                packageName.isChecked = !packageName.isChecked
                view.isChecked = packageName.isChecked
            }
        }

        override fun bind(packageName: String) {
            (itemView as AppItemView).let {
                it.load(packageName)
                it.isChecked = packageName.isChecked
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = AppItemView(parent.context, true)
        view.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        return ViewHolder(view)
    }
}
