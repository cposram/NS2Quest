package com.family.ns2quest

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class VocabItem(
    val category: String,
    val meaning: String,
    val word: String,
    val distractors: List<String>,
    val mode: String = "normal", // "normal", "cloze", "listening", "phonics"
    val speechPrompt: String = "",
    val fullSentence: String = ""
)

data class QuizQuestion(
    val category: String,
    val meaning: String,
    val correctWord: String,
    val options: List<String>,
    val correctIndex: Int,
    val mode: String = "normal",
    val speechPrompt: String = "",
    val fullSentence: String = "",
    val isRevenge: Boolean = false
)

data class QuestConfig(
    val minutesPerQuestion: Int = 2,
    val maxQuestions: Int = 20,
    val bufferMinutes: Int = 3,
    val speechRate: Float = 0.88f,
    val totalCount: Int = 0,
    val sourceLabel: String = "內建保底題庫"
)

object QuestionBank {

    private const val REMOTE_CONFIG_URL =
        "https://raw.githubusercontent.com/cposram/NS2Quest/main/questions.json"

    private const val PREF_NAME = "ns2_quest_cloud_cache_v3"
    private const val KEY_CACHED_JSON = "cached_questions_json"
    private const val KEY_WRONG_WORDS = "wrong_words_set"

    private val fallbackList = listOf(
        VocabItem(
            "句子克漏字・動詞",
            "I _____ to finish my homework before playing Switch.\n（決定；下定決心）",
            "decide",
            listOf("arrive", "borrow", "invite"),
            "cloze",
            "decide",
            "I decide to finish my homework before playing Switch."
        ),
        VocabItem(
            "聽力直覺反應",
            "🎧 聽懂英文問題，選出最合理的回答！",
            "It's sunny outside!",
            listOf("I'm ten years old.", "It's under the bed."),
            "listening",
            "How's the weather today?",
            "It's sunny outside!"
        ),
        VocabItem(
            "自然發音辨字",
            "🔤 仔細聽發音，分辨拼字選出正確單字！",
            "ship",
            listOf("sheep", "shop"),
            "phonics",
            "ship",
            "ship"
        )
    )

    @Volatile
    private var activeVocabList: List<VocabItem> = fallbackList

    @Volatile
    private var currentConfig: QuestConfig = QuestConfig(
        totalCount = fallbackList.size,
        sourceLabel = "內建保底題庫 (${fallbackList.size}題)"
    )

    private var shuffledDeck: MutableList<VocabItem> = mutableListOf()

    fun getConfig(): QuestConfig = currentConfig

    @Synchronized
    fun initFromCache(context: Context): QuestConfig {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val cachedJson = prefs.getString(KEY_CACHED_JSON, null)
        if (!cachedJson.isNullOrBlank()) {
            val parsed = parseJsonPayload(cachedJson, "📦 離線快取題庫")
            if (parsed != null) {
                activeVocabList = parsed.first
                currentConfig = parsed.second
                rebuildDeck(context)
                return currentConfig
            }
        }
        activeVocabList = fallbackList
        currentConfig = QuestConfig(
            totalCount = fallbackList.size,
            sourceLabel = "🛡️ 內建保底題庫 (${fallbackList.size}題)"
        )
        rebuildDeck(context)
        return currentConfig
    }

    fun syncFromCloud(context: Context): Pair<Boolean, QuestConfig> {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return try {
            val url = URL("$REMOTE_CONFIG_URL?t=${System.currentTimeMillis()}")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                requestMethod = "GET"
                setRequestProperty("Cache-Control", "no-cache")
            }

            if (conn.responseCode == 200) {
                val rawJson = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val parsed = parseJsonPayload(rawJson, "☁️ 雲端同步題庫")
                if (parsed != null && parsed.first.isNotEmpty()) {
                    prefs.edit().putString(KEY_CACHED_JSON, rawJson).apply()
                    synchronized(this) {
                        activeVocabList = parsed.first
                        currentConfig = parsed.second
                        rebuildDeck(context)
                    }
                    return Pair(true, currentConfig)
                }
            }
            Pair(false, currentConfig)
        } catch (_: Exception) {
            Pair(false, currentConfig)
        }
    }

    private fun parseJsonPayload(rawJson: String, prefixLabel: String): Pair<List<VocabItem>, QuestConfig>? {
        return try {
            val root = JSONObject(rawJson)
            val minutesPerQ = root.optInt("minutesPerQuestion", 2).coerceIn(1, 30)
            val maxQ = root.optInt("maxQuestions", 20).coerceIn(1, 100)
            val bufferMin = root.optInt("bufferMinutes", 3).coerceIn(0, 30)
            val speechRate = root.optDouble("speechRate", 0.88).toFloat().coerceIn(0.5f, 1.5f)

            val qArray = root.getJSONArray("questions")
            val parsedList = mutableListOf<VocabItem>()

            for (i in 0 until qArray.length()) {
                val obj = qArray.getJSONObject(i)
                val category = obj.optString("category", "單字").trim().ifEmpty { "單字" }
                val meaning = obj.optString("meaning", "").trim()
                val word = obj.optString("word", "").trim()
                val rawMode = obj.optString("mode", "normal").trim().lowercase()
                val speechPrompt = obj.optString("speechPrompt", word).trim().ifEmpty { word }
                val fullSentence = obj.optString("fullSentence", word).trim().ifEmpty { word }

                if (meaning.isEmpty() || word.isEmpty()) continue

                val normalizedMode = when (rawMode) {
                    "cloze", "listening", "phonics" -> rawMode
                    else -> "normal"
                }

                val distList = mutableListOf<String>()
                val distArray = obj.optJSONArray("distractors")
                if (distArray != null) {
                    for (j in 0 until distArray.length()) {
                        val d = distArray.optString(j, "").trim()
                        if (d.isNotEmpty() && !d.equals(word, ignoreCase = true)) {
                            distList.add(d)
                        }
                    }
                }
                parsedList.add(
                    VocabItem(
                        category = category,
                        meaning = meaning,
                        word = word,
                        distractors = distList,
                        mode = normalizedMode,
                        speechPrompt = speechPrompt,
                        fullSentence = fullSentence
                    )
                )
            }

            if (parsedList.isEmpty()) return null

            val cfg = QuestConfig(
                minutesPerQuestion = minutesPerQ,
                maxQuestions = maxQ,
                bufferMinutes = bufferMin,
                speechRate = speechRate,
                totalCount = parsedList.size,
                sourceLabel = "$prefixLabel (${parsedList.size}題)"
            )
            Pair(parsedList, cfg)
        } catch (_: Exception) {
            null
        }
    }

    @Synchronized
    fun recordWrongWord(context: Context, item: VocabItem) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val currentSet = prefs.getStringSet(KEY_WRONG_WORDS, emptySet())?.toMutableSet() ?: mutableSetOf()
        currentSet.add(item.word.lowercase())
        prefs.edit().putStringSet(KEY_WRONG_WORDS, currentSet).apply()

        if (shuffledDeck.none { it.word.equals(item.word, ignoreCase = true) }) {
            val insertPos = minOf(2, shuffledDeck.size)
            shuffledDeck.add(insertPos, item)
        }
    }

    @Synchronized
    fun recordCorrectWord(context: Context, word: String) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val currentSet = prefs.getStringSet(KEY_WRONG_WORDS, emptySet())?.toMutableSet() ?: mutableSetOf()
        if (currentSet.remove(word.lowercase())) {
            prefs.edit().putStringSet(KEY_WRONG_WORDS, currentSet).apply()
        }
    }

    @Synchronized
    fun clearWrongWords(context: Context) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(KEY_WRONG_WORDS).apply()
    }

    @Synchronized
    fun getWrongWordCount(context: Context): Int {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_WRONG_WORDS, emptySet())?.size ?: 0
    }

    @Synchronized
    private fun rebuildDeck(context: Context) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val wrongSet = prefs.getStringSet(KEY_WRONG_WORDS, emptySet()) ?: emptySet()

        val allShuffled = activeVocabList.shuffled()
        val wrongFirst = allShuffled.filter { wrongSet.contains(it.word.lowercase()) }
        val remaining = allShuffled.filterNot { wrongSet.contains(it.word.lowercase()) }

        shuffledDeck = (wrongFirst + remaining).toMutableList()
    }

    @Synchronized
    fun nextRandomQuestion(context: Context): QuizQuestion {
        if (shuffledDeck.isEmpty()) {
            rebuildDeck(context)
        }
        val item = shuffledDeck.removeAt(0)

        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val wrongSet = prefs.getStringSet(KEY_WRONG_WORDS, emptySet()) ?: emptySet()
        val isRevenge = wrongSet.contains(item.word.lowercase())

        val pool = item.distractors.toMutableList()
        if (pool.size < 2) {
            val extra = activeVocabList
                .filter { it.mode == item.mode }
                .map { it.word }
                .filter { !it.equals(item.word, ignoreCase = true) && !pool.contains(it) }
                .shuffled()
                .take(2 - pool.size)
            pool.addAll(extra)
        }
        val selectedDistractors = pool.shuffled().take(2)
        val mixedOptions = (listOf(item.word) + selectedDistractors).shuffled()
        val correctIndex = mixedOptions.indexOf(item.word)

        return QuizQuestion(
            category = item.category,
            meaning = item.meaning,
            correctWord = item.word,
            options = mixedOptions,
            correctIndex = correctIndex,
            mode = item.mode,
            speechPrompt = item.speechPrompt.ifEmpty { item.word },
            fullSentence = item.fullSentence.ifEmpty { item.word },
            isRevenge = isRevenge
        )
    }

    @Synchronized
    fun findVocabItemByWord(word: String): VocabItem? {
        return activeVocabList.firstOrNull { it.word.equals(word, ignoreCase = true) }
    }
}
