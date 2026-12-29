package icu.nullptr.hidemyapplist.util

import androidx.core.net.toUri
import icu.nullptr.hidemyapplist.MyApp.Companion.hmaApp

object WikiUtils {
    private const val WIKI_MAIN_PAGE = 0
    private const val WIKI_FILTER_CATEGORIES = 1
    private const val WIKI_BULK_CONFIG_WIZARD = 2

    val mainPageURL get() = getLink(WIKI_MAIN_PAGE).toUri()
    val filterCategoriesURL get() = getLink(WIKI_FILTER_CATEGORIES).toUri()
    val bulkConfigWizardURL get() = getLink(WIKI_BULK_CONFIG_WIZARD).toUri()

    private val defaultUrls = mapOf(
        WIKI_MAIN_PAGE to "https://github.com/frknkrc44/HMA-OSS/wiki/About-HMA%E2%80%90OSS",
        WIKI_FILTER_CATEGORIES to "https://github.com/frknkrc44/HMA-OSS/wiki/About-HMA%E2%80%90OSS#filter-logs-categories",
        WIKI_BULK_CONFIG_WIZARD to "https://github.com/frknkrc44/HMA-OSS/wiki/About-HMA%E2%80%90OSS#bulk-config-wizard",
    )

    private val wikiUrls = mapOf(
        "en" to defaultUrls,
        "fr" to mapOf(
            WIKI_MAIN_PAGE to "https://github.com/frknkrc44/HMA-OSS/wiki/%C3%80-propos-de-HMA%E2%80%90OSS",
            WIKI_FILTER_CATEGORIES to "https://github.com/frknkrc44/HMA-OSS/wiki/%C3%80-propos-de-HMA%E2%80%90OSS#filtrer-les-cat%C3%A9gories-de-journaux",
            WIKI_BULK_CONFIG_WIZARD to "https://github.com/frknkrc44/HMA-OSS/wiki/%C3%80-propos-de-HMA%E2%80%90OSS#assistant-de-configuration-group%C3%A9e",
        ),
    )

    private val linksForLanguage: Map<Int, String>
        get() {
            val locale = hmaApp.resources.configuration.locales[0]
            return wikiUrls[locale.language.lowercase()] ?: defaultUrls
        }

    private fun getLink(purpose: Int) =
        linksForLanguage[purpose] ?: defaultUrls.getValue(WIKI_MAIN_PAGE)
}
