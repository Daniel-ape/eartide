package com.danielape.eartide

import java.text.Normalizer

/** Decides if two titles are the same book, so the sources can be asked for a title that another source found */
object BookMatch {
    private val noise = setOf("the", "a", "an", "en", "ett", "unabridged", "abridged", "oforkortad", "audiobook", "ljudbok")
    private val article = Regex("""^(the|an?|en|ett)\s+""", RegexOption.IGNORE_CASE)

    /** "The Whale: A Novel (Unabridged)" becomes "The Whale" */
    private fun main(title: String): String {
        val plain = title.replace(Regex("""\([^)]*\)|\[[^]]*]"""), " ").trim()
        return plain.split(Regex(""":|;|, or |\s[-–—]\s"""))[0].trim().ifEmpty { plain.ifEmpty { title } }
    }

    private fun words(s: String): Set<String> = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("""\p{M}+"""), "")
        .split(Regex("""[^\p{L}\p{N}]+""")).filter { (it.length > 1 || it.any(Char::isDigit)) && it !in noise }.toSet()

    private fun numbers(s: String) = words(s).filter { w -> w.all(Char::isDigit) }.toSet()

    /** What a source is asked for */
    fun query(title: String): String = main(title).replace(Regex("""[-–—,]"""), " ").replace(Regex("""\s+"""), " ").trim().let { m -> article.replace(m, "").ifEmpty { m } }

    /** 0 to 100. Another author or another number in a series is never a match. */
    fun score(title: String, author: String, otherTitle: String, otherAuthor: String): Int {
        val a = words(main(title))
        val b = words(main(otherTitle))
        if (a.isEmpty() || b.isEmpty() || numbers(title) != numbers(otherTitle)) return 0
        val by = words(author)
        val otherBy = words(otherAuthor)
        val known = by.isNotEmpty() && otherBy.isNotEmpty()
        if (known && by.none { it in otherBy }) return 0
        val same = 200 * a.count { it in b } / (a.size + b.size)
        return if (same < 70) 0 else if (known) same else same * 9 / 10
    }

    /** Some services only have a file name, such as "Bram Stoker - Dracula" */
    fun best(title: String, author: String, otherTitle: String, otherAuthor: String): Int {
        val whole = score(title, author, otherTitle, otherAuthor)
        val parts = otherTitle.split(Regex("""\s[-–—]\s"""))
        if (otherAuthor.isNotBlank() || parts.size < 2 || author.isBlank()) return whole
        return maxOf(whole, parts.indices.maxOf { i -> score(title, author, parts[i], (parts - parts[i]).joinToString(" ")) })
    }
}
