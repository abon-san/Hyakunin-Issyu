package io.github.abonsan.hyakunin.game.quiz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuizStatsTest {

    private fun record(
        no: Int,
        correct: Boolean,
        revealed: Int = 1,
        kimariji: Int = 1,
        chosen: Int = if (correct) no else no % 100 + 1,
        readsShimo: Boolean = false,
    ) = QuizAnswerRecord(no, chosen, correct, revealed, kimariji, readsShimo)

    private fun PoemStats.after(vararg records: QuizAnswerRecord) = records.fold(this) { stats, it -> stats.with(it) }

    @Test
    fun aPoemWithNoAnswersHasNoRates() {
        val stats = PoemStats()
        assertNull(stats.accuracy)
        assertNull(stats.recentAccuracy)
        assertNull(stats.averageDelay)
        assertFalse(stats.isWeak)
        assertEquals(0f, stats.weakness)
    }

    @Test
    fun onlyTheLastFiveAnswersDecideTheRecentAccuracy() {
        val wrongFirst = PoemStats().after(
            record(18, correct = false),
            record(18, correct = false),
            *Array(5) { record(18, correct = true) },
        )
        assertEquals(7, wrongFirst.attempts)
        assertEquals(5, wrongFirst.correct)
        assertEquals(5f / 7, wrongFirst.accuracy!!, 1e-6f)
        assertEquals(List(RECENT_ANSWERS) { true }, wrongFirst.recent)
        assertEquals(1f, wrongFirst.recentAccuracy!!, 1e-6f)
        // 昔の間違いは、5回続けて正解すれば苦手から外れる
        assertFalse(wrongFirst.isWeak)

        // 最近5回のうち2回間違えると苦手（正答率 60%）
        val recentMisses = wrongFirst.after(record(18, correct = false), record(18, correct = false))
        assertEquals(0.6f, recentMisses.recentAccuracy!!, 1e-6f)
        assertTrue(recentMisses.isWeak)
        // 1回だけなら 80% で苦手ではない
        assertFalse(wrongFirst.after(record(18, correct = false)).isWeak)
    }

    @Test
    fun theDelayIsCountedFromTheKimarijiOnlyForCorrectKamiOnlyAnswers() {
        val stats = PoemStats().after(
            // 決まり字（6字）より3字遅れた
            record(31, correct = true, revealed = 9, kimariji = 6),
            // 決まり字より早く取れば遅れは 0
            record(31, correct = true, revealed = 2, kimariji = 6),
            // 間違えた答えと、下の句まで読んだ答えは数えない
            record(31, correct = false, revealed = 20, kimariji = 6),
            record(31, correct = true, revealed = 30, kimariji = 6, readsShimo = true),
        )
        assertEquals(3, stats.delaySum)
        assertEquals(2, stats.delayCount)
        assertEquals(1.5f, stats.averageDelay!!, 1e-6f)
    }

    @Test
    fun aPoemAnsweredRightButSlowlyIsWeak() {
        val slowOnce = PoemStats().after(record(18, correct = true, revealed = 8))
        // 1回だけでは決めない
        assertFalse(slowOnce.isWeak)
        val slow = slowOnce.after(record(18, correct = true, revealed = 3))
        // 遅れは 7 字と 2 字で、平均 4.5 字
        assertEquals(4.5f, slow.averageDelay!!, 1e-6f)
        assertTrue(slow.isWeak)
        // 速く取れるようになれば外れる（平均 3 字未満）
        assertFalse(slow.after(record(18, correct = true), record(18, correct = true)).isWeak)
    }

    @Test
    fun weakPoemsAreSortedByHowWeakTheyAre() {
        var stats = QuizStats()
        fun answer(no: Int, correct: Boolean, revealed: Int = 1) {
            stats = stats.withAnswer(record(no, correct, revealed), epochDay = 100)
        }
        // 87: 全部間違い, 18: 半分間違い, 57: 正解だが遅い, 3: 半分間違い（18 と同じ度合い）, 100: 得意
        answer(87, false)
        answer(87, false)
        answer(18, false)
        answer(18, true)
        answer(3, true)
        answer(3, false)
        answer(57, true, revealed = 8)
        answer(57, true, revealed = 8)
        answer(100, true)
        assertEquals(listOf(87, 57, 3, 18), stats.weakPoems())
        assertEquals(9, stats.totalAnswers)
        assertEquals(5, stats.totalCorrect)
    }

    @Test
    fun confusionsAreCountedPerPairOfPoems() {
        var stats = QuizStats()
        for (chosen in listOf(17, 17, 21)) stats = stats.withAnswer(record(87, correct = false, chosen = chosen), 1)
        stats = stats.withAnswer(record(5, correct = false, chosen = 17), 1)
        stats = stats.withAnswer(record(17, correct = false, chosen = 87), 1)
        stats = stats.withAnswer(record(87, correct = true), 1)
        assertEquals(
            listOf(
                Confusion(87, 17, 2),
                Confusion(5, 17, 1),
                Confusion(17, 87, 1),
                Confusion(87, 21, 1),
            ),
            stats.topConfusions(),
        )
        assertEquals(listOf(Confusion(87, 17, 2), Confusion(87, 21, 1)), stats.confusionsOf(87))
        assertEquals(emptyList<Confusion>(), stats.confusionsOf(100))
    }

    @Test
    fun answersAreCountedByTheDayAndOldDaysAreDropped() {
        var stats = QuizStats()
        stats = stats.withAnswer(record(1, correct = true), 10)
        stats = stats.withAnswer(record(2, correct = false), 10)
        stats = stats.withAnswer(record(3, correct = true), 12)
        // 時刻が戻っても、その日の記録に足す
        stats = stats.withAnswer(record(4, correct = true), 10)
        assertEquals(listOf(DayStats(10, 3, 2), DayStats(12, 1, 1)), stats.days)
        // 答えなかった日は 0 回として並べる
        assertEquals(
            listOf(DayStats(9, 0, 0), DayStats(10, 3, 2), DayStats(11, 0, 0), DayStats(12, 1, 1), DayStats(13, 0, 0)),
            stats.recentDays(today = 13, count = 5),
        )

        for (day in 100L until 100L + MAX_DAYS) stats = stats.withAnswer(record(5, correct = true), day)
        assertEquals(MAX_DAYS, stats.days.size)
        assertEquals(100L, stats.days.first().epochDay)
    }

    @Test
    fun onlyTheLatestPracticesAreKept() {
        var stats = QuizStats()
        repeat(MAX_PRACTICES + 3) { stats = stats.withPractice(PracticeRecord(it.toLong(), 10, it % 11)) }
        assertEquals(MAX_PRACTICES, stats.practices.size)
        assertEquals(3L, stats.practices.first().finishedAt)
        assertEquals((MAX_PRACTICES + 2).toLong(), stats.practices.last().finishedAt)
    }
}
