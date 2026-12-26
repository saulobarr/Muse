package com.saulosongs.visualizer

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.media.MediaPlayer
import android.media.audiofx.Visualizer
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.view.View
import android.widget.*
import java.io.File
import kotlin.math.*

class MainActivity : Activity() {
    private lateinit var renderer: SceneRenderer
    private lateinit var preview: PreviewView
    private lateinit var titleInput: EditText
    private var audioUri: Uri? = null
    private var player: MediaPlayer? = null
    private var visualizer: Visualizer? = null
    @Volatile var bars = FloatArray(72) { 0.08f }
    @Volatile var bass = 0f; @Volatile var kick = 0f
    private var prevBass = 0f; private var startMs = 0L

    inner class PreviewView : View(this@MainActivity) {
        override fun onDraw(c: Canvas) {
            super.onDraw(c)
            val t = if (player?.isPlaying == true) player!!.currentPosition / 1000f
                    else (System.currentTimeMillis() - startMs) / 1000f
            // Idle demo motion when nothing is playing
            val useBars = if (player?.isPlaying == true) bars
                else FloatArray(72) { 0.25f + 0.45f * abs(sin(t * 2.2f + it * 0.35f)) * (0.5f + 0.5f * sin(t * 0.7f)) }
            val useBass = if (player?.isPlaying == true) bass else 0.45f + 0.35f * sin(t * 4.4f)
            val useKick = if (player?.isPlaying == true) kick else max(0f, sin(t * 4.4f)).pow(6)
            renderer.draw(c, width, height, t, useBars, useBass.coerceIn(0f, 1f), useKick, titleInput.text.toString())
            postInvalidateDelayed(33)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startMs = System.currentTimeMillis()
        fun loadB64(name: String): Bitmap {
            val text = assets.open(name).bufferedReader().use { it.readText() }
            val bytes = android.util.Base64.decode(text, android.util.Base64.DEFAULT)
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
        val skull = loadB64("skull_bg.b64.txt")
        val logo = loadB64("logo_ss.b64.txt")
        renderer = SceneRenderer(skull, logo)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.rgb(10, 5, 8)) }
        preview = PreviewView()
        root.addView(preview, LinearLayout.LayoutParams(-1, 0, 1f))
        titleInput = EditText(this).apply {
            hint = "Título (ex.: MONTAGEM SETHRON - MEGA SLOWED)"; setTextColor(Color.WHITE); setHintTextColor(Color.GRAY)
            setText("MONTAGEM SETHRON (ALT VERSION)")
        }
        root.addView(titleInput)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        fun btn(label: String, action: () -> Unit) = Button(this).apply {
            text = label; setOnClickListener { action() }
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        row.addView(btn("🎵 Áudio") { pickAudio() })
        row.addView(btn("▶ Play/Pause") { togglePlay() })
        root.addView(row)
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row2.addView(btn("Exportar 1080×1920") { export(1080, 1920) })
        row2.addView(btn("Exportar 1920×1080") { export(1920, 1080) })
        root.addView(row2)
        setContentView(root)
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), 1)
    }

    private fun pickAudio() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type = "audio/*"; addCategory(Intent.CATEGORY_OPENABLE) }
        startActivityForResult(i, 42)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 42 && resultCode == RESULT_OK) {
            audioUri = data?.data
            audioUri?.let { uri ->
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val name = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "MONTAGEM"
                if (titleInput.text.isBlank()) titleInput.setText(name.uppercase())
                setupPlayer(uri); Toast.makeText(this, "Áudio carregado. Play para prévia.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun setupPlayer(uri: Uri) {
        player?.release(); visualizer?.release()
        player = MediaPlayer().apply { setDataSource(this@MainActivity, uri); prepare() }
        try {
            visualizer = Visualizer(player!!.audioSessionId).apply {
                captureSize = Visualizer.getCaptureSizeRange()[1]
                setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                    override fun onWaveFormDataCapture(v: Visualizer?, wave: ByteArray?, rate: Int) {}
                    override fun onFftDataCapture(v: Visualizer?, fft: ByteArray?, rate: Int) {
                        if (fft == null) return
                        val mags = FloatArray(fft.size / 2)
                        for (i in mags.indices) {
                            val re = fft[i * 2].toFloat(); val im = if (i * 2 + 1 < fft.size) fft[i * 2 + 1].toFloat() else 0f
                            mags[i] = sqrt(re * re + im * im)
                        }
                        bars = Fft.bars(mags, rate / 1000)
                        bass = bars.take(8).average().toFloat()
                        kick = max(kick * 0.80f, if (bass - prevBass > 0.08f) min(1f, (bass - prevBass) * 5f) else 0f)
                        prevBass = bass
                    }
                }, Visualizer.getMaxCaptureRate() / 2, false, true)
                enabled = true
            }
        } catch (e: Exception) { /* preview still animates idle */ }
    }

    private fun togglePlay() {
        val p = player ?: run { Toast.makeText(this, "Escolhe um áudio primeiro.", Toast.LENGTH_SHORT).show(); return }
        if (p.isPlaying) p.pause() else p.start()
    }

    private fun export(w: Int, h: Int) {
        val uri = audioUri ?: run { Toast.makeText(this, "Escolhe um áudio primeiro (usa .m4a/.aac para sair com som).", Toast.LENGTH_LONG).show(); return }
        val dialog = AlertDialog.Builder(this).setTitle("A exportar MP4…").setMessage("0%").setCancelable(false).create()
        dialog.show()
        Thread {
            try {
                val file = Exporter.export(this, uri, renderer, titleInput.text.toString(), w, h) { pct ->
                    runOnUiThread { dialog.setMessage("$pct% — não feches o app") }
                }
                saveToGallery(file)
                runOnUiThread { dialog.dismiss(); Toast.makeText(this, "Pronto! Guardado em Filmes/SauloSongs.", Toast.LENGTH_LONG).show() }
            } catch (e: Exception) {
                runOnUiThread { dialog.dismiss(); Toast.makeText(this, "Erro: ${e.message}", Toast.LENGTH_LONG).show() }
            }
        }.start()
    }

    private fun saveToGallery(file: File) {
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "saulo_visualizer_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/SauloSongs")
        }
        val dest = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return
        contentResolver.openOutputStream(dest)?.use { out -> file.inputStream().use { it.copyTo(out) } }
    }

    override fun onDestroy() { player?.release(); visualizer?.release(); super.onDestroy() }
}
