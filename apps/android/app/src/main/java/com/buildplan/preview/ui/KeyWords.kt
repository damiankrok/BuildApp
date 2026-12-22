package com.buildplan.preview.ui

import com.buildplan.preview.costs.CostCatalog

/** One word or name offered over the keyboard: what it says, and the edit a tap on it makes. */
internal data class KeyOffer(val shown: String, val change: TextChange)

/**
 * The likeliest completions for the built-in keyboard (1415): the owner's earlier cost names, the trade's words of the
 * category catalogue ([CostCatalog.vocabulary]) and, first of all, the typed word with its Polish letters
 * ("lawy" → "ławy"). Matching ignores letter case and diacritics. It only ever offers: nothing is corrected by itself.
 *
 * Everything is folded once, when this is built (off the main thread); an offer costs a scan of a few hundred words.
 */
internal class KeyWords(names: List<String>, labels: List<String> = emptyList()) {
    private class Entry(val word: String, val folded: String)

    private val names = names.map { Entry(it, CostCatalog.fold(it)) }

    /** The trade's words first, then those of the owner's own names; each once, by its letters. */
    private val words: List<Entry> = LinkedHashMap<String, Entry>().apply {
        val own = (labels + names).flatMap { it.split(NOT_LETTERS) }.filter { it.length >= MIN_OWN_WORD }
        for (raw in CostCatalog.vocabulary + TRADE + own) {
            val word = raw.lowercase()
            putIfAbsent(word, Entry(word, CostCatalog.fold(word)))
        }
    }.values.sortedWith(compareBy({ it.word.length }, { it.word }))

    /** At most [limit] offers for a caret at [caret] in [text] of at most [max] characters. */
    fun offers(text: String, caret: Int, max: Int, withNames: Boolean, limit: Int = OFFERS): List<KeyOffer> {
        val word = wordOffers(text, caret)
        val name = if (withNames && caret == text.length) nameOffers(text) else emptyList()
        // The typed word with its Polish letters, then earlier names, then longer words.
        val accented = word.filter { it.first }.map { it.second }
        val longer = word.filter { !it.first }.map { it.second }
        val kept = if (longer.isEmpty()) name else name.take(NAMES_BESIDE_WORDS)
        return (accented + kept + longer).distinctBy { it.shown.lowercase() }
            .filter { text.length - (it.change.end - it.change.start) + it.change.text.length <= max }
            .take(limit)
    }

    private fun nameOffers(text: String): List<KeyOffer> {
        val typed = CostCatalog.fold(text)
        val fitting = if (typed.isEmpty()) names else {
            names.filter { it.word != text.trim() && (it.folded.startsWith(typed) || " $typed" in it.folded) }
                .sortedBy { if (it.folded.startsWith(typed)) 0 else 1 }
        }
        return fitting.take(OFFERS).map { KeyOffer(it.word, TextChange(0, text.length, it.word)) }
    }

    /** Words that go on from the one being typed; true marks the same word with its Polish letters. */
    private fun wordOffers(text: String, caret: Int): List<Pair<Boolean, KeyOffer>> {
        if (text.getOrNull(caret)?.isLetterOrDigit() == true) return emptyList()
        var from = caret
        while (from > 0 && text[from - 1].isLetter()) from--
        if (caret - from < MIN_TYPED) return emptyList()
        val typed = text.substring(from, caret)
        val folded = CostCatalog.fold(typed)
        val lower = typed.lowercase()
        // Going on from the letters as typed counts for more than going on from their plain forms.
        return words.asSequence()
            .filter { it.folded.startsWith(folded) && it.word != lower }
            .sortedBy { if (it.folded == folded) 0 else if (it.word.startsWith(lower)) 1 else 2 }
            .take(OFFERS)
            .map { entry ->
                val shown = inCaseOf(typed, entry.word)
                val gap = if (text.getOrNull(caret)?.isWhitespace() == true) "" else " "
                (entry.folded == folded) to KeyOffer(shown, TextChange(from, caret, shown + gap))
            }.toList()
    }

    private fun inCaseOf(typed: String, word: String): String = when {
        typed.length > 1 && typed.all { it.isUpperCase() } -> word.uppercase()
        typed[0].isUpperCase() -> word.replaceFirstChar { it.uppercase() }
        else -> word
    }

    companion object {
        const val OFFERS = 3
        private const val NAMES_BESIDE_WORDS = 2
        private const val MIN_TYPED = 2
        private const val MIN_OWN_WORD = 4
        private val NOT_LETTERS = Regex("""[^\p{L}]+""")

        /** Words of a building site the catalogue's search terms do not have — most of them with letters of their own. */
        private val TRADE = """
            ława ławy łaty kontrłaty żwir piasek cement wapno keramzyt żużel bednarka folia papa gwoździe śruby wkręty kołki
            kątowniki pręty strzemiona drut wiązałkowy siatka klej zaprawa murarska pianka montażowa silikon uszczelniacz
            robocizna zaliczka murarz cieśla dekarz elektryk hydraulik tynkarz glazurnik koparka dźwig pompa betonu wywóz
            ziemi gruz odpady kontener kierownik budowy geodeta wytyczenie szalunki stemple deskowanie nadproże wieniec
            słupy belki krokwie murłata obróbki podbitka gąsiory łącznik kołnierz okno dachowe wełna paroizolacja taśma
            grunt gładź narożniki listwy płyty płytki fuga próg drzwi wewnętrzne zewnętrzne ościeżnica klamki brama napęd
            studnia przyłącze wodomierz zawór syfon bateria zlew kabina grzejnik rekuperacja klimatyzacja fotowoltaika
            uziemienie bezpieczniki żarówki lampy oprawy włączniki krawężniki obrzeża ziemia trawa żywopłot krzewy
        """.trim().split(Regex("""\s+"""))

        /** No names yet, only the trade's words. Last here: it is built from the ones above. */
        val EMPTY = KeyWords(emptyList())
    }
}
