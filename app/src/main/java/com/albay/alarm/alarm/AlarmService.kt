package com.albay.alarm.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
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
import androidx.core.content.ContextCompat
import com.albay.alarm.R
import com.albay.alarm.data.AudioRoute
import com.albay.alarm.data.HeadphoneFallback
import java.io.File

/** Alarm çalarken ses yönlendirmesi, titreşim ve tam ekran bildirimini yöneten foreground servis. */
class AlarmService : Service() {
    private var player: MediaPlayer? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { /* alarm odağı bırakmaz */ }
    private val handler = Handler(Looper.getMainLooper())

    private var isRinging = false
    private var usingHeadphoneRoute = false
    private var savedMusicVolume: Int? = null
    private var currentPayload = AlarmRingPayload()

    private var headphoneCallbackRegistered = false
    private var noisyReceiverRegistered = false

    private val headphoneCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            if (!isRinging || !usingHeadphoneRoute) return
            if (HeadphoneRouter.findConnectedHeadphone(this@AlarmService) == null) {
                handleHeadphoneDisconnected()
            }
        }
    }

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && isRinging && usingHeadphoneRoute) {
                handleHeadphoneDisconnected()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent.action) {
            ACTION_DISMISS -> {
                val targetId = intent.getLongExtra(AlarmScheduler.EXTRA_ID, -1L)
                if (targetId == -1L || currentPayload.id == -1L || targetId == currentPayload.id) {
                    stopRinging()
                }
            }
            ACTION_SNOOZE -> {
                val snoozePayload = if (intent.hasExtra(AlarmScheduler.EXTRA_AUDIO_ROUTE)) {
                    AlarmRingPayload.fromIntent(intent)
                } else {
                    currentPayload
                }
                if (!snoozePayload.snoozeEnabled) return START_NOT_STICKY
                if (snoozePayload.id != -1L) {
                    AlarmScheduler.snooze(this, snoozePayload, snoozePayload.snoozeMinutes)
                }
                if (currentPayload.id == -1L || snoozePayload.id == currentPayload.id) {
                    stopRinging()
                }
            }
            else -> startRinging(AlarmRingPayload.fromIntent(intent))
        }
        return START_NOT_STICKY
    }

    private fun startRinging(payload: AlarmRingPayload) {
        stopSound()
        unregisterHeadphoneListeners()
        restoreMusicVolume()
        abandonAudioFocus()
        getVibrator()?.cancel()

        currentPayload = payload
        isRinging = true
        usingHeadphoneRoute = false
        acquireWakeLock()
        createChannel()

        val headset = if (payload.audioRoute == AudioRoute.HEADPHONES_ONLY) {
            HeadphoneRouter.findConnectedHeadphone(this)
        } else {
            null
        }

        var fallbackNotice: String? = null
        when {
            payload.audioRoute == AudioRoute.DEFAULT -> {
                val notification = buildNotification(payload, fallbackNotice = null)
                startForegroundCompat(notification)
                startSound(payload, preferredHeadset = null, allowCustom = true)
                if (payload.vibrate) startVibration()
            }
            headset != null -> {
                usingHeadphoneRoute = true
                val notification = buildNotification(payload, fallbackNotice = null)
                startForegroundCompat(notification)
                registerHeadphoneListeners()
                applyTemporaryMusicVolume(payload.volumePercent)
                startSound(payload, preferredHeadset = headset, allowCustom = true)
                if (payload.vibrate) startVibration()
            }
            else -> {
                fallbackNotice = when (payload.headphoneFallback) {
                    HeadphoneFallback.SPEAKER -> null
                    HeadphoneFallback.VIBRATE_ONLY -> getString(R.string.ring_fallback_vibrate)
                    HeadphoneFallback.SILENT_NOTIFICATION -> getString(R.string.ring_fallback_silent)
                }
                val notification = buildNotification(payload, fallbackNotice = fallbackNotice)
                startForegroundCompat(notification)
                applyFallback(payload, allowCustom = true)
            }
        }

        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ stopRinging() }, AUTO_STOP_MS)
    }

    private fun handleHeadphoneDisconnected() {
        Log.i(TAG, "Kulaklık bağlantısı kesildi, yedek davranış uygulanıyor: ${currentPayload.headphoneFallback}")
        usingHeadphoneRoute = false
        stopSound()
        unregisterHeadphoneListeners()
        restoreMusicVolume()
        abandonAudioFocus()
        applyFallback(currentPayload, allowCustom = true)
    }

    private fun applyFallback(payload: AlarmRingPayload, allowCustom: Boolean) {
        when (payload.headphoneFallback) {
            HeadphoneFallback.SPEAKER -> {
                startSound(payload, preferredHeadset = null, allowCustom = allowCustom)
                if (payload.vibrate) startVibration() else getVibrator()?.cancel()
            }
            HeadphoneFallback.VIBRATE_ONLY -> {
                startVibration()
            }
            HeadphoneFallback.SILENT_NOTIFICATION -> {
                getVibrator()?.cancel()
            }
        }
    }

    private fun startForegroundCompat(notification: Notification) {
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
    }

    private fun buildNotification(payload: AlarmRingPayload, fallbackNotice: String?): Notification {
        val ringIntent = Intent(this, AlarmRingActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        payload.writeTo(ringIntent)
        if (!fallbackNotice.isNullOrBlank()) {
            ringIntent.putExtra(EXTRA_SILENT_NOTE, fallbackNotice)
        }
        val ringScreen = PendingIntent.getActivity(
            this,
            0,
            ringIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val bodyText = when {
            !fallbackNotice.isNullOrBlank() -> fallbackNotice
            payload.label.isNotBlank() -> payload.label
            else -> getString(R.string.alarm_ringing)
        }
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(payload.title.ifBlank { getString(R.string.app_name) })
            .setContentText(bodyText)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setContentIntent(ringScreen)
            .setFullScreenIntent(ringScreen, true)
        if (payload.snoozeEnabled) {
            builder.addAction(0, getString(R.string.snooze), servicePending(ACTION_SNOOZE, 1, payload))
        }
        if (!payload.requiresPattern) {
            builder.addAction(0, getString(R.string.dismiss), servicePending(ACTION_DISMISS, 2, payload))
        }
        return builder.build()
    }

    private fun servicePending(action: String, requestCode: Int, payload: AlarmRingPayload): PendingIntent {
        val intent = Intent(this, AlarmService::class.java).setAction(action)
        payload.writeTo(intent)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.alarm_channel),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun startSound(
        payload: AlarmRingPayload,
        preferredHeadset: AudioDeviceInfo?,
        allowCustom: Boolean,
    ) {
        stopSound()
        val usingCustom = allowCustom && !payload.soundUri.isNullOrBlank()
        val useMediaStream = preferredHeadset != null

        val audioAttributes = if (useMediaStream) {
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        } else {
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        }
        requestAudioFocus(audioAttributes, useMediaStream)

        val mp = MediaPlayer()
        try {
            mp.setAudioAttributes(audioAttributes)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && preferredHeadset != null) {
                mp.setPreferredDevice(preferredHeadset)
            }
            val sourceSet = if (usingCustom) {
                setCustomDataSource(mp, payload.soundUri!!)
            } else {
                setDefaultDataSource(mp)
            }
            if (!sourceSet) {
                runCatching { mp.release() }
                if (usingCustom) {
                    startSound(payload, preferredHeadset, allowCustom = false)
                }
                return
            }
            mp.isLooping = true
            mp.setOnPreparedListener { prepared ->
                if (isRinging && player === prepared) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && preferredHeadset != null) {
                        prepared.setPreferredDevice(preferredHeadset)
                    }
                    prepared.start()
                } else {
                    prepared.release()
                }
            }
            mp.setOnErrorListener { failed, what, extra ->
                Log.e(TAG, "MediaPlayer hatası: what=$what extra=$extra custom=$usingCustom")
                if (player === failed) player = null
                runCatching { failed.release() }
                if (usingCustom && isRinging) {
                    handler.post {
                        if (isRinging) {
                            val activeHeadset = if (usingHeadphoneRoute) {
                                HeadphoneRouter.findConnectedHeadphone(this)
                            } else {
                                null
                            }
                            if (usingHeadphoneRoute && activeHeadset == null) {
                                handleHeadphoneDisconnected()
                            } else {
                                startSound(payload, activeHeadset, allowCustom = false)
                            }
                        }
                    }
                }
                true
            }
            player = mp
            mp.prepareAsync()
        } catch (e: Exception) {
            Log.e(TAG, "Alarm sesi çalınamadı (custom=$usingCustom)", e)
            if (player === mp) player = null
            runCatching { mp.release() }
            if (usingCustom) {
                startSound(payload, preferredHeadset, allowCustom = false)
            }
        }
    }

    private fun setCustomDataSource(mp: MediaPlayer, uriString: String): Boolean {
        val parsed = Uri.parse(uriString)
        return if (parsed.scheme == "file" && !parsed.path.isNullOrBlank()) {
            val file = File(parsed.path!!)
            if (!file.exists()) return false
            mp.setDataSource(file.absolutePath)
            true
        } else {
            mp.setDataSource(this, parsed)
            true
        }
    }

    private fun setDefaultDataSource(mp: MediaPlayer): Boolean {
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: return false
        mp.setDataSource(this, uri)
        return true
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

    private fun applyTemporaryMusicVolume(volumePercent: Int) {
        val am = getSystemService(AudioManager::class.java) ?: return
        if (am.isVolumeFixed) return
        runCatching {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            if (max <= 0) return
            if (savedMusicVolume == null) {
                savedMusicVolume = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            }
            val target = (max * volumePercent.coerceIn(20, 100) / 100).coerceIn(1, max)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        }.onFailure { Log.w(TAG, "Kulaklık ses seviyesi ayarlanamadı", it) }
    }

    private fun restoreMusicVolume() {
        val previous = savedMusicVolume ?: return
        savedMusicVolume = null
        val am = getSystemService(AudioManager::class.java) ?: return
        if (am.isVolumeFixed) return
        runCatching {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, previous, 0)
        }.onFailure { Log.w(TAG, "Önceki medya sesi geri yüklenemedi", it) }
    }

    private fun registerHeadphoneListeners() {
        if (!headphoneCallbackRegistered) {
            getSystemService(AudioManager::class.java)
                ?.registerAudioDeviceCallback(headphoneCallback, handler)
            headphoneCallbackRegistered = true
        }
        if (!noisyReceiverRegistered) {
            ContextCompat.registerReceiver(
                this,
                becomingNoisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            noisyReceiverRegistered = true
        }
    }

    private fun unregisterHeadphoneListeners() {
        if (headphoneCallbackRegistered) {
            runCatching {
                getSystemService(AudioManager::class.java)?.unregisterAudioDeviceCallback(headphoneCallback)
            }
            headphoneCallbackRegistered = false
        }
        if (noisyReceiverRegistered) {
            runCatching { unregisterReceiver(becomingNoisyReceiver) }
            noisyReceiverRegistered = false
        }
    }

    private fun requestAudioFocus(audioAttributes: AudioAttributes, useMediaStream: Boolean) {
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
            val stream = if (useMediaStream) AudioManager.STREAM_MUSIC else AudioManager.STREAM_ALARM
            @Suppress("DEPRECATION")
            am.requestAudioFocus(focusChangeListener, stream, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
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
        usingHeadphoneRoute = false
        handler.removeCallbacksAndMessages(null)
        stopSound()
        unregisterHeadphoneListeners()
        restoreMusicVolume()
        getVibrator()?.cancel()
        abandonAudioFocus()
        releaseWakeLock()
    }

    private fun stopRinging() {
        releaseResources()
        currentPayload = AlarmRingPayload()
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
        const val EXTRA_SILENT_NOTE = "alarm_silent_note"
        private const val AUTO_STOP_MS = 5 * 60_000L
        private const val CHANNEL_ID = "alarm_ring"
        private const val NOTIFICATION_ID = 1001
        private const val TAG = "AlarmService"

        fun ringIntent(context: Context, payload: AlarmRingPayload): Intent =
            payload.writeTo(Intent(context, AlarmService::class.java))

        fun dismissIntent(context: Context, id: Long = -1L): Intent =
            Intent(context, AlarmService::class.java)
                .setAction(ACTION_DISMISS)
                .putExtra(AlarmScheduler.EXTRA_ID, id)

        fun snoozeIntent(context: Context, payload: AlarmRingPayload): Intent =
            payload.writeTo(Intent(context, AlarmService::class.java).setAction(ACTION_SNOOZE))
    }
}
