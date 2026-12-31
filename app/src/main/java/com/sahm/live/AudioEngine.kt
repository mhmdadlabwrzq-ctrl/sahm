package com.sahm.live

import android.annotation.SuppressLint
import android.content.Context
import android.media.*
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import java.util.concurrent.LinkedBlockingQueue

class AudioEngine(context: Context, private val onMic: (ByteArray, Int) -> Unit) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val queue = LinkedBlockingQueue<ByteArray>()
    @Volatile private var running = false
    private var rec: AudioRecord? = null
    private var track: AudioTrack? = null
    private var threads = listOf<Thread>()

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    fun start() {
        manager.mode = AudioManager.MODE_IN_COMMUNICATION
        manager.isSpeakerphoneOn = true
        val pcm = AudioFormat.ENCODING_PCM_16BIT
        val r = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, 16000,
            AudioFormat.CHANNEL_IN_MONO, pcm,
            maxOf(6400, AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, pcm)))
        if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(r.audioSessionId)?.enabled = true
        if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(r.audioSessionId)?.enabled = true
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(24000)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(pcm).build())
            .setBufferSizeInBytes(4 * AudioTrack.getMinBufferSize(24000, AudioFormat.CHANNEL_OUT_MONO, pcm))
            .build()
        rec = r; track = t; running = true
        t.play(); r.startRecording()
        val mic = Thread {
            val buf = ByteArray(1280) // 40ms
            while (running) { val n = r.read(buf, 0, buf.size); if (n > 0) onMic(buf, n) }
        }
        val speaker = Thread {
            try { while (running) { val b = queue.take(); t.write(b, 0, b.size) } }
            catch (_: InterruptedException) {}
        }
        threads = listOf(mic, speaker); threads.forEach { it.start() }
    }

    fun play(pcm: ByteArray) { queue.offer(pcm) }
    fun flush() { queue.clear(); track?.pause(); track?.flush(); track?.play() }

    fun stop() {
        running = false
        rec?.stop(); track?.pause(); track?.flush()
        threads.getOrNull(1)?.interrupt()
        threads.forEach { it.join(500) }
        rec?.release(); track?.release()
        manager.mode = AudioManager.MODE_NORMAL
    }
}
