package com.mrcslabs.kirikana

import android.content.Context
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/** Слова одного словаря, отсортированные по алфавиту, и их частота на миллион слов. */
class WordDict(private val words: Array<String>, private val freq: FloatArray) {

    private fun lowerBound(prefix: String): Int {
        var lo = 0
        var hi = words.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (words[mid] < prefix) lo = mid + 1 else hi = mid
        }
        return lo
    }

    fun freqOf(word: String): Float {
        val i = lowerBound(word)
        return if (i < words.size && words[i] == word) freq[i] else 0f
    }

    /** Все слова, начинающиеся с prefix. */
    fun forEachWithPrefix(prefix: String, action: (String, Float) -> Unit) {
        var i = lowerBound(prefix)
        while (i < words.size && words[i].startsWith(prefix)) {
            action(words[i], freq[i])
            i++
        }
    }

    companion object {
        /** Загружает один или несколько файлов «слово частота»; при совпадении берётся большая частота. */
        fun load(ctx: Context, files: List<String>): WordDict {
            val merged = HashMap<String, Float>(120_000)
            for (name in files) {
                val raw = ArrayList<Pair<String, Long>>(50_000)
                var total = 0L
                ctx.assets.open(name).bufferedReader(Charsets.UTF_8).useLines { lines ->
                    for (line in lines) {
                        val sp = line.indexOf(' ')
                        if (sp <= 0) continue
                        val c = line.substring(sp + 1).toLongOrNull() ?: continue
                        raw.add(line.substring(0, sp) to c)
                        total += c
                    }
                }
                if (total == 0L) continue
                for ((w, c) in raw) {
                    val f = (c.toDouble() * 1_000_000 / total).toFloat()
                    val old = merged[w]
                    if (old == null || f > old) merged[w] = f
                }
            }
            val sorted = merged.keys.toTypedArray().also { it.sort() }
            return WordDict(sorted, FloatArray(sorted.size) { merged.getValue(sorted[it]) })
        }
    }
}

/**
 * Подсказки слов: дополнение начала слова по словарю частот
 * плюс личный словарь — слова, которые вы сами набираете, поднимаются выше.
 */
class Suggester(private val ctx: Context) {

    private val dicts = ConcurrentHashMap<String, WordDict>()
    private val loading = ConcurrentHashMap.newKeySet<String>()
    private val user = ConcurrentHashMap<String, ConcurrentHashMap<String, Int>>()
    private var unsaved = 0

    private fun files(lang: String) = if (lang == Layouts.RU) listOf("ru.txt") else listOf("tr.txt", "en.txt")

    fun load(lang: String) {
        if (dicts.containsKey(lang) || !loading.add(lang)) return
        thread(name = "dict-$lang", priority = Thread.MIN_PRIORITY) {
            try {
                userWords(lang)
                dicts[lang] = WordDict.load(ctx, files(lang))
            } finally {
                loading.remove(lang)
            }
        }
    }

    private fun userFile(lang: String) = File(ctx.filesDir, "user_$lang.txt")

    private fun userWords(lang: String): ConcurrentHashMap<String, Int> =
        user.getOrPut(lang) {
            val m = ConcurrentHashMap<String, Int>()
            val f = userFile(lang)
            if (f.exists()) f.forEachLine(Charsets.UTF_8) { line ->
                val tab = line.lastIndexOf('\t')
                if (tab > 0) line.substring(tab + 1).toIntOrNull()?.let { m[line.substring(0, tab)] = it }
            }
            m
        }

    /** До трёх подсказок для начала слова (prefix уже в нижнем регистре). */
    fun suggest(lang: String, prefix: String): List<String> {
        if (prefix.isEmpty()) return emptyList()
        val dict = dicts[lang]
        val mine = user[lang] ?: emptyMap()
        val best = ArrayList<Pair<String, Float>>(4)

        fun offer(word: String, score: Float) {
            if (best.any { it.first == word }) return
            if (best.size == 3 && score <= best[2].second) return
            best.add(word to score)
            best.sortByDescending { it.second }
            if (best.size > 3) best.removeAt(3)
        }

        dict?.forEachWithPrefix(prefix) { w, f -> offer(w, f + BOOST * (mine[w] ?: 0)) }
        for ((w, n) in mine) {
            if (w.startsWith(prefix) && (n >= 2 || (dict?.freqOf(w) ?: 0f) > 0f)) {
                offer(w, (dict?.freqOf(w) ?: 0f) + BOOST * n)
            }
        }
        return best.map { it.first }
    }

    /** Запомнить слово, которое человек набрал или выбрал. */
    fun learn(lang: String, word: String) {
        if (word.length < 2 || word.length > 40) return
        val m = userWords(lang)
        m[word] = (m[word] ?: 0) + 1
        if (++unsaved >= 15) save()
    }

    fun save() {
        unsaved = 0
        for ((lang, m) in user) {
            val top = m.entries.sortedByDescending { it.value }.take(MAX_USER_WORDS)
            try {
                userFile(lang).writeText(top.joinToString("\n") { "${it.key}\t${it.value}" }, Charsets.UTF_8)
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        /** Сколько «частоты на миллион» добавляет одно ваше использование слова. */
        const val BOOST = 60f
        const val MAX_USER_WORDS = 5000
    }
}
