#if canImport(UIKit) && !os(watchOS)
import ObjectiveC
import SafariServices
import UIKit

/// Automatic UIKit screen tracking (`EncatchConfig.autoTrackScreens`), modelled on PostHog's iOS SDK:
/// `UIViewController.viewDidAppear(_:)` and `viewDidDisappear(_:)` are swizzled once. Each appearance
/// (and each dismissal, which gives no appearance to the screen under a sheet) makes the screen the
/// top-most view controller of that window: through presented controllers, navigation, tab, split
/// and page controllers, and a custom container with one visible child covering most of it. Apple's
/// own controllers (alerts, search, share sheet, pickers, SwiftUI's internal hosts) and Encatch's
/// survey are not screens. Main thread only. A controller whose `viewDidAppear` doesn't call super
/// isn't seen.
enum UIKitScreenTracker {
    private static var swizzled = false
    private static weak var sdk: Encatch?
    private static weak var lastController: UIViewController?
    private static var lastName: String?

    /// Swizzles once, sends this instance the screens, and tracks the screen on display now.
    static func install(for instance: Encatch) {
        guard Thread.isMainThread else {
            DispatchQueue.main.async { [weak instance] in instance.map { install(for: $0) } }
            return
        }
        sdk = instance
        if !swizzled {
            swizzled = true
            let cls: AnyClass = UIViewController.self
            exchange(cls, #selector(UIViewController.viewDidAppear(_:)), #selector(UIViewController.encatch_viewDidAppear(_:)))
            exchange(cls, #selector(UIViewController.viewDidDisappear(_:)), #selector(UIViewController.encatch_viewDidDisappear(_:)))
        }
        // a new initialize (also after clearAll) starts from the screen on display
        lastController = nil
        lastName = nil
        evaluateActiveWindow()
    }

    private static func exchange(_ cls: AnyClass, _ original: Selector, _ replacement: Selector) {
        guard let a = class_getInstanceMethod(cls, original), let b = class_getInstanceMethod(cls, replacement) else { return }
        method_exchangeImplementations(a, b)
    }

    static func viewDidAppear(in controller: UIViewController) {
        guard let window = controller.viewIfLoaded?.window else { return }
        evaluate(window)
    }

    static func viewDidDisappear(of controller: UIViewController) {
        // a sheet, popover or over-full-screen dismissal gives the screen under it no viewDidAppear
        let dismissed = controller.isBeingDismissed || controller.navigationController?.isBeingDismissed == true
            || controller.parent?.isBeingDismissed == true
        guard dismissed else { return }
        DispatchQueue.main.async { evaluateActiveWindow() }
    }

    private static func evaluateActiveWindow() {
        if let window = activeWindow() { evaluate(window) }
    }

    private static func evaluate(_ window: UIWindow) {
        // app windows only: a toast, HUD or debug overlay window is not a screen
        guard window.windowLevel == .normal, !isKeyboardWindow(window),
              let root = window.rootViewController,
              let (top, name) = screen(from: root)
        else { return }
        // the same controller appearing again (an alert closed over it) isn't a new screen
        if lastController === top && lastName == name { return }
        lastController = top
        lastName = name
        sdk?.trackViewControllerScreen(name)
    }

    /// The top-most screen and its name: the top-most controller, or its nearest named ancestor when
    /// it has no name of its own; nil when it is Encatch's survey or an Apple controller over the app.
    static func screen(from root: UIViewController) -> (UIViewController, String)? {
        guard let top = topViewController(from: root), !isIgnored(top) else { return nil }
        var candidate: UIViewController? = top
        while let current = candidate {
            if let name = screenName(for: current) { return (current, name) }
            candidate = current.parent
        }
        return nil
    }

    // MARK: - Finding the screen

    static func topViewController(from controller: UIViewController, depth: Int = 0) -> UIViewController? {
        guard depth < 32 else { return controller }
        if let presented = controller.presentedViewController, !presented.isBeingDismissed {
            return topViewController(from: presented, depth: depth + 1)
        }
        // checked on the real class chain: a private UIKit controller may claim a container's kind
        // through isKind(of:) without its API (PostHog's iPad print-panel crash)
        if isReally(controller, UINavigationController.self), let nav = controller as? UINavigationController {
            if let top = nav.topViewController { return topViewController(from: top, depth: depth + 1) }
            return nav
        }
        if isReally(controller, UITabBarController.self), let tab = controller as? UITabBarController {
            if let selected = tab.selectedViewController { return topViewController(from: selected, depth: depth + 1) }
            return tab
        }
        if isReally(controller, UISplitViewController.self), let split = controller as? UISplitViewController {
            // collapsed: one column holds everything; expanded: the detail column is the screen
            let column = split.isCollapsed ? split.viewControllers.first : split.viewControllers.last
            if let column { return topViewController(from: column, depth: depth + 1) }
            return split
        }
        if isReally(controller, UIPageViewController.self), let page = controller as? UIPageViewController,
           let current = page.viewControllers?.first {
            return topViewController(from: current, depth: depth + 1)
        }
        // a custom container: go down only into one visible child that covers most of it
        let visible = controller.children.filter { isVisible($0, in: controller) }
        if visible.count == 1, covers(visible[0], controller) {
            return topViewController(from: visible[0], depth: depth + 1)
        }
        return controller
    }

    /// Whether [controller]'s real class chain contains [kind].
    private static func isReally(_ controller: UIViewController, _ kind: AnyClass) -> Bool {
        var cls: AnyClass? = object_getClass(controller)
        while let current = cls {
            if current == kind { return true }
            cls = class_getSuperclass(current)
        }
        return false
    }

    private static func isVisible(_ child: UIViewController, in parent: UIViewController) -> Bool {
        guard let view = child.viewIfLoaded, view.window != nil, !view.isHidden, view.alpha > 0.01,
              let parentView = parent.viewIfLoaded
        else { return false }
        let frame = view.convert(view.bounds, to: parentView)
        return frame.width > 0 && frame.height > 0 && frame.intersects(parentView.bounds)
    }

    private static func covers(_ child: UIViewController, _ parent: UIViewController) -> Bool {
        guard let view = child.viewIfLoaded, let parentView = parent.viewIfLoaded else { return false }
        let visible = view.convert(view.bounds, to: parentView).intersection(parentView.bounds)
        let area = parentView.bounds.width * parentView.bounds.height
        return area > 0 && visible.width * visible.height >= area * 0.5
    }

    private static func activeWindow() -> UIWindow? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let active = scenes.filter { $0.activationState == .foregroundActive }.flatMap(\.windows)
        let all = (active + scenes.flatMap(\.windows)).filter { $0.windowLevel == .normal && !isKeyboardWindow($0) }
        return all.first(where: \.isKeyWindow) ?? all.first
    }

    private static func isKeyboardWindow(_ window: UIWindow) -> Bool {
        let name = NSStringFromClass(type(of: window))
        return name.contains("UITextEffectsWindow") || name.contains("UIRemoteKeyboardWindow")
    }

    /// Encatch's survey and Apple's own controllers over the app (alerts, search, share sheet,
    /// pickers, the in-app browser) are not screens: the screen under them stays the screen.
    private static func isIgnored(_ controller: UIViewController) -> Bool {
        if controller is EncatchFormViewController || controller is SFSafariViewController { return true }
        return isAppleController(controller) && !(controller is UINavigationController)
            && !(type(of: controller) == UIViewController.self) && !isHostingController(controller)
    }

    private static func isAppleController(_ controller: UIViewController) -> Bool {
        Bundle(for: type(of: controller)).bundleIdentifier?.hasPrefix("com.apple.") == true
    }

    private static func isHostingController(_ controller: UIViewController) -> Bool {
        String(describing: type(of: controller)).hasPrefix("UIHostingController<")
    }

    /// A plain `UIViewController` uses its title; an app's controller (or a SwiftUI hosting controller)
    /// its type name (see `ScreenNames`); Apple's other controllers have no screen name.
    static func screenName(for controller: UIViewController) -> String? {
        if type(of: controller) == UIViewController.self {
            let title = controller.title?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            return title.isEmpty ? nil : title
        }
        if isAppleController(controller) && !isHostingController(controller) { return nil }
        return ScreenNames.viewControllerName(typeName: String(describing: type(of: controller)))
    }
}

extension UIViewController {
    @objc dynamic func encatch_viewDidAppear(_ animated: Bool) {
        // after the swizzle this runs the original viewDidAppear(_:)
        encatch_viewDidAppear(animated)
        UIKitScreenTracker.viewDidAppear(in: self)
    }

    @objc dynamic func encatch_viewDidDisappear(_ animated: Bool) {
        // after the swizzle this runs the original viewDidDisappear(_:)
        encatch_viewDidDisappear(animated)
        UIKitScreenTracker.viewDidDisappear(of: self)
    }
}
#endif
