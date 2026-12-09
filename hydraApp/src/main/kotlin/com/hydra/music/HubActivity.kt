package com.hydra.music

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Selector de HyDra. Vistas por código, sin recursos: no depende de ningún R.
 * En Sketchware, MainActivity del proyecto abre esta actividad.
 */
class HubActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = dp(24)
        val root =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(pad, pad, pad, pad)
                setBackgroundColor(Color.BLACK)
            }
        root.addView(
            TextView(this).apply {
                text = "HyDra"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 34f)
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(32))
            },
        )
        root.addView(launcher("Metrolist", METROLIST_MAIN))
        root.addView(launcher("BitChord", BITCHORD_MAIN))
        setContentView(root)
    }

    private fun launcher(label: String, activityClass: String): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            layoutParams =
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(64)).apply {
                    topMargin = dp(12)
                }
            setOnClickListener {
                startActivity(Intent().setClassName(this@HubActivity, activityClass))
            }
        }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    companion object {
        const val METROLIST_MAIN = "com.metrolist.android.MainActivity"
        const val BITCHORD_MAIN = "com.music.bitchord.MainActivity"
    }
}
