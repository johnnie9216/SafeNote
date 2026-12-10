package io.github.safenote.data

/**
 * 搜尋用的文字正規化：繁體轉簡體、英文轉小寫。
 * 每個字都是「一個字換一個字」，所以轉換前後長度一樣，找到的位置可以直接用在原文上。
 * 例：搜尋「记事」可以找到「記事」，搜尋「體」可以找到「体」。
 */
object TextSearch {
    private val map: Map<Char, Char> by lazy {
        val t = HanziTable.TRAD
        val s = HanziTable.SIMP
        HashMap<Char, Char>(t.length * 2).apply { for (i in t.indices) put(t[i], s[i]) }
    }

    fun fold(text: String): String {
        val out = CharArray(text.length)
        for (i in text.indices) {
            val c = text[i]
            out[i] = map[c] ?: c.lowercaseChar()
        }
        return String(out)
    }

    fun contains(text: String, query: String): Boolean =
        query.isEmpty() || fold(text).contains(fold(query))

    /** 回傳所有符合位置的起點（不重疊）。 */
    fun findAll(text: String, query: String): List<Int> {
        if (query.isEmpty()) return emptyList()
        val t = fold(text)
        val q = fold(query)
        val result = ArrayList<Int>()
        var i = t.indexOf(q)
        while (i >= 0) {
            result.add(i)
            i = t.indexOf(q, i + q.length)
        }
        return result
    }
}
