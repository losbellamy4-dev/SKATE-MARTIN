package com.skatemartin.app

import android.app.Application
import android.content.Context
import com.skatemartin.app.audio.Haptics
import com.skatemartin.app.audio.SoundFx
import com.skatemartin.app.data.AppDatabase
import com.skatemartin.app.data.ProfileRepository
import com.skatemartin.app.data.SettingsRepository
import com.skatemartin.app.data.TraceStore
import com.skatemartin.app.game.GameController
import com.skatemartin.app.sensors.SensorController

/** Manual dependency container (small app: no DI framework needed). */
class AppContainer(context: Context) {
    val db: AppDatabase by lazy { AppDatabase.create(context) }
    val settings = SettingsRepository(context)
    val profile by lazy { ProfileRepository(db) }
    val sensors = SensorController(context)
    val haptics = Haptics(context)
    val sfx by lazy { SoundFx() }
    val traces = TraceStore(context)
    val game by lazy { GameController(sensors, sfx, haptics).also { g -> g.traceSink = { t -> traces.save(t).absolutePath } } }
}

class SkateApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
