package org.frknkrc44.hma_oss.ui.util

import android.os.Bundle
import icu.nullptr.hidemyapplist.common.settings_presets.ReplacementItem

object JsonConfigUtils {
    fun Collection<ReplacementItem>.targetSettingListToBundle() = Bundle().apply {
        forEach { item ->
            putStringArray(
                "${item.database}:${item.name}",
                arrayOf(item.name, item.value, item.database, item.connectToHook.toString())
            )
        }
    }

    fun Bundle.toTargetSettingList() = keySet().mapNotNull { key ->
        val item = getStringArray(key) ?: return@mapNotNull null
        when {
            item.size >= 4 -> ReplacementItem(
                name = item[0] ?: return@mapNotNull null,
                value = item[1],
                database = item[2] ?: return@mapNotNull null,
                connectToHook = item[3].toBoolean(),
            )
            item.size >= 2 -> ReplacementItem(
                name = key,
                value = item[0],
                database = item[1] ?: return@mapNotNull null,
            )
            else -> null
        }
    }
}
