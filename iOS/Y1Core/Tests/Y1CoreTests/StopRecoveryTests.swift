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
        XCTAssertEqual(id, value.count > 2 ? "fff5" : "fff1")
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
}

final class StopRecoveryTests: XCTestCase {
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

    @MainActor func testFeedingAfterEndDrillGivesPauseBackAtOnce() async throws {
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
}
