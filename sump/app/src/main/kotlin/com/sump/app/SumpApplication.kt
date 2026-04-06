package com.sump.app

import android.app.Application
import com.sump.db.SumpDatabase

class SumpApplication : Application() {

    val database: SumpDatabase by lazy {
        SumpDatabase.getInstance(this)
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    companion object {
        lateinit var instance: SumpApplication
            private set
    }
}
