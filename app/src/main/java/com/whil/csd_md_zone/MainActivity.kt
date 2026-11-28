package com.whil.csd_md_zone

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.util.Base64
import android.view.View
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ProgressBar
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.io.FileOutputStream

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar

    private val dashboardUrl = "https://script.google.com/macros/s/https://script.google.com/macros/s/AKfycbyCEOBZPCdtDWMMNGC78xpy5cqpL7dCJASYPRNwnWkifGx37JUzKYyIZr-yvdyOXFlY/exec/exec"

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webView)
        progressBar = findViewById(R.id.progressBar)

        val settings: WebSettings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.builtInZoomControls = true
        settings.displayZoomControls = false
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                progressBar.visibility = if (newProgress < 100) View.VISIBLE else View.GONE
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                return false
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                progressBar.visibility = View.GONE
                hideLedgerUploadInApp(view)
            }
        }

        webView.setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
            try {
                if (url.startsWith("blob:")) {
                    webView.evaluateJavascript(
                        """
                        (function() {
                            fetch('$url').then(r => r.blob()).then(b => {
                                const reader = new FileReader();
                                reader.onloadend = function() {
                                    AndroidBridge.saveBase64File(reader.result, '${URLUtil.guessFileName(url, contentDisposition, mimetype)}');
                                };
                                reader.readAsDataURL(b);
                            });
                        })();
                        """.trimIndent(),
                        null
                    )
                } else {
                    val request = DownloadManager.Request(Uri.parse(url))
                    request.setMimeType(mimetype)
                    request.addRequestHeader("User-Agent", userAgent)
                    val fileName = URLUtil.guessFileName(url, contentDisposition, mimetype)
                    request.setTitle(fileName)
                    request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                    val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                    dm.enqueue(request)
                    Toast.makeText(this, "Downloading $fileName...", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(this, "Download error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }

        webView.addJavascriptInterface(WebAppInterface(this), "AndroidBridge")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    finish()
                }
            }
        })

        webView.loadUrl(dashboardUrl)
    }

    private fun hideLedgerUploadInApp(view: WebView?) {
        val js = """
            (function() {
                function lockViewOnly() {
                    var tabBtn = document.getElementById('rtab-t4');
                    var tabPane = document.getElementById('tab-t4');
                    if (tabBtn) tabBtn.style.display = 'none';
                    if (tabPane) tabPane.style.display = 'none';
                    if (typeof ACTIVE_TAB !== 'undefined' && ACTIVE_TAB === 't4' && typeof showReportTab === 'function') {
                        showReportTab('t1');
                    }
                }
                lockViewOnly();
                var obs = new MutationObserver(lockViewOnly);
                obs.observe(document.body, { childList: true, subtree: true });
            })();
        """.trimIndent()
        view?.evaluateJavascript(js, null)
    }

    class WebAppInterface(private val context: Context) {
        @android.webkit.JavascriptInterface
        fun saveBase64File(dataUrl: String, defaultName: String) {
            try {
                val base64Part = dataUrl.substringAfter(",", "")
                if (base64Part.isEmpty()) return
                val bytes = Base64.decode(base64Part, Base64.DEFAULT)
                val outName = if (defaultName.endsWith(".xlsx")) defaultName else "WHIL_Target_Achievement.xlsx"
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (!dir.exists()) dir.mkdirs()
                val file = File(dir, outName)
                FileOutputStream(file).use { it.write(bytes) }
                (context as? AppCompatActivity)?.runOnUiThread {
                    Toast.makeText(context, "Saved to Downloads/$outName", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                (context as? AppCompatActivity)?.runOnUiThread {
                    Toast.makeText(context, "Save failed: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
