package com.example.midirelay

import android.media.midi.MidiDeviceService
import android.media.midi.MidiDeviceStatus
import android.media.midi.MidiReceiver
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.IOException

/** 受信側アプリがポートを開くと、システムがこのサービスを起動する */
class VirtualMidiService : MidiDeviceService() {
    companion object {
        @Volatile private var instance: VirtualMidiService? = null
        val connections = MutableStateFlow(0)

        fun send(data: ByteArray) {
            val receiver = instance?.outputPortReceivers?.firstOrNull() ?: return
            try { receiver.send(data, 0, data.size) } catch (_: IOException) { }
        }
    }

    override fun onCreate() { super.onCreate(); instance = this }
    override fun onGetInputPortReceivers(): Array<MidiReceiver> = arrayOf()
    override fun onDeviceStatusChanged(status: MidiDeviceStatus) {
        connections.value = status.getOutputPortOpenCount(0)
    }
    override fun onDestroy() {
        instance = null
        connections.value = 0
        super.onDestroy()
    }
}
