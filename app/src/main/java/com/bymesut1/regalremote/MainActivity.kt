package com.bymesut1.regalremote

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.hardware.ConsumerIrManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** rc5: gömülü RC5 komutu (sistem 0). title: pencere başlığında görünen ad. */
data class Key(val id: String, val label: String, val rc5: Int = -1, val title: String = "")

/** Kırmızı güç simgesi çizen buton (fontta simge olmadığı için çizim). */
class PowerButton(context: Context) : Button(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF3B30")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(width, height) * 0.26f
        p.strokeWidth = r * 0.30f
        canvas.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), -60f, 300f, false, p)
        canvas.drawLine(cx, cy - r * 1.2f, cx, cy - r * 0.1f, p)
    }
}

class MainActivity : Activity() {

    private lateinit var prefs: SharedPreferences
    private var ir: ConsumerIrManager? = null
    private var toggle = false
    private var scanMode = false
    private val handler = Handler(Looper.getMainLooper())
    private var scanRunnable: Runnable? = null

    private lateinit var protoBtn: Button
    private lateinit var scanBtn: Button
    private lateinit var addrEdit: EditText
    private lateinit var statusTv: TextView

    // Gömülü RC5 kodları (sistem 0)
    private val rows: List<List<Key>> = listOf(
        listOf(Key("power", "", 12, "GÜÇ"), Key("source", "SOURCE", 56)),
        listOf(Key("1", "1", 1), Key("2", "2", 2), Key("3", "3", 3)),
        listOf(Key("4", "4", 4), Key("5", "5", 5), Key("6", "6", 6)),
        listOf(Key("7", "7", 7), Key("8", "8", 8), Key("9", "9", 9)),
        listOf(Key("swap", "⟳", 98), Key("0", "0", 0), Key("mute", "🔇", 13, "SESSİZ")),
        listOf(Key("vup", "V+", 16), Key("pup", "P+", 96)),
        listOf(Key("vdn", "V−", 17), Key("pdn", "P−", 97)),
        listOf(Key("menu", "MENU", 48), Key("up", "▲", 20), Key("qmenu", "Q.MENU", 107)),
        listOf(Key("lang", "LANG", 79), Key("down", "▼", 19), Key("ok", "OK", 117))
    )

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun proto(): String = prefs.getString("proto", "RC5") ?: "RC5"

    private fun addr(): Int = prefs.getInt("addr_${proto()}", 0)

    private fun name(k: Key) = if (k.title.isNotEmpty()) k.title else k.label.ifEmpty { k.id }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("regal", Context.MODE_PRIVATE)
        ir = getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }

        // Üst bar
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        protoBtn = Button(this).apply {
            setOnClickListener {
                val n = if (proto() == "RC5") "NEC" else "RC5"
                prefs.edit().putString("proto", n).apply()
                refreshTop()
            }
        }
        addrEdit = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "Adres"
            setEms(3)
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    val v = s?.toString()?.toIntOrNull() ?: return
                    prefs.edit().putInt("addr_${proto()}", v.coerceIn(0, 255)).apply()
                }
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            })
        }
        scanBtn = Button(this).apply {
            setOnClickListener {
                scanMode = !scanMode
                refreshTop()
            }
        }
        top.addView(protoBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(addrEdit, LinearLayout.LayoutParams(dp(70), ViewGroup.LayoutParams.WRAP_CONTENT))
        top.addView(scanBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(top)

        // İkinci satır: manuel kod
        val top2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val manualBtn = Button(this).apply {
            text = "✎ Manuel kod gönder"
            setOnClickListener { openManual(null) }
        }
        top2.addView(manualBtn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(top2)

        statusTv = TextView(this).apply {
            textSize = 12f
            setPadding(dp(4), dp(4), dp(4), dp(8))
        }
        root.addView(statusTv)

        for (row in rows) {
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (k in row) {
                val b: Button = if (k.id == "power") PowerButton(this) else Button(this)
                b.apply {
                    text = k.label
                    textSize = 16f
                    setOnClickListener { onKey(k) }
                    setOnLongClickListener {
                        openManual(k)
                        true
                    }
                }
                val lp = LinearLayout.LayoutParams(0, dp(56), 1f)
                lp.setMargins(dp(3), dp(3), dp(3), dp(3))
                line.addView(b, lp)
            }
            root.addView(line)
        }

        setContentView(ScrollView(this).apply { addView(root) })
        refreshTop()
    }

    private fun refreshTop() {
        protoBtn.text = "Protokol: ${proto()}"
        scanBtn.text = if (scanMode) "TARAMA: AÇIK" else "Tarama: kapalı"
        addrEdit.setText(addr().toString())
        val e = ir
        statusTv.text = when {
            e == null || !e.hasIrEmitter() -> "⚠ Bu telefonda IR vericisi bulunamadı."
            scanMode -> "Tarama modu: bir tuşa bas, sonra TV tepki verince kaydet."
            else -> "İpucu: bir tuşa UZUN BASARAK ona manuel kod satırı yazabilirsin."
        }
    }

    private fun getCode(k: Key): Int =
        prefs.getInt("code_${proto()}_${k.id}", if (proto() == "RC5") k.rc5 else -1)

    private fun onKey(k: Key) {
        if (scanMode) {
            startScan(k)
            return
        }
        // Manuel yazılmış kod satırı varsa öncelik onda
        val line = prefs.getString("line_${k.id}", "") ?: ""
        if (line.isNotBlank()) {
            sendLine(line)
            return
        }
        val c = getCode(k)
        if (c < 0) {
            Toast.makeText(this, "${name(k)} için kod yok. Tarama ya da uzun basıp manuel kod gir.", Toast.LENGTH_SHORT).show()
            return
        }
        transmitCode(proto(), addr(), c)
    }

    // ---------- Gönderim ----------

    private fun transmitRaw(freq: Int, pattern: IntArray) {
        val e = ir
        if (e == null || !e.hasIrEmitter()) {
            Toast.makeText(this, "IR vericisi yok", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            e.transmit(freq, pattern)
        } catch (ex: Exception) {
            Toast.makeText(this, "Gönderim hatası: ${ex.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun transmitCode(proto: String, addr: Int, cmd: Int) {
        if (proto == "NEC") {
            transmitRaw(38000, IrEncoder.nec(addr, cmd))
        } else {
            toggle = !toggle
            transmitRaw(36000, IrEncoder.rc5(addr and 31, cmd and 127, toggle))
        }
    }

    private fun sendLine(line: String): Boolean {
        val r = parseLine(line)
        if (r == null) {
            Toast.makeText(this, "Kod satırı anlaşılamadı", Toast.LENGTH_LONG).show()
            return false
        }
        transmitRaw(r.first, r.second)
        return true
    }

    private fun num(x: String): Int? =
        if (x.startsWith("0x", true)) x.substring(2).toIntOrNull(16) else x.toIntOrNull()

    /**
     * Desteklenen satırlar:
     *   NEC 0 12  /  RC5 0 12  /  0x12  /  12  /  0 12
     *   RAW 38000 9000 4500 560 560 ...
     *   0000 006D 0022 ...   (Pronto hex)
     */
    private fun parseLine(raw: String): Pair<Int, IntArray>? {
        val t = raw.trim().split(Regex("[\\s,;]+")).filter { it.isNotEmpty() }
        if (t.isEmpty()) return null
        val first = t[0].uppercase()

        // RAW
        if (first == "RAW") {
            if (t.size < 4) return null
            val f = num(t[1]) ?: return null
            val p = t.drop(2).map { it.toIntOrNull() ?: return null }.toIntArray()
            return Pair(f, p)
        }

        // Pronto
        if (t.size >= 6 && t[0] == "0000" && t.all { it.length <= 4 && it.toIntOrNull(16) != null }) {
            val v = t.map { it.toInt(16) }
            val unit = v[1] * 0.241246
            if (unit <= 0.0) return null
            val freq = (1000000.0 / unit).toInt()
            val once = v[2]
            val rep = v[3]
            val n = if (once > 0) once else rep
            val start = 4
            if (n <= 0 || start + n * 2 > v.size) return null
            val p = IntArray(n * 2) { i -> (v[start + i] * unit).toInt().coerceAtLeast(1) }
            return Pair(freq, p)
        }

        // NEC / RC5
        var p = proto()
        var rest = t
        if (first == "NEC" || first == "RC5") {
            p = first
            rest = t.drop(1)
        }
        val nums = rest.map { num(it) ?: return null }
        val a: Int
        val c: Int
        when (nums.size) {
            1 -> { a = prefs.getInt("addr_$p", 0); c = nums[0] }
            2 -> { a = nums[0]; c = nums[1] }
            else -> return null
        }
        return if (p == "NEC") {
            Pair(38000, IrEncoder.nec(a, c))
        } else {
            toggle = !toggle
            Pair(36000, IrEncoder.rc5(a and 31, c and 127, toggle))
        }
    }

    // ---------- Manuel kod penceresi ----------

    private fun openManual(k: Key?) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        val help = TextView(this).apply {
            textSize = 12f
            text = "Örnekler:\nNEC 0 12\nRC5 0 12\n0x12  (mevcut protokol)\nRAW 38000 9000 4500 560 560 ...\nPronto: 0000 006D 0022 ..."
        }
        val edit = EditText(this).apply {
            minLines = 3
            gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            hint = "Kod satırı"
            if (k != null) {
                val saved = prefs.getString("line_${k.id}", "") ?: ""
                setText(
                    when {
                        saved.isNotBlank() -> saved
                        k.rc5 >= 0 -> "RC5 0 ${k.rc5}"
                        else -> ""
                    }
                )
            }
        }
        box.addView(help)
        box.addView(edit)

        val b = AlertDialog.Builder(this)
            .setTitle(if (k == null) "Manuel kod gönder" else "Manuel kod: ${name(k)}")
            .setView(box)
            .setPositiveButton("Gönder", null)
            .setNegativeButton("Kapat", null)
        if (k != null) b.setNeutralButton("Kaydet", null)
        val d = b.create()
        d.show()

        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            sendLine(edit.text.toString())
        }
        if (k != null) {
            d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                val s = edit.text.toString().trim()
                if (s.isEmpty()) {
                    prefs.edit().remove("line_${k.id}").apply()
                    Toast.makeText(this, "${name(k)}: manuel kod silindi", Toast.LENGTH_SHORT).show()
                    d.dismiss()
                } else if (parseLine(s) == null) {
                    Toast.makeText(this, "Kod satırı anlaşılamadı", Toast.LENGTH_LONG).show()
                } else {
                    prefs.edit().putString("line_${k.id}", s).apply()
                    Toast.makeText(this, "${name(k)} kaydedildi", Toast.LENGTH_SHORT).show()
                    d.dismiss()
                }
            }
        }
    }

    // ---------- Tarama ----------

    private fun stopScan() {
        scanRunnable?.let { handler.removeCallbacks(it) }
        scanRunnable = null
    }

    private fun startScan(k: Key) {
        stopScan()
        val p = proto()
        val a = addr()
        val max = if (p == "NEC") 255 else 127
        var cur = -1
        var auto = true

        val d = AlertDialog.Builder(this)
            .setTitle("Tarama: ${name(k)}  ($p, adres $a)")
            .setMessage("Başlıyor... TV'ye doğrultun.")
            .setPositiveButton("✔ Kaydet", null)
            .setNeutralButton("◀ Geri", null)
            .setNegativeButton("Kapat", null)
            .setCancelable(false)
            .create()
        d.show()

        fun show() {
            d.setMessage("Kod: $cur / $max\n\nTV tepki verince ◀ Geri'ye bas (bir önceki kodu tekrar gönderir). Doğru kodu bulunca ✔ Kaydet.")
        }

        val r = object : Runnable {
            override fun run() {
                if (!auto) return
                cur++
                if (cur > max) {
                    d.setMessage("Bitti, bu adreste kod bulunamadı. Adresi değiştirip tekrar dene.")
                    return
                }
                transmitCode(p, a, cur)
                show()
                handler.postDelayed(this, 800)
            }
        }
        scanRunnable = r

        d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            auto = false
            stopScan()
            if (cur > 0) cur--
            if (cur >= 0) {
                transmitCode(p, a, cur)
                show()
            }
        }
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            if (cur >= 0) {
                prefs.edit().putInt("code_${p}_${k.id}", cur).apply()
                prefs.edit().remove("line_${k.id}").apply()
                Toast.makeText(this, "Kaydedildi: ${name(k)} = $cur", Toast.LENGTH_SHORT).show()
            }
            auto = false
            stopScan()
            d.dismiss()
        }
        d.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
            auto = false
            stopScan()
            d.dismiss()
        }

        handler.post(r)
    }

    override fun onDestroy() {
        stopScan()
        super.onDestroy()
    }
}
