package org.frknkrc44.hma_oss.zygote.hook

import android.accounts.Account
import android.accounts.AuthenticatorDescription
import org.frknkrc44.hma_oss.zygote.util.Logcat.logD
import org.frknkrc44.hma_oss.zygote.util.ZLUtils.getArgument
import org.frknkrc44.hma_oss.zygote.util.ZygoteConstants.ACCOUNT_MANAGER_SERVICE_CLASS
import java.util.concurrent.ConcurrentHashMap

class AccountManagerHook : IFrameworkHook {
    override val TAG = "AccountManagerHook"

    private val typeToPackages = ConcurrentHashMap<String, MutableSet<String>>()

    override fun load() {
        val classes = arrayOf(ACCOUNT_MANAGER_SERVICE_CLASS)
        hooker.apply {
            hookAllAfter(
                classes,
                arrayOf("getAuthenticatorTypes", "getAuthenticatorTypesAsUser"),
            ) { methodName, _, hookData ->
                @Suppress("UNCHECKED_CAST")
                val result = hookData.result as? Array<AuthenticatorDescription> ?: return@hookAllAfter
                for (desc in result) {
                    if (!desc.type.isNullOrEmpty() && !desc.packageName.isNullOrEmpty()) {
                        typeToPackages.computeIfAbsent(desc.type) { ConcurrentHashMap.newKeySet() }
                            .add(desc.packageName)
                    }
                }
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter

                val filtered = result.filterNot {
                    service.shouldHide(caller, it.packageName)
                }

                val filterCount = result.size - filtered.size
                if (filterCount > 0) {
                    logD(TAG) { "@$methodName: $filterCount entries hidden from $caller" }
                    hookData.result = filtered.toTypedArray()
                    service.increasePMFilterCount(caller, filterCount)
                }
            }

            hookAllAfter(
                classes,
                arrayOf("getAccountsForPackage"),
            ) { methodName, frame, hookData ->
                if (frame.type().parameterCount() <= 1) return@hookAllAfter
                val targetPkg = frame.getArgument(1) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(targetPkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding accounts of $targetPkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = emptyArray<Account>()
            }

            hookAllAfter(
                classes,
                arrayOf("getAccountsByTypeForPackage"),
            ) { methodName, frame, hookData ->
                if (frame.type().parameterCount() <= 2) return@hookAllAfter
                val targetPkg = frame.getArgument(2) as? String ?: return@hookAllAfter
                val caller = findHidingCaller(targetPkg) ?: return@hookAllAfter
                logD(TAG) { "@$methodName: hiding typed accounts of $targetPkg from $caller" }
                service.increasePMFilterCount(caller)
                hookData.result = emptyArray<Account>()
            }

            hookAllAfter(
                classes,
                arrayOf("getAccounts", "getAccountsAsUser", "getAccountsByType", "getAccountsByTypeAsUser"),
            ) { methodName, _, hookData ->
                @Suppress("UNCHECKED_CAST")
                val accounts = hookData.result as? Array<Account> ?: return@hookAllAfter
                if (accounts.isEmpty() || typeToPackages.isEmpty()) return@hookAllAfter
                val caller = getPackagesForUidLocal().firstOrNull {
                    service.isHookEnabled(it)
                } ?: return@hookAllAfter
                val filtered = accounts.filterNot { acc ->
                    val owners = typeToPackages[acc.type]
                    !owners.isNullOrEmpty() && owners.all { service.shouldHide(caller, it) }
                }
                val count = accounts.size - filtered.size
                if (count > 0) {
                    logD(TAG) { "@$methodName: filtered $count accounts for $caller" }
                    service.increasePMFilterCount(caller, count)
                    hookData.result = filtered.toTypedArray()
                }
            }
        }
    }
}
