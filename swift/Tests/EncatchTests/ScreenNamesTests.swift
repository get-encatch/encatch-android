import XCTest
@testable import Encatch

/// Automatic UIKit screen names (`EncatchConfig.autoTrackScreens`), and the tracker's core entry.
final class ScreenNamesTests: XCTestCase {
    func testAViewControllerIsNamedByItsTypeWithoutViewController() {
        XCTAssertEqual(ScreenNames.viewControllerName(typeName: "CheckoutViewController"), "Checkout")
        XCTAssertEqual(ScreenNames.viewControllerName(typeName: "MyApp.CheckoutViewController"), "Checkout")
        XCTAssertEqual(ScreenNames.viewControllerName(typeName: "SettingsScreen"), "SettingsScreen")
        XCTAssertEqual(ScreenNames.viewControllerName(typeName: "ViewController"), "ViewController")
    }

    func testASwiftUIHostingControllerIsNamedByItsRootView() {
        XCTAssertEqual(ScreenNames.viewControllerName(typeName: "UIHostingController<HomeView>"), "HomeView")
        XCTAssertEqual(
            ScreenNames.viewControllerName(typeName: "UIHostingController<ModifiedContent<ProfileView, _EnvironmentKeyWritingModifier<Optional<Store>>>>"),
            "ProfileView"
        )
        XCTAssertEqual(ScreenNames.viewControllerName(typeName: "UIHostingController<Optional<CartView>>"), "CartView")
    }

    func testNoNameForAnyViewOrSwiftUIInternals() {
        XCTAssertNil(ScreenNames.viewControllerName(typeName: "UIHostingController<AnyView>"))
        XCTAssertNil(ScreenNames.viewControllerName(typeName: "UIHostingController<_UnaryViewAdaptor<EmptyView>>"))
        XCTAssertNil(ScreenNames.viewControllerName(typeName: "_UIPrivateController"))
        XCTAssertNil(ScreenNames.viewControllerName(typeName: ""))
        XCTAssertNil(ScreenNames.viewControllerName(typeName: "ListViewController<Item>"))
        XCTAssertNil(ScreenNames.viewControllerName(typeName: "NavigationStackHostingController<AnyView>"))
        XCTAssertNil(ScreenNames.viewControllerName(typeName: "UIHostingController<ModifiedContent<AnyView, RootModifier>>"))
    }

    func testTheTrackersScreensCountOnlyWithAutoTrackScreens() async throws {
        for on in [false, true] {
            let server = FakeServer()
            let sdk = try await makeTestSDK(server: server, launchStart: true) { _ in }
            defer { sdk.stop() }
            if on {
                try await sdk.initialize(apiKey: "test-api-key-12345", config: EncatchConfig(apiBaseUrl: "https://api.test", autoTrackScreens: true))
            }
            await sleepMs(150)
            server.reset()
            sdk.trackViewControllerScreen("Checkout")
            await sleepMs(250)
            XCTAssertEqual(server.count("track-screen"), on ? 1 : 0, "autoTrackScreens: \(on)")
        }
    }
}
