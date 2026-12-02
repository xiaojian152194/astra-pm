package com.astra.pm.shared

import androidx.compose.ui.window.ComposeUIViewController
import com.astra.pm.shared.ui.AppRoot
import platform.UIKit.UIViewController

/** 默认后端地址（测试环境）。上线换成 HTTPS 域名即可。 */
const val DEFAULT_API_BASE_URL: String = "http://117.73.22.90:8080/api"

/**
 * iOS 入口。
 *
 * 注意：Kotlin 的默认参数**不会**导出到 Objective-C/Swift，
 * 所以这里写成两个显式重载，Swift 里 `MainViewControllerKt.MainViewController()`
 * 才不会报 "missing argument for parameter 'apiBaseUrl'"。
 */
fun MainViewController(): UIViewController = MainViewController(DEFAULT_API_BASE_URL)

fun MainViewController(apiBaseUrl: String): UIViewController =
    ComposeUIViewController { AppRoot(apiBaseUrl) }
