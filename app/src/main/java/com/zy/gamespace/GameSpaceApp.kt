package com.zy.gamespace

import android.app.Application
import com.zy.gamespace.core.Prefs
import com.zy.gamespace.core.Stamina
import com.zy.gamespace.service.Notifs
import com.zy.gamespace.shell.ShellManager

class GameSpaceApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        Stamina.refresh()
        Notifs.createChannels(this)
        ShellManager.init(this)
    }
}
