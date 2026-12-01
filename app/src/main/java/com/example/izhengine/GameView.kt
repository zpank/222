package com.example.izhengine

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

class GameView(ctx: Context) : View(ctx) {

    private val BG = 0xFF14161C.toInt()
    private val CARD = 0xFF2A3042.toInt()
    private val GREEN = 0xFF4CAF50.toInt()
    private val RED = 0xFFEF5350.toInt()
    private val AMBER = 0xFFFFB74D.toInt()
    private val BLUE = 0xFF42A5F5.toInt()
    private val MUTED = 0xFF8A93A6.toInt()

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var steps = buildSteps(Random(System.nanoTime()))
    private var vis = Vis()
    private var idx = 0
    private var heatIdx = 0
    private var tool = Tool.HANDS
    private var errors = 0
    private var temp = 20f
    private var heating = false
    private var sel: Part? = null
    private var msg = ""
    private var msgCol = Color.WHITE
    private var msgUntil = 0L
    private var t0 = System.currentTimeMillis()
    private var tEnd = 0L
    private var last = 0L
    private val hits = ArrayList<Pair<RectF, () -> Unit>>()
    private var heatBtn = RectF()

    init { newGame() }

    private fun newGame() {
        steps = buildSteps(Random(System.nanoTime()))
        heatIdx = steps.indexOfFirst { it.kind == HEAT }
        vis = Vis(); idx = 0; tool = Tool.HANDS; errors = 0
        temp = 20f; heating = false; sel = null; msg = ""
        t0 = System.currentTimeMillis(); tEnd = 0L
    }

    // ---------- логика ----------

    private fun say(t: String, c: Int) { msg = t; msgCol = c; msgUntil = System.currentTimeMillis() + 4000 }
    private fun err(t: String) { errors++; say("✗ $t", RED) }
    private fun f(x: Float) = String.format(Locale.US, "%.2f", x).replace('.', ',')

    private fun finishStep() {
        steps[idx].onDone(vis)
        idx++
        sel = null
        if (idx >= steps.size) tEnd = System.currentTimeMillis()
        else say("✓ Шаг выполнен", GREEN)
    }

    private fun update(dt: Float) {
        val s = steps.getOrNull(idx)
        temp = if (s != null && s.kind == HEAT) {
            if (heating) min(180f, temp + 32f * dt) else max(20f, temp - 5f * dt)
        } else max(20f, temp - 1.2f * dt)
    }

    private fun tapPart(s: Step, pt: Part) {
        if (pt.done) return
        if (pt.trap != null) { err(pt.trap); return }
        val early = s.parts.firstOrNull { it.trap == null && it.phase < pt.phase && !it.done }
        if (early != null) { err("Не по порядку. Сначала: ${early.name}"); return }
        if (tool != pt.tool) { say("Нужен другой инструмент: ${pt.tool.label}", AMBER); return }
        if (pt.even) {
            val m = s.parts.filter { it.even && it.phase == pt.phase }.minOf { it.prog }
            if (pt.prog > m) { err("Перекос! Делайте равномерно, по кругу — по одному обороту на каждую."); return }
        }
        if (s.hot && temp < 60f) {
            err("Картер остыл. Нагрейте его снова.")
            idx = heatIdx
            return
        }
        pt.prog++
        if (pt.done) say("✓ ${pt.name}", GREEN)
        if (s.parts.all { it.trap != null || it.done }) finishStep()
    }

    private fun tapShimPoint(pt: Part) {
        if (pt.ok) return
        if (!pt.measured) {
            if (tool != Tool.FEELER) { say("Для замера нужен Щуп", AMBER); return }
            pt.measured = true
            say("Зазор без шайбы: ${f(pt.gap)} мм", BLUE)
        }
        sel = pt
    }

    private fun pickShim(pt: Part, v: Float) {
        val rest = r2(pt.gap - v)
        when {
            rest < 0.095f -> err("Остаток ${f(rest)} мм — слишком мало: подшипники/шестерни защемит.")
            rest > 0.305f -> err("Остаток ${f(rest)} мм — слишком много: стуки, нечёткое включение.")
            else -> {
                pt.ok = true; sel = null
                say("✓ Остаток ${f(rest)} мм — в допуске", GREEN)
                if (steps[idx].parts.all { it.ok }) finishStep()
            }
        }
    }

    private fun takeOut() {
        heating = false
        when {
            temp < 90f -> err("Картер недогрет (${temp.toInt()} °C) — подшипник не встанет.")
            temp > 115f -> err("Перегрев (${temp.toInt()} °C)! Дайте остыть до зелёной зоны.")
            else -> finishStep()
        }
    }

    // ---------- рисование ----------

    private fun wrap(t: String, maxW: Float): List<String> {
        val out = ArrayList<String>()
        var line = ""
        for (word in t.split(" ")) {
            val tr = if (line.isEmpty()) word else "$line $word"
            if (p.measureText(tr) <= maxW) line = tr
            else { if (line.isNotEmpty()) out.add(line); line = word }
        }
        if (line.isNotEmpty()) out.add(line)
        return out
    }

    private fun block(c: Canvas, t: String, x: Float, y: Float, maxW: Float, lh: Float, maxLines: Int = 9): Float {
        var yy = y
        for (l in wrap(t, maxW).take(maxLines)) { c.drawText(l, x, yy, p); yy += lh }
        return yy
    }

    private fun blend(a: Int, b: Int, t: Float): Int {
        fun m(x: Int, y: Int) = (x + (y - x) * t).toInt()
        return Color.rgb(m(Color.red(a), Color.red(b)), m(Color.green(a), Color.green(b)), m(Color.blue(a), Color.blue(b)))
    }

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.05f)
        last = now
        update(dt)
        hits.clear()
        c.drawColor(BG)
        val w = width.toFloat(); val h = height.toFloat()
        if (idx >= steps.size) drawFinish(c, w, h)
        else {
            val s = steps[idx]
            drawHeader(c, w, h, s)
            drawEngine(c, w, h)
            when (s.kind) {
                HEAT -> drawHeat(c, w, h)
                SHIM -> drawShim(c, w, h, s)
                else -> drawParts(c, w, h, s)
            }
            drawMsg(c, w, h)
            drawTools(c, w, h)
        }
        postInvalidateOnAnimation()
    }

    private fun drawHeader(c: Canvas, w: Float, h: Float, s: Step) {
        p.style = Paint.Style.FILL
        p.textSize = w * 0.04f
        p.color = Color.WHITE
        p.textAlign = Paint.Align.LEFT
        p.isFakeBoldText = true
        c.drawText("${idx + 1}/${steps.size} · ${s.title}", w * 0.04f, h * 0.06f, p)
        p.isFakeBoldText = false
        p.textAlign = Paint.Align.RIGHT
        val secs = (System.currentTimeMillis() - t0) / 1000
        p.textSize = w * 0.032f
        p.color = if (errors > 0) RED else MUTED
        c.drawText("✗ $errors · %02d:%02d".format(secs / 60, secs % 60), w * 0.96f, h * 0.06f, p)
        p.textAlign = Paint.Align.LEFT
        p.color = 0xFFC8CDD8.toInt()
        p.textSize = w * 0.032f
        block(c, s.hint, w * 0.04f, h * 0.097f, w * 0.92f, w * 0.042f, 4)
    }

    private fun drawEngine(c: Canvas, w: Float, h: Float) {
        val ax = w * 0.06f; val ay = h * 0.205f; val aw = w * 0.88f; val ah = h * 0.15f
        val heat = ((temp - 20f) / 100f).coerceIn(0f, 1f)
        val caseCol = blend(MUTED, 0xFFFF7043.toInt(), heat)
        p.style = Paint.Style.FILL
        // левая половина картера
        p.color = caseCol
        c.drawRoundRect(RectF(ax + 0.12f * aw, ay + 0.5f * ah, ax + 0.46f * aw, ay + ah), 14f, 14f, p)
        // правая половина
        val sh = if (vis.cover) 0f else 0.16f * aw
        c.drawRoundRect(RectF(ax + 0.47f * aw + sh, ay + 0.5f * ah, ax + 0.81f * aw + sh, ay + ah), 14f, 14f, p)
        // цилиндр
        val cyl = RectF(ax + 0.22f * aw, ay, ax + 0.38f * aw, ay + 0.5f * ah)
        if (vis.cyl) {
            p.color = 0xFF6D7588.toInt(); c.drawRect(cyl, p)
            p.color = BG; p.strokeWidth = 4f
            for (i in 1..4) c.drawLine(cyl.left, cyl.top + i * cyl.height() / 5, cyl.right, cyl.top + i * cyl.height() / 5, p)
        } else {
            p.style = Paint.Style.STROKE; p.color = MUTED; p.strokeWidth = 3f
            c.drawRect(cyl, p); p.style = Paint.Style.FILL
        }
        // поршень
        if (vis.piston) {
            p.color = 0xFFCFD8DC.toInt()
            c.drawRect(ax + 0.25f * aw, ay + 0.30f * ah, ax + 0.35f * aw, ay + 0.46f * ah, p)
        }
        // коленвал
        if (vis.crank) {
            p.color = AMBER
            c.drawCircle(ax + 0.29f * aw, ay + 0.75f * ah, 0.16f * ah, p)
        }
        // валы КПП
        if (vis.shafts) {
            p.color = 0xFFECEFF1.toInt(); p.strokeWidth = 8f
            c.drawLine(ax + 0.14f * aw, ay + 0.60f * ah, ax + 0.44f * aw, ay + 0.60f * ah, p)
            c.drawLine(ax + 0.14f * aw, ay + 0.92f * ah, ax + 0.44f * aw, ay + 0.92f * ah, p)
        }
        // подшипники
        if (vis.bOld || vis.bNew) {
            p.color = if (vis.bNew) GREEN else RED
            c.drawCircle(ax + 0.15f * aw, ay + 0.75f * ah, 0.07f * ah, p)
            c.drawCircle(ax + 0.43f * aw, ay + 0.75f * ah, 0.07f * ah, p)
        }
        if (temp > 25f) {
            p.color = AMBER; p.textSize = w * 0.032f; p.textAlign = Paint.Align.RIGHT
            c.drawText("Картер: ${temp.toInt()} °C", w * 0.96f, ay + 0.1f * ah, p)
            p.textAlign = Paint.Align.LEFT
        }
    }

    private fun drawParts(c: Canvas, w: Float, h: Float, s: Step) {
        val wx = w * 0.04f; val wy = h * 0.375f; val ww = w * 0.92f; val wh = h * 0.325f
        val n = s.parts.size
        val cols = if (n <= 4) 2 else 3
        val rows = ceil(n / cols.toDouble()).toInt()
        val g = w * 0.02f
        val cw = (ww - (cols - 1) * g) / cols
        val ch = min((wh - (rows - 1) * g) / rows, h * 0.12f)
        s.parts.forEachIndexed { i, pt ->
            val r = RectF(wx + (i % cols) * (cw + g), wy + (i / cols) * (ch + g),
                wx + (i % cols) * (cw + g) + cw, wy + (i / cols) * (ch + g) + ch)
            val locked = pt.trap == null && !pt.done && s.parts.any { it.trap == null && it.phase < pt.phase && !it.done }
            p.style = Paint.Style.FILL
            p.color = when { pt.done -> 0xFF2E5E3A.toInt(); locked -> 0xFF1D212B.toInt(); else -> CARD }
            c.drawRoundRect(r, 16f, 16f, p)
            p.textAlign = Paint.Align.CENTER
            p.textSize = w * 0.03f
            p.color = if (locked) 0xFF5A6173.toInt() else Color.WHITE
            val lines = wrap(pt.name, cw * 0.92f).take(3)
            var y = r.top + ch * 0.28f
            for (l in lines) { c.drawText(l, r.centerX(), y, p); y += w * 0.036f }
            p.textSize = w * 0.026f
            p.color = if (pt.done) GREEN else MUTED
            c.drawText(if (pt.done) "✓" else pt.tool.label, r.centerX(), r.bottom - ch * 0.12f, p)
            if (!pt.done && pt.taps > 1) {
                p.color = BLUE
                for (k in 0 until pt.taps) {
                    val dx = r.centerX() + (k - (pt.taps - 1) / 2f) * w * 0.03f
                    p.style = if (k < pt.prog) Paint.Style.FILL else Paint.Style.STROKE
                    p.strokeWidth = 3f
                    c.drawCircle(dx, r.bottom - ch * 0.34f, w * 0.009f, p)
                }
                p.style = Paint.Style.FILL
            }
            hits.add(Pair(r) { tapPart(s, pt) })
        }
        p.textAlign = Paint.Align.LEFT
    }

    private fun drawShim(c: Canvas, w: Float, h: Float, s: Step) {
        val wx = w * 0.04f; val wy = h * 0.375f; val ww = w * 0.92f
        val rh = h * 0.07f; val g = w * 0.02f
        s.parts.forEachIndexed { i, pt ->
            val r = RectF(wx, wy + i * (rh + g), wx + ww, wy + i * (rh + g) + rh)
            p.style = Paint.Style.FILL
            p.color = if (pt.ok) 0xFF2E5E3A.toInt() else CARD
            c.drawRoundRect(r, 16f, 16f, p)
            if (sel === pt) {
                p.style = Paint.Style.STROKE; p.strokeWidth = 5f; p.color = BLUE
                c.drawRoundRect(r, 16f, 16f, p); p.style = Paint.Style.FILL
            }
            p.textAlign = Paint.Align.LEFT; p.color = Color.WHITE; p.textSize = w * 0.036f
            c.drawText(pt.name, r.left + w * 0.03f, r.centerY() + w * 0.012f, p)
            p.textAlign = Paint.Align.RIGHT; p.textSize = w * 0.032f
            p.color = if (pt.ok) GREEN else if (pt.measured) BLUE else MUTED
            val st = when { pt.ok -> "✓ в допуске"; pt.measured -> "зазор ${f(pt.gap)} мм"; else -> "измерить (Щуп)" }
            c.drawText(st, r.right - w * 0.03f, r.centerY() + w * 0.012f, p)
            hits.add(Pair(r) { tapShimPoint(pt) })
        }
        val cur = sel
        val py = wy + s.parts.size * (rh + g) + g
        p.textAlign = Paint.Align.LEFT
        if (cur != null && cur.measured && !cur.ok) {
            p.color = Color.WHITE; p.textSize = w * 0.032f
            c.drawText("Шайба для «${cur.name}», мм:", wx, py + w * 0.04f, p)
            val bw = (ww - 5 * g) / 6
            SHIMS.forEachIndexed { i, v ->
                val r = RectF(wx + i * (bw + g), py + w * 0.06f, wx + i * (bw + g) + bw, py + w * 0.06f + h * 0.065f)
                p.style = Paint.Style.FILL; p.color = 0xFF37507A.toInt()
                c.drawRoundRect(r, 14f, 14f, p)
                p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = w * 0.036f
                c.drawText(f(v).trimEnd('0').trimEnd(',').let { if (it.contains(',')) it else "$it,0" }, r.centerX(), r.centerY() + w * 0.012f, p)
                hits.add(Pair(r) { pickShim(cur, v) })
            }
        } else {
            p.color = MUTED; p.textSize = w * 0.03f
            c.drawText("Выберите «Щуп», коснитесь детали, затем подберите шайбу.", wx, py + w * 0.04f, p)
        }
        p.textAlign = Paint.Align.LEFT
    }

    private fun drawHeat(c: Canvas, w: Float, h: Float) {
        val wx = w * 0.04f; val wy = h * 0.375f; val wh = h * 0.30f
        val bar = RectF(wx + w * 0.04f, wy, wx + w * 0.14f, wy + wh)
        fun yOf(t: Float) = bar.bottom - (t - 20f) / 160f * bar.height()
        p.style = Paint.Style.FILL; p.color = CARD
        c.drawRoundRect(bar, 12f, 12f, p)
        p.color = 0x884CAF50.toInt()
        c.drawRect(bar.left, yOf(115f), bar.right, yOf(90f), p)
        p.color = if (temp in 90f..115f) GREEN else if (temp > 115f) RED else AMBER
        c.drawRoundRect(RectF(bar.left + 6, yOf(temp.coerceIn(20f, 180f)), bar.right - 6, bar.bottom - 6), 8f, 8f, p)
        p.color = Color.WHITE; p.textSize = w * 0.07f; p.textAlign = Paint.Align.LEFT
        c.drawText("${temp.toInt()} °C", wx + w * 0.2f, wy + h * 0.045f, p)
        p.textSize = w * 0.03f; p.color = MUTED
        c.drawText("Зелёная зона: 90–115 °C", wx + w * 0.2f, wy + h * 0.075f, p)

        heatBtn = RectF(wx + w * 0.2f, wy + h * 0.10f, wx + w * 0.92f, wy + h * 0.18f)
        p.color = if (heating) 0xFFE64A19.toInt() else 0xFF8D3A1F.toInt()
        c.drawRoundRect(heatBtn, 20f, 20f, p)
        p.color = Color.WHITE; p.textSize = w * 0.045f; p.textAlign = Paint.Align.CENTER
        c.drawText("ГРЕТЬ (держать)", heatBtn.centerX(), heatBtn.centerY() + w * 0.016f, p)

        val out = RectF(wx + w * 0.2f, wy + h * 0.20f, wx + w * 0.92f, wy + h * 0.28f)
        p.color = 0xFF37507A.toInt()
        c.drawRoundRect(out, 20f, 20f, p)
        p.color = Color.WHITE
        c.drawText("ДОСТАТЬ", out.centerX(), out.centerY() + w * 0.016f, p)
        hits.add(Pair(out) { takeOut() })
        p.textAlign = Paint.Align.LEFT
    }

    private fun drawMsg(c: Canvas, w: Float, h: Float) {
        if (System.currentTimeMillis() > msgUntil) return
        p.style = Paint.Style.FILL; p.color = msgCol; p.textSize = w * 0.032f; p.textAlign = Paint.Align.LEFT
        p.isFakeBoldText = true
        block(c, msg, w * 0.04f, h * 0.715f, w * 0.92f, w * 0.04f, 2)
        p.isFakeBoldText = false
    }

    private fun drawTools(c: Canvas, w: Float, h: Float) {
        val all = Tool.values()
        val g = w * 0.02f
        val bh = h * 0.075f
        for ((i, t) in all.withIndex()) {
            val perRow = 4
            val row = i / perRow; val col = i % perRow
            val cnt = if (row == 0) perRow else all.size - perRow
            val bw = (w * 0.92f - (perRow - 1) * g) / perRow
            val startX = w * 0.04f + (w * 0.92f - (cnt * bw + (cnt - 1) * g)) / 2
            val r = RectF(startX + col * (bw + g), h * 0.76f + row * (bh + g),
                startX + col * (bw + g) + bw, h * 0.76f + row * (bh + g) + bh)
            p.style = Paint.Style.FILL
            p.color = if (t == tool) BLUE else 0xFF232733.toInt()
            c.drawRoundRect(r, 16f, 16f, p)
            p.color = Color.WHITE; p.textAlign = Paint.Align.CENTER; p.textSize = w * 0.036f
            c.drawText(t.label, r.centerX(), r.centerY() + w * 0.013f, p)
            hits.add(Pair(r) { tool = t })
        }
        p.textAlign = Paint.Align.LEFT
    }

    private fun drawFinish(c: Canvas, w: Float, h: Float) {
        val secs = (tEnd - t0) / 1000
        val score = 100 - errors * 4 - max(0L, secs - 600) / 30
        val rank = when { score >= 90 -> "Мастер-моторист"; score >= 70 -> "Слесарь"; else -> "Подмастерье" }
        p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.color = GREEN
        p.textSize = w * 0.08f; p.isFakeBoldText = true
        c.drawText("Мотор собран!", w / 2, h * 0.3f, p)
        p.isFakeBoldText = false; p.color = Color.WHITE; p.textSize = w * 0.05f
        c.drawText("Время: %02d:%02d".format(secs / 60, secs % 60), w / 2, h * 0.4f, p)
        c.drawText("Ошибок: $errors", w / 2, h * 0.46f, p)
        p.color = AMBER; p.textSize = w * 0.06f
        c.drawText("Звание: $rank", w / 2, h * 0.55f, p)
        p.color = MUTED; p.textSize = w * 0.04f
        c.drawText("Коснитесь, чтобы разобрать заново", w / 2, h * 0.7f, p)
        p.textAlign = Paint.Align.LEFT
        hits.add(Pair(RectF(0f, 0f, w, h)) { newGame() })
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val s = steps.getOrNull(idx)
                if (s != null && s.kind == HEAT && heatBtn.contains(e.x, e.y)) heating = true
                else for (i in hits.indices.reversed()) {
                    if (hits[i].first.contains(e.x, e.y)) { hits[i].second(); break }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> heating = false
        }
        return true
    }
}
