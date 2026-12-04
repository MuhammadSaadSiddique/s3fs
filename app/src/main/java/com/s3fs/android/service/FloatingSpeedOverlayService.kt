package com.s3fs.android.service

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.s3fs.android.MainActivity
import com.s3fs.android.S3fsApplication
import com.s3fs.android.util.Formatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class FloatingSpeedOverlayService : Service() {

    companion object {
        fun start(context: Context) {
            if (Settings.canDrawOverlays(context)) {
                context.startService(Intent(context, FloatingSpeedOverlayService::class.java))
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingSpeedOverlayService::class.java))
        }
    }

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var speedTextView: TextView? = null
    private var subTextView: TextView? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6101B29"))
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), Color.parseColor("#FF00D2B8"))
            }
        }

        val titleView = TextView(this).apply {
            text = "S3FS Live"
            setTextColor(Color.parseColor("#FF00D2B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            paint.isFakeBoldText = true
        }
        val speedTv = TextView(this).apply {
            text = "↑ 0 B/s  ↓ 0 B/s"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            paint.isFakeBoldText = true
        }
        val subTv = TextView(this).apply {
            text = "Idle"
            setTextColor(Color.parseColor("#B0C4DE"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
        }

        container.addView(titleView)
        container.addView(speedTv)
        container.addView(subTv)

        speedTextView = speedTv
        subTextView = subTv
        overlayView = container

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16)
            y = dp(120)
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (kotlin.math.abs(dx) > 6 || kotlin.math.abs(dy) > 6) moved = true
                    params.x = initialX + dx
                    params.y = initialY + dy
                    windowManager?.updateViewLayout(container, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        val open = Intent(this, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        }
                        startActivity(open)
                    }
                    true
                }
                else -> false
            }
        }

        windowManager?.addView(container, params)

        val app = application as S3fsApplication
        scope.launch {
            combine(
                app.transferEngine.totalRealtimeUpBps,
                app.transferEngine.totalRealtimeDownBps,
                app.transferEngine.transfers,
                app.networkMonitor.status
            ) { up, down, items, net ->
                val activeCount = items.count { it.status.isActive }
                Triple("↑ ${Formatters.formatSpeed(up)}  ↓ ${Formatters.formatSpeed(down)}", activeCount, net.profile.label)
            }.collect { (speedLine, activeCount, netLabel) ->
                speedTextView?.text = speedLine
                subTextView?.text = if (activeCount > 0) "$activeCount active • $netLabel" else "Idle • $netLabel"
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        overlayView?.let { runCatching { windowManager?.removeView(it) } }
        overlayView = null
        super.onDestroy()
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }
}
