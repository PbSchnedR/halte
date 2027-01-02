package app.halte.shorts

import android.accessibilityservice.AccessibilityService
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import app.halte.R

/**
 * Plain panels drawn over parts of another app. Main thread only.
 * Made of ordinary views: Compose needs an activity around it, and a service has none.
 */
class Covers(private val service: AccessibilityService, private val onFollowing: () -> Unit) {
    private class Panel(val view: View, var area: Rect, val look: String)

    private val windows get() = service.getSystemService(WindowManager::class.java)
    private val panels = HashMap<Spot.Kind, Panel>()

    val visible: Boolean get() = panels.isNotEmpty()

    fun clear() {
        panels.values.forEach { runCatching { windows.removeView(it.view) } }
        panels.clear()
    }

    fun show(pkg: String, spots: List<Spot>) {
        val look = "$pkg|$dark"
        panels.keys.filter { kind -> spots.none { it.kind == kind } || panels[kind]?.look != look }.forEach { kind ->
            panels.remove(kind)?.let { windows.removeView(it.view) }
        }
        spots.forEach { spot ->
            val panel = panels[spot.kind]
            if (panel == null) {
                val view = when (spot.kind) {
                    Spot.Kind.TAB -> tabCover(pkg)
                    Spot.Kind.FEED -> message(
                        "Le fil suggéré est masqué",
                        "Les stories, les messages et les profils marchent comme d'habitude.",
                        "Voir mes abonnements",
                    )
                    Spot.Kind.EXPLORE -> message(
                        "Explorer est masqué", "Touche la recherche en haut pour trouver quelqu'un.", null,
                    )
                }
                windows.addView(view, params(spot.area))
                panels[spot.kind] = Panel(view, Rect(spot.area), look)
            } else if (panel.area != spot.area) {
                panel.area = Rect(spot.area)
                windows.updateViewLayout(panel.view, params(spot.area))
            }
        }
    }

    private val dark: Boolean
        get() = service.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    private fun params(area: Rect) = WindowManager.LayoutParams(
        area.width(), area.height(), area.left, area.top,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        // Never takes the keyboard, and lets everything around it through.
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        title = "Halte"
        // Positions are counted from the very top of the screen, notch included.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    /** As close as possible to the app's own bar. Taps stop here. */
    private fun tabCover(pkg: String) = View(service).apply {
        setBackgroundColor(
            when {
                !dark -> 0xFFFFFFFF.toInt()
                pkg == "com.google.android.youtube" -> 0xFF0F0F0F.toInt()
                else -> 0xFF0C1014.toInt()
            }
        )
        isClickable = true
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun message(title: String, detail: String, button: String?): View {
        // Same colours as Theme.kt.
        val page = if (dark) 0xFF0C1F29.toInt() else 0xFFEAF3F6.toInt()
        val ink = if (dark) 0xFFE9F4F7.toInt() else 0xFF10303F.toInt()
        val muted = if (dark) 0xFFA9C2CC.toInt() else 0xFF48636F.toInt()
        val primary = if (dark) 0xFF7FD0E3.toInt() else 0xFF0B5C73.toInt()
        val onPrimary = if (dark) 0xFF06303D.toInt() else 0xFFFCFEFF.toInt()

        val column = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(20), dp(28), dp(20))
            addView(text(title, 24f, ink, R.font.bricolage, 800))
            addView(text(detail, 16f, muted, R.font.outfit, 400), spaced(8))
            if (button != null) {
                addView(text(button, 16f, onPrimary, R.font.outfit, 600).apply {
                    val pill = GradientDrawable().apply { setColor(primary); cornerRadius = dp(28).toFloat() }
                    background = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), pill, null)
                    minHeight = dp(56)
                    setPadding(dp(28), dp(12), dp(28), dp(12))
                    isClickable = true
                    setOnClickListener { onFollowing() }
                }, spaced(20))
            }
        }
        return ScrollView(service).apply {
            isFillViewport = true
            isClickable = true
            setBackgroundColor(page)
            addView(column)
        }
    }

    private fun text(value: String, size: Float, color: Int, font: Int, weight: Int) = TextView(service).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(color)
        gravity = Gravity.CENTER
        typeface = ResourcesCompat.getFont(service, font)
        fontVariationSettings = "'wght' $weight"
    }

    private fun spaced(top: Int) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
    ).apply { topMargin = dp(top) }

    private fun dp(value: Int) = (value * service.resources.displayMetrics.density).toInt()
}
