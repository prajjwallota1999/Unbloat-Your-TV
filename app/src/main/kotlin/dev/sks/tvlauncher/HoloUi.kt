package dev.sks.tvlauncher

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Outline
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.media.MediaPlayer
import android.view.Gravity
import android.view.WindowManager
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.AccelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Sci-fi HUD: favourites on a 3D arc over a starfield; HUD chips below. */
class HoloUi(private val a: HomeActivity, root: FrameLayout) : HomeUi {
    private class Card(val view: FrameLayout, val tag: TextView, val shine: Shine)

    init { a.layoutInflater.inflate(R.layout.holo, root, true) }

    private val width = a.resources.displayMetrics.widthPixels.toFloat()
    private val stars: Starfield = root.findViewById(R.id.holo_stars)
    private val brand: SparkleRing = root.findViewById(R.id.holo_sparkle)
    private val tint = Glow(root.findViewById(R.id.holo_tint), 0.5f, 0.42f, width * 0.55f, 0x59)
    private val cardGlowView: ImageView = root.findViewById(R.id.holo_card_glow)
    private val cardGlow = Glow(cardGlowView, 0.5f, 0.5f, a.dp(200).toFloat(), 0x8C)
    private val floor = Glow(root.findViewById(R.id.holo_floor), 0.5f, 0.5f, a.dp(320).toFloat(), 0x80)
    private val ring: FrameLayout = root.findViewById(R.id.holo_ring)
    private val logoBox: FrameLayout = root.findViewById(R.id.holo_logo_box)
    private val kapilOverlay: FrameLayout = root.findViewById(R.id.holo_kapil_overlay)
    private val aboutBox: FrameLayout = root.findViewById(R.id.holo_about_box)
    private val aboutOverlay: FrameLayout = root.findViewById(R.id.holo_about_overlay)
    private val aboutCredits: CircleText = root.findViewById(R.id.holo_about_credits)
    private val title: TextView = root.findViewById(R.id.holo_title)
    private val hint: TextView = root.findViewById(R.id.holo_hint)
    private val warp: TextView = root.findViewById(R.id.holo_warp)
    private val flash: View = root.findViewById(R.id.holo_flash)
    private val chipPs5: TextView = root.findViewById(R.id.holo_chip_ps5)
    private val mono = Fonts.mono(a)
    private var tiles = listOf<Tile>()
    private var cards = listOf<Card>()
    private var idx = 0
    private var launching = false
    private var creditsAnimator: android.animation.ValueAnimator? = null
    private var aboutVoice: MediaPlayer? = null

    init {
        listOf(R.id.holo_sys, R.id.holo_date_corner_day, R.id.holo_date_corner_date, R.id.holo_hint).forEach { root.findViewById<TextView>(it).typeface = mono }
        root.findViewById<TextView>(R.id.holo_time).apply {
            typeface = Fonts.orbitron(a, 500)
            setShadowLayer(a.dp(12).toFloat(), 0f, 0f, 0x9978DCFF.toInt())
        }
        title.typeface = Fonts.orbitron(a, 800)
        warp.typeface = Fonts.orbitron(a, 600)
        // ABOUT credits: same bold sans as the ABOUT badge lettering
        // (DejaVuSans-Bold), badge navy, with "MY CHIPPLI" highlighted in
        // the badge cyan. No glow shadow: the badge text is flat navy.
        aboutCredits.typeface = Fonts.badge(a)
        aboutCredits.setTextColor(0xFF083A6A.toInt())
        aboutCredits.setShadowLayer(0f, 0f, 0f, 0)

        ring.setOnClickListener { tiles.getOrNull(idx)?.let(::launch) }
        val hold = holdOk { if (idx < a.favs.size) a.favouriteMenu(cards[idx].view, idx, ring) }
        ring.setOnKeyListener { v, code, e ->
            if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (e.action == KeyEvent.ACTION_DOWN) move(if (code == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1)
                true
            } else hold.onKey(v, code, e)
        }
        ring.onFocusChangeListener = View.OnFocusChangeListener { _, focused ->
            arrange(true)
            if (focused) tiles.getOrNull(idx)?.let(::titleFor)
        }
        ring.nextFocusDownId = R.id.holo_chip_ps5
        ring.nextFocusUpId = R.id.holo_logo_box

        // Left KAPIL logo: reachable with D-pad Up from the ring; OK opens the
        // full artwork overlay. The sparkle ring inside is untouched (not
        // focusable/clickable), so its padding and motion are unchanged.
        logoBox.nextFocusDownId = R.id.holo_ring
        logoBox.nextFocusRightId = R.id.holo_about_box
        logoBox.nextFocusUpId = R.id.holo_logo_box
        logoBox.nextFocusLeftId = R.id.holo_logo_box
        logoBox.setOnClickListener { showKapil() }
        kapilOverlay.nextFocusUpId = R.id.holo_kapil_overlay
        kapilOverlay.nextFocusDownId = R.id.holo_kapil_overlay
        kapilOverlay.nextFocusLeftId = R.id.holo_kapil_overlay
        kapilOverlay.nextFocusRightId = R.id.holo_kapil_overlay
        kapilOverlay.setOnClickListener { closeKapil() }
        kapilOverlay.setOnKeyListener { _, code, e ->
            if (code == KeyEvent.KEYCODE_BACK) {
                if (e.action == KeyEvent.ACTION_DOWN) closeKapil()
                true
            } else false
        }

        // ABOUT badge: selectable exactly like the KAPIL logo (same focus
        // ring drawable); OK opens the blank round page over the shaded home.
        aboutBox.nextFocusDownId = R.id.holo_ring
        aboutBox.nextFocusLeftId = R.id.holo_ring
        aboutBox.nextFocusRightId = R.id.holo_about_box
        aboutBox.nextFocusUpId = R.id.holo_about_box
        aboutBox.setOnClickListener { showAbout() }
        aboutOverlay.nextFocusUpId = R.id.holo_about_overlay
        aboutOverlay.nextFocusDownId = R.id.holo_about_overlay
        aboutOverlay.nextFocusLeftId = R.id.holo_about_overlay
        aboutOverlay.nextFocusRightId = R.id.holo_about_overlay
        aboutOverlay.setOnClickListener { closeAbout() }
        aboutOverlay.setOnKeyListener { _, code, e ->
            if (code == KeyEvent.KEYCODE_BACK) {
                if (e.action == KeyEvent.ACTION_DOWN) closeAbout()
                true
            } else false
        }

        chip(chipPs5, R.drawable.ic_gamepad, PS_BLUE, "PLAYSTATION 5", { "${a.ps5?.port ?: ""} · OK TO SWITCH" }) {
            stars.warp()
            a.openPs5()
        }
        val more: TextView = root.findViewById(R.id.holo_chip_more)
        chip(more, R.drawable.ic_grid, CYAN, "MENU", { "ALL APPS · SETTINGS · THEME" }) { a.moreMenu(more) }
    }

    override fun render(focus: Int) {
        tiles = a.favs + listOfNotNull(a.addTile().takeIf { a.favs.size < Tiles.MAX_FAVS })
        ring.removeAllViews()
        cards = tiles.mapIndexed(::card)
        cards.forEach { ring.addView(it.view, FrameLayout.LayoutParams(a.dp(220), a.dp(124), Gravity.CENTER)) }
        idx = (if (focus >= 0) focus else idx).coerceIn(0, tiles.lastIndex)
        chipPs5.visibility = if (a.ps5 != null) View.VISIBLE else View.GONE
        chipPs5.text = "PS5 · ${a.ps5?.port ?: ""}".uppercase()
        ring.nextFocusDownId = if (a.ps5 != null) R.id.holo_chip_ps5 else R.id.holo_chip_more
        arrange(false)
        if (focus >= 0) ring.requestFocus()
        if (ring.isFocused) titleFor(tiles[idx])
    }

    override fun focusHome() {
        stopAboutVoice()
        a.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        creditsAnimator?.cancel()
        aboutCredits.scrollOffset = 0f
        kapilOverlay.visibility = View.GONE
        aboutOverlay.visibility = View.GONE
        // HOME pressed while an overlay is open lands here (onNewIntent),
        // not in closeKapil()/closeAbout(): restore the 0.35 dim those
        // overlays applied, exactly as the BACK-close paths do, so home
        // comes back at full brightness instead of staying dimmed.
        themeRootDim(1f, kapilOverlay)
        idx = 0
        ring.requestFocus()
        arrange(true)
        tiles.firstOrNull()?.let(::titleFor)
    }

    override fun start() {
        stars.poke()
        arrange(false)
    }

    override fun stop() {
        stars.pause()
        cards.forEach { it.shine.run(false) }
    }

    override fun resume() {
        if (!launching) return
        launching = false
        warp.alpha = 0f
        flash.alpha = 0f
        stars.calm()
        arrange(false)
    }

    override fun poke() { stars.poke(); brand.poke() }

    private fun showKapil() {
        if (kapilOverlay.visibility == View.VISIBLE) return
        aboutOverlay.visibility = View.GONE
        stopAboutVoice()
        a.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        kapilOverlay.visibility = View.VISIBLE
        kapilOverlay.alpha = 0f
        kapilOverlay.animate().alpha(1f).setDuration(180).start()
        kapilOverlay.requestFocus()
        themeRootDim(0.35f, kapilOverlay)
        // Shady backdrop: freeze the sparkle pulse and dim every home layer
        // behind the overlay so only the big round artwork stays in focus.
        // The overlay (sibling here) is excluded; closeKapil() restores 1f.
    }

    private fun closeKapil() {
        if (kapilOverlay.visibility != View.VISIBLE) return
        kapilOverlay.visibility = View.GONE
        logoBox.requestFocus()
        arrange(false)
        stars.poke()
        themeRootDim(1f, kapilOverlay)
    }

    private fun showAbout() {
        if (aboutOverlay.visibility == View.VISIBLE) return
        kapilOverlay.visibility = View.GONE
        // Keep the screen (and dream timer) awake while ABOUT is open so the
        // screensaver does not interrupt the looping credits/voiceover.
        // Cleared on every About close path below. No settings are changed.
        a.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        aboutOverlay.visibility = View.VISIBLE
        aboutOverlay.alpha = 0f
        aboutOverlay.animate().alpha(1f).setDuration(180).start()
        aboutOverlay.requestFocus()
        themeRootDim(0.35f, aboutOverlay)
        rollCredits()
        startAboutVoice()
    }

    // Natural male voiceover of the full credits (baked neural clip, res/raw).
    // Loops while ABOUT is open; stopped instantly on close/prog switch.
    private fun startAboutVoice() {
        stopAboutVoice()
        try {
            aboutVoice = MediaPlayer.create(a, R.raw.about_voice).apply {
                isLooping = false
                setVolume(1f, 1f)
                start()
            }
        } catch (e: Exception) {
            aboutVoice = null
        }
    }

    private fun stopAboutVoice() {
        try { aboutVoice?.stop() } catch (e: Exception) {}
        try { aboutVoice?.release() } catch (e: Exception) {}
        aboutVoice = null
    }

    // End-credits roll inside the fixed disc clip: lines start just inside
    // the bottom of the white circle and rise until the block is centred
    // in the middle of the circle. scrollOffset is applied inside
    // CircleText after clipping, so the circle itself never moves and the
    // text never appears below the disc / at the bottom of the display.
    private fun rollCredits() {
        creditsAnimator?.cancel()
        if (aboutCredits.width == 0) {
            aboutCredits.post { rollCredits() }
            return
        }
        val centreY = aboutCredits.height / 2f
        val startOffset = aboutCredits.discBottom() - centreY
        aboutCredits.scrollOffset = startOffset
        creditsAnimator = android.animation.ValueAnimator.ofFloat(startOffset, 0f).apply {
            duration = 4500
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { if (aboutOverlay.visibility == View.VISIBLE) aboutCredits.scrollOffset = it.animatedValue as Float }
            start()
        }
    }

    private fun closeAbout() {
        if (aboutOverlay.visibility != View.VISIBLE) return
        aboutOverlay.visibility = View.GONE
        a.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        creditsAnimator?.cancel()
        stopAboutVoice()
        aboutCredits.scrollOffset = 0f
        aboutBox.requestFocus()
        arrange(false)
        stars.poke()
        themeRootDim(1f, aboutOverlay)
    }

    private fun themeRootDim(alpha: Float, active: View) {
        // root is the merge FrameLayout passed in; its children are the home
        // layers plus both overlays and the warp/flash. Dim siblings of the
        // active overlay only (the other overlay is GONE anyway).
        val parent = active.parent as? ViewGroup ?: return
        for (i in 0 until parent.childCount) {
            val v = parent.getChildAt(i)
            if (v === active) continue
            if (v.id == R.id.holo_warp || v.id == R.id.holo_flash) continue
            if (v.id == R.id.holo_stars) { stars.pause(); continue }
            v.animate().alpha(alpha).setDuration(220).start()
        }
        if (alpha == 1f) {
            for (i in 0 until parent.childCount) {
                val v = parent.getChildAt(i)
                if (v !== active && v !== kapilOverlay && v !== aboutOverlay && v.id != R.id.holo_warp && v.id != R.id.holo_flash && v.id != R.id.holo_stars) v.alpha = 1f
            }
            stars.poke()
        }
    }

    private fun move(delta: Int) {
        val next = (idx + delta).coerceIn(0, tiles.lastIndex)
        if (next == idx) return
        idx = next
        arrange(true)
        titleFor(tiles[idx])
    }

    // Place cards on an arc around a centre behind the screen; perspective via scale.
    private fun arrange(animate: Boolean) {
        val on = ring.isFocused
        val r = a.dp(560).toFloat()
        val p = a.dp(950).toFloat()
        cards.forEachIndexed { i, card ->
            val d = i - idx
            val rad = Math.toRadians(d * STEP.toDouble())
            val depth = (r * (1 - cos(rad))).toFloat()
            val proj = p / (p + depth)
            val s = proj * if (d == 0) 1.08f else 0.86f
            val tx = (r * sin(rad)).toFloat() * proj
            val alpha = when (abs(d)) { 0 -> 1f; 1 -> 0.55f; 2 -> 0.22f; else -> 0f }
            val v = card.view
            v.translationZ = -depth
            if (animate) {
                v.animate().translationX(tx).scaleX(s).scaleY(s).rotationY(-d * STEP * 0.9f).alpha(alpha)
                    .setDuration(520).setInterpolator(ease).start()
            } else {
                v.animate().cancel()
                v.translationX = tx; v.scaleX = s; v.scaleY = s; v.rotationY = -d * STEP * 0.9f; v.alpha = alpha
            }
            card.tag.animate().alpha(if (d == 0 && on) 1f else 0f).setDuration(300).start()
            card.shine.run(d == 0 && on)
        }
        tiles.getOrNull(idx)?.let {
            val c = a.colour(it)
            cardGlow.set(c, 450)
            floor.set(c, 900)
        }
        cardGlowView.animate().alpha(if (on) 1f else 0.35f).setDuration(300).start()
    }

    private fun card(i: Int, t: Tile): Card {
        val c = a.colour(t)
        val shine = Shine()
        val inner = FrameLayout(a).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(withAlpha(c, 0x55), 0xE6060A16.toInt())).apply {
                cornerRadius = a.dp(18).toFloat()
                setStroke(a.dp(1.5f), withAlpha(c, 0xC8))
            }
            clipToOutline = true
            a.dp(3).let { setPadding(it, it, it, it) }
            foreground = shine
            addView(ImageView(a).apply {
                setImageDrawable(t.art)
                scaleType = if (t.crop) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
                if (!t.crop) a.dp(30).let { setPadding(it, it, it, it) }
                if (t.id == HomeActivity.ADD) imageTintList = ColorStateList.valueOf(CYAN)
                // The icon sits inset inside the rounded tile, so on its own it is a
                // sharp-cornered rectangle whose corners poke through the tile's
                // curve. Give the artwork its own rounded outline so it fits the
                // tile instead of cutting across the corner.
                val iconRadius = a.dp(15).toFloat()
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, iconRadius)
                    }
                }
                clipToOutline = true
            }, FrameLayout.LayoutParams(-1, -1))
        }
        val tag = TextView(a).apply {
            text = "%02d // %s".format(i + 1, t.port ?: if (t.id == HomeActivity.ADD) "NEW" else "APP")
            typeface = mono
            textSize = 9f
            letterSpacing = 0.25f
            setTextColor(blend(c, Color.WHITE, 0.4f))
            translationY = -a.dp(18).toFloat()
            alpha = 0f
        }
        val view = FrameLayout(a).apply {
            clipChildren = false
            outlineProvider = null
            cameraDistance = 12000 * a.resources.displayMetrics.density
            addView(inner, FrameLayout.LayoutParams(-1, -1))
            addView(tag, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START))
        }
        return Card(view, tag, shine)
    }

    private fun titleFor(t: Tile) {
        val sub = when {
            t.id == HomeActivity.ADD -> t.subtitle
            t.port != null -> "${t.port} · OK to switch"
            else -> a.getString(R.string.holo_launch)
        }
        show(t.label, sub, a.colour(t))
    }

    private fun show(name: String, sub: String, colour: Int) {
        val text = name.uppercase()
        if (title.text != text) {
            title.text = text
            title.alpha = 0f
            title.translationY = a.dp(14).toFloat()
            title.animate().alpha(1f).translationY(0f).setDuration(380).setInterpolator(ease).start()
        }
        title.setShadowLayer(a.dp(16).toFloat(), 0f, 0f, withAlpha(colour, 0xCC))
        hint.text = "▸ ${sub.uppercase()} ◂"
        tint.set(colour)
    }

    private fun chip(v: TextView, icon: Int, accent: Int, name: String, sub: () -> String, onClick: () -> Unit) {
        val cut = a.dp(7).toFloat()
        val line = a.dp(1).toFloat()
        v.typeface = mono
        v.background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), CutCorner(accent, accent, cut, line))
            addState(intArrayOf(), CutCorner(0x660A1E32, withAlpha(accent, 0x70), cut, line))
        }
        val fg = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
            intArrayOf(if (accent == PS_BLUE) Color.WHITE else 0xFF02121C.toInt(), blend(accent, Color.WHITE, 0.35f)),
        )
        v.setTextColor(fg)
        a.getDrawable(icon)!!.mutate().let {
            it.setBounds(0, 0, a.dp(14), a.dp(14))
            v.setCompoundDrawablesRelative(it, null, null, null)
        }
        v.compoundDrawableTintList = fg
        v.nextFocusUpId = R.id.holo_ring
        v.setOnClickListener { onClick() }
        v.onFocusChangeListener = View.OnFocusChangeListener { _, focused ->
            v.animate().translationY(if (focused) -a.dp(3).toFloat() else 0f).setDuration(200).setInterpolator(ease).start()
            if (focused) show(name, sub(), accent)
        }
    }

    private fun launch(t: Tile) {
        if (t.id == HomeActivity.ADD) return a.open(t)
        if (launching) return
        launching = true
        stars.warp()
        warp.text = a.getString(R.string.holo_engaging, t.label).uppercase()
        warp.animate().alpha(1f).setDuration(200).start()
        cards[idx].view.animate().scaleX(3f).scaleY(3f).alpha(0f).setDuration(420)
            .setInterpolator(AccelerateInterpolator()).start()
        flash.animate().alpha(0.7f).setStartDelay(220).setDuration(140).withEndAction {
            flash.animate().alpha(0f).setStartDelay(0).setDuration(300).start()
        }.start()
        ring.postDelayed({ a.open(t) }, 400)
    }

    private fun blend(c: Int, with: Int, t: Float) = Color.rgb(
        (Color.red(c) * (1 - t) + Color.red(with) * t).toInt(),
        (Color.green(c) * (1 - t) + Color.green(with) * t).toInt(),
        (Color.blue(c) * (1 - t) + Color.blue(with) * t).toInt(),
    )

    private companion object {
        const val STEP = 28f
        val CYAN = 0xFF7FE3FF.toInt()
        val PS_BLUE = 0xFF0A84FF.toInt()
        // Badge cyan sampled from the ABOUT "i" / kapil art; used to highlight
        // "MY CHIPPLI" in the credits. (18,178,196)
        val BADGE_CYAN = 0xFF12B2C4.toInt()
    }

    init {
        aboutCredits.text = highlightedCredits()
    }

    private fun highlightedCredits(): CharSequence {
        // Rewritten about credits — full text from start to end, rebuilt clean
        // so it shows correctly in the circular ABOUT disc.
        // "MY CHIPPLI" and "MY (PRAJJWAL LOTA)" are highlighted in badge cyan,
        // exactly like before; the rest stays badge navy.
        val full = "FOR YOU EDDY (MY CHIPPLI)\n\nINSPIRED BY BUILD FROM\nSACHIN SHUKLA\n\nTOTAL REVAMPED WITH\nNEW FEATURES WITH MY\n(PRAJJWAL LOTA) CREATIVITY\n\nDEVELOPED FROM MOBILE\nTERMINAL TERMUX USING\nFREEBUFF AND MULTIPLE AI\nAGENTS....\n\nHELPER - CHAT GPT\n\nTHANKS"
        val sb = SpannableStringBuilder(full)
        listOf("MY CHIPPLI", "(PRAJJWAL LOTA)").forEach { phrase ->
            val start = full.indexOf(phrase)
            if (start >= 0) {
                sb.setSpan(ForegroundColorSpan(BADGE_CYAN), start, start + phrase.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        return sb
    }
}
