package com.example.efootballbot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import androidx.annotation.RequiresApi
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.Locale
import java.util.concurrent.Executors

@RequiresApi(Build.VERSION_CODES.R)
class EfootballBotService : AccessibilityService() {

    private val tag = "EfootballBot"
    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    private val targetButtons = listOf(
        "devam et",
        "maça git",
        "maca git",
        "ileri",
        "atla",
        "sonraki",
        "ödülü al",
        "odulu al"
    )

    private val waitTexts = listOf(
        "eşleştirme devam ediyor",
        "eslestirme devam ediyor"
    )

    private var isScanning = false
    private val scanIntervalMs = 1500L

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.d(tag, "Servis bağlandı, tarama başlatılıyor...")
        startScanningLoop()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    }

    override fun onInterrupt() {
        isScanning = false
        handler.removeCallbacksAndMessages(null)
        Log.d(tag, "Servis durduruldu.")
    }

    private fun startScanningLoop() {
        isScanning = true
        handler.postDelayed(object : Runnable {
            override fun run() {
                if (isScanning) {
                    captureAndAnalyzeScreen()
                    handler.postDelayed(this, scanIntervalMs)
                }
            }
        }, scanIntervalMs)
    }

    private fun captureAndAnalyzeScreen() {
        takeScreenshot(
            Display.DEFAULT_DISPLAY,
            executor,
            object : TakeScreenshotCallback {
                override fun onSuccess(screenshot: ScreenshotResult) {
                    val bitmap = Bitmap.wrapHardwareBuffer(
                        screenshot.hardwareBuffer,
                        screenshot.colorSpace
                    )?.copy(Bitmap.Config.ARGB_8888, false)

                    screenshot.hardwareBuffer.close()

                    if (bitmap != null) {
                        processImageWithMLKit(bitmap)
                    }
                }

                override fun onFailure(errorCode: Int) {
                    Log.e(tag, "Ekran görüntüsü alınamadı. Hata kodu: $errorCode")
                }
            }
        )
    }

    private fun processImageWithMLKit(fullBitmap: Bitmap) {
        val startY = (fullBitmap.height * 0.55).toInt()
        val cropHeight = fullBitmap.height - startY
        val croppedBitmap = Bitmap.createBitmap(fullBitmap, 0, startY, fullBitmap.width, cropHeight)

        val image = InputImage.fromBitmap(croppedBitmap, 0)

        recognizer.process(image)
            .addOnSuccessListener { visionText ->
                val fullTextLower = visionText.text.lowercase(Locale("tr", "TR"))

                for (wait in waitTexts) {
                    if (fullTextLower.contains(wait)) {
                        Log.d(tag, "Eşleştirme sürüyor, bekleniyor...")
                        fullBitmap.recycle()
                        croppedBitmap.recycle()
                        return@addOnSuccessListener
                    }
                }

                for (block in visionText.textBlocks) {
                    for (line in block.lines) {
                        val lineText = line.text.lowercase(Locale("tr", "TR")).trim()
                        val matched = targetButtons.any { lineText.contains(it) }

                        if (matched && line.boundingBox != null) {
                            val box = line.boundingBox!!
                            val tapX = box.exactCenterX()
                            val tapY = box.exactCenterY() + startY

                            Log.d(tag, "AI Algıladı: '$lineText' -> ($tapX, $tapY) tıklanıyor")
                            performTap(tapX, tapY)

                            fullBitmap.recycle()
                            croppedBitmap.recycle()
                            return@addOnSuccessListener
                        }
                    }
                }

                fullBitmap.recycle()
                croppedBitmap.recycle()
            }
            .addOnFailureListener { e ->
                Log.e(tag, "ML Kit hatası: ${e.message}")
                fullBitmap.recycle()
                croppedBitmap.recycle()
            }
    }

    private fun performTap(x: Float, y: Float) {
        val path = Path().apply {
            moveTo(x, y)
        }
        val gestureBuilder = GestureDescription.Builder()
        gestureBuilder.addStroke(GestureDescription.StrokeDescription(path, 0, 100))
        dispatchGesture(gestureBuilder.build(), null, null)
    }

    override fun onDestroy() {
        super.onDestroy()
        isScanning = false
        handler.removeCallbacksAndMessages(null)
        recognizer.close()
    }
}
