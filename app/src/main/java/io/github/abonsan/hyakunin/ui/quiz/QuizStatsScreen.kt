package io.github.abonsan.hyakunin.ui.quiz

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.abonsan.hyakunin.data.Poem
import io.github.abonsan.hyakunin.data.Poems
import io.github.abonsan.hyakunin.game.quiz.Confusion
import io.github.abonsan.hyakunin.game.quiz.DayStats
import io.github.abonsan.hyakunin.game.quiz.MIN_DELAY_SAMPLES
import io.github.abonsan.hyakunin.game.quiz.PoemStats
import io.github.abonsan.hyakunin.game.quiz.QuizStats
import io.github.abonsan.hyakunin.game.quiz.RECENT_ANSWERS
import io.github.abonsan.hyakunin.game.quiz.WEAK_AVERAGE_DELAY
import io.github.abonsan.hyakunin.game.quiz.WEAK_RECENT_ACCURACY
import io.github.abonsan.hyakunin.ui.card.Torifuda
import io.github.abonsan.hyakunin.ui.components.ChoiceRow
import io.github.abonsan.hyakunin.ui.components.PanelDivider
import io.github.abonsan.hyakunin.ui.components.PrimaryButton
import io.github.abonsan.hyakunin.ui.components.ScreenHeader
import io.github.abonsan.hyakunin.ui.components.SecondaryButton
import io.github.abonsan.hyakunin.ui.components.SectionLabel
import io.github.abonsan.hyakunin.ui.components.WafuDialog
import io.github.abonsan.hyakunin.ui.components.fadingBottomEdge
import io.github.abonsan.hyakunin.ui.components.isWideLayout
import io.github.abonsan.hyakunin.ui.theme.Gofun
import io.github.abonsan.hyakunin.ui.theme.KimarijiGreen
import io.github.abonsan.hyakunin.ui.theme.Kincha
import io.github.abonsan.hyakunin.ui.theme.Shu
import io.github.abonsan.hyakunin.ui.theme.Sumi
import io.github.abonsan.hyakunin.ui.theme.UsuzumiText
import io.github.abonsan.hyakunin.ui.theme.Washi
import io.github.abonsan.hyakunin.ui.theme.WashiDeep
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

/** 成績の画面の見出し。 */
internal const val STATS_TITLE = "成績"

/** 苦手な札だけを出題するボタンの文字（例:「苦手な札を練習（5首）」）。 */
internal fun practiceWeakLabel(count: Int) = if (count > 0) "苦手な札を練習（${count}首）" else "苦手な札を練習"

/** 苦手な札の決め方の説明。 */
internal val WEAK_CRITERIA =
    "最近${RECENT_ANSWERS}回の正答率が${percentText(WEAK_RECENT_ACCURACY)}未満の札と、上の句だけを読んで" +
        "${MIN_DELAY_SAMPLES}回以上正解し、決まり字から平均${WEAK_AVERAGE_DELAY.roundToInt()}字以上遅れて答えた札です（苦手な順）。"

/** 記録がまだないときの文。 */
internal const val NO_RECORDS_TEXT = "まだ記録がありません。練習すると、ここに成績が出ます。"

/** 成績の画面の欄。 */
internal enum class StatsTab(val label: String) {
    WEAK("苦手な札"),
    ACCURACY("正答率"),
    CONFUSION("取り違え"),
    HISTORY("履歴"),
}

/** 割合 [rate]（0〜1）の表示（例:「80%」）。 */
private fun percentText(rate: Float): String = "${(rate * 100).roundToInt()}%"

/** 日付 [epochDay] の表示（例:「12/17」）。 */
internal fun dayText(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).let { "${it.monthValue}/${it.dayOfMonth}" }

/** 時刻 [millis] の表示（例:「12/17 21:05」）。 */
internal fun timeText(millis: Long, zone: ZoneId): String =
    Instant.ofEpochMilli(millis).atZone(zone).let {
        String.format(Locale.ROOT, "%d/%d %d:%02d", it.monthValue, it.dayOfMonth, it.hour, it.minute)
    }

/**
 * 札の成績の1行（例:「正答率 80%（5回）・最近 4/5・遅れ 平均1.5字」）。遅れは、上の句だけを読んで正解したことがあれば出す。
 */
internal fun poemStatsText(stats: PoemStats): String = buildString {
    stats.accuracy?.let { append("正答率 ${percentText(it)}（${stats.attempts}回）") }
    if (stats.recent.isNotEmpty()) append("・最近 ${stats.recent.count { it }}/${stats.recent.size}")
    stats.averageDelay?.let { append(String.format(Locale.ROOT, "・遅れ 平均%.1f字", it)) }
}

/** 正答率 [accuracy] の色（90%以上は緑、70%以上は金茶、それより下は朱。まだ答えていなければ淡い和紙）。 */
private fun accuracyColor(accuracy: Float?): Color = when {
    accuracy == null -> WashiDeep
    accuracy >= 0.9f -> KimarijiGreen
    accuracy >= 0.7f -> Kincha
    else -> Shu
}

/** [accuracyColor] の上に書く文字の色。 */
private fun accuracyTextColor(accuracy: Float?): Color = when {
    accuracy == null -> UsuzumiText
    accuracy >= 0.9f || accuracy < 0.7f -> Gofun
    else -> Sumi
}

/** 正答率の色の凡例。 */
private val AccuracyLegend = listOf(0.95f to "90%以上", 0.8f to "70〜89%", 0.5f to "70%未満", null to "まだ")

/** 内容の幅の上限。 */
private val StatsMaxWidth = 640.dp

/** 横長の画面での内容の幅の上限（正答率の一覧と選んだ札の成績を横に並べる）。 */
private val StatsWideMaxWidth = 880.dp

/**
 * 「札を覚える」の成績の画面。欄を切り替えて、苦手な札（と、それだけを出す練習）・札ごとの正答率・取り違えた札・
 * 練習の履歴を出す。「記録を消す」は確かめてから [onClearRecords] を呼ぶ。
 *
 * @param today 今日の日付（`LocalDate.toEpochDay()`）
 * @param onPracticeWeak 苦手な札だけを出題して練習を始める
 * @param zone 練習を終えた時刻を出すタイムゾーン
 */
@Composable
fun QuizStatsScreen(
    stats: QuizStats,
    today: Long,
    onPracticeWeak: () -> Unit,
    onClearRecords: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    var tab by rememberSaveable { mutableStateOf(StatsTab.WEAK) }
    var confirmingClear by rememberSaveable { mutableStateOf(false) }
    val weak = stats.weakPoems()
    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(Washi)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
    ) {
        // 横長の画面では、正答率の一覧の横に選んだ札の成績を並べる
        val wide = isWideLayout(maxWidth, maxHeight)
        val contentMaxWidth = if (wide) StatsWideMaxWidth else StatsMaxWidth
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            ScreenHeader(title = STATS_TITLE, caption = QUIZ_TITLE, onBack = onBack)
            ChoiceRow(
                options = StatsTab.entries,
                selected = tab,
                label = { it.label },
                onSelect = { tab = it },
                modifier = Modifier
                    .widthIn(max = contentMaxWidth)
                    .padding(horizontal = 20.dp),
            )
            key(tab) {
                val scroll = rememberScrollState()
                Column(
                    Modifier
                        .weight(1f)
                        .widthIn(max = contentMaxWidth)
                        .fillMaxWidth()
                        .fadingBottomEdge(scroll, Washi)
                        .verticalScroll(scroll)
                        .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 16.dp),
                ) {
                    when (tab) {
                        StatsTab.WEAK -> WeakTab(stats, weak)
                        StatsTab.ACCURACY -> AccuracyTab(stats, wide)
                        StatsTab.CONFUSION -> ConfusionTab(stats)
                        StatsTab.HISTORY -> HistoryTab(stats, today, zone, onClear = { confirmingClear = true })
                    }
                }
            }
            if (tab == StatsTab.WEAK) {
                PrimaryButton(
                    text = practiceWeakLabel(weak.size),
                    onClick = onPracticeWeak,
                    modifier = Modifier
                        .widthIn(max = contentMaxWidth)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    enabled = weak.isNotEmpty(),
                )
            }
        }
    }
    if (confirmingClear) {
        val keep = { confirmingClear = false }
        WafuDialog(
            title = "成績の記録を消しますか？",
            message = "答えた記録・苦手な札・間違えた札の記録がすべて消えます。元には戻せません。",
            confirmLabel = "消す",
            onConfirm = {
                confirmingClear = false
                onClearRecords()
            },
            dismissLabel = "やめる",
            onDismiss = keep,
            onDismissRequest = keep,
        )
    }
}

/** 苦手な札（苦手な順）と、その決め方。 */
@Composable
private fun ColumnScope.WeakTab(stats: QuizStats, weak: List<Int>) {
    Note(WEAK_CRITERIA)
    Spacer(Modifier.height(10.dp))
    when {
        stats.totalAnswers == 0 -> EmptyNote(NO_RECORDS_TEXT)
        weak.isEmpty() -> EmptyNote("今は苦手な札はありません。")
        else -> weak.forEachIndexed { index, no ->
            if (index > 0) PanelDivider()
            PoemStatsRow(Poems.byNo(no), stats.poems.getValue(no), stats.confusionsOf(no))
        }
    }
}

/** 全体の成績と、札ごとの正答率の一覧（触れた札の成績を下に出す）。 */
@Composable
private fun ColumnScope.AccuracyTab(stats: QuizStats, wide: Boolean) {
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    Summary(
        listOf(
            "答えた回数" to "${stats.totalAnswers}回",
            "正答率" to if (stats.totalAnswers > 0) percentText(stats.totalCorrect.toFloat() / stats.totalAnswers) else "―",
            "答えた札" to "${stats.poems.size}/100首",
        ),
    )
    Spacer(Modifier.height(14.dp))
    Legend()
    Spacer(Modifier.height(10.dp))
    if (wide) {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            AccuracyGrid(stats, selected, onSelect = { selected = it }, Modifier.weight(1.25f))
            Column(Modifier.weight(1f)) { SelectedPoemStats(stats, selected) }
        }
    } else {
        AccuracyGrid(stats, selected, onSelect = { selected = it }, Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(14.dp))
        SelectedPoemStats(stats, selected)
    }
}

/** 正答率の一覧で選んだ札 [poemNo] の成績（選んでいなければ、選び方）。 */
@Composable
private fun SelectedPoemStats(stats: QuizStats, poemNo: Int?) {
    if (poemNo == null) {
        Note("番号に触れると、その札の成績を出します。")
    } else {
        val poemStats = stats.poems[poemNo]
        if (poemStats == null) {
            Text("${poemCaption(Poems.byNo(poemNo))}　まだ答えていません", style = MaterialTheme.typography.bodyMedium, color = UsuzumiText)
        } else {
            PoemStatsRow(Poems.byNo(poemNo), poemStats, stats.confusionsOf(poemNo))
        }
    }
}

/** 100首を10×10に並べ、正答率の色で塗る。番号に触れると [onSelect]。 */
@Composable
private fun AccuracyGrid(stats: QuizStats, selected: Int?, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.widthIn(max = 480.dp).fillMaxWidth()) {
        val gap = 4.dp
        val cell = (maxWidth - gap * 9) / 10
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            for (row in 0 until 10) {
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    for (column in 0 until 10) {
                        val no = row * 10 + column + 1
                        val accuracy = stats.poems[no]?.accuracy
                        val shape = RoundedCornerShape(4.dp)
                        Box(
                            Modifier
                                .size(cell)
                                .clip(shape)
                                .background(accuracyColor(accuracy))
                                .then(if (no == selected) Modifier.border(2.dp, Sumi, shape) else Modifier)
                                .clickable(role = Role.Button) { onSelect(no) }
                                .semantics {
                                    contentDescription = "${no}番 " + (accuracy?.let { "正答率 ${percentText(it)}" } ?: "まだ答えていない")
                                    this.selected = no == selected
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "$no",
                                style = MaterialTheme.typography.labelSmall,
                                color = accuracyTextColor(accuracy),
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 取り違えた札（多い順）。 */
@Composable
private fun ColumnScope.ConfusionTab(stats: QuizStats) {
    Note("読まれた歌と、間違えて取った札の組み合わせです（多い順）。")
    Spacer(Modifier.height(10.dp))
    val confusions = stats.topConfusions()
    when {
        stats.totalAnswers == 0 -> EmptyNote(NO_RECORDS_TEXT)
        confusions.isEmpty() -> EmptyNote("まだ取り違えた札はありません。")
        else -> confusions.take(MAX_CONFUSIONS).forEachIndexed { index, confusion ->
            if (index > 0) PanelDivider()
            ConfusionRow(confusion)
        }
    }
}

/** 取り違えの一覧に出す組み合わせの数の上限。 */
private const val MAX_CONFUSIONS = 30

/** 取り違え1組。読まれた歌の札（金の縁）と取った札（暗く）を並べ、歌と回数を書く。 */
@Composable
private fun ConfusionRow(confusion: Confusion) {
    val answer = Poems.byNo(confusion.answerNo)
    val chosen = Poems.byNo(confusion.chosenNo)
    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Torifuda(shimoKana = answer.shimoKana, modifier = Modifier.width(36.dp), isNew = true)
        Spacer(Modifier.width(6.dp))
        Torifuda(shimoKana = chosen.shimoKana, modifier = Modifier.width(36.dp), dimmed = true)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("読まれた歌：${poemCaption(answer)}", style = MaterialTheme.typography.labelMedium, color = UsuzumiText)
            Text(answer.kami, style = MaterialTheme.typography.bodySmall, color = Sumi)
            Text("取った札：${chosen.no}番　${chosen.shimo}", style = MaterialTheme.typography.bodySmall, color = Shu)
        }
        Spacer(Modifier.width(8.dp))
        Text("${confusion.count}回", style = MaterialTheme.typography.titleMedium, color = Sumi)
    }
}

/** この7日間の成績、14日間の日ごとの答えた回数、終えた練習、「記録を消す」。 */
@Composable
private fun ColumnScope.HistoryTab(stats: QuizStats, today: Long, zone: ZoneId, onClear: () -> Unit) {
    val week = stats.recentDays(today, 7)
    val weekAnswers = week.sumOf { it.answers }
    Summary(
        listOf(
            "7日間の回答" to "${weekAnswers}回",
            "7日間の正答率" to if (weekAnswers > 0) percentText(week.sumOf { it.correct }.toFloat() / weekAnswers) else "―",
            "終えた練習" to "${stats.practices.size}回",
        ),
    )
    Spacer(Modifier.height(18.dp))
    SectionLabel("日ごとの答えた回数（14日）")
    Spacer(Modifier.height(10.dp))
    DailyChart(stats.recentDays(today, CHART_DAYS))
    Spacer(Modifier.height(8.dp))
    Legend()
    Spacer(Modifier.height(20.dp))
    SectionLabel("終えた練習")
    Spacer(Modifier.height(6.dp))
    if (stats.practices.isEmpty()) {
        EmptyNote("まだ終えた練習はありません。")
    } else {
        stats.practices.asReversed().take(MAX_PRACTICE_ROWS).forEach { practice ->
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(timeText(practice.finishedAt, zone), style = MaterialTheme.typography.bodyMedium, color = UsuzumiText)
                Spacer(Modifier.weight(1f))
                Text(
                    text = "${practice.questions}問中 ${practice.correct}問正解（${percentText(practice.correct.toFloat() / practice.questions)}）",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Sumi,
                )
            }
        }
    }
    Spacer(Modifier.height(20.dp))
    SecondaryButton(
        text = "記録を消す",
        onClick = onClear,
        modifier = Modifier.align(Alignment.CenterHorizontally),
        minHeight = 44.dp,
        enabled = stats.totalAnswers > 0 || stats.practices.isNotEmpty(),
    )
}

/** グラフに出す日数。 */
private const val CHART_DAYS = 14

/** 終えた練習を出す数の上限（新しい順）。 */
private const val MAX_PRACTICE_ROWS = 20

/** グラフの棒の高さ。 */
private val ChartHeight = 120.dp

/** 日ごとの答えた回数の棒グラフ。棒はその日の正答率の色で塗り、下に日付を書く。 */
@Composable
private fun DailyChart(days: List<DayStats>) {
    val max = days.maxOf { it.answers }.coerceAtLeast(1)
    val description = days.filter { it.answers > 0 }.joinToString("、") {
        "${dayText(it.epochDay)} ${it.answers}回 正答率${percentText(it.correct.toFloat() / it.answers)}"
    }.ifEmpty { "この14日間は答えていません" }
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = description }) {
        Text("最多 ${max}回", style = MaterialTheme.typography.labelSmall, color = UsuzumiText)
        Spacer(Modifier.height(4.dp))
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(ChartHeight),
        ) {
            val slot = size.width / days.size
            val barWidth = slot * 0.6f
            // 下の線
            drawLine(Kincha, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
            days.forEachIndexed { index, day ->
                if (day.answers == 0) return@forEachIndexed
                val height = size.height * day.answers / max
                drawRect(
                    color = accuracyColor(day.correct.toFloat() / day.answers),
                    topLeft = Offset(slot * index + (slot - barWidth) / 2, size.height - height),
                    size = Size(barWidth, height),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth()) {
            days.forEachIndexed { index, day ->
                // 最初の日と月の初めは月も書く
                val date = LocalDate.ofEpochDay(day.epochDay)
                Text(
                    text = if (index == 0 || date.dayOfMonth == 1) dayText(day.epochDay) else "${date.dayOfMonth}",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    color = UsuzumiText,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/** 札1枚の成績。小さな取り札と、歌番号・作者・上の句・成績・よく取り違える札。 */
@Composable
private fun PoemStatsRow(poem: Poem, stats: PoemStats, confusions: List<Confusion>) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Torifuda(shimoKana = poem.shimoKana, modifier = Modifier.width(44.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(poemCaption(poem), style = MaterialTheme.typography.labelMedium, color = UsuzumiText)
            Text(poem.kami, style = MaterialTheme.typography.bodyMedium, color = Sumi)
            Text(
                text = poemStatsText(stats),
                style = MaterialTheme.typography.bodySmall,
                color = if (stats.isWeak) Shu else Sumi,
                fontWeight = FontWeight.Bold,
            )
            confusions.firstOrNull()?.let {
                Text(
                    text = "よく取り違える札：${it.chosenNo}番（${Poems.byNo(it.chosenNo).shimo}）${it.count}回",
                    style = MaterialTheme.typography.bodySmall,
                    color = UsuzumiText,
                )
            }
        }
    }
}

/** 数をいくつか並べた要約（見出しと値）。 */
@Composable
private fun Summary(items: List<Pair<String, String>>) {
    Row(Modifier.fillMaxWidth()) {
        items.forEach { (label, value) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = UsuzumiText, maxLines = 1)
                Text(value, style = MaterialTheme.typography.titleLarge, color = Sumi, maxLines = 1)
            }
        }
    }
}

/** 正答率の色の凡例。 */
@Composable
private fun Legend() {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AccuracyLegend.forEach { (accuracy, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(12.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(accuracyColor(accuracy)),
                )
                Spacer(Modifier.width(4.dp))
                Text(label, style = MaterialTheme.typography.labelSmall, color = UsuzumiText)
            }
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = UsuzumiText)
}

@Composable
private fun EmptyNote(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = UsuzumiText,
        textAlign = TextAlign.Center,
    )
}
