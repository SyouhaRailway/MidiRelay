package com.example.midirelay

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.util.concurrent.Executors

enum class Status(val label: String) {
    EMPTY("ファイルを選んでください"), STOPPED("停止中"), PLAYING("再生中"), PAUSED("一時停止中")
}

data class UiState(
    val status: Status = Status.EMPTY,
    val name: String = "曲が未選択です",
    val positionUs: Long = 0,
    val durationUs: Long = 0,
    val bpm: Int = 120,
    val levels: List<Float> = List(16) { 0f },
    val error: String? = null
)

/** 全操作を1本のスレッドで実行し、停止後に音が送られる競合を防ぐ */
object Player {
    private val scope = CoroutineScope(SupervisorJob() + Executors.newSingleThreadExecutor {
        Thread(it, "midi-clock").apply { priority = Thread.MAX_PRIORITY }
    }.asCoroutineDispatcher())
    private val _state = MutableStateFlow(UiState())
    val state = _state.asStateFlow()

    private var song: Song? = null
    private var job: Job? = null
    private var index = 0
    private var position = 0L
    private var startNano = 0L
    private val held = Array(16) { mutableSetOf<Int>() }
    private val levels = FloatArray(16)

    private fun now() = (System.nanoTime() - startNano) / 1000

    fun load(name: String, read: () -> ByteArray) = scope.launch {
        try {
            val parsed = Smf.parse(read())
            halt()
            song = parsed
            rewind()
            _state.value = UiState(Status.STOPPED, name, durationUs = parsed.durationUs)
        } catch (e: Exception) {
            _state.update { it.copy(error = "読み込めませんでした: ${e.message}") }
        }
    }

    fun play() = scope.launch {
        val s = song ?: return@launch
        if (job?.isActive == true) return@launch
        startNano = System.nanoTime() - position * 1000
        _state.update { it.copy(status = Status.PLAYING, error = null) }
        job = launch {
            while (index < s.events.size) {
                val e = s.events[index]
                val wait = e.us - now()
                if (wait > 1000) {
                    publish(now())
                    delay((wait / 1000).coerceAtMost(30))
                    continue
                }
                emit(e)
                index++
                if (index % 64 == 0) yield() // 密な曲でも停止操作を受け付ける
            }
            while (now() < s.durationUs) { publish(now()); delay(30) }
            silence()
            rewind()
            _state.update { it.copy(status = Status.STOPPED, positionUs = 0) }
        }
    }

    fun pause() = scope.launch {
        if (job?.isActive != true) return@launch
        position = now()
        halt()
        _state.update { it.copy(status = Status.PAUSED, levels = levels.toList()) }
    }

    fun stop() = scope.launch {
        halt()
        rewind()
        if (song != null) _state.update {
            it.copy(status = Status.STOPPED, positionUs = 0, bpm = 120, levels = levels.toList())
        }
    }

    private fun rewind() { index = 0; position = 0 }
    private fun halt() { job?.cancel(); silence() }

    private fun silence() {
        for (ch in 0..15) {
            val cc = (0xB0 or ch).toByte()
            VirtualMidiService.send(byteArrayOf(cc, 64, 0))   // サステイン解除
            VirtualMidiService.send(byteArrayOf(cc, 0x7B, 0)) // All Notes Off
            VirtualMidiService.send(byteArrayOf((0xE0 or ch).toByte(), 0, 64))
            held[ch].clear()
            levels[ch] = 0f
        }
    }

    private fun emit(e: Event) {
        if (e.data.isEmpty()) return
        VirtualMidiService.send(e.data)
        val status = e.data[0].toInt() and 0xFF
        val type = status shr 4
        if (type != 8 && type != 9) return
        val ch = status and 0x0F
        val note = e.data[1].toInt()
        val velocity = e.data[2].toInt()
        if (type == 9 && velocity > 0) {
            held[ch].add(note)
            levels[ch] = velocity / 127f
        } else {
            held[ch].remove(note)
            if (held[ch].isEmpty()) levels[ch] = 0f
        }
    }

    private fun publish(pos: Long) {
        val bpm = song?.events?.getOrNull(index - 1)?.bpm ?: 120
        _state.update { it.copy(positionUs = pos, bpm = bpm, levels = levels.toList()) }
    }
}
