package com.meego.launcher

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.meego.launcher.data.AppRepository
import com.meego.launcher.data.SystemController
import com.meego.launcher.engine.IconPackEngine
import com.meego.launcher.engine.ShizukuBridge
import com.meego.launcher.service.MeeGoSystemOverlayService
import com.meego.launcher.ui.home.MainActivity
import com.meego.launcher.ui.lock.MeeGoLockActivity
import com.meego.launcher.ui.settings.MeeGoPreferences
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

    private val bankingSafeScreenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != Intent.ACTION_SCREEN_OFF) return
            if (MeeGoSystemOverlayService.isServiceActive.value) return
            if (!MeeGoPreferences.isLockOnWakeEnabled(this@MeeGoApplication)) return
            if (!MainActivity.wasRecentlyForeground()) return

            runCatching {
                startActivity(
                    Intent(this@MeeGoApplication, MeeGoLockActivity::class.java).apply {
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                Intent.FLAG_ACTIVITY_NO_ANIMATION,
                        )
                        putExtra(MeeGoLockActivity.EXTRA_IS_PREVIEW, false)
                    },
                )
            }
        }
    }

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

        runCatching {
            ContextCompat.registerReceiver(
                this,
                bankingSafeScreenReceiver,
                IntentFilter(Intent.ACTION_SCREEN_OFF),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
    }

    companion object {
        @Volatile
        lateinit var instance: MeeGoApplication
            private set
    }
}
