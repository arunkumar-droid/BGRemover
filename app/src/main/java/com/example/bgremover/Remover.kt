package com.example.bgremover

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * RMBG-1.4 (BRIA) INT8 quantized ONNX model.
 * Model pehli baar internet se download hota hai (~44 MB), phir offline chalta hai.
 * Chahein to model_quantized.onnx ko app/src/main/assets/ me daal do, tab download nahi hoga.
 */
class Remover(private val ctx: Context) {

    companion object {
        const val MODEL_NAME = "model_quantized.onnx"
        const val MODEL_URL =
            "https://huggingface.co/briaai/RMBG-1.4/resolve/main/onnx/model_quantized.onnx"
        const val SIZE = 1024
        private const val MIN_BYTES = 30_000_000L
    }

    private val modelFile = File(ctx.filesDir, MODEL_NAME)
    private var session: OrtSession? = null

    fun isModelReady(): Boolean = modelFile.exists() && modelFile.length() > MIN_BYTES

    /** Model na ho to assets se copy karta hai, warna download karta hai. */
    fun ensureModel(onProgress: (Int) -> Unit) {
        if (isModelReady()) return

        val bundled = ctx.assets.list("")?.contains(MODEL_NAME) == true
        if (bundled) {
            ctx.assets.open(MODEL_NAME).use { input ->
                modelFile.outputStream().use { out -> input.copyTo(out) }
            }
            return
        }
        download(onProgress)
    }

    private fun download(onProgress: (Int) -> Unit) {
        val tmp = File(ctx.filesDir, "$MODEL_NAME.part")
        val conn = URL(MODEL_URL).openConnection() as HttpURLConnection
        conn.connectTimeout = 20_000
        conn.readTimeout = 30_000
        conn.instanceFollowRedirects = true
        try {
            if (conn.responseCode != 200) {
                throw IOException("Download fail (HTTP ${conn.responseCode}). Internet check karo.")
            }
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var last = -1
                    var n = input.read(buf)
                    while (n != -1) {
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val p = (done * 100 / total).toInt()
                            if (p != last) {
                                last = p
                                onProgress(p)
                            }
                        }
                        n = input.read(buf)
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        if (tmp.length() < MIN_BYTES) {
            tmp.delete()
            throw IOException("Model download adhura reh gaya, dobara try karo.")
        }
        if (!tmp.renameTo(modelFile)) {
            throw IOException("Model file save nahi ho payi.")
        }
    }

    @Synchronized
    private fun getSession(): OrtSession {
        session?.let { return it }
        val env = OrtEnvironment.getEnvironment()
        val opts = OrtSession.SessionOptions()
        opts.setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 6))
        val s = env.createSession(modelFile.absolutePath, opts)
        session = s
        return s
    }

    /**
     * Soft alpha mask deta hai, original image ke size me. Har value 0..255.
     * 0 = background, 255 = subject.
     */
    fun predictAlpha(src: Bitmap): IntArray {
        val w = src.width
        val h = src.height

        // 1) Preprocess: 1024x1024, (pixel/255 - 0.5) / 1.0, layout NCHW
        val small = Bitmap.createScaledBitmap(src, SIZE, SIZE, true)
        val px = IntArray(SIZE * SIZE)
        small.getPixels(px, 0, SIZE, 0, 0, SIZE, SIZE)
        if (small !== src) small.recycle()

        val plane = SIZE * SIZE
        val fb = ByteBuffer.allocateDirect(3 * plane * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        for (i in 0 until plane) {
            val p = px[i]
            fb.put(i, ((p shr 16) and 0xFF) / 255f - 0.5f)
            fb.put(plane + i, ((p shr 8) and 0xFF) / 255f - 0.5f)
            fb.put(2 * plane + i, (p and 0xFF) / 255f - 0.5f)
        }
        fb.rewind()

        // 2) Inference
        val env = OrtEnvironment.getEnvironment()
        val sess = getSession()
        val inputName = sess.inputNames.iterator().next()
        val shape = longArrayOf(1, 3, SIZE.toLong(), SIZE.toLong())

        val maskPx = IntArray(plane)
        OnnxTensor.createTensor(env, fb, shape).use { tensor ->
            sess.run(mapOf(inputName to tensor)).use { result ->
                @Suppress("UNCHECKED_CAST")
                val out = result.get(0).value as Array<Array<Array<FloatArray>>>
                val m = out[0][0]

                // 3) Postprocess: min-max normalize -> 0..255
                var mn = Float.MAX_VALUE
                var mx = -Float.MAX_VALUE
                for (row in m) {
                    for (v in row) {
                        if (v < mn) mn = v
                        if (v > mx) mx = v
                    }
                }
                val range = (mx - mn).coerceAtLeast(1e-6f)
                for (y in 0 until SIZE) {
                    val row = m[y]
                    for (x in 0 until SIZE) {
                        val a = (((row[x] - mn) / range) * 255f + 0.5f).toInt().coerceIn(0, 255)
                        maskPx[y * SIZE + x] = Color.argb(255, a, a, a)
                    }
                }
            }
        }

        // 4) Mask ko original size par laao (bilinear = smooth edges)
        val maskBmp = Bitmap.createBitmap(maskPx, SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val scaled = Bitmap.createScaledBitmap(maskBmp, w, h, true)
        val alpha = IntArray(w * h)
        scaled.getPixels(alpha, 0, w, 0, 0, w, h)
        if (scaled !== maskBmp) scaled.recycle()
        maskBmp.recycle()
        for (i in alpha.indices) alpha[i] = alpha[i] and 0xFF
        return alpha
    }
}
