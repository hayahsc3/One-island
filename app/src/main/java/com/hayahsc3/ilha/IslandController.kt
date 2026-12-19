package com.hayahsc3.ilha

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.text.format.DateFormat
import android.view.Gravity
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

/**
 * A pílula. Vive numa janela TYPE_ACCESSIBILITY_OVERLAY no topo da tela e tem 3 estados:
 *  - HIDDEN: invisível (mas, se o "toque na câmera" estiver ligado, uma área transparente
 *    sobre a câmera continua recebendo toques);
 *  - COMPACT: pílula preta em volta da câmera com ícone à esquerda e indicador à direita;
 *  - EXPANDED: cartão grande (atividade ao vivo, com controles, ou cartão de informações).
 */
class IslandController(private val ctx: Context) {

    private enum class Mode { HIDDEN, COMPACT, EXPANDED }

    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val main = Handler(Looper.getMainLooper())
    private val density = ctx.resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * density).toInt()

    private var mode = Mode.HIDDEN
    private var infoMode = false
    private var selectedKey: String? = null
    private val dismissed = HashSet<String>()
    private var attached = false
    private var animator: ValueAnimator? = null
    private var lastTarget = ""
    private var autoMs = 0L

    private val green = 0xFF34C759.toInt()
    private val blue = 0xFF0A84FF.toInt()
    private val orange = 0xFFFF9F0A.toInt()

    // ------------------------------------------------------------ janela

    private val bg = GradientDrawable().apply {
        setColor(Color.BLACK)
        cornerRadius = dp(28).toFloat()
        alpha = 0
    }

    private val wlp = WindowManager.LayoutParams(
        1, 1,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        title = "IlhaOverlay"
    }

    private val root = object : FrameLayout(ctx) {
        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_DOWN) rescheduleAuto()
            return super.dispatchTouchEvent(ev)
        }
    }

    // ------------------------------------------------------------ helpers de view

    private fun label(sizeSp: Float, color: Int, bold: Boolean = false) = TextView(ctx).apply {
        setTextColor(color)
        textSize = sizeSp
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

    private fun roundImage(oval: Boolean, radius: Float) = ImageView(ctx).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                if (oval) outline.setOval(0, 0, view.width, view.height)
                else outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        }
    }

    private fun ImageView.setDrawableCopy(d: Drawable?) {
        if (d == null) {
            setImageDrawable(null)
            return
        }
        setImageDrawable(d.constantState?.newDrawable(ctx.resources)?.mutate() ?: d)
    }

    private fun controlButton(res: Int, onClick: () -> Unit) = ImageButton(ctx).apply {
        setImageResource(res)
        setBackgroundColor(Color.TRANSPARENT)
        imageTintList = ColorStateList.valueOf(Color.WHITE)
        scaleType = ImageView.ScaleType.CENTER
        setOnClickListener { onClick() }
    }

    // ------------------------------------------------------------ view compacta

    private val cIcon = roundImage(true, 0f)
    private val cEq = EqView(ctx)
    private val cDot = View(ctx).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.WHITE)
        }
    }
    private val cText = label(12f, Color.WHITE, true)

    private val compact = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(10), 0, dp(10), 0)

        val left = FrameLayout(ctx)
        left.addView(cIcon, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.START or Gravity.CENTER_VERTICAL))
        addView(left, LinearLayout.LayoutParams(0, MATCH, 1f))

        // espaço onde fica a câmera frontal
        addView(View(ctx), LinearLayout.LayoutParams(dp(26), 1))

        val right = FrameLayout(ctx)
        right.addView(cEq, FrameLayout.LayoutParams(dp(18), dp(14), Gravity.END or Gravity.CENTER_VERTICAL))
        right.addView(cDot, FrameLayout.LayoutParams(dp(8), dp(8), Gravity.END or Gravity.CENTER_VERTICAL))
        right.addView(cText, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.END or Gravity.CENTER_VERTICAL))
        addView(right, LinearLayout.LayoutParams(0, MATCH, 1f))

        alpha = 0f
        visibility = View.GONE
    }

    // ------------------------------------------------------------ view expandida

    private val eArt = roundImage(false, dp(12).toFloat())
    private val eTitle = label(16f, Color.WHITE, true)
    private val eSub = label(13f, 0xFFB0B0B0.toInt())
    private val eEq = EqView(ctx)
    private val eProgress = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
        progressTintList = ColorStateList.valueOf(Color.WHITE)
        progressBackgroundTintList = ColorStateList.valueOf(0x33FFFFFF)
        max = 1000
    }

    private val btnPrev = controlButton(android.R.drawable.ic_media_previous) {
        Hub.get(selectedKey)?.controller?.transportControls?.skipToPrevious()
    }
    private val btnPlay = controlButton(android.R.drawable.ic_media_pause) {
        val l = Hub.get(selectedKey)
        val tc = l?.controller?.transportControls
        if (l != null && tc != null) {
            if (l.playing) tc.pause() else tc.play()
        }
    }
    private val btnNext = controlButton(android.R.drawable.ic_media_next) {
        Hub.get(selectedKey)?.controller?.transportControls?.skipToNext()
    }

    private val controlsRow = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        addView(btnPrev, LinearLayout.LayoutParams(dp(56), dp(44)))
        addView(btnPlay, LinearLayout.LayoutParams(dp(64), dp(44)))
        addView(btnNext, LinearLayout.LayoutParams(dp(56), dp(44)))
    }

    private val liveBox = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL

        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(eArt, LinearLayout.LayoutParams(dp(52), dp(52)))
            val col = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                addView(eTitle)
                addView(eSub)
            }
            addView(col, LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                leftMargin = dp(12)
                rightMargin = dp(8)
            })
            addView(eEq, LinearLayout.LayoutParams(dp(24), dp(20)))
        }
        addView(row, LinearLayout.LayoutParams(MATCH, WRAP))
        addView(eProgress, LinearLayout.LayoutParams(MATCH, dp(4)).apply { topMargin = dp(12) })
        addView(controlsRow, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(6) })
    }

    private val iTime = label(34f, Color.WHITE).apply { typeface = Typeface.create("sans-serif-light", Typeface.NORMAL) }
    private val iDate = label(14f, 0xFFB0B0B0.toInt())
    private val iBattery = label(13f, 0xFFB0B0B0.toInt())
    private val iList = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

    private val infoBox = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        addView(iTime)
        addView(iDate)
        addView(iBattery, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(2) })
        addView(iList, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(10) })
    }

    private val expanded = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        addView(liveBox, LinearLayout.LayoutParams(MATCH, WRAP))
        addView(infoBox, LinearLayout.LayoutParams(MATCH, WRAP))
        alpha = 0f
        visibility = View.GONE
    }

    // ------------------------------------------------------------ gestos

    private val gestures = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            onTap()
            return true
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (abs(velocityX) > abs(velocityY) && abs(velocityX) > 600f) {
                cycle(if (velocityX < 0) 1 else -1)
                return true
            }
            if (velocityY < -600f) {
                swipeUp()
                return true
            }
            return false
        }
    })

    init {
        root.addView(compact, FrameLayout.LayoutParams(dp(180), dp(32), Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        root.addView(expanded, FrameLayout.LayoutParams(dp(300), WRAP, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        root.setOnTouchListener { _, ev ->
            if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                if (mode == Mode.EXPANDED) collapse()
                true
            } else {
                gestures.onTouchEvent(ev)
            }
        }
    }

    // ------------------------------------------------------------ ciclo de vida

    private val hubListener: () -> Unit = { render() }
    private val expiryRun = Runnable { render() }
    private val collapseRun = Runnable { if (mode == Mode.EXPANDED) collapse() }

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_POWER_CONNECTED && Prefs.showCharging(ctx)) {
                val bm = ctx.getSystemService(BatteryManager::class.java)
                val pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                Hub.put(
                    Live(
                        key = "charge", kind = Kind.CHARGE, title = "Carregando", text = "$pct%",
                        icon = ctx.getDrawable(android.R.drawable.ic_lock_idle_charging),
                        art = ctx.getDrawable(android.R.drawable.ic_lock_idle_charging),
                        progress = pct, max = 100,
                        expires = System.currentTimeMillis() + 4_000L, popup = false
                    )
                )
            } else if (i.action == Intent.ACTION_POWER_DISCONNECTED) {
                Hub.remove("charge")
            }
        }
    }

    fun attach() {
        if (attached) return
        root.background = bg
        root.outlineProvider = ViewOutlineProvider.BACKGROUND
        root.clipToOutline = true
        try {
            wm.addView(root, wlp)
        } catch (e: Exception) {
            return
        }
        attached = true
        Hub.addListener(hubListener)
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        if (Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(powerReceiver, f, Context.RECEIVER_NOT_EXPORTED)
        else ctx.registerReceiver(powerReceiver, f)
        render()
    }

    fun detach() {
        if (!attached) return
        attached = false
        animator?.cancel()
        main.removeCallbacksAndMessages(null)
        Hub.removeListener(hubListener)
        try {
            ctx.unregisterReceiver(powerReceiver)
        } catch (_: Exception) {
        }
        try {
            wm.removeView(root)
        } catch (_: Exception) {
        }
    }

    // ------------------------------------------------------------ lógica de estado

    private fun items(): List<Live> {
        Hub.prune()
        dismissed.retainAll(Hub.keys())
        return Hub.all().filter { it.key !in dismissed }
    }

    private fun selected(list: List<Live>): Live? =
        list.firstOrNull { it.key == selectedKey } ?: list.firstOrNull()

    private fun render() {
        if (!attached) return
        applyCompactLayout()
        val list = items()
        scheduleExpiry(list)

        val popup = Hub.takePopup()
        if (popup != null) {
            val l = list.firstOrNull { it.key == popup }
            if (l != null) {
                expandLive(l, if (l.kind == Kind.CALL) 10_000L else 5_000L)
                return
            }
        }

        if (mode == Mode.EXPANDED) {
            if (infoMode) {
                bindInfo()
                transition(220L)
            } else {
                val s = selected(list)
                if (s == null) {
                    collapse()
                } else {
                    selectedKey = s.key
                    bindLive(s)
                    transition(220L)
                }
            }
            return
        }

        if (list.isEmpty()) {
            if (Prefs.hideIdle(ctx)) {
                mode = Mode.HIDDEN
            } else {
                mode = Mode.COMPACT
                bindCompact(null)
            }
        } else {
            val s = selected(list)!!
            selectedKey = s.key
            mode = Mode.COMPACT
            bindCompact(s)
        }
        transition()
    }

    private fun scheduleExpiry(list: List<Live>) {
        main.removeCallbacks(expiryRun)
        val next = list.filter { it.expires > 0 }.minOfOrNull { it.expires } ?: return
        main.postDelayed(expiryRun, (next - System.currentTimeMillis()).coerceAtLeast(50L))
    }

    private fun applyCompactLayout() {
        val cw = dp(Prefs.width(ctx))
        val ch = dp(Prefs.height(ctx))
        val p = compact.layoutParams as FrameLayout.LayoutParams
        if (p.width != cw || p.height != ch) {
            p.width = cw
            p.height = ch
            compact.layoutParams = p
        }
    }

    private fun expandLive(l: Live, ms: Long) {
        infoMode = false
        selectedKey = l.key
        bindLive(l)
        mode = Mode.EXPANDED
        transition()
        scheduleAuto(ms)
    }

    private fun expandInfo() {
        infoMode = true
        bindInfo()
        mode = Mode.EXPANDED
        transition()
        scheduleAuto(7_000L)
    }

    private fun collapse() {
        main.removeCallbacks(collapseRun)
        autoMs = 0L
        infoMode = false
        mode = Mode.COMPACT
        render()
    }

    private fun scheduleAuto(ms: Long) {
        autoMs = ms
        main.removeCallbacks(collapseRun)
        if (ms > 0) main.postDelayed(collapseRun, ms)
    }

    private fun rescheduleAuto() {
        if (mode == Mode.EXPANDED && autoMs > 0) scheduleAuto(autoMs)
    }

    // ------------------------------------------------------------ toques

    private fun onTap() {
        when (mode) {
            Mode.HIDDEN -> if (Prefs.hotspot(ctx)) expandInfo()
            Mode.COMPACT -> {
                val s = selected(items())
                if (s != null) expandLive(s, 8_000L) else expandInfo()
            }
            Mode.EXPANDED -> {
                if (!infoMode) {
                    val l = Hub.get(selectedKey)
                    open(l?.intent ?: l?.controller?.sessionActivity)
                }
                collapse()
            }
        }
    }

    private fun cycle(dir: Int) {
        val list = items()
        if (list.size < 2) return
        val idx = list.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0)
        val s = list[(idx + dir + list.size) % list.size]
        selectedKey = s.key
        infoMode = false
        if (mode == Mode.EXPANDED) {
            bindLive(s)
            transition(220L)
        } else if (mode == Mode.COMPACT) {
            bindCompact(s)
        }
    }

    private fun swipeUp() {
        when (mode) {
            Mode.EXPANDED -> collapse()
            Mode.COMPACT -> {
                val s = selected(items())
                if (s != null) {
                    if (s.expires > 0) Hub.remove(s.key) else dismissed.add(s.key)
                }
                render()
            }
            Mode.HIDDEN -> {}
        }
    }

    private fun open(pi: PendingIntent?) {
        if (pi == null) return
        try {
            val opts = ActivityOptions.makeBasic()
            if (Build.VERSION.SDK_INT >= 34) {
                opts.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
            }
            pi.send(ctx, 0, null, null, null, null, opts.toBundle())
        } catch (_: Exception) {
        }
    }

    // ------------------------------------------------------------ conteúdo

    private fun dotColor(k: Kind): Int = when (k) {
        Kind.CALL, Kind.CHARGE -> green
        Kind.ALERT, Kind.NAV -> blue
        else -> orange
    }

    private fun bindCompact(l: Live?) {
        cEq.visibility = View.GONE
        cDot.visibility = View.GONE
        cText.visibility = View.GONE
        if (l == null) {
            cIcon.visibility = View.GONE
            return
        }
        cIcon.visibility = View.VISIBLE
        cIcon.setDrawableCopy(l.icon ?: l.art)
        when {
            l.kind == Kind.MEDIA -> {
                cEq.visibility = View.VISIBLE
                cEq.setPlaying(l.playing)
            }
            l.kind == Kind.CHARGE || (l.max > 0 && !l.indeterminate) -> {
                val pct = if (l.max > 0) l.progress * 100 / l.max else l.progress
                cText.visibility = View.VISIBLE
                cText.text = "$pct%"
                cText.setTextColor(if (l.kind == Kind.CHARGE) green else Color.WHITE)
            }
            else -> {
                cDot.visibility = View.VISIBLE
                (cDot.background as GradientDrawable).setColor(dotColor(l.kind))
            }
        }
    }

    private fun bindLive(l: Live) {
        liveBox.visibility = View.VISIBLE
        infoBox.visibility = View.GONE
        expanded.setPadding(dp(18), dp(Prefs.height(ctx)) + dp(2), dp(18), dp(16))

        eArt.setDrawableCopy(l.art ?: l.icon)
        eTitle.text = l.title.ifBlank { l.text }
        eSub.text = if (l.title.isBlank()) "" else l.text
        eSub.visibility = if (eSub.text.isNullOrBlank()) View.GONE else View.VISIBLE

        val media = l.controller != null
        eEq.visibility = if (media) View.VISIBLE else View.GONE
        eEq.setPlaying(l.playing)
        controlsRow.visibility = if (media) View.VISIBLE else View.GONE
        btnPlay.setImageResource(
            if (l.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        )

        main.removeCallbacks(tick)
        if (media) {
            val dur = l.controller?.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
            if (dur > 0) {
                eProgress.visibility = View.VISIBLE
                eProgress.isIndeterminate = false
                main.post(tick)
            } else {
                eProgress.visibility = View.GONE
            }
        } else if (l.max > 0 || l.indeterminate) {
            eProgress.visibility = View.VISIBLE
            eProgress.isIndeterminate = l.indeterminate
            if (!l.indeterminate) {
                eProgress.max = l.max
                eProgress.progress = l.progress
            }
        } else {
            eProgress.visibility = View.GONE
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (mode != Mode.EXPANDED || infoMode) return
            val l = Hub.get(selectedKey) ?: return
            val c = l.controller ?: return
            val st = c.playbackState
            val dur = c.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
            if (st != null && dur > 0) {
                var pos = st.position
                if (st.state == PlaybackState.STATE_PLAYING) {
                    pos += ((SystemClock.elapsedRealtime() - st.lastPositionUpdateTime) * st.playbackSpeed).toLong()
                }
                eProgress.max = 1000
                eProgress.progress = (pos * 1000 / dur).toInt().coerceIn(0, 1000)
            }
            main.postDelayed(this, 1000L)
        }
    }

    private fun bindInfo() {
        liveBox.visibility = View.GONE
        infoBox.visibility = View.VISIBLE
        expanded.setPadding(dp(20), dp(Prefs.height(ctx)) + dp(2), dp(20), dp(16))
        main.removeCallbacks(tick)

        val now = Date()
        iTime.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
        val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEEdMMMM")
        iDate.text = SimpleDateFormat(pattern, Locale.getDefault()).format(now)
            .replaceFirstChar { it.uppercase() }

        val bi = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = bi?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = bi?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = bi?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
        iBattery.text = if (level >= 0) {
            "Bateria ${level * 100 / scale}%" + if (charging) " · carregando" else ""
        } else ""

        iList.removeAllViews()
        val media = Hub.get("media")
        if (media != null) {
            val line = infoLine("♪  " + media.title + if (media.text.isNotBlank()) " — " + media.text else "")
            line.setOnClickListener {
                open(media.controller?.sessionActivity)
                collapse()
            }
            iList.addView(line)
        }
        val recent = Hub.recent
        for (n in recent) {
            val line = infoLine(n.app + " · " + n.title)
            line.setOnClickListener {
                open(n.intent)
                collapse()
            }
            iList.addView(line)
        }
        if (media == null && recent.isEmpty()) {
            iList.addView(infoLine("Sem notificações recentes"))
        }
    }

    private fun infoLine(text: String) = label(13f, 0xFFDDDDDD.toInt()).apply {
        this.text = text
        setPadding(0, dp(5), 0, dp(5))
    }

    // ------------------------------------------------------------ geometria e animação

    private fun geometry(m: Mode): IntArray {
        val off = dp(Prefs.offset(ctx))
        val cw = dp(Prefs.width(ctx))
        val ch = dp(Prefs.height(ctx))
        return when (m) {
            Mode.HIDDEN ->
                if (Prefs.hotspot(ctx)) intArrayOf(dp(120), ch + dp(8), off - dp(4))
                else intArrayOf(1, 1, 0)
            Mode.COMPACT -> intArrayOf(cw, ch, off)
            Mode.EXPANDED -> {
                val w = min(ctx.resources.displayMetrics.widthPixels - dp(24), dp(400))
                expanded.layoutParams = FrameLayout.LayoutParams(w, WRAP, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
                expanded.measure(
                    View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                )
                intArrayOf(w, expanded.measuredHeight, off)
            }
        }
    }

    private fun setTouchable(on: Boolean) {
        wlp.flags = if (on) wlp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        else wlp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
    }

    private fun phase(t: Float, a0: Float, a1: Float): Float = when {
        a1 > a0 -> a0 + (a1 - a0) * ((t - 0.3f) / 0.7f).coerceIn(0f, 1f)
        a1 < a0 -> a0 + (a1 - a0) * (t / 0.35f).coerceIn(0f, 1f)
        else -> a1
    }

    private fun safeUpdate() {
        if (!attached) return
        try {
            wm.updateViewLayout(root, wlp)
        } catch (_: Exception) {
        }
    }

    private fun transition(duration: Long = 380L) {
        val g = geometry(mode)
        val ca = if (mode == Mode.COMPACT) 1f else 0f
        val ea = if (mode == Mode.EXPANDED) 1f else 0f
        val ba = if (mode == Mode.HIDDEN) 0 else 255
        val touchable = mode != Mode.HIDDEN || Prefs.hotspot(ctx)

        val key = "${g[0]},${g[1]},${g[2]},$ca,$ea,$ba,$touchable"
        if (key == lastTarget) return
        lastTarget = key

        setTouchable(touchable)
        animator?.cancel()

        val w0 = wlp.width
        val h0 = wlp.height
        val y0 = wlp.y
        val ca0 = compact.alpha
        val ea0 = expanded.alpha
        val ba0 = bg.alpha

        compact.visibility = if (ca > 0f || ca0 > 0f) View.VISIBLE else View.GONE
        expanded.visibility = if (ea > 0f || ea0 > 0f) View.VISIBLE else View.GONE

        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = duration
        a.interpolator = if (g[0].toLong() * g[1] >= w0.toLong() * h0) OvershootInterpolator(0.8f)
        else DecelerateInterpolator(1.6f)
        a.addUpdateListener { v ->
            val f = v.animatedValue as Float
            val t = (v.currentPlayTime.toFloat() / duration).coerceIn(0f, 1f)
            wlp.width = (w0 + (g[0] - w0) * f).toInt().coerceAtLeast(1)
            wlp.height = (h0 + (g[1] - h0) * f).toInt().coerceAtLeast(1)
            wlp.y = (y0 + (g[2] - y0) * f).toInt()
            compact.alpha = phase(t, ca0, ca).coerceIn(0f, 1f)
            expanded.alpha = phase(t, ea0, ea).coerceIn(0f, 1f)
            bg.alpha = (ba0 + (ba - ba0) * t).toInt().coerceIn(0, 255)
            safeUpdate()
        }
        a.addListener(object : AnimatorListenerAdapter() {
            private var cancelled = false
            override fun onAnimationCancel(animation: Animator) {
                cancelled = true
            }

            override fun onAnimationEnd(animation: Animator) {
                if (cancelled) return
                wlp.width = g[0]
                wlp.height = g[1]
                wlp.y = g[2]
                compact.alpha = ca
                expanded.alpha = ea
                bg.alpha = ba
                compact.visibility = if (ca > 0f) View.VISIBLE else View.GONE
                expanded.visibility = if (ea > 0f) View.VISIBLE else View.GONE
                safeUpdate()
            }
        })
        animator = a
        a.start()
    }
}
