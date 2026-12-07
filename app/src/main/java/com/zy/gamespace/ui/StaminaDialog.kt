package com.zy.gamespace.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.size
import com.zy.gamespace.ads.RewardAds
import com.zy.gamespace.core.Stamina

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

/** Stamina info + "watch an ad for +30" (rewarded interstitial, opt-in only). */
@Composable
fun StaminaDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val act = ctx.findActivity()
    val stamina by Stamina.state.collectAsState()
    val ad by RewardAds.state.collectAsState()
    LaunchedEffect(Unit) { act?.let { RewardAds.prepare(it) } }
    val full = stamina.value >= stamina.max

    GlassDialog(onDismiss, "Stamina") {
        StaminaBar(stamina.value, stamina.max, if (full) "Full" else "+1 in ${Stamina.fmt(stamina.nextInMs)} • full in ${Stamina.fmt(stamina.fullInMs)}")
        Spacer(Modifier.height(10.dp))
        Text(
            "Each PLAY uses ${Stamina.COST}. Stamina refills by itself (+1 every ${Stamina.REGEN_MS / 60000} min), " +
                "or watch a short ad to get +${Stamina.AD_REWARD} now.",
            color = GS.Dim, fontSize = 12.sp, lineHeight = 17.sp,
        )
        Spacer(Modifier.height(14.dp))
        GlassCard(Modifier.fillMaxWidth(), corner = 16.dp, accent = GS.Amber, highlight = !full) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                    Text("Watch ad  •  +${Stamina.AD_REWARD} ⚡", color = GS.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        when {
                            full -> "Stamina is already full"
                            ad == RewardAds.State.READY -> "Ready • you can skip, no reward then"
                            ad == RewardAds.State.LOADING -> "Loading ad…"
                            ad == RewardAds.State.FAILED -> "No ad available right now, try later"
                            else -> "Preparing…"
                        },
                        color = GS.Dim, fontSize = 11.sp,
                    )
                }
                if (ad == RewardAds.State.LOADING && !full) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = GS.Amber, strokeWidth = 2.dp)
                } else {
                    SmallButton(if (ad == RewardAds.State.FAILED) "RETRY" else "WATCH", enabled = !full && act != null) {
                        val a = act ?: return@SmallButton
                        if (ad == RewardAds.State.READY) RewardAds.show(a) { ok ->
                            ctx.toast(if (ok) "+${Stamina.AD_REWARD} stamina" else "Ad closed early, no reward")
                        } else RewardAds.prepare(a)
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            SmallButton("CLOSE", primary = false, onClick = onDismiss)
        }
    }
}
