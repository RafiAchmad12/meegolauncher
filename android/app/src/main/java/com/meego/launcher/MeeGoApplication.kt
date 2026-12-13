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
 * Shared process-wide singleton graph so MainActivity, MeeGoLockActivity, and
 * MeeGoSystemOverlayService reuse ONE warm IconPackEngine RAM cache and ONE AppRepository
 * without re-querying PackageManager on every lock/wake cycle.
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
        systemController = SystemController(applicationContext)
        ShizukuBridge.init()
    }

    companion object {
        @Volatile
        lateinit var instance: MeeGoApplication
            private set
    }
}
