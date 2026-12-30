package io.github.muserooms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The documents say the same in every language, as far as their shape tells, and their links lead somewhere. */
class DocsTest {
    private val docs = File("../docs")
    private val languages = listOf("ja", "zh-CN", "zh-TW")
    /** In English only: a document of the original repository, and the licences. */
    private val englishOnly = setOf("muse-protocol-scope.md", "third-party-notices.md")

    private fun pages(folder: File) = folder.listFiles { f -> f.extension == "md" }!!.sortedBy { it.name }

    private fun shape(page: File): Map<String, Any> {
        val text = page.readText().replace(Regex("```.*?```", RegexOption.DOT_MATCHES_ALL), "")
        return mapOf(
            "sections" to Regex("^(#+) ", RegexOption.MULTILINE).findAll(text).map { it.groupValues[1].length }.toList(),
            "list items" to Regex("^\\s*(?:[-*]|\\d+\\.) ", RegexOption.MULTILINE).findAll(text).count(),
            "pictures" to Regex("!\\[[^\\]]*]\\(([^)]+)\\)").findAll(text).map { it.groupValues[1].substringAfterLast('/') }.toList(),
        )
    }

    @Test
    fun `every language has the same sections, lists and pictures`() {
        for (language in languages) for (page in pages(File(docs, language))) {
            assertEquals("${page.name} in $language", shape(File(docs, page.name)), shape(page))
        }
    }

    @Test
    fun `no page is missing in a language`() {
        assertEquals(pages(docs).map { it.name } - englishOnly, pages(File(docs, "ja")).map { it.name })
        assertEquals(pages(File(docs, "zh-CN")).map { it.name }, pages(File(docs, "zh-TW")).map { it.name })
    }

    @Test
    fun `links to files lead somewhere`() {
        val all = listOf(File("../README.md")) + pages(docs) + languages.flatMap { pages(File(docs, it)) }
        for (page in all) Regex("]\\(([^)#\\s]+)").findAll(page.readText()).map { it.groupValues[1] }.filter { "://" !in it }.forEach {
            assertTrue("$page links to $it", File(page.parentFile, it).exists())
        }
    }
}
