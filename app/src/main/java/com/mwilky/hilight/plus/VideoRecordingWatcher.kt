package com.mwilky.hilight.plus

import android.content.Context
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.os.Handler

/**
 * Whether any app is recording video, judged by its sound: a video recording takes the
 * microphone as the camcorder source, which a camera's viewfinder alone never does, so this
 * tells recording apart from the camera just being open. Built on the audio service's recording
 * callbacks, which report every app's recordings with no permission. Checked on a Pixel 11 Pro
 * with the Pixel Camera and WhatsApp; video recorded without sound isn't seen.
 */
internal class VideoRecordingWatcher(context: Context, private val onChanged: (Boolean) -> Unit) {

    private val audio = context.getSystemService(AudioManager::class.java)

    var recording = false
        private set

    private val callback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
            update(configs)
        }
    }

    /** Callbacks arrive on [handler]. */
    fun start(handler: Handler) {
        audio.registerAudioRecordingCallback(callback, handler)
        update(audio.activeRecordingConfigurations)
    }

    private fun update(configs: List<AudioRecordingConfiguration>) {
        val now = configs.any { it.clientAudioSource == MediaRecorder.AudioSource.CAMCORDER }
        if (now == recording) return
        recording = now
        DebugLog.i(TAG, if (now) "Video recording started" else "Video recording stopped")
        onChanged(now)
    }

    private companion object {
        const val TAG = "VideoRecordingWatcher"
    }
}
