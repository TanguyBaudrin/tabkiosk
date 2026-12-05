package com.tanguy.tabkiosk.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.tanguy.tabkiosk.core.Profile
import com.tanguy.tabkiosk.core.Shortcut
import com.tanguy.tabkiosk.core.Shortcuts

/**
 * FEAT-031: vertical bar of up to [Shortcuts.COUNT] buttons on the left of the kiosk,
 * centred, plus the profile button at the bottom (FEAT-034). Hidden (GONE) when there is
 * neither a shortcut nor a user profile. Main thread only.
 */
class ShortcutBar(
    context: Context,
    private val favicons: FaviconCache,
    private val onProfile: () -> Unit,
    private val onPick: (Shortcut) -> Unit,
) : LinearLayout(context) {

    private class Item(val shortcut: Shortcut, val origin: String?, val view: View, val icon: ImageView, val letter: TextView)

    private val items = ArrayList<Item>()
    private var bound: List<Shortcut>? = null
    private var boundProfile: Profile? = null
    private var activeUrl: String? = null

    /** Shortcuts, centred in the remaining height (clear of the settings hotspot). */
    private val list = LinearLayout(context).apply {
        orientation = VERTICAL
        gravity = Gravity.CENTER_VERTICAL
    }

    /** FEAT-034: profile button, at the bottom. */
    private val profileSlot = LinearLayout(context).apply { orientation = VERTICAL }

    init {
        orientation = VERTICAL
        setBackgroundColor(BAR_COLOR)
        visibility = GONE
        addView(list, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(profileSlot, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    /**
     * Rebuilds only what changed (called on every resume). [profile] is the active profile,
     * or null when no user profile exists (no profile button).
     */
    fun bind(shortcuts: List<Shortcut>, profile: Profile?) {
        if (shortcuts != bound) {
            bound = shortcuts
            list.removeAllViews()
            items.clear()
            for (shortcut in shortcuts) addItem(shortcut)
            setActive(activeUrl)
        }
        if (profile != boundProfile) {
            boundProfile = profile
            profileSlot.removeAllViews()
            if (profile != null) addProfileButton(profile)
        }
        visibility = if (shortcuts.isEmpty() && profile == null) GONE else VISIBLE
    }

    private fun addProfileButton(profile: Profile) {
        val cell = cell(profile.name)
        val letter = letter(Shortcuts.initial(profile.name, ""), PROFILE_COLOR)
        cell.addView(letter, LayoutParams(dp(ICON_DP), dp(ICON_DP)))
        cell.addView(label(profile.name), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        cell.setOnClickListener { onProfile() }
        val params = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        params.setMargins(dp(4), dp(4), dp(4), dp(8))
        profileSlot.addView(cell, params)
    }

    /** Highlights the button whose origin matches [url]. */
    fun setActive(url: String?) {
        activeUrl = url
        val origin = Shortcuts.originOf(url)
        val exact = items.firstOrNull { it.shortcut.url == url }
        val match = exact ?: items.firstOrNull { origin != null && it.origin == origin }
        for (item in items) item.view.background = background(item === match)
    }

    /** Icon reported by the WebView: applied to the buttons of the same origin. */
    fun onPageIcon(url: String?, icon: Bitmap) {
        val origin = Shortcuts.originOf(url) ?: return
        val targets = items.filter { it.origin == origin }
        if (targets.isEmpty()) return
        favicons.store(url!!, icon)
        targets.forEach { show(it, icon) }
    }

    private fun addItem(shortcut: Shortcut) {
        val cell = cell(shortcut.label.ifBlank { Shortcuts.originOf(shortcut.url) ?: shortcut.url })
        val frame = FrameLayout(context)
        val icon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            visibility = GONE
        }
        val letter = letter(Shortcuts.initial(shortcut.label, shortcut.url), LETTER_COLOR)
        frame.addView(letter, FrameLayout.LayoutParams(dp(ICON_DP), dp(ICON_DP)))
        frame.addView(icon, FrameLayout.LayoutParams(dp(ICON_DP), dp(ICON_DP)))
        cell.addView(frame, LayoutParams(dp(ICON_DP), dp(ICON_DP)))
        if (shortcut.label.isNotBlank()) {
            cell.addView(label(shortcut.label), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        val params = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        params.setMargins(dp(4), dp(4), dp(4), dp(4))
        list.addView(cell, params)

        val item = Item(shortcut, Shortcuts.originOf(shortcut.url), cell, icon, letter)
        items.add(item)
        cell.setOnClickListener { onPick(shortcut) }
        val cached = favicons.load(shortcut.url) { fresh ->
            if (items.contains(item)) show(item, fresh)
        }
        if (cached != null) show(item, cached)
    }

    private fun cell(description: String) = LinearLayout(context).apply {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(4), dp(8), dp(4), dp(8))
        isClickable = true
        isFocusable = true
        contentDescription = description
        background = background(false)
    }

    private fun letter(initial: String, color: Int) = TextView(context).apply {
        text = initial
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
    }

    private fun label(value: String) = TextView(context).apply {
        text = value
        setTextColor(LABEL_COLOR)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        gravity = Gravity.CENTER
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setPadding(0, dp(4), 0, 0)
    }

    private fun show(item: Item, bitmap: Bitmap) {
        item.icon.setImageBitmap(bitmap)
        item.icon.visibility = VISIBLE
        item.letter.visibility = GONE
    }

    private fun background(selected: Boolean) = GradientDrawable().apply {
        cornerRadius = dp(10).toFloat()
        setColor(if (selected) ACTIVE_COLOR else Color.TRANSPARENT)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val WIDTH_DP = 72
        private const val ICON_DP = 40
        private val BAR_COLOR = 0xFF111827.toInt()
        private val ACTIVE_COLOR = 0xFF374151.toInt()
        private val LETTER_COLOR = 0xFF4B5563.toInt()
        private val LABEL_COLOR = 0xFFD1D5DB.toInt()
        private val PROFILE_COLOR = 0xFF2563EB.toInt()
    }
}
