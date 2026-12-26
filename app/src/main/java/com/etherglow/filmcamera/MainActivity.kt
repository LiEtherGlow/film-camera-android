package com.etherglow.filmcamera

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.ViewGroup
import android.webkit.PermissionRequest
import android.webkit.ServiceWorkerClient
import android.webkit.ServiceWorkerController
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * 胶片相机 WebView 壳（阶段 1）。
 *
 * 设计约束：
 *  - 启动 URL 必须带 sharecode，否则发布平台返回 403「链接不完整」；
 *  - getUserMedia 需要 CAMERA 运行时权限 + WebChromeClient.onPermissionRequest 显式授权；
 *  - Service Worker / IndexedDB / WebGL2 依赖 Chromium WebView，需 hardwareAccelerated；
 *  - 不做 URL 拦截改写，保证 Web 端成像链路（FilmEngine / FrameRenderer）原样运行。
 */
class MainActivity : Activity() {

    companion object {
        private const val START_URL =
            "https://film-camera-app-84701.app.workbuddy.host/?sharecode=2TX2CTSJ76"
        private const val HOST = "film-camera-app-84701.app.workbuddy.host"
        private const val REQ_CAMERA = 1001
    }

    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        web = WebView(this)
        web.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        setContentView(web)

        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.databaseEnabled = true
        s.allowFileAccess = true
        s.mediaPlaybackRequiresUserGesture = false
        s.cacheMode = WebSettings.LOAD_DEFAULT
        s.useWideViewPort = true
        s.loadWithOverviewMode = true
        s.setSupportZoom(false)
        s.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                // 站内交给 WebView（保持同源 cookie / SW）；站外一律拦下，避免跳出相机
                return request.url?.host != HOST
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                val allowed = request.resources.filter {
                    it == PermissionRequest.RESOURCE_VIDEO_CAPTURE ||
                        it == PermissionRequest.RESOURCE_AUDIO_CAPTURE
                }.toTypedArray()
                runOnUiThread {
                    if (allowed.isNotEmpty()) request.grant(allowed) else request.deny()
                }
            }
        }

        // API 24+ WebView 的 Service Worker 由 ServiceWorkerController 管理；
        // 显式挂一个不拦截的 client，避免个别 WebView 版本默认丢弃 SW 请求。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            ServiceWorkerController.getInstance()
                .setServiceWorkerClient(object : ServiceWorkerClient() {})
        }

        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            web.loadUrl(START_URL)
        } else {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), REQ_CAMERA)
            // 即便拒绝权限也加载：Web 端有「演示取景」完整试拍路径
            web.loadUrl(START_URL)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_CAMERA &&
            grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        ) {
            web.reload()
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && web.canGoBack()) {
            web.goBack()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onPause() {
        web.onPause()
        super.onPause()
    }

    override fun onResume() {
        web.onResume()
        super.onResume()
    }

    override fun onDestroy() {
        web.destroy()
        super.onDestroy()
    }
}
