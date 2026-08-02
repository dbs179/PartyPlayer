package com.swinefeld.partyplayer

import android.app.Application

class PartyPlayerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ServiceLocator.init(this)
    }
}
