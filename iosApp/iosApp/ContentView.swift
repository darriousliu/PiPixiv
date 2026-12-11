import UIKit
import SwiftUI
import PiPixivKit

/// 在 UIKit 容器层控制状态栏图标亮暗，避免 SwiftUI `.preferredColorScheme` 改写 trait 翻转 Compose 的深浅色判定。
private final class StatusBarHostViewController: UIViewController {
    private var statusBarStyleOverride: UIStatusBarStyle = .default
    private var childController: UIViewController?

    override var preferredStatusBarStyle: UIStatusBarStyle {
        statusBarStyleOverride
    }

    override var childForStatusBarStyle: UIViewController? {
        nil
    }

    func embed(_ controller: UIViewController) {
        addChild(controller)
        controller.view.frame = view.bounds
        controller.view.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        view.addSubview(controller.view)
        controller.didMove(toParent: self)
        childController = controller
    }

    func updateStatusBarStyle(code: Int32) {
        let nextStyle: UIStatusBarStyle
        switch code {
        case 1:
            nextStyle = .darkContent
        case 2:
            nextStyle = .lightContent
        default:
            nextStyle = .default
        }
        guard statusBarStyleOverride != nextStyle else { return }
        statusBarStyleOverride = nextStyle
        setNeedsStatusBarAppearanceUpdate()
    }
}

struct ComposeView: UIViewControllerRepresentable {
    @Binding var isStatusBarHidden: Bool

    func makeUIViewController(context: Context) -> UIViewController {
        AppDelegate.ensureInitialized()
        let host = StatusBarHostViewController()
        let composeController = PiPixiv.shared.makeMainViewController(
            onStatusBarVisibilityChange: { hidden in
                DispatchQueue.main.async {
                    withAnimation(.easeInOut(duration: 0.2)) {
                        isStatusBarHidden = hidden
                    }
                }
            },
            onStatusBarStyleChange: { [weak host] styleCode in
                DispatchQueue.main.async {
                    host?.updateStatusBarStyle(code: styleCode)
                }
            }
        )
        host.embed(composeController)
        return host
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

struct ContentView: View {
    @State private var isStatusBarHidden = false

    var body: some View {
        ZStack {
            ComposeView(isStatusBarHidden: $isStatusBarHidden)
                .ignoresSafeArea()
                .modifier(StatusBarVisibility(isHidden: isStatusBarHidden))
            AppleTranslationHostsOverlay()
        }
    }
}

private struct StatusBarVisibility: ViewModifier {
    let isHidden: Bool

    func body(content: Content) -> some View {
        if #available(iOS 27.0, *) {
            content.toolbarVisibility(isHidden ? .hidden : .visible, for: .statusBar)
        } else {
            // The status bar toolbar placement is only available starting with iOS 27.
            content.statusBarHidden(isHidden)
        }
    }
}
