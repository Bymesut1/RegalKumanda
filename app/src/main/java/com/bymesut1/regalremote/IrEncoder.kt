package com.bymesut1.regalremote

object IrEncoder {

    /** NEC: 38 kHz, adres + komut (ters değerleriyle) */
    fun nec(addr: Int, cmd: Int): IntArray {
        val p = ArrayList<Int>()
        p.add(9000)
        p.add(4500)
        fun byte(b: Int) {
            for (i in 0..7) {
                p.add(562)
                p.add(if (((b shr i) and 1) == 1) 1687 else 562)
            }
        }
        byte(addr and 0xFF)
        byte((addr and 0xFF).inv() and 0xFF)
        byte(cmd and 0xFF)
        byte((cmd and 0xFF).inv() and 0xFF)
        p.add(562)
        return p.toIntArray()
    }

    /** RC5: 36 kHz, 5 bit sistem, 7 bit komut (6 bit + field biti) */
    fun rc5(sys: Int, cmd: Int, toggle: Boolean): IntArray {
        val bits = ArrayList<Int>()
        bits.add(1)
        bits.add(if (cmd >= 64) 0 else 1)
        bits.add(if (toggle) 1 else 0)
        for (i in 4 downTo 0) bits.add((sys shr i) and 1)
        for (i in 5 downTo 0) bits.add((cmd shr i) and 1)

        // true = mark (IR yanıyor)
        val halves = ArrayList<Boolean>()
        for (b in bits) {
            if (b == 1) {
                halves.add(false); halves.add(true)
            } else {
                halves.add(true); halves.add(false)
            }
        }

        val levels = ArrayList<Boolean>()
        val durs = ArrayList<Int>()
        for (h in halves) {
            if (levels.isNotEmpty() && levels.last() == h) {
                durs[durs.size - 1] = durs.last() + 889
            } else {
                levels.add(h)
                durs.add(889)
            }
        }
        // mark ile başla, mark ile bitir
        if (!levels.first()) {
            levels.removeAt(0); durs.removeAt(0)
        }
        if (!levels.last()) {
            levels.removeAt(levels.size - 1); durs.removeAt(durs.size - 1)
        }
        return durs.toIntArray()
    }
}
