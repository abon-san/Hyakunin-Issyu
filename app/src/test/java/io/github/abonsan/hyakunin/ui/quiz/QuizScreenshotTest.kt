package io.github.abonsan.hyakunin.ui.quiz

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.abonsan.hyakunin.data.Poems
import io.github.abonsan.hyakunin.game.VerseStyle
import io.github.abonsan.hyakunin.game.kimarijiLength
import io.github.abonsan.hyakunin.game.quiz.PracticeRecord
import io.github.abonsan.hyakunin.game.quiz.QuizAnswerRecord
import io.github.abonsan.hyakunin.game.quiz.QuizConfig
import io.github.abonsan.hyakunin.game.quiz.QuizFocus
import io.github.abonsan.hyakunin.game.quiz.QuizStats
import io.github.abonsan.hyakunin.game.quiz.QuizUiState
import io.github.abonsan.hyakunin.game.quiz.QuizViewModel
import io.github.abonsan.hyakunin.ui.captureScreenshot
import io.github.abonsan.hyakunin.ui.theme.HyakuninTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.random.Random

/**
 * 「札を覚える」の設定・出題・解答後・結果を撮る。画面の大きさと向きはサブクラスの @Config で決める。
 * 画像の名前は「[prefix]_場面」。
 */
abstract class QuizScreensScreenshotTest(private val prefix: String) {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private fun capture(scene: String) = composeRule.captureScreenshot("${prefix}_$scene")

    /** 31番「あさぼらけ ありあけの」を出す練習。 */
    private fun quiz() = QuizViewModel(listOf(Poems.byNo(31)), random = Random(3))

    private fun show(state: QuizUiState) {
        composeRule.setContent {
            HyakuninTheme {
                QuizScreen(
                    state = state,
                    verseStyle = VerseStyle.KANA,
                    onChoose = {},
                    onReplay = {},
                    onNext = {},
                    onRestart = {},
                    onRestartMissed = {},
                    onBack = {},
                    onExit = {},
                )
            }
        }
    }

    @Test
    fun setup() {
        composeRule.setContent {
            HyakuninTheme {
                QuizSetupScreen(
                    config = QuizConfig(),
                    missedCount = 3,
                    weakCount = 5,
                    poemCount = 100,
                    onConfigChange = {},
                    onStart = {},
                    onOpenStats = {},
                    onBack = {},
                )
            }
        }
        composeRule.onNodeWithText(quizCountText(100)).assertExists()
        capture("setup")
    }

    @Test
    fun setupWithoutPoems() {
        composeRule.setContent {
            HyakuninTheme {
                QuizSetupScreen(
                    config = QuizConfig(focus = QuizFocus.WEAK),
                    missedCount = 0,
                    weakCount = 0,
                    poemCount = 0,
                    onConfigChange = {},
                    onStart = {},
                    onOpenStats = {},
                    onBack = {},
                )
            }
        }
        composeRule.onNodeWithText(focusDescription(QuizFocus.WEAK, 0, 0)).assertExists()
        composeRule.onNodeWithText(QUIZ_START_LABEL).assertIsNotEnabled()
    }

    @Test
    fun asking() {
        val vm = quiz()
        // 「あさぼらけ　ありあけの」まで読んだ
        vm.reveal(10)
        show(vm.uiState.value)
        composeRule.onNodeWithContentDescription("あさぼらけありあけの").assertExists()
        composeRule.onNodeWithText(REPLAY_LABEL).assertExists()
        capture("asking")
    }

    @Test
    fun askingThroughTheShimo() {
        val vm = QuizViewModel(listOf(Poems.byNo(31)), readsShimo = true, random = Random(3))
        // 上の句を読み終え、下の句の「よしのの」まで読んだ
        vm.reveal(vm.uiState.value.question.kamiKanaCount + 4)
        show(vm.uiState.value)
        composeRule.onNodeWithContentDescription("あさぼらけありあけのつきとみるまでによしのの").assertExists()
        capture("asking_shimo")
    }

    @Test
    fun answeredWrong() {
        val vm = quiz()
        vm.reveal(7)
        vm.answer(64)
        show(vm.uiState.value)
        composeRule.onNodeWithText(WRONG_VERDICT).assertExists()
        composeRule.onNodeWithText(CHOSEN_CARD_LABEL).assertExists()
        composeRule.onNodeWithText(ANSWER_CARD_LABEL).assertExists()
        composeRule.onNodeWithText(kimarijiNote("あさぼらけあ")).assertExists()
        capture("answered_wrong")
    }

    @Test
    fun result() {
        val vm = QuizViewModel(listOf(31, 64, 18, 87).map(Poems::byNo), random = Random(3))
        repeat(4) {
            val state = vm.uiState.value
            val no = state.question.poem.no
            vm.answer(if (no == 31 || no == 87) state.question.choices.first { it.no != no }.no else no)
            vm.next()
        }
        show(vm.uiState.value)
        composeRule.onNodeWithText(scoreText(2, 4)).assertExists()
        composeRule.onNodeWithText(RETRY_MISSED_LABEL).assertExists()
        capture("result")
    }

    private fun showStats(stats: QuizStats) {
        composeRule.setContent {
            HyakuninTheme {
                QuizStatsScreen(
                    stats = stats,
                    today = STATS_TODAY,
                    onPracticeWeak = {},
                    onClearRecords = {},
                    onBack = {},
                    zone = ZoneOffset.UTC,
                )
            }
        }
    }

    @Test
    fun statsWeak() {
        showStats(sampleStats())
        composeRule.onNodeWithText(practiceWeakLabel(sampleStats().weakPoems().size)).assertExists()
        capture("stats_weak")
    }

    @Test
    fun statsAccuracy() {
        showStats(sampleStats())
        composeRule.onNodeWithText(StatsTab.ACCURACY.label).performClick()
        composeRule.onNodeWithContentDescription("17番 正答率 0%").performClick()
        capture("stats_accuracy")
    }

    @Test
    fun statsConfusion() {
        showStats(sampleStats())
        composeRule.onNodeWithText(StatsTab.CONFUSION.label).performClick()
        capture("stats_confusion")
    }

    @Test
    fun statsHistory() {
        showStats(sampleStats())
        composeRule.onNodeWithText(StatsTab.HISTORY.label).performClick()
        capture("stats_history")
    }

    @Test
    fun statsEmpty() {
        showStats(QuizStats())
        composeRule.onNodeWithText(NO_RECORDS_TEXT).assertExists()
        composeRule.onNodeWithText(practiceWeakLabel(0)).assertIsNotEnabled()
        capture("stats_empty")
    }
}

/** 成績の画面を撮る「今日」（2026年12月17日）。 */
private val STATS_TODAY = LocalDate.of(2026, 12, 17).toEpochDay()

/** 2週間ほど練習した成績。87・17・5番などを苦手にし、取り違えも入れる。 */
private fun sampleStats(): QuizStats {
    val random = Random(11)
    var stats = QuizStats()
    // 取り違えやすい組み合わせ（読まれた歌 → 取った札）
    val confusions = mapOf(87 to 17, 17 to 87, 5 to 6, 22 to 23, 40 to 41, 70 to 72)
    for (day in 0 until 14) {
        if (day % 5 == 3) continue
        val epochDay = STATS_TODAY - 13 + day
        repeat(8 + random.nextInt(12)) {
            val no = 1 + random.nextInt(80)
            val poem = Poems.byNo(no)
            val kimariji = kimarijiLength(poem, Poems.all)
            val weak = no in confusions
            val correct = random.nextFloat() > if (weak) 0.55f else 0.08f
            val slow = no == 57 || no == 33
            val record = QuizAnswerRecord(
                poemNo = no,
                chosenNo = if (correct) no else confusions[no] ?: (no % 100 + 1),
                correct = correct,
                revealedAtAnswer = kimariji + if (slow) 4 + random.nextInt(3) else random.nextInt(2),
                kimarijiLength = kimariji,
                readsShimo = false,
            )
            stats = stats.withAnswer(record, epochDay)
        }
        val finishedAt = (epochDay * 24 + 20) * 3_600_000L + day * 60_000L
        stats = stats.withPractice(PracticeRecord(finishedAt, 10, 6 + random.nextInt(5)))
    }
    return stats
}


/** 一般的な大きさのスマホの縦画面。 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class QuizScreenshotTest : QuizScreensScreenshotTest(prefix = "quiz")

/** 小さめのスマホの縦画面。 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
class SmallQuizScreenshotTest : QuizScreensScreenshotTest(prefix = "small_quiz")

/** 一般的な大きさのスマホの横画面。 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w891dp-h411dp-land-xxhdpi")
class LandscapeQuizScreenshotTest : QuizScreensScreenshotTest(prefix = "land_quiz")

/** 小さめのスマホの横画面。 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w640dp-h360dp-land-xhdpi")
class SmallLandscapeQuizScreenshotTest : QuizScreensScreenshotTest(prefix = "land_small_quiz")
