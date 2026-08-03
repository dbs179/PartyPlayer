package com.swinefeld.partyplayer

import android.app.Application
import com.swinefeld.partyplayer.dj.HaCredentialsImport

class PartyPlayerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ServiceLocator.init(this)
        ServiceLocator.settings.migrateNeverEndingSetDefaults()
        HaCredentialsImport.maybeImport(this, ServiceLocator.settings)
    }
}
