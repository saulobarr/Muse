package com.saulosongs.visualizer
import kotlin.math.*

object Fft {
    /** In-place iterative Cooley-Tukey, size must be power of two. Returns magnitudes. */
    fun magnitudes(input: FloatArray): FloatArray {
        val n = input.size
        val re = FloatArray(n); val im = FloatArray(n)
        var j = 0
        for (i in 0 until n) {
            re[j] = input[i]
            var m = n shr 1
            while (m >= 1 && j and m != 0) { j = j xor m; m = m shr 1 }
            j = j or m
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wr = cos(ang).toFloat(); val wi = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var cwr = 1f; var cwi = 0f
                for (k in 0 until len / 2) {
                    val ur = re[i + k]; val ui = im[i + k]
                    val vr = re[i + k + len / 2] * cwr - im[i + k + len / 2] * cwi
                    val vi = re[i + k + len / 2] * cwi + im[i + k + len / 2] * cwr
                    re[i + k] = ur + vr; im[i + k] = ui + vi
                    re[i + k + len / 2] = ur - vr; im[i + k + len / 2] = ui - vi
                    val t = cwr * wr - cwi * wi; cwi = cwr * wi + cwi * wr; cwr = t
                }
                i += len
            }
            len = len shl 1
        }
        return FloatArray(n / 2) { sqrt(re[it] * re[it] + im[it] * im[it]) }
    }

    /** Log-spaced bars 40Hz..12kHz, normalized 0..1. */
    fun bars(mags: FloatArray, sampleRate: Int, count: Int = 72): FloatArray {
        val out = FloatArray(count)
        val minF = 40.0; val maxF = 12000.0
        for (b in 0 until count) {
            val f0 = minF * (maxF / minF).pow(b.toDouble() / count)
            val f1 = minF * (maxF / minF).pow((b + 1).toDouble() / count)
            val i0 = max(1, (f0 * mags.size * 2 / sampleRate).toInt())
            val i1 = min(mags.size - 1, max(i0 + 1, (f1 * mags.size * 2 / sampleRate).toInt()))
            var peak = 0f
            for (i in i0 until i1) if (mags[i] > peak) peak = mags[i]
            out[b] = (ln(1f + peak) / 6f).coerceIn(0f, 1f)
        }
        return out
    }
}
