import SwiftUI
import Shared

/// 把 Kotlin 侧的 Compose 界面包成 SwiftUI 视图。
///
/// Kotlin 的默认参数不会导出到 Swift，`shared` 里提供了**无参重载**，
/// 所以这里直接调用 `MainViewController()` 即可。
struct ContentView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
