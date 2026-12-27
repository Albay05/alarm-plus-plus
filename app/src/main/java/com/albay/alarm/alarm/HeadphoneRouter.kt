package com.albay.alarm.alarm

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

object HeadphoneRouter {
    fun findConnectedHeadphone(context: Context): AudioDeviceInfo? {
        val am = context.getSystemService(AudioManager::class.java) ?: return null
        val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        return outputs.firstOrNull { it.isSink && isHeadphoneType(it.type) }
    }

    fun isHeadphoneConnected(context: Context): Boolean = findConnectedHeadphone(context) != null

    fun isHeadphoneType(type: Int): Boolean = when {
        type == AudioDeviceInfo.TYPE_WIRED_HEADSET -> true
        type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> true
        type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> true
        type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> true
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                type == AudioDeviceInfo.TYPE_USB_HEADSET -> true
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                type == AudioDeviceInfo.TYPE_BLE_HEADSET -> true
        else -> false
    }
}
