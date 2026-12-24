/*
 * Home Cast adaptation and subsequent modifications (2026).
 * SPDX-License-Identifier: GPL-3.0-only
 * Existing copyright and license notices remain applicable.
 */

package io.github.litecast.tv

import android.content.Context
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import io.github.jqssun.airplay.R
import kotlin.math.roundToInt

internal class DisplayControls(context: Context) {
    private val prefs = context.getSharedPreferences("home_cast_display", Context.MODE_PRIVATE)
    var mode by mutableStateOf(prefs.getInt("mode",0).coerceIn(0,2))
    var open by mutableStateOf(false)
    var row by mutableStateOf(0)
    private val rates = listOf(.5f,.75f,1f,1.25f,1.5f,2f)
    fun handle(key: KeyEvent, speed: Float? = null, change: (Float)->Unit = {}): Boolean {
        if (!open) {
            if (key.keyCode != KeyEvent.KEYCODE_DPAD_UP) return false
            if (key.repeatCount == 0) { row = 0; open = true }
            return true
        }
        if (key.repeatCount > 0) return true
        when (key.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> row = 0
            KeyEvent.KEYCODE_DPAD_DOWN -> if (speed != null) row = 1
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                val step = if (key.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1
                if (row == 0 || speed == null) {
                    mode = (mode+3+step)%3
                    prefs.edit().putInt("mode",mode).apply()
                } else {
                    val index = rates.indices.minByOrNull { kotlin.math.abs(rates[it]-speed) } ?: 2
                    change(rates[(index+step).coerceIn(0,rates.lastIndex)])
                }
            }
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_MENU -> open=false
            else -> return false
        }
        return true
    }
}

@Composable internal fun rememberDisplay(): DisplayControls {
    val context = LocalContext.current
    return remember(context) { DisplayControls(context) }
}

internal fun displaySize(w:Int,h:Int,ratio:Float,mode:Int): Pair<Int,Int> {
    if (mode==2 || !ratio.isFinite() || ratio<=0 || w<=0 || h<=0) return w to h
    val byWidth = (ratio >= w.toFloat()/h) == (mode==0)
    return if (byWidth) w to (w/ratio).roundToInt().coerceIn(1,16382)
        else (h*ratio).roundToInt().coerceIn(1,16382) to h
}

internal fun screenSurface(aspect:Float, mode:Int) = Modifier.fillMaxSize().layout { measurable, bounds ->
    val w=bounds.maxWidth
    val h=bounds.maxHeight
    val (sw,sh)=displaySize(w,h,aspect,mode)
    val surface=measurable.measure(Constraints.fixed(sw,sh))
    layout(w,h) { surface.place((w-sw)/2,(h-sh)/2) }
}

@Composable internal fun BoxScope.DisplayPanel(control: DisplayControls, speed:Float?) {
    if (!control.open) return
    val label=stringResource(listOf(R.string.hc_fit,R.string.hc_crop,R.string.hc_stretch)[control.mode])
    Column(Modifier.align(Alignment.CenterEnd).padding(32.dp)
        .background(Tv.Surface,RoundedCornerShape(16.dp)).padding(20.dp),
        verticalArrangement=Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.hc_view)+"   ‹  "+label+"  ›",style=Tv.Body.copy(color=if(control.row==0) Tv.Focus else Tv.TextSecondary))
        if(speed!=null) Text(stringResource(R.string.hc_rate)+"   ‹  "+speed+"×  ›",style=Tv.Body.copy(color=if(control.row==1) Tv.Focus else Tv.TextSecondary))
        Text(stringResource(R.string.hc_controls),style=Tv.Caption)
    }
}
