package com.dreaming.music

/**
 * Aturan streak (murni Kotlin, tanpa Android, diuji unit).
 *
 * Hari dihitung per tanggal lokal (epoch day). Sebuah hari "tercatat" bila pengguna mendengarkan musik minimal
 * [QUALIFY_SEC] detik pada hari itu, atau hari itu dipulihkan.
 *  - Streak = jumlah hari tercatat berturut-turut yang berakhir hari ini (atau kemarin bila hari ini belum mendengarkan).
 *  - Bolong tepat 1 hari (kemarin kosong, dua hari lalu tercatat): streak TIDAK hilang, bisa dipulihkan (hari kemarin dianggap tercatat).
 *  - Bolong 2 hari atau lebih: streak lama hilang total, mulai dari awal.
 */
object StreakCore {
    const val QUALIFY_SEC = 30

    class Info(
        /** panjang streak berjalan sekarang (0 bila belum ada) */
        val streak: Int,
        /** hari ini sudah tercatat */
        val doneToday: Boolean,
        /** kemarin tercatat tetapi hari ini belum: dengarkan hari ini agar streak tidak putus */
        val atRisk: Boolean,
        /** bolong tepat 1 hari dan masih bisa dipulihkan hari ini */
        val recoverable: Boolean,
        /** streak sebelum bolong (bila [recoverable]) */
        val prev: Int,
        /** streak yang hilang total karena bolong >= 2 hari (0 bila tidak ada) */
        val lostStreak: Int,
        /** streak terpanjang sepanjang masa */
        val best: Int,
        /** streak yang akan didapat bila dipulihkan sekarang (bila [recoverable]) */
        val ifRecovered: Int
    )

    fun run(marked: Set<Long>, end: Long): Int {
        var d = end
        var n = 0
        while (d in marked) { n++; d-- }
        return n
    }

    fun best(marked: Set<Long>): Int {
        var b = 0
        for (d in marked) if ((d - 1) !in marked) { var e = d; var n = 0; while (e in marked) { n++; e++ }; if (n > b) b = n }
        return b
    }

    fun info(marked: Set<Long>, today: Long): Info {
        val t = today in marked
        val y = (today - 1) in marked
        val streak = if (t) run(marked, today) else if (y) run(marked, today - 1) else 0
        val recoverable = !y && (today - 2) in marked
        val prev = if (recoverable) run(marked, today - 2) else 0
        var lost = 0
        if (!t && !y && !recoverable) {
            // hari terakhir tercatat sebelum kemarin-1: streak di sana hilang total
            val last = marked.filter { it < today - 2 }.maxOrNull()
            if (last != null) lost = run(marked, last)
        }
        // setelah dipulihkan: hari kemarin ikut tercatat -> gabungan (prev + 1 + (hari ini?))
        val ifRec = if (recoverable) prev + 1 + (if (t) run(marked, today) else 0) else 0
        return Info(streak, t, !t && y, recoverable, prev, lost, best(marked), ifRec)
    }

    /** Tingkat api: 0 jingga (<30), 1 merah (>=30), 2 biru (>=100), 3 ungu (>=200), 4 emas (>=300). */
    fun tier(streak: Int): Int = when {
        streak >= 300 -> 4
        streak >= 200 -> 3
        streak >= 100 -> 2
        streak >= 30 -> 1
        else -> 0
    }

    /** Ambang tingkat berikutnya (atau 0 bila sudah emas). */
    fun nextTier(streak: Int): Int = when {
        streak < 30 -> 30
        streak < 100 -> 100
        streak < 200 -> 200
        streak < 300 -> 300
        else -> 0
    }

    /** Hari dalam sepekan (Senin..Minggu) yang memuat [today]: status per hari. 0 tercatat, 1 dipulihkan, 2 terlewat, 3 hari ini (belum), 4 belum tiba. */
    fun week(listened: Set<Long>, recovered: Set<Long>, today: Long, mondayOffset: Int): List<Int> {
        val monday = today - mondayOffset
        return (0 until 7).map { i ->
            val d = monday + i
            when {
                d > today -> 4
                d in listened -> 0
                d in recovered -> 1
                d == today -> 3
                else -> 2
            }
        }
    }
}
