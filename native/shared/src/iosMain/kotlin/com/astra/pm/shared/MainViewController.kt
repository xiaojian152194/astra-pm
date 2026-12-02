package com.astra.pm.shared

import androidx.compose.ui.window.ComposeUIViewController
import com.astra.pm.shared.ui.AppRoot
import platform.UIKit.UIViewController

/**
 * iOS 入口：Swift 侧 MainViewControllerKt.MainViewController() 拿到这个 UIViewController，
 * 再用 UIViewControllerRepresentable 包进 SwiftUI。
 */
fun MainViewController(apiBaseUrl: String = "http://117.73.22.90:8080/api"): UIViewController =
    ComposeUIViewController { AppRoot(apiBaseUrl) }
