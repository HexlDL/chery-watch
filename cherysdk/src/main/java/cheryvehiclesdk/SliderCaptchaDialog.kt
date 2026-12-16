package io.github.cheryvehiclesdk

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.content.res.Configuration
import android.view.Gravity
import android.view.Window
import android.widget.TextView
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

enum class SliderPresentation { LIGHTWEIGHT, OFFICIAL }

/** Manual slider page. Completion does not send an SMS. Call on the UI thread. */
object SliderCaptchaDialog {
    fun show(activity: Activity, session: SliderSession, completion: (Result<SliderSession>) -> Unit): Dialog =
        show(activity, session, SliderPresentation.LIGHTWEIGHT, completion)

    fun show(activity: Activity, session: SliderSession, presentation: SliderPresentation, completion: (Result<SliderSession>) -> Unit): Dialog {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Present slider on UI thread" }
        check(session.status == "pending") { "Create a new slider session" }
        check(WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) { "Update Android System WebView to support origin-scoped messages" }
        val lightweight = presentation == SliderPresentation.LIGHTWEIGHT
        val source = if (lightweight) "https://appassets.androidplatform.net/assets/chery_slider.html" else session.descriptor().getString("url")
        val html = if (lightweight) session.prepareLightweight(source).getString("html") else null
        val origin = if (lightweight) "https://appassets.androidplatform.net" else "https://hybrid-sapp.chery.cn"
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val density=activity.resources.displayMetrics.density
        fun dp(value:Int)=(value*density).toInt()
        val dark=activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val surface=Color.parseColor(if(dark) "#0d1420" else "#f5f7fb")
        val ink=Color.parseColor(if(dark) "#edf3fe" else "#182337")
        val muted=Color.parseColor(if(dark) "#9aaac0" else "#738097")
        val web = WebView(activity)
        val handler = Handler(Looper.getMainLooper())
        var done = false
        lateinit var timeout: Runnable
        fun finish(result: Result<SliderSession>) {
            if (done) return
            done = true
            handler.removeCallbacks(timeout)
            if (result.isFailure) session.cancel()
            WebViewCompat.removeWebMessageListener(web, "spBridge")
            web.stopLoading()
            dialog.dismiss()
            web.destroy()
            completion(result)
        }
        timeout = Runnable { finish(Result.failure(IllegalStateException("Slider expired"))) }
        fun trusted(url: Uri): Boolean = if (lightweight) url.toString() == source else url.scheme == "https" && url.host?.lowercase(java.util.Locale.ROOT) == "hybrid-sapp.chery.cn" && url.port in listOf(-1, 443) && url.userInfo == null && url.path == "/pages/switch/indexTX"
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
        }
        web.setBackgroundColor(surface)
        web.overScrollMode=WebView.OVER_SCROLL_NEVER
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                if (request.isForMainFrame) !trusted(request.url) else request.url.scheme != "https"
            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: android.webkit.WebResourceError) {
                if (request.isForMainFrame) finish(Result.failure(IllegalStateException("Slider page failed to load")))
            }
        }
        WebViewCompat.addWebMessageListener(web, "spBridge", setOf(origin)) { view, message, callingOrigin, mainFrame, _ ->
            if (!done && mainFrame && callingOrigin.scheme == "https" && callingOrigin.host?.lowercase(java.util.Locale.ROOT) == Uri.parse(origin).host && callingOrigin.port in listOf(-1, 443) && callingOrigin.userInfo == null) {
                try {
                    val url = if (lightweight) source else (view.url ?: throw IllegalStateException("Missing page URL"))
                    when (session.acceptMessage(message.data ?: "", url)) {
                        "verified" -> finish(Result.success(session))
                        "cancelled" -> finish(Result.failure(IllegalStateException("Slider cancelled")))
                    }
                } catch (error: Exception) { finish(Result.failure(error)) }
            }
        }
        web.setBackgroundColor(Color.TRANSPARENT)
        dialog.setContentView(web)
        dialog.setOnDismissListener { if (!done) finish(Result.failure(IllegalStateException("Slider cancelled"))) }
        dialog.show()
        // 不再显示外层「安全验证」壳子弹窗，让验证码页面自带的弹层直接浮在登录页上方。
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setDimAmount(0f)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setGravity(Gravity.CENTER)
        }
        handler.postDelayed(timeout, 300000)
        if (html != null) web.loadDataWithBaseURL(source, html, "text/html", "UTF-8", source)
        else web.loadUrl(source)
        return dialog
    }
}
