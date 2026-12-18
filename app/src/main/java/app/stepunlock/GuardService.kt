package app.stepunlock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Foreground service. Every second (screen on): if the timer is running, it counts down; otherwise,
 * a blocked app in front is covered by a lock overlay. Websites are blocked by the VPN.
 */
class GuardService : Service() {
    companion object { @Volatile var running = false }

    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var pkg = ""
    private var lastTs = 0L

    private var overlay: View? = null
    private var overlayTitle: TextView? = null
    private var overlayInfo: TextView? = null
    private var overlayStart: Button? = null

    private val ticker = object : Runnable {
        override fun run() { onTick(); handler.postDelayed(this, 1000) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startAsForeground()
        if (!running) {
            running = true
            handler.post(ticker)
            // Steps can only be read when Health Connect allows it; failures are ignored.
            scope.launch {
                while (true) {
                    try { StepRepository.sync(this@GuardService) } catch (_: Exception) { }
                    delay(30_000)
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacks(ticker)
        scope.cancel()
        hideOverlay()
        super.onDestroy()
    }

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("guard", "StepUnlock", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "guard")
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle("StepUnlock is running")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
    }

    @Suppress("DEPRECATION")
    private fun pollForeground() {
        val usm = getSystemService(UsageStatsManager::class.java)
        val now = System.currentTimeMillis()
        if (lastTs == 0L) lastTs = now - 2 * 3600_000L
        val events = usm.queryEvents(lastTs, now)
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            when (e.eventType) {
                UsageEvents.Event.MOVE_TO_FOREGROUND -> pkg = e.packageName
                UsageEvents.Event.MOVE_TO_BACKGROUND -> if (e.packageName == pkg) pkg = ""
            }
        }
        lastTs = now - 1000 // replaying the last second is harmless
    }

    private fun onTick() {
        val pm = getSystemService(PowerManager::class.java)
        if (!pm.isInteractive) { hideOverlay(); return } // the timer pauses while the screen is off
        pollForeground()
        if (Wallet.isRunning(this)) {
            hideOverlay()
            Wallet.consume(this, 1)
            return
        }
        if (pkg in Targets.apps(this)) showOverlay() else hideOverlay()
    }

    private fun updateOverlayText() {
        val bal = Wallet.balanceSec(this)
        if (bal > 0) {
            overlayTitle?.text = "Timer stopped"
            overlayInfo?.text = "${bal / 60} min ${bal % 60} s saved"
            overlayStart?.visibility = View.VISIBLE
        } else {
            overlayTitle?.text = "Out of time"
            overlayInfo?.text = "Walk ${Wallet.stepsToNext(this)} more steps\nto earn 1 minute."
            overlayStart?.visibility = View.GONE
        }
    }

    private fun showOverlay() {
        if (overlay != null) { updateOverlayText(); return }
        if (!Settings.canDrawOverlays(this)) return

        val title = TextView(this).apply {
            textSize = 32f; setTextColor(Color.WHITE); gravity = Gravity.CENTER
        }
        val info = TextView(this).apply {
            textSize = 18f; setTextColor(Color.LTGRAY); gravity = Gravity.CENTER; setPadding(0, 32, 0, 64)
        }
        val start = Button(this).apply {
            text = "Start timer"
            setOnClickListener { Wallet.start(this@GuardService) }
        }
        val home = Button(this).apply {
            text = "Go home"
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        val open = Button(this).apply {
            text = "Open StepUnlock"
            setOnClickListener {
                startActivity(Intent(this@GuardService, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        val view = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#111111")); setPadding(64, 64, 64, 64)
            addView(title); addView(info); addView(start); addView(home); addView(open)
        }
        val lp = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE,
        )
        try {
            getSystemService(WindowManager::class.java).addView(view, lp)
            overlay = view; overlayTitle = title; overlayInfo = info; overlayStart = start
            updateOverlayText()
        } catch (_: Exception) { }
    }

    private fun hideOverlay() {
        val v = overlay ?: return
        try { getSystemService(WindowManager::class.java).removeView(v) } catch (_: Exception) { }
        overlay = null; overlayTitle = null; overlayInfo = null; overlayStart = null
    }
}
