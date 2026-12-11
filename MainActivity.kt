package com.example.hfpmusicbridge

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.sin

class MainActivity : Activity() {
    private lateinit var audioManager: AudioManager
    private lateinit var status: TextView
    private var audioTrack: AudioTrack? = null
    @Volatile private var toneRunning = false
    private var previousMode = AudioManager.MODE_NORMAL
    private val requestBluetoothPermission = 1001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(28, 36, 28, 28)
        }
        val title = TextView(this).apply {
            text = "HFP Music Bridge"
            textSize = 25f
            gravity = Gravity.CENTER
        }
        status = TextView(this).apply {
            text = "Готово до тесту. Спочатку під'єднай Audi через Bluetooth."
            textSize = 16f
            setPadding(0, 28, 0, 24)
        }
        val connect = Button(this).apply {
            text = "1. Відкрити Bluetooth-аудіоканал"
            setOnClickListener { requestAndConnect() }
        }
        val test = Button(this).apply {
            text = "2. Відтворити тестовий тон"
            setOnClickListener { playTestTone() }
        }
        val stop = Button(this).apply {
            text = "Зупинити / від'єднати аудіо"
            setOnClickListener { stopAudioAndDisconnect() }
        }
        val note = TextView(this).apply {
            text = "\\nЦе діагностичний прототип. Він перевіряє, чи приймає автомобіль HFP/SCO-аудіо без дзвінка. Він НЕ перенаправляє звук YouTube Music."
            textSize = 14f
        }
        layout.addView(title)
        layout.addView(status)
        layout.addView(connect)
        layout.addView(test)
        layout.addView(stop)
        layout.addView(note)
        setContentView(layout)
    }

    private fun requestAndConnect() {
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), requestBluetoothPermission)
            return
        }
        connectHfp()
    }

    private fun connectHfp() {
        if (Build.VERSION.SDK_INT < 31) {
            status.text = "Цей прототип розрахований на Android 12 або новіший."
            return
        }
        try {
            val devices = audioManager.availableCommunicationDevices
            val sco = devices.firstOrNull {
                it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            }
            if (sco == null) {
                status.text = "Bluetooth SCO-пристрій не доступний. Переконайся, що Audi спарена та під'єднана для дзвінків."
                return
            }
            previousMode = audioManager.mode
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            val selected = audioManager.setCommunicationDevice(sco)
            status.text = if (selected) {
                "Запит на HFP/SCO виконано. Перевір, чи Audi перемкнулася на телефонний аудіоканал."
            } else {
                "Android не зміг вибрати Bluetooth SCO як аудіопристрій."
            }
        } catch (e: SecurityException) {
            status.text = "Немає дозволу Bluetooth. Дозволь доступ до пристроїв поблизу."
        } catch (e: Exception) {
            status.text = "Помилка підключення: ${e.message}"
        }
    }

    private fun playTestTone() {
        if (Build.VERSION.SDK_INT < 31) {
            status.text = "Потрібен Android 12 або новіший."
            return
        }
        val current = audioManager.communicationDevice
        if (current == null || current.type != android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO) {
            status.text = "Спочатку натисни «Відкрити Bluetooth-аудіоканал»."
            return
        }
        stopToneOnly()
        val sampleRate = 16000
        val minBuffer = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) {
            status.text = "Не вдалося створити аудіобуфер."
            return
        }
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(minBuffer, 4096))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        audioTrack = track
        toneRunning = true
        track.play()
        thread(name = "HFP-TestTone") {
            val buffer = ShortArray(1024)
            var phase = 0.0
            val increment = 2.0 * PI * 440.0 / sampleRate
            while (toneRunning) {
                for (i in buffer.indices) {
                    buffer[i] = (sin(phase) * 5000).toInt().toShort()
                    phase += increment
                    if (phase >= 2.0 * PI) phase -= 2.0 * PI
                }
                val written = track.write(buffer, 0, buffer.size)
                if (written < 0) break
            }
        }
        status.text = "Тестовий тон 440 Гц відтворюється. Якщо його чути в Audi — HFP-аудіоканал працює."
    }

    private fun stopToneOnly() {
        toneRunning = false
        try {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.stop()
            audioTrack?.release()
        } catch (_: Exception) {}
        audioTrack = null
    }

    private fun stopAudioAndDisconnect() {
        stopToneOnly()
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                audioManager.clearCommunicationDevice()
                audioManager.mode = previousMode
            } catch (_: Exception) {}
        }
        status.text = "Аудіоканал зупинено."
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == requestBluetoothPermission &&
            grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            connectHfp()
        } else if (requestCode == requestBluetoothPermission) {
            status.text = "Без дозволу Bluetooth неможливо перевірити HFP."
        }
    }

    override fun onDestroy() {
        stopAudioAndDisconnect()
        super.onDestroy()
    }
}
