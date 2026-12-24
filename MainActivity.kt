package com.example.midirelay

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Ink = Color(0xFF171A2B)
private val Panel = Color(0xFF242943)
private val Ivory = Color(0xFFEDEBF5)
private val Brass = Color(0xFFE8B75A)
private val Mint = Color(0xFF6FD6B0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Brass, onPrimary = Ink, background = Ink,
                surface = Panel, onSurface = Ivory, onBackground = Ivory
            )) { Surface(Modifier.fillMaxSize(), color = Ink) { Screen() } }
        }
    }

    private fun open(uri: Uri) {
        val name = contentResolver.query(uri, null, null, null, null)?.use {
            if (it.moveToFirst()) it.getString(it.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null
        } ?: "MIDIファイル"
        val app = applicationContext
        Player.load(name) {
            app.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        }
    }

    @Composable
    private fun Screen() {
        val s by Player.state.collectAsState()
        val connected by VirtualMidiService.connections.collectAsState()
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
            it?.let(::open)
        }
        val loaded = s.status != Status.EMPTY
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(if (connected > 0) "● 受信アプリと接続中" else "○ 未接続（受信側で MIDI Relay を選択）",
                color = if (connected > 0) Mint else Ivory.copy(alpha = .6f))
            Text(s.name, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${s.status.label}　${s.bpm} BPM", color = Brass)

            // 16チャンネルのレベルメーター
            Row(Modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                s.levels.forEachIndexed { i, level ->
                    val h by animateFloatAsState(level, tween(if (level > 0) 40 else 280), label = "ch")
                    Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.weight(1f).fillMaxWidth().background(Panel, RoundedCornerShape(4.dp)),
                            contentAlignment = Alignment.BottomCenter) {
                            Box(Modifier.fillMaxWidth().fillMaxHeight(h)
                                .background(if (i == 9) Mint else Brass, RoundedCornerShape(4.dp)))
                        }
                        Text("${i + 1}", fontSize = 9.sp)
                    }
                }
            }

            LinearProgressIndicator(
                progress = { if (s.durationUs > 0) (s.positionUs.toFloat() / s.durationUs).coerceIn(0f, 1f) else 0f },
                modifier = Modifier.fillMaxWidth(), trackColor = Panel)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(time(s.positionUs)); Text(time(s.durationUs))
            }

            val playing = s.status == Status.PLAYING
            Button(
                onClick = {
                    if (playing) Player.pause()
                    else startForegroundService(Intent(this@MainActivity, PlaybackService::class.java))
                },
                enabled = loaded, modifier = Modifier.fillMaxWidth().height(64.dp)
            ) { Text(if (playing) "❚❚ 一時停止" else "▶ 再生", fontSize = 20.sp) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton({ Player.stop() }, Modifier.weight(1f).height(52.dp), enabled = loaded) { Text("■ 停止") }
                OutlinedButton({ picker.launch(arrayOf("*/*")) }, Modifier.weight(1f).height(52.dp)) { Text("ファイル選択") }
            }
            s.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }

    private fun time(us: Long) = (us / 1_000_000).let { "%d:%02d".format(it / 60, it % 60) }
}
