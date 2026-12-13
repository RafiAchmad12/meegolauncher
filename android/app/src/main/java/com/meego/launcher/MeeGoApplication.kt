package com.meego.launcher

import android.app.Application
import com.meego.launcher.data.AppRepository
import com.meego.launcher.data.SystemController
import com.meego.launcher.engine.IconPackEngine
import com.meego.launcher.engine.ShizukuBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Shared process-wide singleton graph reusing ONE memory-bounded IconPackEngine, ONE AppRepository,
 * and ONE event-driven SystemController across Activities and Services.
 */
class MeeGoApplication : Application() {

    lateinit var appScope: CoroutineScope
        private set
    lateinit var appRepository: AppRepository
        private set
    lateinit var iconEngine: IconPackEngine
        private set
    lateinit var systemController: SystemController
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        appRepository = AppRepository(applicationContext, appScope)
        iconEngine = IconPackEngine(applicationContext)
        systemController = SystemController(applicationContext, appScope).apply {
            startObserving()
        }
        ShizukuBridge.init()
    }

    companion object {
        @Volatile
        lateinit var instance: MeeGoApplication
            private set
    }
}
