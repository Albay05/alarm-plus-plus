package com.albay.alarm.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.albay.alarm.R

/** Alarm çalarken ses + titreşim + tam ekran bildirimi yöneten foreground servis. */
class AlarmService : Service() {
    private var player: MediaPlayer? = null
    private val handler = Handler(android.os.Looper.getMainLooper())
    private var title = ""
    private var label = ""
    private var alarmId = -1L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISMISS -> stopRinging()
            ACTION_SNOOZE -> {
                AlarmScheduler.snooze(this, alarmId, title, label, SNOOZE_MINUTES)
                stopRinging()
            }
            else -> startRinging(intent)
        }
        return START_NOT_STICKY
    }

    private fun startRinging(intent: Intent?) {
        alarmId = intent?.getLongExtra(AlarmScheduler.EXTRA_ID, -1) ?: -1
        title = intent?.getStringExtra(AlarmScheduler.EXTRA_TITLE).orEmpty()
        label = intent?.getStringExtra(AlarmScheduler.EXTRA_LABEL).orEmpty()

        createChannel()
        val notification = buildNotification()
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, notification,
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0,
        )
        startSound()
        startVibration()
        // Kimse kapatmazsa sonsuza dek çalmasın
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ stopRinging() }, AUTO_STOP_MS)
    }

    private fun buildNotification(): Notification {
        val ringScreen = PendingIntent.getActivity(
            this, 0,
            Intent(this, AlarmRingActivity::class.java)
                .putExtra(AlarmScheduler.EXTRA_ID, alarmId)
                .putExtra(AlarmScheduler.EXTRA_TITLE, title)
                .putExtra(AlarmScheduler.EXTRA_LABEL, label)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title.ifBlank { getString(R.string.app_name) })
            .setContentText(label.ifBlank { getString(R.string.alarm_ringing) })
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setContentIntent(ringScreen)
            .setFullScreenIntent(ringScreen, true)
            .addAction(0, getString(R.string.snooze), servicePending(ACTION_SNOOZE, 1))
            .addAction(0, getString(R.string.dismiss), servicePending(ACTION_DISMISS, 2))
            .build()
    }

    private fun servicePending(action: String, requestCode: Int) = PendingIntent.getService(
        this, requestCode, Intent(this, AlarmService::class.java).setAction(action),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val channel = NotificationChannel(
            CHANNEL_ID, getString(R.string.alarm_channel), NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            setSound(null, null) // sesi MediaPlayer çalıyor
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun startSound() {
        player?.release()
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        player = try {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@AlarmService, uri)
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Alarm sesi çalınamadı", e)
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun startVibration() {
        val vibrator = getSystemService(Vibrator::class.java) ?: return
        val pattern = longArrayOf(0, 800, 600)
        if (Build.VERSION.SDK_INT >= 26) {
            vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0))
        } else {
            vibrator.vibrate(pattern, 0)
        }
    }

    private fun stopRinging() {
        handler.removeCallbacksAndMessages(null)
        player?.run { runCatching { stop() }; release() }
        player = null
        getSystemService(Vibrator::class.java)?.cancel()
        // Açık olan çalma ekranı kendini kapatsın
        sendBroadcast(Intent(ACTION_STOPPED).setPackage(packageName))
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        player?.release()
        player = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_DISMISS = "com.albay.alarm.DISMISS"
        const val ACTION_SNOOZE = "com.albay.alarm.SNOOZE"
        const val ACTION_STOPPED = "com.albay.alarm.STOPPED"
        const val SNOOZE_MINUTES = 10
        private const val AUTO_STOP_MS = 5 * 60_000L
        private const val CHANNEL_ID = "alarm_ring"
        private const val NOTIFICATION_ID = 1001
        private const val TAG = "AlarmService"

        fun ringIntent(context: Context, id: Long, title: String, label: String) =
            Intent(context, AlarmService::class.java)
                .putExtra(AlarmScheduler.EXTRA_ID, id)
                .putExtra(AlarmScheduler.EXTRA_TITLE, title)
                .putExtra(AlarmScheduler.EXTRA_LABEL, label)

        fun dismissIntent(context: Context) =
            Intent(context, AlarmService::class.java).setAction(ACTION_DISMISS)

        fun snoozeIntent(context: Context) =
            Intent(context, AlarmService::class.java).setAction(ACTION_SNOOZE)
    }
}
