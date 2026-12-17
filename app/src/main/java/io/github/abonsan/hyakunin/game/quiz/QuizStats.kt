package io.github.abonsan.hyakunin.game.quiz

/** 「札を覚える」の1回の答え（成績の記録に使う）。 */
data class QuizAnswerRecord(
    /** 読まれた歌（正解の札）の歌番号。 */
    val poemNo: Int,
    /** 取った札の歌番号。 */
    val chosenNo: Int,
    val correct: Boolean,
    /** 答えた時点で読んでいた仮名の数（読みの仮名で、上の句から通して数える）。 */
    val revealedAtAnswer: Int,
    /** 100首すべてから見た決まり字の仮名の数。 */
    val kimarijiLength: Int,
    /** 下の句まで読む設定で答えたか（そのときの速さは、苦手の判定に使わない）。 */
    val readsShimo: Boolean,
)

/** 札ごとの最近の答えを、苦手の判定に何回分使うか。 */
const val RECENT_ANSWERS = 5

/** 最近の正答率がこれより低い札は苦手とみなす。 */
const val WEAK_RECENT_ACCURACY = 0.8f

/** 正解しても、決まり字から平均これだけ（仮名の数）以上遅れて答えた札は苦手とみなす。 */
const val WEAK_AVERAGE_DELAY = 3f

/** 遅れで苦手とみなすのに要る、上の句だけを読んだ正解の数。 */
const val MIN_DELAY_SAMPLES = 2

/** 苦手の度合いで、遅れを数える上限（仮名の数）。 */
private const val MAX_DELAY_SCORE = 10f

/** 日ごとの成績を残す日数。 */
const val MAX_DAYS = 90

/** 終えた練習を残す回数。 */
const val MAX_PRACTICES = 50

/** 札ごとの成績。 */
data class PoemStats(
    val attempts: Int = 0,
    val correct: Int = 0,
    /** 最近の答え（古い順、最大 [RECENT_ANSWERS] 回）。true が正解。 */
    val recent: List<Boolean> = emptyList(),
    /** 上の句だけを読んで正解したときの、決まり字からの遅れ（仮名の数。決まり字より早ければ 0）の合計。 */
    val delaySum: Int = 0,
    /** [delaySum] に数えた正解の数。 */
    val delayCount: Int = 0,
) {
    /** 正答率（0〜1）。まだ答えていなければ null。 */
    val accuracy: Float? get() = if (attempts > 0) correct.toFloat() / attempts else null

    /** 最近の正答率（0〜1）。まだ答えていなければ null。 */
    val recentAccuracy: Float? get() = if (recent.isNotEmpty()) recent.count { it }.toFloat() / recent.size else null

    /** 正解したときの、決まり字からの平均の遅れ（仮名の数）。まだ数えていなければ null。 */
    val averageDelay: Float? get() = if (delayCount > 0) delaySum.toFloat() / delayCount else null

    /**
     * 苦手か。最近の正答率が [WEAK_RECENT_ACCURACY] より低いか、上の句だけを読んで [MIN_DELAY_SAMPLES] 回以上正解し、
     * 決まり字から平均 [WEAK_AVERAGE_DELAY] 字以上遅れて答えていれば苦手。
     */
    val isWeak: Boolean
        get() {
            val slow = delayCount >= MIN_DELAY_SAMPLES && (averageDelay ?: 0f) >= WEAK_AVERAGE_DELAY
            return (recentAccuracy ?: 1f) < WEAK_RECENT_ACCURACY || slow
        }

    /** 苦手の度合い（大きいほど苦手）。最近間違えた割合に、遅れ（10字で 1）を足す。苦手な札を並べる順に使う。 */
    val weakness: Float
        get() = (1f - (recentAccuracy ?: 1f)) + (averageDelay ?: 0f).coerceAtMost(MAX_DELAY_SCORE) / MAX_DELAY_SCORE

    /** [record]（この札の答え）を足した成績。 */
    fun with(record: QuizAnswerRecord): PoemStats {
        val delay = if (record.correct && !record.readsShimo) {
            (record.revealedAtAnswer - record.kimarijiLength).coerceAtLeast(0)
        } else {
            null
        }
        return PoemStats(
            attempts = attempts + 1,
            correct = correct + if (record.correct) 1 else 0,
            recent = (recent + record.correct).takeLast(RECENT_ANSWERS),
            delaySum = delaySum + (delay ?: 0),
            delayCount = delayCount + if (delay != null) 1 else 0,
        )
    }
}

/** 1日の成績。[epochDay] は端末の時刻での日付（`LocalDate.toEpochDay()`）。 */
data class DayStats(val epochDay: Long, val answers: Int, val correct: Int)

/** 終えた練習1回の成績。[finishedAt] は終えた時刻（エポックからの ms）。 */
data class PracticeRecord(val finishedAt: Long, val questions: Int, val correct: Int)

/** 取り違え。読まれた歌 [answerNo] の札ではなく、[chosenNo] の札を [count] 回取った。 */
data class Confusion(val answerNo: Int, val chosenNo: Int, val count: Int)

/** 「札を覚える」の成績の記録。答えるたびに [withAnswer]、練習を終えるたびに [withPractice] で足す。 */
data class QuizStats(
    /** 歌番号ごとの成績（答えたことのある札だけ）。 */
    val poems: Map<Int, PoemStats> = emptyMap(),
    /** （読まれた歌, 取った札）ごとの取り違えの回数。 */
    val confusions: Map<Pair<Int, Int>, Int> = emptyMap(),
    /** 日ごとの成績（古い順、最大 [MAX_DAYS] 日。答えた日だけ）。 */
    val days: List<DayStats> = emptyList(),
    /** 終えた練習（古い順、最大 [MAX_PRACTICES] 回）。 */
    val practices: List<PracticeRecord> = emptyList(),
) {
    /** 答えた回数の合計。 */
    val totalAnswers: Int get() = poems.values.sumOf { it.attempts }

    /** 正解した回数の合計。 */
    val totalCorrect: Int get() = poems.values.sumOf { it.correct }

    /** [record] を、日付 [epochDay] の答えとして足した記録。 */
    fun withAnswer(record: QuizAnswerRecord, epochDay: Long): QuizStats {
        val poem = (poems[record.poemNo] ?: PoemStats()).with(record)
        val key = record.poemNo to record.chosenNo
        val today = days.firstOrNull { it.epochDay == epochDay } ?: DayStats(epochDay, 0, 0)
        val day = today.copy(answers = today.answers + 1, correct = today.correct + if (record.correct) 1 else 0)
        return copy(
            poems = poems + (record.poemNo to poem),
            confusions = if (record.correct) confusions else confusions + (key to (confusions[key] ?: 0) + 1),
            days = (days.filter { it.epochDay != epochDay } + day).sortedBy { it.epochDay }.takeLast(MAX_DAYS),
        )
    }

    /** 終えた練習 [record] を足した記録。 */
    fun withPractice(record: PracticeRecord): QuizStats = copy(practices = (practices + record).takeLast(MAX_PRACTICES))

    /** 苦手な札の歌番号（苦手な順。同じなら歌番号順）。 */
    fun weakPoems(): List<Int> = poems.entries
        .filter { it.value.isWeak }
        .sortedWith(compareByDescending<Map.Entry<Int, PoemStats>> { it.value.weakness }.thenBy { it.key })
        .map { it.key }

    /** 取り違え（多い順。同じなら読まれた歌の歌番号順）。 */
    fun topConfusions(): List<Confusion> = confusions
        .map { (key, count) -> Confusion(key.first, key.second, count) }
        .sortedWith(compareByDescending<Confusion> { it.count }.thenBy { it.answerNo }.thenBy { it.chosenNo })

    /** 歌 [poemNo] が読まれたときの取り違え（多い順）。 */
    fun confusionsOf(poemNo: Int): List<Confusion> = topConfusions().filter { it.answerNo == poemNo }

    /** 日付 [today] までの [count] 日の成績（古い順。答えなかった日は 0 回）。 */
    fun recentDays(today: Long, count: Int): List<DayStats> {
        val byDay = days.associateBy { it.epochDay }
        return (today - count + 1..today).map { byDay[it] ?: DayStats(it, 0, 0) }
    }
}
