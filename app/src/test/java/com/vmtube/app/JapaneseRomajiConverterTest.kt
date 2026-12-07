package com.vmtube.app

import com.vmtube.app.core.model.LyricLine
import com.vmtube.app.core.model.LyricSyllable
import com.vmtube.app.core.model.LyricsSyncType
import com.vmtube.app.core.model.SyncedLyrics
import com.vmtube.app.core.util.JapaneseRomajiConverter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JapaneseRomajiConverterTest {

    @Test
    fun detectsJapaneseScripts() {
        assertFalse(JapaneseRomajiConverter.containsJapanese("Imagine Dragons - Believer"))
        assertTrue(JapaneseRomajiConverter.containsJapanese("時間が止まって"))
        assertTrue(JapaneseRomajiConverter.containsJapanese("ミステリアス"))
        assertTrue(JapaneseRomajiConverter.containsJapanese("械物"))
    }

    @Test
    fun convertsHepburnKanaSokuonAndChouonpu() {
        assertEquals("shitsuchi", JapaneseRomajiConverter.kanaToHepburnRomaji("しつち"))
        assertEquals("tomatte", JapaneseRomajiConverter.kanaToHepburnRomaji("とまって"))
        assertEquals("kotchi", JapaneseRomajiConverter.kanaToHepburnRomaji("こっち"))
        assertEquals("misuteriasu", JapaneseRomajiConverter.kanaToHepburnRomaji("ミステリアス"))
        assertEquals("suupaasutaa", JapaneseRomajiConverter.kanaToHepburnRomaji("スーパースター"))
    }

    @Test
    fun convertsKanjiAndParticlesViaKuromoji() {
        val kaibutsuLine = JapaneseRomajiConverter.toRomaji("時間が止まってしまったようだった")
        assertTrue("Expected jikan in '$kaibutsuLine'", "jikan" in kaibutsuLine)
        assertTrue("Expected tomatte in '$kaibutsuLine'", "tomatte" in kaibutsuLine)
        assertTrue("Expected shimatta in '$kaibutsuLine'", "shimatta" in kaibutsuLine)

        val particles = JapaneseRomajiConverter.toRomaji("私は海へ行きます")
        assertTrue("Expected particle wa in '$particles'", "wa" in particles)
        assertTrue("Expected particle e in '$particles'", " e " in " $particles ")
    }

    @Test
    fun enrichesSyncedLyricsAndSyllablesWithRomaji() {
        val raw = SyncedLyrics(
            mediaId = "G6g57cwKcG4",
            source = "Apple",
            syncType = LyricsSyncType.SYLLABLE,
            lines = listOf(
                LyricLine(
                    startMs = 1540L,
                    endMs = 5091L,
                    text = "時間が止まってしまったようだった",
                    syllables = listOf(
                        LyricSyllable(1540L, 2168L, "時間が"),
                        LyricSyllable(2168L, 2926L, "止まって"),
                        LyricSyllable(2926L, 3548L, "しまった"),
                        LyricSyllable(3548L, 4181L, "ようだっ"),
                        LyricSyllable(4181L, 5091L, "た")
                    )
                )
            )
        )
        val enriched = JapaneseRomajiConverter.enrichWithRomaji(raw)
        assertTrue(enriched.hasJapanese)
        val line = enriched.lines.first()
        assertNotNull(line.romaji)
        assertTrue(line.romaji!!.contains("tomatte"))
        // Check cross-syllable gemination hint between "ようだっ" and "た"
        val fourthSylRoma = line.syllables[3].romaji.orEmpty()
        assertTrue("Expected 'youdat' in '$fourthSylRoma'", "youdat" in fourthSylRoma)
    }

    @Test
    fun convertsAllNetEaseBokuranoLinesWithoutLeavingUnconvertedJapanese() {
        val bokuranoLines = listOf(
            "作词 : Eve",
            "作曲 : Eve",
            "编曲 : Numa",
            "白も黒もない世界",
            "憎しみの奥で泣いていた",
            "立ち止まることも許されない",
            "ただその向こうへ",
            "独り 焦燥 暴走",
            "背負ってきた末路は",
            "歩みも困難な君をまだ",
            "救う手立てはあるのかい",
            "諦めてしまいそうになったら",
            "どこへでも駆けつける",
            "僕らの想いも全部 離さないよ全部",
            "余計なお世話 だって隣に居たいのさ",
            "それがヒーロー",
            "紡いだ声も全部 失くさないよ全部",
            "何度だって立ち上がってみせるから",
            "命燃やしていけ",
            "叫んで 君の気持ちに呼応する魂よ",
            "もう迷わないから 真価の果てに",
            "さあいこう",
            "本当は誰よりも 繊細でいたんだ不器用だった",
            "許されないくらい ひどく傷つけた後悔が",
            "それでもまた君に会えるなら",
            "今なら言える 誰一人も欠けちゃならない",
            "考えるよりも動いていた",
            "君が教えてくれたから",
            "伝えたい想いも全部 誰かの為に全部",
            "弱さを見せて 強くなっていくんだろう",
            "救いの声も全部 取り戻すよ全部",
            "もう少しだけ",
            "不確かな存在だっていい",
            "確かな答えもなくていい",
            "ただこの虚しさと寂しさに",
            "苛まれようが",
            "罵倒も声援も期待も失望も",
            "全部背負って 君がいるから",
            "もう大丈夫 もう一度",
            "立ち上がってくれマイヒーロー"
        )

        for (line in bokuranoLines) {
            val romaji = JapaneseRomajiConverter.toRomaji(line)
            assertFalse(
                "Unconverted Japanese/CJK left in '$romaji' for line '$line'",
                JapaneseRomajiConverter.containsJapanese(romaji)
            )
            assertTrue("Expected non-blank romaji for '$line'", romaji.isNotBlank())
        }

        // Verify specific NetEase Simplified Chinese credits convert cleanly
        val lyricist = JapaneseRomajiConverter.toRomaji("作词 : Eve")
        assertTrue("Expected sakushi in '$lyricist'", "sakushi" in lyricist)
        val arranger = JapaneseRomajiConverter.toRomaji("编曲 : Numa")
        assertTrue("Expected henkyoku in '$arranger'", "henkyoku" in arranger)
    }

    @Test
    fun handlesRareKanjiIterationMarksHalfwidthKanaAndDirtyProviderRomaji() {
        val trickySamples = listOf(
            "廻廻奇譚",
            "人々 日々 様々 廻々",
            "ｱｲｳｴｵ ｶﾞｷﾞｸﾞｹﾞｺﾞ ﾊﾟﾋﾟﾌﾟﾍﾟﾎﾟ",
            "儚い夢が綻びて滲む",
            "躊躇いながら彷徨い囁く",
            "煉獄の螺旋で慟哭する",
            "綺麗で曖昧な嘘と喧嘩",
            "あゝ ただゞ"
        )
        for (sample in trickySamples) {
            val romaji = JapaneseRomajiConverter.toRomaji(sample)
            assertFalse(
                "Unconverted Japanese/CJK left in '$romaji' for '$sample'",
                JapaneseRomajiConverter.containsJapanese(romaji)
            )
        }

        // Dirty pre-existing provider romaji (e.g. partial NetEase romalrc) must also be converted
        val dirtyLyrics = SyncedLyrics(
            mediaId = "ne_dirty",
            source = "NetEase",
            syncType = LyricsSyncType.LINE,
            lines = listOf(
                LyricLine(0L, 2000L, "作词 : Eve", romaji = "saku 词 : Eve"),
                LyricLine(
                    2000L, 5000L, "諦めてしまいそうになったら",
                    syllables = listOf(
                        LyricSyllable(2000L, 2500L, "諦"),
                        LyricSyllable(2500L, 3000L, "めて"),
                        LyricSyllable(3000L, 3500L, "しまい"),
                        LyricSyllable(3500L, 4000L, "そう"),
                        LyricSyllable(4000L, 4300L, "に"),
                        LyricSyllable(4300L, 4700L, "なった"),
                        LyricSyllable(4700L, 5000L, "ら")
                    )
                )
            )
        )
        val cleaned = JapaneseRomajiConverter.enrichWithRomaji(dirtyLyrics)
        assertFalse(JapaneseRomajiConverter.containsJapanese(cleaned.lines[0].romaji.orEmpty()))
        assertFalse(JapaneseRomajiConverter.containsJapanese(cleaned.lines[1].romaji.orEmpty()))
        for (syl in cleaned.lines[1].syllables) {
            assertFalse(
                "Unconverted char in syllable '${syl.text}' -> '${syl.romaji}'",
                JapaneseRomajiConverter.containsJapanese(syl.romaji.orEmpty())
            )
        }
        assertTrue(
            "Expected contextual 'akira' for first syllable '諦', got '${cleaned.lines[1].syllables[0].romaji}'",
            cleaned.lines[1].syllables[0].romaji.orEmpty().contains("akira")
        )
    }
}
