package io.github.abonsan.hyakunin.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer

/**
 * 同梱の明朝（アプリで使う文字だけのサブセット）に、アプリのソースに出てくる文字がすべて入っているか。
 * 入っていない文字は端末の書体で出てしまう。落ちたら `python3 tools/subset_fonts.py` でフォントを作り直すこと。
 */
class FontCoverageTest {

    /** モジュールのディレクトリ（Gradle なら作業ディレクトリ、IDE によってはリポジトリの直下から）。 */
    private val main: File = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }

    /** アプリのソース（.kt / .xml）に出てくる、ASCII より後の文字（空白・制御文字を除く）。 */
    private fun sourceCodePoints(): Set<Int> = main.walkTopDown()
        .filter { it.isFile && it.extension in setOf("kt", "xml") }
        .flatMap { file -> file.readText().codePoints().toArray().asSequence() }
        .filter { it > 0x7E && !Character.isWhitespace(it) && !Character.isISOControl(it) }
        .filter { Character.getType(it) != Character.FORMAT.toInt() }
        .toSet()

    @Test
    fun theMinchoFontsHaveEveryCharacterTheAppWrites() {
        val chars = sourceCodePoints()
        // 画面の文字（漢字）を確かに拾えている
        assertTrue("答".codePointAt(0) in chars)
        for (name in listOf("shippori_mincho_regular.ttf", "shippori_mincho_bold.ttf")) {
            val covered = cmapCodePoints(File(main, "res/font/$name").readBytes())
            val missing = (chars - covered).sorted().joinToString("") { String(Character.toChars(it)) }
            assertEquals("$name にない文字（tools/subset_fonts.py で作り直す）", "", missing)
        }
    }

    @Test
    fun theCmapReaderFindsTheKanaAndRejectsWhatIsNotThere() {
        val covered = cmapCodePoints(File(main, "res/font/shippori_mincho_regular.ttf").readBytes())
        assertTrue('あ'.code in covered)
        assertTrue('A'.code in covered)
        // 使っていない漢字（U+9B31）は入っていない
        assertTrue(0x9B31 !in covered)
    }
}

/** TrueType / OpenType の cmap（Unicode の表。形式 4 と 12）が字形を割り当てている文字。 */
private fun cmapCodePoints(font: ByteArray): Set<Int> {
    val buffer = ByteBuffer.wrap(font)
    val numTables = buffer.getShort(4).toInt() and 0xFFFF
    val cmap = (0 until numTables).map { 12 + it * 16 }
        .first { String(font, it, 4, Charsets.US_ASCII) == "cmap" }
        .let { buffer.getInt(it + 8) }
    val subtables = (0 until (buffer.getShort(cmap + 2).toInt() and 0xFFFF)).map { cmap + 4 + it * 8 }
    val result = mutableSetOf<Int>()
    for (record in subtables) {
        val platform = buffer.getShort(record).toInt() and 0xFFFF
        if (platform != 0 && platform != 3) continue
        val table = cmap + buffer.getInt(record + 4)
        when (buffer.getShort(table).toInt() and 0xFFFF) {
            4 -> result += format4(buffer, table)
            12 -> result += format12(buffer, table)
        }
    }
    return result
}

private fun ByteBuffer.u16(offset: Int): Int = getShort(offset).toInt() and 0xFFFF

private fun format4(buffer: ByteBuffer, table: Int): Set<Int> {
    val segments = buffer.u16(table + 6) / 2
    val ends = table + 14
    val starts = ends + segments * 2 + 2
    val deltas = starts + segments * 2
    val rangeOffsets = deltas + segments * 2
    val result = mutableSetOf<Int>()
    for (i in 0 until segments) {
        val start = buffer.u16(starts + i * 2)
        val end = buffer.u16(ends + i * 2)
        val delta = buffer.u16(deltas + i * 2)
        val rangeOffsetAt = rangeOffsets + i * 2
        val rangeOffset = buffer.u16(rangeOffsetAt)
        for (c in start..end) {
            if (c == 0xFFFF) continue
            val glyph = if (rangeOffset == 0) {
                (c + delta) and 0xFFFF
            } else {
                buffer.u16(rangeOffsetAt + rangeOffset + (c - start) * 2).let { if (it == 0) 0 else (it + delta) and 0xFFFF }
            }
            if (glyph != 0) result += c
        }
    }
    return result
}

private fun format12(buffer: ByteBuffer, table: Int): Set<Int> {
    val groups = buffer.getInt(table + 12)
    val result = mutableSetOf<Int>()
    for (i in 0 until groups) {
        val group = table + 16 + i * 12
        val start = buffer.getInt(group)
        val end = buffer.getInt(group + 4)
        val firstGlyph = buffer.getInt(group + 8)
        for (c in start..end) if (firstGlyph + (c - start) != 0) result += c
    }
    return result
}
