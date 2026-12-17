package io.github.abonsan.hyakunin.ui.quiz

import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.abonsan.hyakunin.game.quiz.KimarijiGroup
import io.github.abonsan.hyakunin.game.quiz.PoemNumberRange
import io.github.abonsan.hyakunin.game.quiz.DayStats
import io.github.abonsan.hyakunin.game.quiz.PracticeRecord
import io.github.abonsan.hyakunin.game.quiz.QuizAnswerRecord
import io.github.abonsan.hyakunin.game.quiz.QuizConfig
import io.github.abonsan.hyakunin.game.quiz.QuizFocus
import io.github.abonsan.hyakunin.game.quiz.QuizReadRange
import io.github.abonsan.hyakunin.game.quiz.QuizStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class QuizStoreTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefs = context.getSharedPreferences("game_config", Context.MODE_PRIVATE)

    @Test
    fun defaultsWhenNothingIsSaved() {
        val store = QuizStore(context)
        assertEquals(QuizConfig(), store.loadConfig())
        assertEquals(emptySet<Int>(), store.missed())
        assertEquals(QuizStats(), store.stats())
    }

    @Test
    fun theRangeIsSaved() {
        for (focus in QuizFocus.entries) {
            val config = QuizConfig(PoemNumberRange.FROM_61, KimarijiGroup.THREE, focus, QuizReadRange.THROUGH_SHIMO)
            QuizStore(prefs).saveConfig(config)
            assertEquals(config, QuizStore(prefs).loadConfig())
        }
    }

    @Test
    fun theOldMissedOnlySwitchBecomesTheMissedFocus() {
        prefs.edit { putBoolean("quiz.missed_only", true) }
        val store = QuizStore(prefs)
        assertEquals(QuizConfig(focus = QuizFocus.MISSED), store.loadConfig())
        // 保存し直すと古い設定は消え、選んだものが残る
        store.saveConfig(QuizConfig(focus = QuizFocus.WEAK))
        assertFalse(prefs.contains("quiz.missed_only"))
        assertEquals(QuizFocus.WEAK, QuizStore(prefs).loadConfig().focus)

        prefs.edit {
            clear()
            putBoolean("quiz.missed_only", false)
        }
        assertEquals(QuizConfig(), QuizStore(prefs).loadConfig())
    }

    @Test
    fun aWrongAnswerIsRememberedUntilItIsAnsweredRight() {
        val store = QuizStore(prefs)
        store.recordAnswer(answer(18, correct = false))
        store.recordAnswer(answer(87, correct = false))
        store.recordAnswer(answer(3, correct = true))
        assertEquals(setOf(18, 87), QuizStore(prefs).missed())
        // 同じ札をまた間違えても1つ
        store.recordAnswer(answer(18, correct = false))
        assertEquals(setOf(18, 87), QuizStore(prefs).missed())
        store.recordAnswer(answer(18, correct = true))
        assertEquals(setOf(87), QuizStore(prefs).missed())
        assertEquals("87", prefs.getString("quiz.missed", null))
    }

    @Test
    fun unreadableValuesFallBackToTheDefaults() {
        prefs.edit {
            putString("quiz.number_range", "NOPE")
            putInt("quiz.kimariji", 3)
            putString("quiz.missed_only", "yes")
            putString("quiz.focus", "SOME")
            putString("quiz.read_range", "ALL")
            putString("quiz.missed", "18,x,,0,101,87")
        }
        val store = QuizStore(prefs)
        assertEquals(QuizConfig(), store.loadConfig())
        // 読める歌番号だけを使う
        assertEquals(setOf(18, 87), store.missed())
    }

    @Test
    fun theStatsAreSavedAndCountedByTheDay() {
        val zone = ZoneId.of("Asia/Tokyo")
        var now = ZonedDateTime.of(2026, 12, 16, 23, 50, 0, 0, zone).toInstant().toEpochMilli()
        val store = QuizStore(prefs, clock = { now }, zone = { zone })
        val day1 = LocalDate.of(2026, 12, 16).toEpochDay()
        assertEquals(day1, store.today())

        store.recordAnswer(answer(18, correct = true, revealed = 4))
        store.recordAnswer(answer(87, chosen = 17, correct = false))
        store.recordPractice(questions = 2, correct = 1)
        // 日付が変わった後の答えは、次の日に数える
        now += 20 * 60 * 1000L
        assertEquals(day1 + 1, store.today())
        store.recordAnswer(answer(87, chosen = 17, correct = false))

        val stats = QuizStore(prefs).stats()
        assertEquals(store.stats(), stats)
        assertEquals(3, stats.totalAnswers)
        assertEquals(1, stats.totalCorrect)
        assertEquals(listOf(DayStats(day1, 2, 1), DayStats(day1 + 1, 1, 0)), stats.days)
        assertEquals(mapOf((87 to 17) to 2), stats.confusions)
        assertEquals(3, stats.poems.getValue(18).delaySum)
        assertEquals(listOf(false, false), stats.poems.getValue(87).recent)
        assertEquals(listOf(PracticeRecord(now - 20 * 60 * 1000L, 2, 1)), stats.practices)
        assertEquals(listOf(87), stats.weakPoems())
    }

    @Test
    fun clearingTheRecordsForgetsTheStatsAndTheMissedPoems() {
        val store = QuizStore(prefs)
        store.saveConfig(QuizConfig(focus = QuizFocus.WEAK))
        store.recordAnswer(answer(87, correct = false))
        store.recordPractice(questions = 1, correct = 0)
        store.clearRecords()
        assertEquals(QuizStats(), store.stats())
        assertEquals(emptySet<Int>(), store.missed())
        assertEquals(QuizStats(), QuizStore(prefs).stats())
        assertEquals(emptySet<Int>(), QuizStore(prefs).missed())
        // 設定は残す
        assertEquals(QuizConfig(focus = QuizFocus.WEAK), QuizStore(prefs).loadConfig())
    }

    @Test
    fun theStatsSurviveAnEncodeAndDecode() {
        var stats = QuizStats()
        stats = stats.withAnswer(answer(18, correct = true, revealed = 5), 20_000)
        stats = stats.withAnswer(answer(18, chosen = 81, correct = false), 20_000)
        stats = stats.withAnswer(answer(100, correct = true, revealed = 1), 20_003)
        stats = stats.withPractice(PracticeRecord(1_765_000_000_000, 10, 7))
        assertEquals(stats, decodeStats(encodeStats(stats)))
    }

    @Test
    fun unreadableStatsFallBackToNothingOrSkipTheBadEntries() {
        assertEquals(QuizStats(), decodeStats(null))
        assertEquals(QuizStats(), decodeStats("not json"))
        assertEquals(QuizStats(), decodeStats("[]"))
        val stats = decodeStats(
            """
            {"poems": {"18": {"a": 3, "c": 2, "r": "1x01", "ds": 4, "dc": 2},
                       "0": {"a": 1, "c": 1}, "abc": {"a": 1, "c": 1},
                       "87": {"a": 1, "c": 2}, "57": {"a": 0, "c": 0}, "3": "x"},
             "confusions": [[18, 81, 2], [18, 18, 1], [18, 101, 1], [5, 6, 0], "x"],
             "days": [[20001, 3, 1], [20000, 2, 2], [20002, 1, 5], [20003, 0, 0]],
             "practices": [[100, 10, 7], [200, 0, 0], [300, 2, 3]]}
            """.trimIndent(),
        )
        assertEquals(setOf(18), stats.poems.keys)
        val poem = stats.poems.getValue(18)
        assertEquals(listOf(true, false, true), poem.recent)
        assertEquals(4, poem.delaySum)
        assertEquals(mapOf((18 to 81) to 2), stats.confusions)
        assertEquals(listOf(DayStats(20000, 2, 2), DayStats(20001, 3, 1)), stats.days)
        assertEquals(listOf(PracticeRecord(100, 10, 7)), stats.practices)
        // 保存した記録が読めなければ、記録は空として扱う
        prefs.edit { putString("quiz.stats", "{broken") }
        assertEquals(QuizStats(), QuizStore(prefs).stats())
        assertTrue(QuizStore(prefs).stats().weakPoems().isEmpty())
    }

    private fun answer(no: Int, chosen: Int = no, correct: Boolean, revealed: Int = 1) = QuizAnswerRecord(
        poemNo = no,
        chosenNo = if (correct) no else chosen.takeIf { it != no } ?: (no % 100 + 1),
        correct = correct,
        revealedAtAnswer = revealed,
        kimarijiLength = 1,
        readsShimo = false,
    )
}
