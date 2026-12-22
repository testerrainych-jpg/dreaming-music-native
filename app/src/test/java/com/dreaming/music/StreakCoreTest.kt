package com.dreaming.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreakCoreTest {
    private val T = 1000L
    private fun set(vararg back: Int): Set<Long> = back.map { T - it }.toSet()

    @Test fun kosong() {
        val i = StreakCore.info(emptySet(), T)
        assertEquals(0, i.streak); assertFalse(i.doneToday); assertFalse(i.atRisk); assertFalse(i.recoverable); assertEquals(0, i.lostStreak)
    }

    @Test fun hariIniSaja() {
        val i = StreakCore.info(set(0), T)
        assertEquals(1, i.streak); assertTrue(i.doneToday); assertFalse(i.atRisk)
    }

    @Test fun berturutSampaiHariIni() {
        val i = StreakCore.info(set(0, 1, 2, 3, 4), T)
        assertEquals(5, i.streak); assertTrue(i.doneToday)
    }

    @Test fun kemarinSajaHariIniBelum_berisiko() {
        val i = StreakCore.info(set(1, 2, 3), T)
        assertEquals(3, i.streak); assertFalse(i.doneToday); assertTrue(i.atRisk); assertFalse(i.recoverable)
    }

    @Test fun bolongSatuHari_bisaDipulihkan_hariIniBelum() {
        // tercatat 5,4,3,2 hari lalu; kemarin (1) kosong; hari ini belum
        val i = StreakCore.info(set(2, 3, 4, 5), T)
        assertEquals(0, i.streak); assertTrue(i.recoverable); assertEquals(4, i.prev); assertEquals(5, i.ifRecovered); assertEquals(0, i.lostStreak)
    }

    @Test fun bolongSatuHari_bisaDipulihkan_hariIniSudah() {
        val i = StreakCore.info(set(0, 2, 3, 4), T)
        assertEquals(1, i.streak); assertTrue(i.recoverable); assertEquals(3, i.prev); assertEquals(5, i.ifRecovered)
    }

    @Test fun setelahDipulihkan_streakBersambung() {
        val rec = set(0, 2, 3, 4) + (T - 1)
        val i = StreakCore.info(rec, T)
        assertEquals(5, i.streak); assertFalse(i.recoverable)
    }

    @Test fun setelahDipulihkanHariIniBelum() {
        val rec = set(2, 3, 4) + (T - 1)
        val i = StreakCore.info(rec, T)
        assertEquals(4, i.streak); assertTrue(i.atRisk); assertFalse(i.recoverable)
    }

    @Test fun bolongDuaHari_resetTotal() {
        // tercatat 4,5,6 hari lalu; 3 dan 2 dan 1 kosong -> hilang
        val i = StreakCore.info(set(4, 5, 6), T)
        assertEquals(0, i.streak); assertFalse(i.recoverable); assertEquals(3, i.lostStreak)
    }

    @Test fun bolongDuaHari_lalu_dengarHariIni_mulaiDariSatu() {
        val i = StreakCore.info(set(0, 4, 5, 6), T)
        assertEquals(1, i.streak); assertFalse(i.recoverable)
    }

    @Test fun bolongSatuHariTapiSebelumnyaAdaBolongLagi() {
        // 0 tercatat, 1 kosong, 2 tercatat, 3 kosong, 4 tercatat: dipulihkan hanya kemarin -> 0,1(rec),2 = 3
        val s = set(0, 2, 4)
        val i = StreakCore.info(s, T)
        assertTrue(i.recoverable); assertEquals(1, i.prev); assertEquals(3, i.ifRecovered)
        assertEquals(3, StreakCore.info(s + (T - 1), T).streak)
    }

    @Test fun terpanjang() {
        assertEquals(4, StreakCore.best(set(0, 1, 5, 6, 7, 8, 20, 21)))
        assertEquals(0, StreakCore.best(emptySet()))
    }

    @Test fun tingkat() {
        assertEquals(0, StreakCore.tier(0)); assertEquals(0, StreakCore.tier(29)); assertEquals(1, StreakCore.tier(30))
        assertEquals(1, StreakCore.tier(99)); assertEquals(2, StreakCore.tier(100)); assertEquals(2, StreakCore.tier(199))
        assertEquals(3, StreakCore.tier(200)); assertEquals(3, StreakCore.tier(299)); assertEquals(4, StreakCore.tier(300)); assertEquals(4, StreakCore.tier(900))
        assertEquals(30, StreakCore.nextTier(0)); assertEquals(100, StreakCore.nextTier(30)); assertEquals(200, StreakCore.nextTier(150)); assertEquals(300, StreakCore.nextTier(299)); assertEquals(0, StreakCore.nextTier(300))
    }

    @Test fun pekan() {
        // hari ini = Rabu (offset 2); Senin & Selasa tercatat/terlewat
        val w = StreakCore.week(setOf(T - 2), setOf(T - 1), T, 2)
        assertEquals(listOf(0, 1, 3, 4, 4, 4, 4), w)
        val w2 = StreakCore.week(setOf(T), emptySet(), T, 2)
        assertEquals(listOf(2, 2, 0, 4, 4, 4, 4), w2)
    }
}
