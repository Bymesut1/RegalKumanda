package com.bymesut1.regalremote

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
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

data class Key(val id: String, val label: String, val rc5: Int = -1, val color: Int? = null)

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

    private val rows: List<List<Key>> = listOf(
        listOf(Key("power", "⏻", 12, Color.parseColor("#B71C1C")), Key("source", "SOURCE")),
        listOf(Key("1", "1", 1), Key("2", "2", 2), Key("3", "3", 3)),
        listOf(Key("4", "4", 4), Key("5", "5", 5), Key("6", "6", 6)),
        listOf(Key("7", "7", 7), Key("8", "8", 8), Key("9", "9", 9)),
        listOf(Key("tv", "TV"), Key("0", "0", 0), Key("swap", "⟳")),
        listOf(Key("vup", "V+", 16), Key("mute", "🔇", 13), Key("pup", "P+", 32)),
        listOf(Key("vdn", "V−", 17), Key("info", "i", 15), Key("pdn", "P−", 33)),
        listOf(Key("menu", "MENU", 82), Key("up", "▲", 80), Key("qmenu", "Q.MENU")),
        listOf(Key("left", "◀", 85), Key("ok", "OK", 87), Key("right", "▶", 86)),
        listOf(Key("back", "BACK"), Key("down", "▼", 81), Key("exit", "EXIT")),
        listOf(
            Key("red", "", 109, Color.parseColor("#D32F2F")),
            Key("green", "", 110, Color.parseColor("#388E3C")),
            Key("yellow", "", 111, Color.parseColor("#FBC02D")),
            Key("blue", "", 112, Color.parseColor("#1976D2"))
        ),
        listOf(Key("lang", "LANG"), Key("sub", "SUB"), Key("aspect", "ASPECT")),
        listOf(Key("rew", "⏪"), Key("pause", "⏸"), Key("ff", "⏩")),
        listOf(Key("rec", "⏺"), Key("play", "▶️"), Key("stop", "⏹"))
    )

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun proto(): String = prefs.getString("proto", "RC5") ?: "RC5"

    private fun addr(): Int = prefs.getInt("addr_${proto()}", 0)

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

        statusTv = TextView(this).apply {
            textSize = 12f
            setPadding(dp(4), dp(4), dp(4), dp(8))
        }
        root.addView(statusTv)

        for (row in rows) {
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (k in row) {
                val b = Button(this).apply {
                    text = k.label
                    textSize = 16f
                    if (k.color != null) backgroundTintList = ColorStateList.valueOf(k.color)
                    setOnClickListener { onKey(k) }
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
            proto() == "NEC" -> "NEC: kodu olmayan tuşlar için Taramayı aç."
            else -> "RC5 hazır. Tuş çalışmazsa Tarama ile kodu bul ya da NEC'e geç."
        }
    }

    private fun getCode(k: Key): Int =
        prefs.getInt("code_${proto()}_${k.id}", if (proto() == "RC5") k.rc5 else -1)

    private fun onKey(k: Key) {
        if (scanMode) {
            startScan(k)
            return
        }
        val c = getCode(k)
        if (c < 0) {
            Toast.makeText(this, "${k.label.ifEmpty { k.id }} için kod yok. Tarama modunu kullan.", Toast.LENGTH_SHORT).show()
            return
        }
        transmitCode(proto(), addr(), c)
    }

    private fun transmitCode(proto: String, addr: Int, cmd: Int) {
        val e = ir
        if (e == null || !e.hasIrEmitter()) {
            Toast.makeText(this, "IR vericisi yok", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            if (proto == "NEC") {
                e.transmit(38000, IrEncoder.nec(addr, cmd))
            } else {
                toggle = !toggle
                e.transmit(36000, IrEncoder.rc5(addr and 31, cmd and 127, toggle))
            }
        } catch (ex: Exception) {
            Toast.makeText(this, "Gönderim hatası: ${ex.message}", Toast.LENGTH_LONG).show()
        }
    }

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
            .setTitle("Tarama: ${k.label.ifEmpty { k.id }}  ($p, adres $a)")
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
                Toast.makeText(this, "Kaydedildi: ${k.label.ifEmpty { k.id }} = $cur", Toast.LENGTH_SHORT).show()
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
