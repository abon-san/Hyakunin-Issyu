package io.github.abonsan.hyakunin.ui.quiz

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.abonsan.hyakunin.game.quiz.DayStats
import io.github.abonsan.hyakunin.game.quiz.PoemStats
import io.github.abonsan.hyakunin.game.quiz.PracticeRecord
import io.github.abonsan.hyakunin.game.quiz.QuizAnswerRecord
import io.github.abonsan.hyakunin.game.quiz.QuizConfig
import io.github.abonsan.hyakunin.game.quiz.QuizFocus
import io.github.abonsan.hyakunin.game.quiz.QuizStats
import io.github.abonsan.hyakunin.game.quiz.RECENT_ANSWERS
import io.github.abonsan.hyakunin.ui.home.settingsPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

/**
 * 「札を覚える」の設定（出題範囲とどこまで読むか）と、間違えた札・成績の記録を SharedPreferences に保存・復元する
 * （対戦設定と同じファイル）。読めない値は既定値（記録なら空）にする。
 *
 * @param clock 今の時刻（エポックからの ms）。答えた日と、練習を終えた時刻に使う
 * @param zone 日付を決めるタイムゾーン
 */
class QuizStore(
    private val prefs: SharedPreferences,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {

    constructor(context: Context) : this(settingsPreferences(context))

    /** 読んだ成績の記録（答えるたびに読み直さない）。 */
    private var cachedStats: QuizStats? = null

    fun loadConfig(): QuizConfig {
        val default = QuizConfig()
        return QuizConfig(
            numberRange = enum(KEY_NUMBER_RANGE) ?: default.numberRange,
            kimarijiGroup = enum(KEY_KIMARIJI) ?: default.kimarijiGroup,
            // 以前の版の「間違えた札だけ」（オン・オフ）は、間違えた札で絞ることとして引き継ぐ
            focus = enum(KEY_FOCUS) ?: QuizFocus.MISSED.takeIf { legacyMissedOnly() } ?: default.focus,
            readRange = enum(KEY_READ_RANGE) ?: default.readRange,
        )
    }

    fun saveConfig(config: QuizConfig) {
        prefs.edit {
            putString(KEY_NUMBER_RANGE, config.numberRange.name)
            putString(KEY_KIMARIJI, config.kimarijiGroup.name)
            putString(KEY_FOCUS, config.focus.name)
            remove(KEY_LEGACY_MISSED_ONLY)
            putString(KEY_READ_RANGE, config.readRange.name)
        }
    }

    /** これまでに間違えた（その後まだ正解していない）札の歌番号。 */
    fun missed(): Set<Int> {
        val saved = runCatching { prefs.getString(KEY_MISSED, null) }.getOrNull() ?: return emptySet()
        return saved.split(',').mapNotNull { it.toIntOrNull()?.takeIf(::isPoemNo) }.toSet()
    }

    /** 成績の記録。 */
    fun stats(): QuizStats = cachedStats ?: decodeStats(runCatching { prefs.getString(KEY_STATS, null) }.getOrNull())
        .also { cachedStats = it }

    /** 今日の日付（`LocalDate.toEpochDay()`）。 */
    fun today(): Long = Instant.ofEpochMilli(clock()).atZone(zone()).toLocalDate().toEpochDay()

    /**
     * 答え [record] を記録する。成績に足し、間違えたら間違えた札に足して、正解したら間違えた札から外す。
     */
    fun recordAnswer(record: QuizAnswerRecord) {
        val missed = missed()
        val updatedMissed = if (record.correct) missed - record.poemNo else missed + record.poemNo
        val stats = stats().withAnswer(record, today())
        cachedStats = stats
        prefs.edit {
            putString(KEY_MISSED, updatedMissed.sorted().joinToString(","))
            putString(KEY_STATS, encodeStats(stats))
        }
    }

    /** [questions] 問中 [correct] 問正解した練習を終えた。 */
    fun recordPractice(questions: Int, correct: Int) {
        val stats = stats().withPractice(PracticeRecord(clock(), questions, correct))
        cachedStats = stats
        prefs.edit { putString(KEY_STATS, encodeStats(stats)) }
    }

    /** 成績と間違えた札の記録を消す。 */
    fun clearRecords() {
        cachedStats = QuizStats()
        prefs.edit {
            remove(KEY_STATS)
            remove(KEY_MISSED)
        }
    }

    private fun legacyMissedOnly(): Boolean =
        runCatching { prefs.getBoolean(KEY_LEGACY_MISSED_ONLY, false) }.getOrDefault(false)

    private inline fun <reified T : Enum<T>> enum(key: String): T? {
        val name = runCatching { prefs.getString(key, null) }.getOrNull()
        return enumValues<T>().firstOrNull { it.name == name }
    }

    private companion object {
        const val KEY_NUMBER_RANGE = "quiz.number_range"
        const val KEY_KIMARIJI = "quiz.kimariji"
        const val KEY_FOCUS = "quiz.focus"

        /** 以前の版の「間違えた札だけ」（オン・オフ）。[KEY_FOCUS] に引き継ぐ。 */
        const val KEY_LEGACY_MISSED_ONLY = "quiz.missed_only"
        const val KEY_READ_RANGE = "quiz.read_range"

        /** 間違えた札の歌番号（カンマ区切り）。 */
        const val KEY_MISSED = "quiz.missed"

        /** 成績の記録（JSON。[encodeStats]）。 */
        const val KEY_STATS = "quiz.stats"
    }
}

private fun isPoemNo(no: Int): Boolean = no in 1..100

/**
 * 成績の記録を JSON にする。
 * `{"poems": {"18": {"a": 回数, "c": 正解, "r": "最近の答え（1 が正解）", "ds": 遅れの合計, "dc": 遅れの回数}},
 * "confusions": [[読まれた歌, 取った札, 回数]], "days": [[日付, 回数, 正解]], "practices": [[時刻, 問題数, 正解]]}`
 */
internal fun encodeStats(stats: QuizStats): String {
    val poems = JSONObject()
    for ((no, poem) in stats.poems) {
        poems.put(
            no.toString(),
            JSONObject()
                .put("a", poem.attempts)
                .put("c", poem.correct)
                .put("r", poem.recent.joinToString("") { if (it) "1" else "0" })
                .put("ds", poem.delaySum)
                .put("dc", poem.delayCount),
        )
    }
    val confusions = JSONArray()
    for ((key, count) in stats.confusions) confusions.put(JSONArray().put(key.first).put(key.second).put(count))
    val days = JSONArray()
    for (day in stats.days) days.put(JSONArray().put(day.epochDay).put(day.answers).put(day.correct))
    val practices = JSONArray()
    for (practice in stats.practices) {
        practices.put(JSONArray().put(practice.finishedAt).put(practice.questions).put(practice.correct))
    }
    return JSONObject()
        .put("poems", poems)
        .put("confusions", confusions)
        .put("days", days)
        .put("practices", practices)
        .toString()
}

/** [encodeStats] の JSON を読む。読めない記録は空にし、読めない項目は飛ばす。 */
internal fun decodeStats(json: String?): QuizStats {
    if (json == null) return QuizStats()
    val root = runCatching { JSONObject(json) }.getOrNull() ?: return QuizStats()
    val poems = buildMap {
        val obj = root.optJSONObject("poems") ?: JSONObject()
        for (key in obj.keys()) {
            val no = key.toIntOrNull()?.takeIf(::isPoemNo) ?: continue
            val poem = obj.optJSONObject(key) ?: continue
            val attempts = poem.optInt("a", -1)
            val correct = poem.optInt("c", -1)
            if (attempts <= 0 || correct !in 0..attempts) continue
            put(
                no,
                PoemStats(
                    attempts = attempts,
                    correct = correct,
                    recent = poem.optString("r").filter { it == '0' || it == '1' }.map { it == '1' }.takeLast(RECENT_ANSWERS),
                    delaySum = poem.optInt("ds", 0).coerceAtLeast(0),
                    delayCount = poem.optInt("dc", 0).coerceAtLeast(0),
                ),
            )
        }
    }
    val confusions = buildMap {
        for (row in root.optJSONArray("confusions").rows()) {
            val answer = row.optInt(0)
            val chosen = row.optInt(1)
            val count = row.optInt(2)
            if (isPoemNo(answer) && isPoemNo(chosen) && answer != chosen && count > 0) put(answer to chosen, count)
        }
    }
    val days = root.optJSONArray("days").rows()
        .map { DayStats(it.optLong(0), it.optInt(1), it.optInt(2)) }
        .filter { it.answers > 0 && it.correct in 0..it.answers }
        .sortedBy { it.epochDay }
    val practices = root.optJSONArray("practices").rows()
        .map { PracticeRecord(it.optLong(0), it.optInt(1), it.optInt(2)) }
        .filter { it.questions > 0 && it.correct in 0..it.questions }
    return QuizStats(poems, confusions, days, practices)
}

/** 配列の中の配列（行）。配列でない要素は飛ばす。 */
private fun JSONArray?.rows(): List<JSONArray> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONArray(it) }
