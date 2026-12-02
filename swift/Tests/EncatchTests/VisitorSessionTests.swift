import XCTest
@testable import Encatch

/// The session start at launch and automatic screens (RN 1.5.0 items 1, 3 and 5, react-native-sdk
/// docs/SDK-1.5.0-CHANGES-FOR-OTHER-SDKS.md): `EncatchConfig.autoStartVisitorSession` (default
/// true), resetUser() keeping the ping as a visitor, clearAll() keeping automatic tracking off, and
/// `trackScreenAutomatically`'s rules. A "restart" is a new instance on the same device storage.
final class VisitorSessionTests: XCTestCase {
    private func launched(
        _ server: FakeServer,
        defaults: UserDefaults = makeTestDefaults(),
        quiet: Bool = false,
        skippedScreens: [String] = [],
        isFullScreen: Bool = false,
        intervalMs: Int64 = 30_000,
        before: (Encatch) -> Void = { _ in }
    ) async throws -> Encatch {
        try await makeTestSDK(
            server: server, defaults: defaults, autoStartVisitorSession: !quiet,
            skippedScreens: skippedScreens, isFullScreen: isFullScreen, launchStart: true
        ) { sdk in
            sdk.timings.pingIntervalMs = intervalMs
            before(sdk)
        }
    }

    private func screen(_ call: FakeServer.Call) -> String? {
        if case .object(let info)? = call.body["$deviceInfo"], case .string(let name)? = info["$urlOrScreenName"] { return name }
        return nil
    }

    private func screens(_ server: FakeServer) -> [String?] { server.calls("track-screen").map(screen) }

    private func identified(_ sdk: Encatch, _ server: FakeServer, _ name: String, userId: String = "user-1") async throws {
        server.respond { $0.endpoint == "identify-user" ? .init(body: #"{"userId":"\#(userId)"}"#) : .init() }
        try await sdk.identifyUser(userName: name)
        await waitFor("identified \(name)") { sdk.isIdentified() && sdk.userName == name }
        await sleepMs(100)
    }

    // ---- default (true) ------------------------------------------------------------------------

    func testDefaultAVisitorAtLaunchSendsThePingAndTheFirstScreen() async throws {
        let server = FakeServer()
        // the tracker saw the first screen before initialize
        let sdk = try await launched(server) { $0.trackScreenAutomatically("/login") }
        defer { sdk.stop() }
        await waitFor { server.count("ping") >= 1 && server.count("track-screen") == 1 }
        XCTAssertNil(server.calls("ping")[0].header("X-User-Name"))
        XCTAssertEqual(screens(server), ["/login"])
    }

    func testDefaultAutomaticScreensGoOutInOrder() async throws {
        let server = FakeServer()
        let sdk = try await launched(server)
        defer { sdk.stop() }
        ["/a", "/b", "/c", "/d"].forEach { sdk.trackScreenAutomatically($0) }
        await waitFor { server.count("track-screen") == 4 }
        XCTAssertEqual(screens(server), ["/a", "/b", "/c", "/d"])
    }

    func testDefaultAVisitorWhoSignsInSendsNoExtraScreen() async throws {
        let server = FakeServer()
        let sdk = try await launched(server)
        defer { sdk.stop() }
        sdk.trackScreenAutomatically("/login")
        await waitFor { server.count("track-screen") == 1 }
        try await identified(sdk, server, "alice")
        await sleepMs(250)
        XCTAssertEqual(server.count("track-screen"), 1)
    }

    func testDefaultAfterResetThePingKeepsRunningAsAVisitorWithNoneAtTheReset() async throws {
        let server = FakeServer()
        let sdk = try await launched(server, intervalMs: 500)
        defer { sdk.stop() }
        try await identified(sdk, server, "alice")
        // Alice's timer may still fire while the reset runs (a slow machine): that ping is hers. The
        // first visitor ping must come on the regular interval, not at the reset.
        let resetStarted = Date()
        try await sdk.resetUser()
        let visitorPings = { server.calls("ping").filter { $0.at >= resetStarted && $0.header("X-User-Name") == nil } }
        await waitFor("a visitor ping") { !visitorPings().isEmpty }
        XCTAssertGreaterThanOrEqual(
            visitorPings()[0].at.timeIntervalSince(resetStarted), 0.4, "no ping at the moment of the reset"
        )
        XCTAssertTrue(server.calls("ping").filter { $0.at >= resetStarted }.allSatisfy {
            $0.header("X-User-Name") == nil || $0.at < visitorPings()[0].at
        }, "after the first visitor ping, none goes out as alice")
        sdk.trackScreenAutomatically("/login")
        await waitFor { self.screens(server).contains("/login") }
        XCTAssertNil(server.calls("track-screen").last?.header("X-User-Name"))
    }

    func testDefaultAResetAfterStopOrPauseRunsThePing() async throws {
        for stop in [true, false] {
            let server = FakeServer()
            let sdk = try await launched(server, intervalMs: 200)
            defer { sdk.stop() }
            await waitFor { server.count("ping") >= 1 }
            if stop { try await sdk.stopSession() } else { sdk.pauseSession() }
            await sleepMs(100)
            let before = server.count("ping")
            try await sdk.resetUser()
            await waitFor("ping after reset (stop: \(stop))") { server.count("ping") > before }
        }
    }

    func testDefaultLaunchedWithASavedStopThenResetRunsThePing() async throws {
        let server = FakeServer()
        let defaults = makeTestDefaults()
        let first = try await launched(server, defaults: defaults)
        await waitFor { server.count("ping") >= 1 }
        try await first.stopSession()
        first.stop()
        await sleepMs(100)
        let atRestart = server.count("ping")
        let sdk = try await launched(server, defaults: defaults, intervalMs: 200)
        defer { sdk.stop() }
        await sleepMs(500)
        XCTAssertEqual(server.count("ping"), atRestart, "the saved stop holds at launch")
        try await sdk.resetUser()
        await waitFor { server.count("ping") > atRestart }
    }

    func testFullScreenModeStartsNothingAtLaunchOrOnReset() async throws {
        let server = FakeServer()
        let sdk = try await launched(server, isFullScreen: true, intervalMs: 150)
        defer { sdk.stop() }
        sdk.trackScreenAutomatically("/home")
        try await sdk.resetUser()
        await sleepMs(500)
        XCTAssertEqual(server.count("ping"), 0)
        XCTAssertEqual(server.count("track-screen"), 0)
    }

    // ---- skipped screens, stopSession ------------------------------------------------------------

    func testSkippedScreensAreIgnoredIgnoringCaseButTheAppsOwnCallIsSent() async throws {
        let server = FakeServer()
        let sdk = try await launched(server, skippedScreens: ["/Splash"])
        defer { sdk.stop() }
        sdk.trackScreenAutomatically("/splash")
        sdk.trackScreenAutomatically("/home")
        await waitFor { server.count("track-screen") == 1 }
        XCTAssertEqual(screens(server), ["/home"])
        try await sdk.trackScreen("/splash")
        await waitFor { server.count("track-screen") == 2 }
    }

    func testWhileStoppedAutomaticScreensAreRememberedAndStartSessionSendsTheCurrentOne() async throws {
        let server = FakeServer()
        let sdk = try await launched(server)
        defer { sdk.stop() }
        try await sdk.stopSession()
        sdk.trackScreenAutomatically("/a")
        sdk.trackScreenAutomatically("/b")
        await sleepMs(250)
        XCTAssertEqual(server.count("track-screen"), 0)
        try await sdk.trackScreen("/manual")
        await waitFor { server.count("track-screen") == 1 }
        sdk.trackScreenAutomatically("/c")
        try await sdk.startSession()
        await waitFor { server.count("track-screen") == 2 }
        XCTAssertEqual(screens(server), ["/manual", "/c"])
    }

    // ---- autoStartVisitorSession false --------------------------------------------------------

    func testQuietAVisitorGetsNoPingAndNoAutomaticScreens() async throws {
        let server = FakeServer()
        let sdk = try await launched(server, quiet: true, intervalMs: 150)
        defer { sdk.stop() }
        sdk.trackScreenAutomatically("/login")
        sdk.trackScreenAutomatically("/signup")
        await sleepMs(600)
        XCTAssertEqual(server.count("ping"), 0)
        XCTAssertEqual(server.count("track-screen"), 0)
    }

    func testQuietARestoredIdentifiedUserStartsAsUsual() async throws {
        let server = FakeServer()
        let defaults = makeTestDefaults()
        let first = try await makeTestSDK(server: server, defaults: defaults)
        try await identified(first, server, "alice")
        first.stop()
        let pingsBefore = server.count("ping")
        let sdk = try await launched(server, defaults: defaults, quiet: true)
        defer { sdk.stop() }
        await waitFor { server.count("ping") > pingsBefore }
        XCTAssertEqual(server.calls("ping").last?.header("X-User-Name"), "alice")
    }

    func testQuietANameSavedWithoutItsIdIsAVisitor() async throws {
        let server = FakeServer()
        let defaults = makeTestDefaults()
        defaults.set("half", forKey: "@encatch/user_name")
        let sdk = try await launched(server, defaults: defaults, quiet: true, intervalMs: 150)
        defer { sdk.stop() }
        sdk.trackScreenAutomatically("/home")
        await sleepMs(500)
        XCTAssertEqual(server.count("ping"), 0)
        XCTAssertEqual(server.count("track-screen"), 0)
    }

    func testQuietAVisitorWhoSignsInSendsTheCurrentScreenOnceAsTheUser() async throws {
        let server = FakeServer()
        let sdk = try await launched(server, quiet: true)
        defer { sdk.stop() }
        sdk.trackScreenAutomatically("/login")
        sdk.trackScreenAutomatically("/home")
        try await identified(sdk, server, "alice")
        await waitFor { server.count("track-screen") == 1 }
        await sleepMs(150)
        XCTAssertEqual(screens(server), ["/home"])
        XCTAssertEqual(server.calls("track-screen")[0].header("X-User-Name"), "alice")
        sdk.trackScreenAutomatically("/profile")
        await waitFor { server.count("track-screen") == 2 }
    }

    func testQuietAnIdentifyWhileTheSessionRunsSendsNoExtraScreen() async throws {
        let server = FakeServer()
        let sdk = try await launched(server, quiet: true)
        defer { sdk.stop() }
        sdk.trackScreenAutomatically("/home")
        try await identified(sdk, server, "alice")
        await waitFor { server.count("track-screen") == 1 }
        try await identified(sdk, server, "bob", userId: "user-2")
        await sleepMs(250)
        XCTAssertEqual(server.count("track-screen"), 1)
    }

    func testQuietSignOutStopsThePingAndAutomaticScreens() async throws {
        let server = FakeServer()
        let sdk = try await launched(server, quiet: true, intervalMs: 200)
        defer { sdk.stop() }
        try await identified(sdk, server, "alice")
        await waitFor { server.count("ping") >= 1 }
        try await sdk.resetUser()
        let pings = server.count("ping")
        sdk.trackScreenAutomatically("/login")
        await sleepMs(700)
        XCTAssertLessThanOrEqual(server.count("ping"), pings + 0)
        XCTAssertFalse(screens(server).contains("/login"))
    }

    func testQuietTheAppsOwnCallsStillGoOutForAVisitorWithNoPing() async throws {
        let server = FakeServer()
        let sdk = try await launched(server, quiet: true, intervalMs: 150)
        defer { sdk.stop() }
        try await sdk.trackScreen("/dev-page")
        try await sdk.trackEvent("tapped")
        await waitFor { server.count("track-screen") == 1 && server.count("track-event") == 1 }
        await sleepMs(400)
        XCTAssertEqual(server.count("ping"), 0)
    }

    func testQuietAnExplicitStartSessionSendsThePingAndTheCurrentScreen() async throws {
        let server = FakeServer()
        let sdk = try await launched(server, quiet: true)
        defer { sdk.stop() }
        sdk.trackScreenAutomatically("/home")
        try await sdk.startSession()
        await waitFor { server.count("ping") >= 1 && server.count("track-screen") == 1 }
        XCTAssertEqual(screens(server), ["/home"])
        sdk.trackScreenAutomatically("/next")
        await waitFor { server.count("track-screen") == 2 }
    }

    // ---- clearAll ------------------------------------------------------------------------------

    private func clearedAndInitAgain(_ server: FakeServer, quiet: Bool = false, intervalMs: Int64 = 30_000) async throws -> Encatch {
        let sdk = try await launched(server, quiet: quiet, intervalMs: intervalMs)
        await sleepMs(150)
        try await sdk.clearAll()
        server.reset()
        try await sdk.initialize(apiKey: "test-api-key-12345", config: EncatchConfig(apiBaseUrl: "https://api.test", autoStartVisitorSession: !quiet))
        return sdk
    }

    func testAfterClearAllAndInitNothingAutomaticRunsWithEitherSetting() async throws {
        for quiet in [false, true] {
            let server = FakeServer()
            let sdk = try await clearedAndInitAgain(server, quiet: quiet, intervalMs: 150)
            defer { sdk.stop() }
            sdk.trackScreenAutomatically("/home")
            await sleepMs(500)
            XCTAssertEqual(server.count("ping"), 0, "quiet: \(quiet)")
            XCTAssertEqual(server.count("track-screen"), 0, "quiet: \(quiet)")
        }
    }

    func testAfterClearAllStartSessionTurnsItBackOn() async throws {
        let server = FakeServer()
        let sdk = try await clearedAndInitAgain(server)
        defer { sdk.stop() }
        sdk.trackScreenAutomatically("/home")
        try await sdk.startSession()
        await waitFor { server.count("ping") >= 1 && server.count("track-screen") == 1 }
        sdk.trackScreenAutomatically("/next")
        await waitFor { server.count("track-screen") == 2 }
    }

    func testAfterClearAllAnIdentifyTurnsItBackOnWithTheCurrentScreenOnce() async throws {
        let server = FakeServer()
        let sdk = try await clearedAndInitAgain(server)
        defer { sdk.stop() }
        sdk.trackScreenAutomatically("/home")
        try await identified(sdk, server, "alice")
        await waitFor { server.count("track-screen") == 1 }
        await sleepMs(150)
        XCTAssertEqual(server.calls("track-screen")[0].header("X-User-Name"), "alice")
        XCTAssertEqual(server.count("track-screen"), 1)
    }

    func testAfterClearAllTheAppsOwnTrackScreenIsSentAndAResetStartsNothing() async throws {
        let server = FakeServer()
        let sdk = try await clearedAndInitAgain(server, intervalMs: 150)
        defer { sdk.stop() }
        try await sdk.trackScreen("/manual")
        await waitFor { server.count("track-screen") == 1 }
        try await sdk.resetUser()
        sdk.trackScreenAutomatically("/home")
        await sleepMs(500)
        XCTAssertEqual(server.count("ping"), 0)
        XCTAssertEqual(screens(server), ["/manual"])
    }

    // ---- review additions ------------------------------------------------------------------------

    func testAResetDoesNotStartASessionThatNeverRan() async throws {
        let server = FakeServer()
        // no launch start: nothing ran in this app run
        let sdk = try await makeTestSDK(server: server) { $0.timings.pingIntervalMs = 150 }
        defer { sdk.stop() }
        try await sdk.resetUser()
        await sleepMs(500)
        XCTAssertEqual(server.count("ping"), 0)
    }

    func testQuietASavedStopAndARestoredUserStartNothingAtLaunch() async throws {
        let server = FakeServer()
        let defaults = makeTestDefaults()
        let first = try await makeTestSDK(server: server, defaults: defaults)
        try await identified(first, server, "alice")
        try await first.stopSession()
        first.stop()
        await sleepMs(100)
        server.reset()
        let sdk = try await launched(server, defaults: defaults, quiet: true, intervalMs: 150)
        defer { sdk.stop() }
        sdk.trackScreenAutomatically("/home")
        await sleepMs(500)
        XCTAssertEqual(server.count("ping"), 0)
        XCTAssertEqual(server.count("track-screen"), 0)
    }

    private func retriesExhaustedOnAPing(_ server: FakeServer, quiet: Bool) async throws -> Encatch {
        let sdk = try await launched(server, quiet: quiet, intervalMs: 250)
        try await identified(sdk, server, "alice")
        try await sdk.startSession()
        let told = LockedFlag()
        server.respond { call in
            if call.endpoint == "ping" && !told.value {
                told.value = true
                return .init(body: #"{"userPendingRetryExhausted":true}"#)
            }
            return call.endpoint == "identify-user" ? .init(body: #"{"userId":"user-1"}"#) : .init()
        }
        await waitFor("the retries-exhausted reset") { told.value && sdk.userName == nil }
        return sdk
    }

    func testDefaultTheRetriesExhaustedResetKeepsPingingAsAVisitor() async throws {
        let server = FakeServer()
        let sdk = try await retriesExhaustedOnAPing(server, quiet: false)
        defer { sdk.stop() }
        let before = server.count("ping")
        await waitFor("a visitor ping") { server.count("ping") > before }
        XCTAssertNil(server.calls("ping").last?.header("X-User-Name"))
    }

    func testQuietTheRetriesExhaustedResetStopsThePing() async throws {
        let server = FakeServer()
        let sdk = try await retriesExhaustedOnAPing(server, quiet: true)
        defer { sdk.stop() }
        await sleepMs(100)
        let before = server.count("ping")
        await sleepMs(700)
        XCTAssertEqual(server.count("ping"), before)
    }

    func testASkippedScreenSeenBeforeInitIsNotSentByTheLaunchStart() async throws {
        let server = FakeServer()
        let sdk = try await launched(server, skippedScreens: ["/splash"]) { $0.trackScreenAutomatically("/splash") }
        defer { sdk.stop() }
        await waitFor { server.count("ping") >= 1 }
        await sleepMs(200)
        XCTAssertEqual(server.count("track-screen"), 0)
    }

    func testAReconfigureStartsTheSessionAgainAndKeepsTheCurrentScreen() async throws {
        for quiet in [false, true] {
            let server = FakeServer()
            let sdk = try await launched(server, quiet: quiet)
            defer { sdk.stop() }
            sdk.trackScreenAutomatically("/home")
            await sleepMs(200)
            server.reset()
            try await sdk.initialize(apiKey: "another-key-67890", config: EncatchConfig(apiBaseUrl: "https://api.test", autoStartVisitorSession: !quiet))
            await sleepMs(300)
            XCTAssertEqual(server.count("ping"), quiet ? 0 : 1, "quiet: \(quiet)")
            XCTAssertEqual(screens(server), quiet ? [] : ["/home"], "quiet: \(quiet)")
        }
    }

    func testAClearAllBeforeTheFirstInitializeDoesNotHoldTheLaunch() async throws {
        let server = FakeServer()
        let sdk = Encatch()
        sdk.transportForTesting = server.transport
        sdk.storageDefaultsForTesting = makeTestDefaults()
        sdk.loggerForTesting = RecordingLogger()
        try await sdk.clearAll()
        try await sdk.initialize(apiKey: "test-api-key-12345", config: EncatchConfig(apiBaseUrl: "https://api.test"))
        defer { sdk.stop() }
        await waitFor { server.count("ping") >= 1 }
    }
}
