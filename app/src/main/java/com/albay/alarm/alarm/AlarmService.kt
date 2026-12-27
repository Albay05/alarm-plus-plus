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
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.albay.alarm.R

/** Alarm çalarken ses + titreşim + tam ekran bildirimi yöneten foreground servis. */
class AlarmService : Service() {
    private var player: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { /* alarm odağı bırakmaz */ }
    private val handler = Handler(Looper.getMainLooper())

    private var isRinging = false
    private var currentAlarmId = -1L
    private var currentTitle = ""
    private var currentLabel = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent.action) {
            ACTION_DISMISS -> {
                val targetId = intent.getLongExtra(AlarmScheduler.EXTRA_ID, -1L)
                if (targetId == -1L || currentAlarmId == -1L || targetId == currentAlarmId) {
                    stopRinging()
                }
            }
            ACTION_SNOOZE -> {
                val snoozeId = intent.getLongExtra(AlarmScheduler.EXTRA_ID, currentAlarmId)
                val snoozeTitle = intent.getStringExtra(AlarmScheduler.EXTRA_TITLE) ?: currentTitle
                val snoozeLabel = intent.getStringExtra(AlarmScheduler.EXTRA_LABEL) ?: currentLabel
                if (snoozeId != -1L) {
                    AlarmScheduler.snooze(this, snoozeId, snoozeTitle, snoozeLabel, SNOOZE_MINUTES)
                }
                if (currentAlarmId == -1L || snoozeId == currentAlarmId) {
                    stopRinging()
                }
            }
            else -> startRinging(intent)
        }
        return START_NOT_STICKY
    }

    private fun startRinging(intent: Intent) {
        currentAlarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ID, -1L)
        currentTitle = intent.getStringExtra(AlarmScheduler.EXTRA_TITLE).orEmpty()
        currentLabel = intent.getStringExtra(AlarmScheduler.EXTRA_LABEL).orEmpty()
        isRinging = true

        acquireWakeLock()
        createChannel()
        val notification = buildNotification(currentAlarmId, currentTitle, currentLabel)
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            } else {
                0
            },
        )
        startSound()
        startVibration()

        // Kimse kapatmazsa sonsuza dek çalmasın
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ stopRinging() }, AUTO_STOP_MS)
    }

    private fun buildNotification(alarmId: Long, title: String, label: String): Notification {
        val ringScreen = PendingIntent.getActivity(
            this,
            0,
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
            .addAction(0, getString(R.string.snooze), servicePending(ACTION_SNOOZE, 1, alarmId, title, label))
            .addAction(0, getString(R.string.dismiss), servicePending(ACTION_DISMISS, 2, alarmId, title, label))
            .build()
    }

    private fun servicePending(
        action: String,
        requestCode: Int,
        alarmId: Long,
        title: String,
        label: String,
    ) = PendingIntent.getService(
        this,
        requestCode,
        Intent(this, AlarmService::class.java)
            .setAction(action)
            .putExtra(AlarmScheduler.EXTRA_ID, alarmId)
            .putExtra(AlarmScheduler.EXTRA_TITLE, title)
            .putExtra(AlarmScheduler.EXTRA_LABEL, label),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.alarm_channel),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            setSound(null, null) // sesi MediaPlayer çalıyor
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun startSound() {
        stopSound()
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        if (uri == null) {
            Log.e(TAG, "Kullanılabilir varsayılan alarm sesi bulunamadı")
            return
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        requestAudioFocus(audioAttributes)

        val mp = MediaPlayer()
        try {
            mp.setAudioAttributes(audioAttributes)
            mp.setDataSource(this, uri)
            mp.isLooping = true
            mp.setOnPreparedListener { prepared ->
                if (isRinging && player === prepared) {
                    prepared.start()
                } else {
                    prepared.release()
                }
            }
            mp.setOnErrorListener { failed, what, extra ->
                Log.e(TAG, "MediaPlayer hatası: what=$what extra=$extra")
                if (player === failed) player = null
                runCatching { failed.release() }
                true
            }
            player = mp
            mp.prepareAsync()
        } catch (e: Exception) {
            Log.e(TAG, "Alarm sesi çalınamadı", e)
            if (player === mp) player = null
            runCatching { mp.release() }
        }
    }

    private fun stopSound() {
        player?.run {
            setOnPreparedListener(null)
            setOnErrorListener(null)
            runCatching { stop() }
            runCatching { reset() }
            release()
        }
        player = null
    }

    private fun requestAudioFocus(audioAttributes: AudioAttributes) {
        val am = getSystemService(AudioManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            abandonAudioFocus()
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(audioAttributes)
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener(focusChangeListener)
                .build()
            audioFocusRequest = request
            am.requestAudioFocus(request)
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(
                focusChangeListener,
                AudioManager.STREAM_ALARM,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT,
            )
        }
    }

    private fun abandonAudioFocus() {
        val am = getSystemService(AudioManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
            audioFocusRequest = null
        } else {
            @Suppress("DEPRECATION")
            am.abandonAudioFocus(focusChangeListener)
        }
    }

    @Suppress("DEPRECATION")
    private fun getVibrator(): Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        getSystemService(VibratorManager::class.java)?.defaultVibrator
    } else {
        getSystemService(Vibrator::class.java)
    }

    @Suppress("DEPRECATION")
    private fun startVibration() {
        val vibrator = getVibrator() ?: return
        if (!vibrator.hasVibrator()) return
        val pattern = longArrayOf(0, 800, 600)
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build()
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0), attrs)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> {
                val audioAttrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, 0), audioAttrs)
            }
            else -> vibrator.vibrate(pattern, 0)
        }
    }

    private fun acquireWakeLock() {
        releaseWakeLock()
        val pm = getSystemService(PowerManager::class.java) ?: return
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "$packageName:AlarmRingWakeLock",
        ).apply {
            setReferenceCounted(false)
            acquire(AUTO_STOP_MS + 10_000L)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    private fun releaseResources() {
        isRinging = false
        handler.removeCallbacksAndMessages(null)
        stopSound()
        getVibrator()?.cancel()
        abandonAudioFocus()
        releaseWakeLock()
    }

    private fun stopRinging() {
        releaseResources()
        currentAlarmId = -1L
        currentTitle = ""
        currentLabel = ""
        sendBroadcast(Intent(ACTION_STOPPED).setPackage(packageName))
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        releaseResources()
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

        fun dismissIntent(context: Context, id: Long = -1L) =
            Intent(context, AlarmService::class.java)
                .setAction(ACTION_DISMISS)
                .putExtra(AlarmScheduler.EXTRA_ID, id)

        fun snoozeIntent(context: Context, id: Long, title: String, label: String) =
            Intent(context, AlarmService::class.java)
                .setAction(ACTION_SNOOZE)
                .putExtra(AlarmScheduler.EXTRA_ID, id)
                .putExtra(AlarmScheduler.EXTRA_TITLE, title)
                .putExtra(AlarmScheduler.EXTRA_LABEL, label)
    }
}
