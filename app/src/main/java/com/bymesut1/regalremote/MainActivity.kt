package com.bymesut1.regalremote

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.hardware.ConsumerIrManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

/** rc5: gömülü RC5 komutu (sistem 0) */
data class Key(val id: String, val label: String, val rc5: Int)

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

    private var ir: ConsumerIrManager? = null
    private var toggle = false
    private val handler = Handler(Looper.getMainLooper())

    // RC5 sistem adresi (gömülü)
    private val rc5Address = 0

    // Basılı tutunca tekrar eden tuşlar
    private val repeatKeys = setOf("vup", "vdn", "pup", "pdn", "up", "down")

    // Gömülü RC5 kodları
    private val rows: List<List<Key>> = listOf(
        listOf(Key("power", "", 12), Key("source", "SOURCE", 56)),
        listOf(Key("1", "1", 1), Key("2", "2", 2), Key("3", "3", 3)),
        listOf(Key("4", "4", 4), Key("5", "5", 5), Key("6", "6", 6)),
        listOf(Key("7", "7", 7), Key("8", "8", 8), Key("9", "9", 9)),
        listOf(Key("swap", "⟳", 98), Key("0", "0", 0), Key("mute", "🔇", 13)),
        listOf(Key("vup", "V+", 16), Key("pup", "P+", 96)),
        listOf(Key("vdn", "V−", 17), Key("pdn", "P−", 97)),
        listOf(Key("menu", "MENU", 48), Key("up", "▲", 20), Key("qmenu", "Q.MENU", 107)),
        listOf(Key("lang", "LANG", 79), Key("down", "▼", 19), Key("ok", "OK", 117))
    )

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ir = getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }

        for (row in rows) {
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (k in row) {
                val b: Button = if (k.id == "power") PowerButton(this) else Button(this)
                b.text = k.label
                b.textSize = 16f
                attachKey(b, k)
                val lp = LinearLayout.LayoutParams(0, dp(56), 1f)
                lp.setMargins(dp(3), dp(3), dp(3), dp(3))
                line.addView(b, lp)
            }
            root.addView(
                line,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        setContentView(ScrollView(this).apply { addView(root) })

        val e = ir
        if (e == null || !e.hasIrEmitter()) {
            Toast.makeText(this, "Bu telefonda IR vericisi bulunamadı", Toast.LENGTH_LONG).show()
        }
    }

    /** Dokununca hemen gönderir; ses/program/yön tuşları basılı tutulunca tekrar eder. */
    private fun attachKey(b: Button, k: Key) {
        var repeater: Runnable? = null
        b.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    send(k)
                    if (k.id in repeatKeys) {
                        val r = object : Runnable {
                            override fun run() {
                                send(k)
                                handler.postDelayed(this, 130)
                            }
                        }
                        repeater = r
                        handler.postDelayed(r, 450)
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    repeater?.let { handler.removeCallbacks(it) }
                    repeater = null
                    true
                }
                else -> true
            }
        }
    }

    private fun send(k: Key) {
        val e = ir
        if (e == null || !e.hasIrEmitter()) return
        try {
            toggle = !toggle
            e.transmit(36000, IrEncoder.rc5(rc5Address and 31, k.rc5 and 127, toggle))
        } catch (ex: Exception) {
            Toast.makeText(this, "Gönderim hatası: ${ex.message}", Toast.LENGTH_SHORT).show()
        }
    }
}
