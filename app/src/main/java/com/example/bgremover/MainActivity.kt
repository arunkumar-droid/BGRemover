package com.example.bgremover

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private val reqPick = 101
    private val reqSave = 102

    private lateinit var preview: ImageView
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var modeGroup: RadioGroup
    private lateinit var btnPick: Button
    private lateinit var btnSave: Button
    private lateinit var remover: Remover

    // Processing ke baad ye teeno yaad rehte hain, taaki mode badalne par dobara model na chalana pade
    private var srcPx: IntArray? = null
    private var alpha: IntArray? = null
    private var imgW = 0
    private var imgH = 0

    private var result: Bitmap? = null
    private var savePng = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        preview = findViewById(R.id.preview)
        status = findViewById(R.id.status)
        progress = findViewById(R.id.progress)
        modeGroup = findViewById(R.id.modeGroup)
        btnPick = findViewById(R.id.btnPick)
        btnSave = findViewById(R.id.btnSave)
        remover = Remover(this)

        updatePreviewBackground()

        btnPick.setOnClickListener {
            val i = Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "image/*"
                addCategory(Intent.CATEGORY_OPENABLE)
            }
            startActivityForResult(Intent.createChooser(i, "Photo chuno"), reqPick)
        }

        btnSave.setOnClickListener {
            if (result == null) {
                Toast.makeText(this, "Pehle photo chuno", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            savePng = currentMode() == ImageUtil.MODE_ALPHA
            val i = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = if (savePng) "image/png" else "image/jpeg"
                putExtra(
                    Intent.EXTRA_TITLE,
                    if (savePng) "bg_removed_alpha.png" else "bg_removed.jpg"
                )
            }
            startActivityForResult(i, reqSave)
        }

        modeGroup.setOnCheckedChangeListener { _, _ ->
            updatePreviewBackground()
            if (alpha != null) {
                Thread { renderNow() }.start()
            }
        }
    }

    private fun currentMode(): Int = when (modeGroup.checkedRadioButtonId) {
        R.id.rbWhite -> ImageUtil.MODE_WHITE
        R.id.rbBlack -> ImageUtil.MODE_BLACK
        else -> ImageUtil.MODE_ALPHA
    }

    /** Alpha mode me checkerboard dikhata hai taaki transparent hissa samajh aaye. */
    private fun updatePreviewBackground() {
        if (currentMode() == ImageUtil.MODE_ALPHA) {
            val s = 24
            val bmp = Bitmap.createBitmap(s * 2, s * 2, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint()
            p.color = 0xFFCCCCCC.toInt()
            c.drawRect(0f, 0f, (s * 2).toFloat(), (s * 2).toFloat(), p)
            p.color = 0xFFFFFFFF.toInt()
            c.drawRect(0f, 0f, s.toFloat(), s.toFloat(), p)
            c.drawRect(s.toFloat(), s.toFloat(), (s * 2).toFloat(), (s * 2).toFloat(), p)
            val d = BitmapDrawable(resources, bmp)
            d.setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            preview.background = d
        } else {
            preview.background = ColorDrawable(0xFF888888.toInt())
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            reqPick -> process(uri)
            reqSave -> save(uri)
        }
    }

    private fun setBusy(busy: Boolean) {
        btnPick.isEnabled = !busy
        btnSave.isEnabled = !busy
    }

    private fun showStatus(text: String) {
        runOnUiThread { status.text = text }
    }

    private fun process(uri: Uri) {
        setBusy(true)
        progress.visibility = View.VISIBLE
        progress.isIndeterminate = true
        status.text = "Photo load ho rahi hai..."

        Thread {
            try {
                val bmp = ImageUtil.decode(this, uri)
                val w = bmp.width
                val h = bmp.height
                val px = IntArray(w * h)
                bmp.getPixels(px, 0, w, 0, 0, w, h)
                runOnUiThread {
                    preview.setImageBitmap(bmp)
                    result = null
                }

                if (!remover.isModelReady()) {
                    showStatus("Model download ho raha hai (~44 MB, sirf pehli baar)...")
                }
                remover.ensureModel { p ->
                    runOnUiThread {
                        progress.isIndeterminate = false
                        progress.progress = p
                        status.text = "Model download: $p% (sirf pehli baar)"
                    }
                }

                runOnUiThread { progress.isIndeterminate = true }
                showStatus("Background hat raha hai... (kuch seconds lagenge)")
                val a = remover.predictAlpha(bmp)

                srcPx = px
                alpha = a
                imgW = w
                imgH = h
                renderNow()
            } catch (t: Throwable) {
                runOnUiThread {
                    progress.visibility = View.GONE
                    setBusy(false)
                    status.text = "Error: ${t.message ?: t.javaClass.simpleName}"
                }
            }
        }.start()
    }

    /** Background thread par chalao. Mode ke hisaab se image banakar preview me dikhata hai. */
    private fun renderNow() {
        val s = srcPx ?: return
        val a = alpha ?: return
        try {
            val out = ImageUtil.compose(s, a, imgW, imgH, currentMode())
            runOnUiThread {
                result = out
                preview.setImageBitmap(out)
                progress.visibility = View.GONE
                setBusy(false)
                status.text = "Ho gaya! Mode badlo ya Save dabao."
            }
        } catch (t: Throwable) {
            runOnUiThread {
                progress.visibility = View.GONE
                setBusy(false)
                status.text = "Error: ${t.message ?: t.javaClass.simpleName}"
            }
        }
    }

    private fun save(uri: Uri) {
        val bmp = result ?: return
        try {
            contentResolver.openOutputStream(uri)?.use { out ->
                if (savePng) {
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                } else {
                    bmp.compress(Bitmap.CompressFormat.JPEG, 95, out)
                }
            } ?: throw java.io.IOException("File nahi khul payi")
            Toast.makeText(this, "Save ho gaya", Toast.LENGTH_SHORT).show()
        } catch (t: Throwable) {
            Toast.makeText(this, "Save fail: ${t.message}", Toast.LENGTH_LONG).show()
        }
    }
}
