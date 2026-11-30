import Foundation

/// Screen names for automatic UIKit screen tracking (`EncatchConfig.autoTrackScreens`), from a view
/// controller's type name. Platform-independent so it is tested on macOS too.
enum ScreenNames {
    /// `CheckoutViewController` → `Checkout`; `MyApp.CheckoutViewController` → `Checkout`;
    /// `UIHostingController<ModifiedContent<HomeView, …>>` → `HomeView`. Nil for no usable name
    /// (`AnyView`, SwiftUI's internal `_…` types, an empty name).
    static func viewControllerName(typeName raw: String) -> String? {
        var name = raw.trimmingCharacters(in: .whitespaces)
        if let swiftUI = swiftUIRootName(name) {
            name = swiftUI
        }
        guard !name.isEmpty else { return nil }
        // a module prefix (outside generic arguments)
        if !name.contains("<"), let dot = name.lastIndex(of: ".") {
            name = String(name[name.index(after: dot)...])
        }
        // a generic type left after unwrapping (`ListViewController<Item>`, SwiftUI's internal hosts)
        // has no stable name
        guard !name.isEmpty, !name.hasPrefix("_"), name != "AnyView", !name.contains("<") else { return nil }
        let suffix = "ViewController"
        if name.hasSuffix(suffix), name.count > suffix.count {
            name = String(name.dropLast(suffix.count))
        }
        return name
    }

    /// The root view's type inside SwiftUI's hosting and modifier wrappers, or nil when [raw] isn't one.
    static func swiftUIRootName(_ raw: String) -> String? {
        var name = raw
        var unwrapped = false
        var changed = true
        while changed {
            changed = false
            for wrapper in ["UIHostingController<", "SwiftUI.UIHostingController<", "ModifiedContent<", "SwiftUI.ModifiedContent<", "Optional<", "Swift.Optional<"] where name.hasPrefix(wrapper) {
                name = firstGenericArgument(String(name.dropFirst(wrapper.count)))
                unwrapped = true
                changed = true
            }
        }
        return unwrapped ? name : nil
    }

    /// `A<B, C>, D>` → `A<B, C>`: up to the first top-level comma or closing bracket.
    private static func firstGenericArgument(_ s: String) -> String {
        var depth = 0
        var out = ""
        for ch in s {
            if ch == "<" { depth += 1 }
            if ch == ">" {
                if depth == 0 { break }
                depth -= 1
            }
            if ch == ",", depth == 0 { break }
            out.append(ch)
        }
        return out.trimmingCharacters(in: .whitespaces)
    }
}
