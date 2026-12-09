package com.tangledline.game

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.media.MediaScannerConnection
import java.nio.ByteBuffer
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Vibrator
import android.provider.MediaStore
import android.util.Base64
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.ads.*
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var adView: AdView
    private var rewardedAd: RewardedAd? = null
    private var interstitialAd: InterstitialAd? = null
    private var lastBackPressTime: Long = 0

    companion object {
        private const val TAG = "KnotTwisted"
        private const val PREFS_NAME = "KnotTwistedPrefs"
        private const val KEY_SAVED_LEVEL = "saved_level"
        private const val BACK_PRESS_INTERVAL = 2000L
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        MobileAds.initialize(this) {
            Log.d(TAG, "AdMob initialized")
            loadRewardedAd()
            loadInterstitialAd()
        }

        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            )
        }

        webView = WebView(this).apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                loadWithOverviewMode = true
                useWideViewPort = true
                setSupportZoom(false)
                displayZoomControls = false
                builtInZoomControls = false
                mediaPlaybackRequiresUserGesture = false
                cacheMode = WebSettings.LOAD_NO_CACHE
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                allowContentAccess = false
            }

            setBackgroundColor(0x00000000)
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            setLayerType(View.LAYER_TYPE_HARDWARE, null)

            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER

            addJavascriptInterface(GameBridge(), "AndroidBridge")
        }

        rootLayout.addView(webView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            0,
            1f
        ))

        adView = AdView(this).apply {
            setAdSize(AdSize.BANNER)
            adUnitId = BuildConfig.ADMOB_BANNER_ID
        }

        rootLayout.addView(adView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        setContentView(rootLayout)
        hideSystemUI()

        adView.loadAd(AdRequest.Builder().build())
        val gameUrl = if (BuildConfig.DEBUG) "file:///android_asset/game.html?debug=1" else "file:///android_asset/game.html"
        webView.loadUrl(gameUrl)
    }

    // ==================== REWARDED AD ====================

    private fun loadRewardedAd() {
        RewardedAd.load(
            this,
            BuildConfig.ADMOB_REWARDED_ID,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    rewardedAd = ad
                    Log.d(TAG, "Rewarded ad loaded")
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    rewardedAd = null
                    Log.d(TAG, "Rewarded ad failed: ${error.message}")
                }
            }
        )
    }

    private fun showRewardedAd(onRewardEarned: () -> Unit) {
        val ad = rewardedAd
        if (ad != null) {
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() {
                    rewardedAd = null
                    loadRewardedAd()
                }

                override fun onAdFailedToShowFullScreenContent(error: AdError) {
                    rewardedAd = null
                    loadRewardedAd()
                    notifyAdNotAvailable()
                }
            }
            ad.show(this) { rewardItem ->
                Log.d(TAG, "User earned reward: ${rewardItem.amount} ${rewardItem.type}")
                onRewardEarned()
            }
        } else {
            loadRewardedAd()
            notifyAdNotAvailable()
        }
    }

    // ==================== INTERSTITIAL AD ====================

    private fun loadInterstitialAd() {
        InterstitialAd.load(
            this,
            BuildConfig.ADMOB_INTERSTITIAL_ID,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    interstitialAd = ad
                    Log.d(TAG, "Interstitial ad loaded")
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    interstitialAd = null
                    Log.d(TAG, "Interstitial ad failed: ${error.message}")
                }
            }
        )
    }

    private fun showInterstitialAd() {
        val ad = interstitialAd
        if (ad != null) {
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() {
                    interstitialAd = null
                    loadInterstitialAd()
                }

                override fun onAdFailedToShowFullScreenContent(error: AdError) {
                    interstitialAd = null
                    loadInterstitialAd()
                }
            }
            ad.show(this)
        } else {
            loadInterstitialAd()
        }
    }

    // ==================== JS CALLBACKS ====================

    private fun grantBonusHint() {
        runOnUiThread {
            webView.evaluateJavascript("grantBonusHint();", null)
        }
    }

    private fun grantDoubleStars() {
        runOnUiThread {
            webView.evaluateJavascript("grantDoubleStars();", null)
        }
    }

    private fun notifyAdNotAvailable() {
        runOnUiThread {
            webView.evaluateJavascript("onAdNotAvailable();", null)
        }
    }

    inner class GameBridge {
        @JavascriptInterface
        fun isDebugBuild(): Boolean = BuildConfig.DEBUG

        @JavascriptInterface
        fun logDebug(msg: String) {
            if (!BuildConfig.DEBUG) return
            Log.d("KnotTwistedRec", msg)
        }

        @JavascriptInterface
        fun saveDebugVideo(base64Data: String, filename: String, mimeType: String = "video/webm"): String {
            if (!BuildConfig.DEBUG) return "disabled"
            return try {
                val cleanBase64 = base64Data.substringAfter("base64,", base64Data)
                var bytes = Base64.decode(cleanBase64, Base64.DEFAULT)
                var cleanMime = if (mimeType.contains("mp4")) "video/mp4" else "video/webm"
                var safeName = filename.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank {
                    if (cleanMime == "video/mp4") "knot-twisted-reel.mp4" else "knot-twisted-reel.webm"
                }
                Log.d("KnotTwistedRec", "saveDebugVideo: name=$safeName mime=$cleanMime bytes=${bytes.size} sdk=${Build.VERSION.SDK_INT} model=${Build.MODEL}")

                var remuxInfo = "raw"
                if (cleanMime == "video/mp4") {
                    val remuxed = remuxMp4WithMediaMuxer(bytes)
                    if (remuxed != null) {
                        bytes = remuxed.first
                        remuxInfo = remuxed.second
                        Log.d("KnotTwistedRec", "Remuxed MP4: $remuxInfo newBytes=${bytes.size}")
                    } else {
                        remuxInfo = "remux-fallback"
                    }
                }

                var savedUri: android.net.Uri? = null
                var savedPath: String? = null

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.DISPLAY_NAME, safeName)
                        put(MediaStore.Video.Media.MIME_TYPE, cleanMime)
                        put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/KnotTwisted")
                        put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                    val resolver = contentResolver
                    val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                        ?: throw IllegalStateException("MediaStore insert returned null")
                    resolver.openOutputStream(uri)?.use { out ->
                        out.write(bytes)
                        out.flush()
                    } ?: throw IllegalStateException("Cannot open MediaStore output stream")
                    values.clear()
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    savedUri = uri
                } else {
                    @Suppress("DEPRECATION")
                    val moviesDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "KnotTwisted")
                    if (!moviesDir.exists()) moviesDir.mkdirs()
                    val outFile = File(moviesDir, safeName)
                    FileOutputStream(outFile).use { it.write(bytes) }
                    MediaScannerConnection.scanFile(this@MainActivity, arrayOf(outFile.absolutePath), arrayOf(cleanMime), null)
                    savedPath = outFile.absolutePath
                }

                var durationMs = -1L
                var vidW = ""
                var vidH = ""
                val retriever = MediaMetadataRetriever()
                try {
                    if (savedUri != null) retriever.setDataSource(this@MainActivity, savedUri)
                    else if (savedPath != null) retriever.setDataSource(savedPath)
                    durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: -1L
                    vidW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH) ?: "?"
                    vidH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT) ?: "?"
                } catch (me: Exception) {
                    Log.w("KnotTwistedRec", "MediaMetadataRetriever failed: ${me.message}")
                } finally {
                    try { retriever.release() } catch (_: Exception) {}
                }

                val durStr = if (durationMs >= 0) String.format("%.1fs", durationMs / 1000.0) else "unknown"
                val summary = "OK: ${bytes.size / 1024}KB | ${durStr} | ${vidW}x${vidH} | $cleanMime ($remuxInfo)"
                Log.d("KnotTwistedRec", "Saved result -> $summary")
                runOnUiThread {
                    Toast.makeText(this@MainActivity, "Saved ($durStr, ${bytes.size / 1024}KB) -> Movies/KnotTwisted/$safeName", Toast.LENGTH_LONG).show()
                }
                summary
            } catch (e: Exception) {
                Log.e("KnotTwistedRec", "Failed to save debug video", e)
                val err = "ERR: ${e.message}"
                runOnUiThread {
                    Toast.makeText(this@MainActivity, "Save failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
                err
            }
        }

        private fun remuxMp4WithMediaMuxer(inputBytes: ByteArray): Pair<ByteArray, String>? {
            val tempIn = File(cacheDir, "raw_rec_${System.currentTimeMillis()}.mp4")
            val tempOut = File(cacheDir, "fixed_rec_${System.currentTimeMillis()}.mp4")
            val extractor = MediaExtractor()
            var muxer: MediaMuxer? = null
            return try {
                FileOutputStream(tempIn).use { it.write(inputBytes) }
                extractor.setDataSource(tempIn.absolutePath)
                var videoTrackIdx = -1
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val mime = fmt.getString(android.media.MediaFormat.KEY_MIME) ?: ""
                    if (mime.startsWith("video/")) {
                        videoTrackIdx = i
                        break
                    }
                }
                if (videoTrackIdx < 0) return null

                extractor.selectTrack(videoTrackIdx)
                val format = extractor.getTrackFormat(videoTrackIdx)
                muxer = MediaMuxer(tempOut.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val outTrackIdx = muxer.addTrack(format)
                muxer.start()

                val buffer = ByteBuffer.allocate(1024 * 1024)
                val info = MediaCodec.BufferInfo()
                var sampleCount = 0
                var prevPtsUs = -1L
                while (true) {
                    val sampleSize = extractor.readSampleData(buffer, 0)
                    if (sampleSize < 0) break
                    var ptsUs = extractor.sampleTime
                    if (ptsUs < 0) ptsUs = if (prevPtsUs < 0) 0L else prevPtsUs + 33333L
                    if (prevPtsUs >= 0 && ptsUs <= prevPtsUs) ptsUs = prevPtsUs + 33333L
                    prevPtsUs = ptsUs

                    val exFlags = extractor.sampleFlags
                    var codecFlags = 0
                    if ((exFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                        codecFlags = codecFlags or MediaCodec.BUFFER_FLAG_KEY_FRAME
                    }
                    info.set(0, sampleSize, ptsUs, codecFlags)
                    muxer.writeSampleData(outTrackIdx, buffer, info)
                    sampleCount++
                    extractor.advance()
                }
                muxer.stop()
                muxer.release()
                muxer = null

                if (sampleCount <= 1 || !tempOut.exists() || tempOut.length() == 0L) return null
                val outBytes = tempOut.readBytes()
                Pair(outBytes, "remuxed:${sampleCount}samples")
            } catch (e: Exception) {
                Log.w("KnotTwistedRec", "remuxMp4WithMediaMuxer failed: ${e.message}")
                null
            } finally {
                try { muxer?.release() } catch (_: Exception) {}
                try { extractor.release() } catch (_: Exception) {}
                tempIn.delete()
                tempOut.delete()
            }
        }

        @JavascriptInterface
        fun requestAdForHint() {
            runOnUiThread { showRewardedAd { grantBonusHint() } }
        }

        @JavascriptInterface
        fun requestAdForDoubleStars() {
            runOnUiThread { showRewardedAd { grantDoubleStars() } }
        }

        @JavascriptInterface
        fun showInterstitial() {
            runOnUiThread { showInterstitialAd() }
        }

        @JavascriptInterface
        fun saveLevel(lvl: Int) {
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putInt(KEY_SAVED_LEVEL, lvl)
                .apply()
        }

        @JavascriptInterface
        fun getSavedLevel(): Int {
            return getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .getInt(KEY_SAVED_LEVEL, 1)
        }

        @JavascriptInterface
        fun vibrate(duration: Long) {
            try {
                val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                if (vibrator.hasVibrator()) {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(duration)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Vibration failed", e)
            }
        }

        @JavascriptInterface
        fun shareScore(text: String) {
            runOnUiThread {
                try {
                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    val shareIntent = Intent.createChooser(sendIntent, "Share your Knot Twisted score")
                    startActivity(shareIntent)
                } catch (e: Exception) {
                    Log.e(TAG, "Share failed", e)
                    Toast.makeText(this@MainActivity, "Unable to open share sheet", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // ==================== BACK BUTTON ====================

    @Deprecated("Use onBackPressedDispatcher")
    override fun onBackPressed() {
        val now = System.currentTimeMillis()
        if (now - lastBackPressTime < BACK_PRESS_INTERVAL) {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        } else {
            lastBackPressTime = now
            Toast.makeText(this, "Press back again to exit", Toast.LENGTH_SHORT).show()
        }
    }

    // ==================== SYSTEM UI ====================

    private fun hideSystemUI() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.let {
                it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                it.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                )
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUI()
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
        adView.resume()
        hideSystemUI()
    }

    override fun onPause() {
        adView.pause()
        webView.onPause()
        // Save current level when app goes to background
        webView.evaluateJavascript("typeof level !== 'undefined' ? level : 1") { result ->
            val lvl = result.trim().toIntOrNull() ?: 1
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putInt(KEY_SAVED_LEVEL, lvl)
                .apply()
        }
        super.onPause()
    }

    override fun onDestroy() {
        adView.destroy()
        webView.loadUrl("about:blank")
        webView.removeAllViews()
        webView.destroy()
        super.onDestroy()
    }
}
