package com.my.greenlog

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.LinkedList

class GreenLogService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var logTextView: TextView
    private var isRunning = false
    private val logLines = LinkedList<String>()
    private val maxLines = 38
    private val handler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        setupOverlay()
        startReadingLogs()
    }

    private fun startForegroundNotification() {
        val channelId = "green_log_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "GreenLog Overlay",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("GreenLog активен")
            .setContentText("Поток логов выводится поверх экрана")
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .build()
        startForeground(1, notification)
    }

    private fun setupOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        logTextView = TextView(this).apply {
            setTextColor(Color.parseColor("#00FF00"))
            setBackgroundColor(Color.TRANSPARENT)
            textSize = 10f
            typeface = Typeface.MONOSPACE
            setShadowLayer(2f, 1f, 1f, Color.BLACK)
            setPadding(16, 60, 16, 16)
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        windowManager.addView(logTextView, params)
    }

    private fun startReadingLogs() {
        isRunning = true
        Thread {
            try {
                Runtime.getRuntime().exec("logcat -c").waitFor()
                val process = Runtime.getRuntime().exec("logcat -v time")
                val reader = BufferedReader(InputStreamReader(process.inputStream))

                var line: String?
                while (isRunning && reader.readLine().also { line = it } != null) {
                    val currentLine = line ?: continue
                    synchronized(logLines) {
                        logLines.add(currentLine)
                        if (logLines.size > maxLines) {
                            logLines.removeFirst()
                        }
                    }
                    val textToShow = synchronized(logLines) { logLines.joinToString("\n") }
                    handler.post {
                        if (isRunning) {
                            logTextView.text = textToShow
                        }
                    }
                }
                process.destroy()
            } catch (e: Exception) {
                handler.post {
                    logTextView.text = "Нет прав READ_LOGS.\nВыполните через ADB:\nadb shell pm grant com.my.greenlog android.permission.READ_LOGS"
                }
            }
        }.start()
    }

    override fun onDestroy() {
        isRunning = false
        if (::logTextView.isInitialized) {
            windowManager.removeView(logTextView)
        }
        super.onDestroy()
    }
}
