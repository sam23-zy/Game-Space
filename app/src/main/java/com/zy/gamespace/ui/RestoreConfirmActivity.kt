package com.zy.gamespace.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zy.gamespace.service.BoostSession
import com.zy.gamespace.service.GameBoostService
import com.zy.gamespace.service.SessionState

/** Transparent screen opened by the notification's RESTORE button: asks before resetting and closing the game. */
class RestoreConfirmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            GameSpaceTheme {
                val s by BoostSession.state.collectAsState()
                val active = s as? SessionState.Active
                GlassDialog({ finish() }, "Restore & exit game?") {
                    Text(
                        if (active != null)
                            "All ${active.features.count { it.ok }} active features will be reset to their original values and ${active.label} will be closed."
                        else "No game session is active right now.",
                        color = GS.Dim, fontSize = 13.sp, lineHeight = 18.sp,
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        SmallButton("CANCEL", primary = false) { finish() }
                        Spacer(Modifier.width(8.dp))
                        SmallButton("RESTORE", enabled = active != null) {
                            GameBoostService.restore(this@RestoreConfirmActivity)
                            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            finish()
                        }
                    }
                }
            }
        }
    }
}
