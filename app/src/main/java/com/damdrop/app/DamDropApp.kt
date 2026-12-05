package com.damdrop.app

import android.app.Application
import com.damdrop.app.ui.share.ShareHelper
import com.damdrop.app.worker.Notifications
import com.damdrop.app.worker.WorkScheduler

class DamDropApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // one periodic worker; WorkManager KEEP prevents duplicates; persists across restart/boot.
        WorkScheduler.schedule(this)
        Notifications.ensureChannel(this)
        // Features 02/15: PNGs generated for the Sharesheet live only in
        // cache/shared; clear yesterday's files on the next app start.
        ShareHelper.cleanupOldCards(this)
    }
}
