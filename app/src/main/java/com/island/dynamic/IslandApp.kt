package com.island.dynamic

import android.app.Application
import com.island.dynamic.data.IslandSettings

class IslandApp : Application() {
    override fun onCreate() {
        super.onCreate()
        IslandSettings.init(this)
    }
}
