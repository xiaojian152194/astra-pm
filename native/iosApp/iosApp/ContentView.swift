import SwiftUI
import Shared

/// 把 Kotlin 侧的 Compose 界面包成 SwiftUI 视图。
struct ContentView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
