package com.sintonia.iptv

import android.app.ActivityManager
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sintonia.iptv.ui.navigation.SintoniaAppShell
import com.sintonia.iptv.ui.theme.SintoniaTheme
import dagger.hilt.android.AndroidEntryPoint

object DeviceProfileDetector {
    fun isTv(context: Context): Boolean {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val isTvMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        val pm = context.packageManager
        val isFireTv = pm.hasSystemFeature("amazon.hardware.fire_tv")
        val hasLeanback = pm.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        val hasTouch = pm.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
        return isTvMode || isFireTv || (hasLeanback && !hasTouch)
    }

    fun isFireTv(context: Context): Boolean =
        context.packageManager.hasSystemFeature("amazon.hardware.fire_tv") ||
            (Build.MANUFACTURER.equals("Amazon", ignoreCase = true) && isTv(context))

    fun isLowPerfDevice(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = am?.isLowRamDevice == true
        val memClassMb = am?.memoryClass ?: 256
        val totalRamBytes = if (am != null) {
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            memInfo.totalMem
        } else 0L
        return isLowPerfHardware(
            isTv = isTv(context),
            isFireTv = isFireTv(context),
            isLowRamDevice = isLowRam,
            memoryClassMb = memClassMb,
            totalRamBytes = totalRamBytes,
            cpuCores = Runtime.getRuntime().availableProcessors()
        )
    }

    /**
     * Pure hardware classifier: identifies Android TV sticks (Mi TV Stick, Chromecast w/ Google TV,
     * Fire TV Stick, Onn, Amlogic/Rockchip boxes with <= 2.5GB RAM or <= 4 CPU cores) while keeping
     * modern phones/tablets at full fidelity.
     */
    internal fun isLowPerfHardware(
        isTv: Boolean,
        isFireTv: Boolean,
        isLowRamDevice: Boolean,
        memoryClassMb: Int,
        totalRamBytes: Long,
        cpuCores: Int
    ): Boolean {
        if (isLowRamDevice || isFireTv || memoryClassMb <= 192) return true
        if (totalRamBytes in 1L..LOW_RAM_THRESHOLD_BYTES) return true
        if (isTv && cpuCores <= 4) return true
        return false
    }

    private const val LOW_RAM_THRESHOLD_BYTES = 2_650_000_000L // ~2.5 GB
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private var pendingReminderId by mutableStateOf<Long?>(null)

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)

        val isTv = DeviceProfileDetector.isTv(this)
        val isLowPerf = DeviceProfileDetector.isLowPerfDevice(this)

        setContent {
            val sizeClass = calculateWindowSizeClass(this)
            SintoniaTheme(isTv = isTv, isLowPerf = isLowPerf) {
                SintoniaAppShell(
                    widthSizeClass = sizeClass.widthSizeClass,
                    pendingReminderId = pendingReminderId,
                    onConsumedReminder = { pendingReminderId = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val reminderId = intent?.getLongExtra(EXTRA_OPEN_REMINDER_ID, -1L) ?: -1L
        if (reminderId > 0L) {
            pendingReminderId = reminderId
        }
    }

    companion object {
        const val EXTRA_OPEN_REMINDER_ID = "open_reminder_id"
    }
}
