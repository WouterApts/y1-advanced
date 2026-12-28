import XCTest
@testable import Y1Core

/// Drive the connection callbacks in wire order, including a battery read ahead of a stop.
@MainActor private final class StopTransport: Y1Transport {
    weak var events: Y1TransportEvents?
    let radio = Radio.On
    var writes: [[UInt8]] = []
    var reads: [String] = []
    func connectedMachines() -> [NearbyY1] { [] }
    func startScan() {}
    func stopScan() {}
    func connect(_ id: String) -> Bool { true }
    func disconnect() {}
    func discoverServices() -> Bool { true }
    func hasCharacteristic(_ service: String, _ id: String) -> Bool { true }
    func canWrite(_ service: String, _ id: String) -> Bool { true }
    func read(_ service: String, _ id: String) -> Bool { reads.append(id); return true }
    func write(_ service: String, _ id: String, _ value: [UInt8]) -> Bool {
        XCTAssertEqual(service, "fff0")
        XCTAssertEqual(id, value.count > 2 ? "fff5" : value == [0x18, 0] ? "fff3" : "fff1")
        writes.append(value)
        return true
    }
    func subscribe(_ service: String, _ id: String) -> Bool { true }
    func maximumWriteLength() -> Int { 512 }

    /// Without a status, the first read of it fails.
    func attach(_ model: MachineModel, status: String?) -> Y1Connection {
        let suite = UUID().uuidString
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }
        let link = Y1Connection(transport: self, defaults: defaults)
        link.connect(NearbyY1(id: "sim", name: "NESP-5102"))
        link.connected()
        link.servicesDiscovered(ok: true)
        link.read("2a24", value: Array(model.rawValue.utf8), ok: true)
        link.read("2a26", value: Array("1.2.11".utf8), ok: true)
        link.subscribed("fff2", ok: true)
        link.subscribed("fff3", ok: true)
        link.read("fff2", value: bytes(status ?? ""), ok: status != nil)
        link.read("fff3", value: [], ok: true)
        return link
    }

    func startPickleballDrill() async throws -> Y1Connection {
        let link = attach(.Y1PB, status: "1803")
        link.read("2a19", value: [76], ok: true)
        let drill = Drill("Drop Left Side", steps: [Step(13, count: 5)], bagPosition: .PICKLEBALL_BASELINE)
        link.apply(try machineProgram(drill, nil, seed: 0).get())
        link.wrote("fff5", ok: true, at: 0)
        try await Task.sleep(for: .milliseconds(400))
        link.playback(.Play, link.control.program)
        link.wrote("fff1", ok: true, at: 0)
        XCTAssertEqual(link.control.pending, .Play)
        return link
    }
}

final class StopRecoveryTests: XCTestCase {
    @MainActor func testSilentPlayAndPauseReadStatusWithoutRepeatingTheCommand() async throws {
        let radio = StopTransport()
        let link = try await radio.startPickleballDrill()
        defer { link.disconnect() }
        try await Task.sleep(for: .milliseconds(4900))
        XCTAssertEqual(radio.reads.last, "fff2")
        link.read("fff2", value: bytes("18012801"), ok: true)
        XCTAssertTrue(link.control.permits(.Pause, link.state.feedReport.state, false))
        link.playback(.Pause)
        link.wrote("fff1", ok: true, at: 0)
        try await Task.sleep(for: .milliseconds(5200))
        XCTAssertEqual(radio.reads.suffix(2), ["fff2", "fff2"])
        link.read("fff2", value: bytes("18022801"), ok: true)
        XCTAssertNil(link.control.pending)
        XCTAssertEqual(link.state.connected, "NESP-5102")
        XCTAssertEqual(radio.writes.dropFirst(), [[0x18, 1], [0x18, 3]])
    }

    @MainActor func testBackWaitsThroughTransientIdleAndChecksAgainAfterExit() async throws {
        let radio = StopTransport()
        let link = try await radio.startPickleballDrill()
        defer { link.disconnect() }
        link.notified("fff2", value: bytes("18012801"), at: 0)
        link.leaveSession()
        link.wrote("fff1", ok: true, at: 0)
        link.notified("fff2", value: bytes("1803"), at: 0)
        XCTAssertTrue(link.control.mustStop(.Idle))
        try await Task.sleep(for: .milliseconds(400))
        link.notified("fff2", value: bytes("1801280130093804"), at: 0)
        XCTAssertEqual(link.control.pending, .Pause)
        try await Task.sleep(for: .milliseconds(1150))
        link.wrote("fff1", ok: true, at: 0)
        link.notified("fff2", value: bytes("1802280130093804"), at: 0)
        XCTAssertEqual(radio.writes.suffix(3), [[0x18, 3], [0x18, 3], [0x18, 2]])
        link.notified("fff2", value: bytes("1803"), at: 0)
        link.wrote("fff1", ok: true, at: 0)
        XCTAssertTrue(link.control.mustStop(.Idle))
        try await Task.sleep(for: .milliseconds(1150))
        XCTAssertEqual(radio.reads.last, "fff2")
        link.read("fff2", value: bytes("1803"), ok: true)
        XCTAssertTrue(link.control.leaving)
        XCTAssertFalse(link.control.mustStop(.Idle))
    }

    @MainActor func testOutOfBallsAcknowledgementDoesNotCancelPauseInEitherOrder() async throws {
        for activeFirst in [false, true] {
            let radio = StopTransport()
            let link = try await radio.startPickleballDrill()
            defer { link.disconnect() }
            link.notified("fff2", value: bytes("18012801"), at: 0)
            link.playback(.Pause)
            link.wrote("fff1", ok: true, at: 0)
            link.notified("fff2", value: bytes("18022801"), at: 0)
            link.notified("fff3", value: bytes("1801"), at: 0)
            link.dismissNoBall()
            XCTAssertEqual(link.control.pending, .Acknowledge)
            if !activeFirst { link.wrote("fff3", ok: true, at: 0) }
            link.notified("fff2", value: bytes("1801280130093804"), at: 0)
            if activeFirst {
                XCTAssertEqual(link.control.pending, .Acknowledge)
                link.wrote("fff3", ok: true, at: 0)
            }
            XCTAssertTrue(link.control.retryingPause)
            try await Task.sleep(for: .milliseconds(1150))
            XCTAssertEqual(radio.writes.suffix(3), [[0x18, 3], [0x18, 0], [0x18, 3]])
            link.wrote("fff1", ok: true, at: 0)
            link.notified("fff2", value: bytes("1802280130093804"), at: 0)
            link.notified("fff2", value: bytes("18012801300a3805"), at: 0)
            XCTAssertNil(link.control.pending)
            XCTAssertTrue(link.control.permits(.Pause, .Active, false))
        }
    }

    @MainActor func testActiveReconnectGuardsPauseAndRapidSecondTap() async throws {
        let radio = StopTransport()
        let link = radio.attach(.Y1PB, status: "1801280130083803")
        defer { link.disconnect() }
        link.playback(.Pause)
        XCTAssertEqual(link.control.pending, .Pause)
        XCTAssertTrue(radio.writes.isEmpty)
        link.read("2a19", value: [76], ok: true)
        XCTAssertTrue(radio.writes.isEmpty)
        try await Task.sleep(for: .milliseconds(1150))
        XCTAssertEqual(radio.writes, [[0x18, 3]])
        link.wrote("fff1", ok: true, at: 0)
        link.notified("fff2", value: bytes("1802280130083803"), at: 0)
        XCTAssertFalse(link.playTapReady)
        link.playback(.Exit)
        link.playback(.Play)
        XCTAssertEqual(radio.writes.count, 1)
        try await Task.sleep(for: .milliseconds(400))
        link.playback(.Exit)
        link.notified("fff2", value: bytes("1803"), at: 0)
        XCTAssertEqual(link.control.pending, .Exit)
        link.wrote("fff1", ok: true, at: 0)
        XCTAssertNil(link.control.pending)
        XCTAssertFalse(link.playTapReady)
        // The machine is a Y1PB, so a tennis drill is refused.
        let tennis = try machineProgram(Drill("Tennis", steps: [Step(3)]), nil, seed: 0).get()
        XCTAssertNotNil(link.controlLimit(tennis))
        link.apply(tennis)
        XCTAssertEqual(radio.writes, [[0x18, 3], [0x18, 2]])
    }

    @MainActor func testUnreadableStatusKeepsTheLinkAndPauseOnBothModels() async throws {
        for model in [MachineModel.Y1, .Y1PB] {
            let radio = StopTransport()
            let link = radio.attach(model, status: "1801280130083803")
            defer { link.disconnect() }
            link.read("2a19", value: [76], ok: true)
            for odd in ["", "1804", "18012803300238"] { link.notified("fff2", value: bytes(odd), at: 0) }
            XCTAssertEqual(link.state.connected, "NESP-5102")
            XCTAssertEqual(link.state.feedReport.state, .Active)
            XCTAssertEqual(link.state.feedReport.programCount, 8)
            XCTAssertTrue(link.control.statusLost)
            link.playback(.Pause)
            try await Task.sleep(for: .milliseconds(1150))
            XCTAssertEqual(radio.writes, [[0x18, 3]])
            link.wrote("fff1", ok: true, at: 0)
            // A layout that no Y1 was recorded sending: another order and an extra field.
            link.notified("fff2", value: bytes("4007280130083803" + "1802"), at: 0)
            XCTAssertNil(link.control.pending)
            XCTAssertFalse(link.control.statusUnclear)
            XCTAssertEqual(link.state.feedReport.state, .Paused)
            XCTAssertEqual(link.state.connected, "NESP-5102")
        }
    }

    @MainActor func testUnreadableStatusIsAskedForAgainInTurnsWithTheBattery() async throws {
        let radio = StopTransport()
        let link = radio.attach(.Y1PB, status: "")
        defer { link.disconnect() }
        XCTAssertEqual(link.state.connected, "NESP-5102")
        XCTAssertEqual(link.state.feedReport.state, .Unknown)
        XCTAssertEqual(radio.reads.suffix(2), ["fff3", "fff2"])
        link.read("fff2", value: [], ok: true)
        XCTAssertTrue(link.control.statusLost)
        try await Task.sleep(for: .milliseconds(5200))
        XCTAssertEqual(radio.reads.suffix(2), ["fff2", "2a19"])
        link.read("2a19", value: [76], ok: true)
        try await Task.sleep(for: .milliseconds(5200))
        XCTAssertEqual(radio.reads.suffix(2), ["2a19", "fff2"])
        link.read("fff2", value: bytes("1803"), ok: true)
        XCTAssertFalse(link.control.statusUnclear)
        XCTAssertTrue(link.control.permits(.Apply, link.state.feedReport.state, false))
        XCTAssertTrue(radio.writes.isEmpty)
    }

    @MainActor func testPlayWithAnUnreadableAnswerAsksForTheStatusAndCanPause() async throws {
        let radio = StopTransport()
        let link = radio.attach(.Y1, status: "1803")
        defer { link.disconnect() }
        link.read("2a19", value: [76], ok: true)
        link.apply(try machineProgram(Drill("Tennis", steps: [Step(3)]), nil, seed: 0).get())
        link.wrote("fff5", ok: true, at: 0)
        try await Task.sleep(for: .milliseconds(400))
        link.playback(.Play, link.control.program)
        link.wrote("fff1", ok: true, at: 0)
        link.notified("fff2", value: [], at: 0)
        XCTAssertEqual(link.control.pending, .Play)
        try await Task.sleep(for: .milliseconds(4900))
        XCTAssertEqual(radio.reads.last, "fff2")
        link.read("fff2", value: bytes("18012801"), ok: true)
        XCTAssertNil(link.control.pending)
        XCTAssertTrue(link.control.configured)
        XCTAssertTrue(link.control.permits(.Pause, link.state.feedReport.state, false))
        XCTAssertEqual(Array(radio.writes.suffix(1)), [[0x18, 1]])
    }

    @MainActor func testFeedingAfterExitGivesPauseBackAtOnce() async throws {
        let radio = StopTransport()
        let link = radio.attach(.Y1PB, status: "1802280130083803")
        defer { link.disconnect() }
        link.read("2a19", value: [76], ok: true)
        try await Task.sleep(for: .milliseconds(400))
        link.playback(.Exit)
        link.wrote("fff1", ok: true, at: 0)
        link.notified("fff2", value: bytes("1801280130093804"), at: 0)
        XCTAssertNil(link.control.pending)
        XCTAssertTrue(link.control.stopFailed)
        XCTAssertTrue(link.control.permits(.Pause, link.state.feedReport.state, false))
        XCTAssertEqual(radio.writes, [[0x18, 2]])
        link.disconnected(error: nil)
        XCTAssertEqual(link.state.message, "Lost NESP-5102. Check the machine.")
    }

    @MainActor func testCommandDeadlineDoesNotCutOffAStatusRead() async throws {
        let radio = StopTransport()
        let link = radio.attach(.Y1, status: "1802280130083803")
        defer { link.disconnect() }
        link.read("2a19", value: [76], ok: true)
        try await Task.sleep(for: .milliseconds(400))
        link.playback(.Exit)
        link.wrote("fff1", ok: true, at: 0)
        link.notified("fff2", value: [], at: 0)
        try await Task.sleep(for: .milliseconds(4900))
        XCTAssertEqual(radio.reads.last, "fff2")
        // The notification comes first and the read is still open when the 12 s for Exit are over.
        link.notified("fff2", value: bytes("1803"), at: 0)
        XCTAssertNil(link.control.pending)
        try await Task.sleep(for: .milliseconds(7300))
        XCTAssertEqual(link.state.connected, "NESP-5102")
        // The outstanding read predates Idle. Only a fresh read can confirm the stop.
        let reads = radio.reads.count
        link.read("fff2", value: bytes("1802280130083803"), ok: true)
        XCTAssertEqual(link.state.feedReport.state, .Idle)
        XCTAssertFalse(link.control.permits(.Apply, .Idle, false))
        try await Task.sleep(for: .milliseconds(100))
        XCTAssertEqual(radio.reads.count, reads + 1)
        XCTAssertEqual(radio.reads.last, "fff2")
        link.read("fff2", value: bytes("1803"), ok: true)
        XCTAssertTrue(link.control.permits(.Apply, link.state.feedReport.state, false))
    }

    @MainActor func testFailedFirstStatusReadIsAskedForAgain() {
        let radio = StopTransport()
        let link = radio.attach(.Y1, status: nil)
        defer { link.disconnect() }
        XCTAssertEqual(link.state.connected, "NESP-5102")
        XCTAssertEqual(radio.reads.last, "fff2")
        link.read("fff2", value: bytes("1803"), ok: true)
        XCTAssertTrue(link.control.permits(.Apply, link.state.feedReport.state, false))
    }

    @MainActor func testLeavingAfterFalsePausedSerializesAndLimitsRetries() async throws {
        let radio = StopTransport()
        let link = radio.attach(.Y1, status: "1802280130083803")
        defer { link.disconnect() }
        link.leaveSession()
        XCTAssertTrue(radio.writes.isEmpty)
        link.read("2a19", value: [76], ok: true)
        XCTAssertEqual(radio.writes, [[0x18, 2]])
        link.notified("fff2", value: bytes("1801280130093804"), at: 0)
        XCTAssertEqual(link.control.pending, .Exit)
        link.wrote("fff1", ok: true, at: 0)
        XCTAssertEqual(link.control.pending, .Pause)
        XCTAssertEqual(radio.writes.count, 1)
        try await Task.sleep(for: .milliseconds(1150))
        link.wrote("fff1", ok: true, at: 0)
        link.notified("fff2", value: bytes("1802280130093804"), at: 0)
        link.wrote("fff1", ok: true, at: 0)
        link.notified("fff2", value: bytes("18012801300a3805"), at: 0)
        XCTAssertEqual(radio.writes, [[0x18, 2], [0x18, 3], [0x18, 2]])
        XCTAssertTrue(link.control.stopFailed)
        XCTAssertFalse(link.control.leaving)
        XCTAssertTrue(link.control.permits(.Pause, .Active, false))
    }

    @MainActor func testSilentConnectKeepsPendingClearAndSuppressesErrors() async throws {
        let radio = StopTransport()
        let suite = UUID().uuidString
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }
        let link = Y1Connection(transport: radio, defaults: defaults)
        defer { link.disconnect() }

        link.connectSilently(NearbyY1(id: "sim", name: "NESP-5102"))
        XCTAssertNil(link.state.pending)
        XCTAssertNil(link.state.connected)
        // A disconnect while connecting silently leaves no error banner on Home.
        link.disconnected(error: "timeout")
        XCTAssertNil(link.state.message)

        // Manual search cancels an in-flight silent connect immediately.
        link.connectSilently(NearbyY1(id: "sim", name: "NESP-5102"))
        link.search()
        XCTAssertTrue(link.state.scanning)
        link.stopSearch()

        // Successful silent connect populates connectedId and clears silent mode.
        link.connectSilently(NearbyY1(id: "sim", name: "NESP-5102"))
        link.connected()
        link.servicesDiscovered(ok: true)
        link.read("2a24", value: Array("Y1PB".utf8), ok: true)
        link.read("2a26", value: Array("1.2.11".utf8), ok: true)
        link.subscribed("fff2", ok: true)
        link.subscribed("fff3", ok: true)
        link.read("fff2", value: bytes("1801280130043804"), ok: true)
        link.read("fff3", value: [], ok: true)
        XCTAssertEqual(link.state.connected, "NESP-5102")
        XCTAssertEqual(link.state.connectedId, "sim")
        XCTAssertEqual(link.state.feedReport.state, .Active)
    }

    @MainActor func testActiveSessionPersistsMatchesAndExpires() {
        let backing = MemoryStore()
        let store = AdvancedStore(prefs: backing)
        let saved = ActiveSession(
            sport: .Pickleball,
            machineAddress: "sim",
            machineName: "NESP-5102",
            drillId: "d-1",
            updatedAt: 10_000
        )
        store.rememberActiveSession(saved)
        XCTAssertEqual(AdvancedStore(prefs: backing).activeSession, saved)
        XCTAssertTrue(saved.matches(id: "sim", name: nil))
        XCTAssertTrue(saved.matches(id: nil, name: "NESP-5102"))
        XCTAssertFalse(saved.matches(id: "other", name: "NESP-9999"))
        XCTAssertFalse(saved.matches(id: "other", name: saved.machineName))
        XCTAssertFalse(saved.expired(10_000 + 29 * 60_000))
        XCTAssertTrue(saved.expired(10_000 + 31 * 60_000))
        XCTAssertFalse(saved.expired(10_000 + ActiveSession.Window))
        XCTAssertTrue(saved.expired(10_000 + ActiveSession.Window + 1))

        store.expireActiveSession(10_000 + ActiveSession.Window)
        XCTAssertNotNil(store.activeSession)
        store.expireActiveSession(10_000 + ActiveSession.Window + 1)
        XCTAssertNil(store.activeSession)
        XCTAssertNil(AdvancedStore(prefs: backing).activeSession)
    }

    @MainActor func testReopenedSessionKeepsProgressAndQuickEditWithoutStarting() async throws {
        let drill = Drill("Drop", steps: [Step(13, count: 5)], bagPosition: .PICKLEBALL_BASELINE)
        let first = SessionDetails(drill: drill, preset: nil, seed: 1, balls: nil, live: true)
        first.ballLimit = 5
        first.editStep(0, drill.steps[0].with { $0.count = 6 })
        let program = try first.currentPlan.program.get()
        let packed = try XCTUnwrap(first.snapshot(program))
        let playing = first.plan.sessionModel(nil, machineTime: { 0 })
        playing.reportProgress(2, now: 3000) { first.addSoloProgress($0, $1, 5000, packed) }
        let prefs = MemoryStore()
        AdvancedStore(prefs: prefs).rememberActiveSession(ActiveSession(
            sport: .Pickleball, machineAddress: "sim", machineName: "NESP-5102", drillId: drill.id,
            seed: 1, inlineDrill: drill, updatedAt: 5000, progress: first.progress(playing.state)))
        let saved = try XCTUnwrap(AdvancedStore(prefs: prefs).activeSession)
        let radio = StopTransport()
        let link = radio.attach(.Y1PB, status: "1802280130023802")
        defer { link.disconnect() }
        let reopened = SessionDetails(drill: saved.inlineDrill, preset: nil, seed: saved.seed, balls: nil,
                                      live: true, recovered: saved.progress)
        let model = reopened.model(live: true, connection: link)
        XCTAssertEqual(reopened.ballLimit, 5)
        XCTAssertEqual(reopened.edited?.steps.first?.count, 6)
        XCTAssertEqual(try reopened.currentPlan.program.get(), program)
        XCTAssertFalse(model.playWhenLoaded)
        XCTAssertTrue(radio.writes.isEmpty)
        XCTAssertNil(reopened.model(live: false, connection: link).state.machineCount(nil))
        XCTAssertEqual(model.state.machineCount(nil), 2)
        XCTAssertEqual(model.state.clock.elapsedAt(0), 3000)
        model.reportProgress(nil, now: 0) { _, _ in XCTFail("Already counted") }
        model.reloaded(0)
        XCTAssertEqual(model.state.machineCount(3), reopened.ballLimit)
        for _ in 0..<2 {
            model.reportProgress(5, now: 8000) { reopened.addSoloProgress($0, $1, 15000, packed) }
        }
        let record = try XCTUnwrap(reopened.soloRecord())
        XCTAssertEqual(record.balls, 7)
        XCTAssertEqual(record.ms, 11000)
        XCTAssertEqual(record.versions.map(\.balls), [7])
        reopened.editStep(0, drill.steps[0])
        XCTAssertNil(reopened.edited)
    }

    @MainActor func testReopenedTrainingKeepsAnExplicitUnlimitedLimit() async throws {
        let drill = Drill("Test", steps: [Step(8)])
        let first = SessionDetails(drill: drill, preset: nil, seed: 1, balls: 15, live: true)
        XCTAssertEqual(first.ballLimit, 15)
        first.ballLimit = nil
        let playing = first.plan.sessionModel(nil, machineTime: { 0 })
        playing.reportProgress(3, now: 2000) { _, _ in }
        let progress = first.progress(playing.state)
        let reopened = SessionDetails(drill: drill, preset: nil, seed: 1, balls: 15, live: true, recovered: progress)
        XCTAssertNil(reopened.ballLimit)
        let model = reopened.plan.sessionModel(nil, machineTime: { 500 }, recovered: progress)
        model.reportProgress(1, now: 1500) { balls, ms in
            XCTAssertEqual(balls, 1)
            XCTAssertEqual(ms, 1000)
        }
        XCTAssertEqual(model.state.toldBalls, 4)
        XCTAssertNil(reopened.soloRecord())
    }

    @MainActor func testUntrackedAndStaleNoBallAlertsAreAcknowledgedOnTheMachine() {
        let radio = StopTransport()
        let link = radio.attach(.Y1PB, status: "1801280130043804")
        defer { link.disconnect() }
        link.read("2a19", value: [76], ok: true)
        link.notified("fff3", value: bytes("1801"), at: 0)
        link.notified("fff2", value: bytes("1803"), at: 0)
        XCTAssertTrue(link.state.noBall)
        link.dismissNoBall()
        XCTAssertEqual(radio.writes.last, [0x18, 0])
        link.wrote("fff3", ok: true, at: 0)
        XCTAssertFalse(link.state.noBall)

        // A latched 18 01 read on connect while the machine is already Active is cleared silently.
        let radio2 = StopTransport()
        let suite = UUID().uuidString
        let defaults = UserDefaults(suiteName: suite)!
        defer { defaults.removePersistentDomain(forName: suite) }
        let link2 = Y1Connection(transport: radio2, defaults: defaults)
        defer { link2.disconnect() }
        link2.connect(NearbyY1(id: "sim", name: "NESP-5102"))
        link2.connected()
        link2.servicesDiscovered(ok: true)
        link2.read("2a24", value: Array("Y1PB".utf8), ok: true)
        link2.read("2a26", value: Array("1.2.11".utf8), ok: true)
        link2.subscribed("fff2", ok: true)
        link2.subscribed("fff3", ok: true)
        link2.read("fff2", value: bytes("1801280130043804"), ok: true)
        link2.read("fff3", value: bytes("1801"), ok: true)
        XCTAssertFalse(link2.state.noBall)
        link2.read("2a19", value: [76], ok: true)
        XCTAssertEqual(radio2.writes.last, [0x18, 0])
    }
}
