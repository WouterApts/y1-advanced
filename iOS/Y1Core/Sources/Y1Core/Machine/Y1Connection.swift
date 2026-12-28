import Foundation
import Observation

let StopWarning = "Stop unconfirmed. The machine may still be feeding."

enum Radio: Sendable { case Missing, Permission, Off, On }

/// `id` is the system's identifier for the peripheral (CoreBluetooth gives a UUID, not a MAC address).
struct NearbyY1: Hashable, Sendable, Identifiable {
    let id: String
    let name: String
}

enum TestShotOutcome: Sendable {
    case disconnected
    case busy(String)
    case invalid(String)
    case prepared(Y1Program)
}

/// `at` is monotonicMillis, read when Bluetooth hands over the event.
enum Y1Event: Sendable {
    /// A notification on `channel`, such as fff2 (status) or fff3 (alerts).
    case notified(at: Int, channel: String, value: [UInt8])
    case wrote(at: Int, command: Y1Command, value: [UInt8])
    case written(at: Int, channel: String, ok: Bool)
}

struct LinkState: Hashable, Sendable, Copyable {
    var radio: Radio = .Permission
    var scanning = false
    var nearby: [NearbyY1] = []
    var pending: String? = nil
    var connected: String? = nil
    var connectedId: String? = nil
    var batteryPercent: Int? = nil
    /// The Y1 offers no battery reading on this connection.
    var batteryMissing = false
    var message: String? = nil
    var feedReport = FeedReport()
    var noBall = false
    var firmware: String? = nil
    var mtu = 23
    var model: MachineModel? = nil
}

/// The GATT services and characteristics the app uses, as 16-bit ids on the Bluetooth base UUID.
enum Y1Uuid {
    static let deviceInfo = "180a", model = "2a24", firmware = "2a26"
    static let battery = "180f", batteryLevel = "2a19"
    static let control = "fff0"
    static let advertised = "8018"
}

/// What the connection needs from the Bluetooth stack. CoreBluetooth implements it in the app, and tests use a fake.
@MainActor
protocol Y1Transport: AnyObject {
    var events: Y1TransportEvents? { get set }
    var radio: Radio { get }
    /// Y1s the system already holds a link to. A connected Y1 can stop advertising.
    func connectedMachines() -> [NearbyY1]
    func startScan()
    func stopScan()
    /// False when the device is unknown.
    func connect(_ id: String) -> Bool
    func disconnect()
    /// Finds every service and characteristic. Answers with `servicesDiscovered`.
    func discoverServices() -> Bool
    func hasCharacteristic(_ service: String, _ id: String) -> Bool
    func canWrite(_ service: String, _ id: String) -> Bool
    func read(_ service: String, _ id: String) -> Bool
    /// A write with response. Answers with `wrote`.
    func write(_ service: String, _ id: String, _ value: [UInt8]) -> Bool
    /// Turns on notifications. Answers with `subscribed`.
    func subscribe(_ service: String, _ id: String) -> Bool
    /// The largest value one write with response can carry, which stands in for Android's negotiated MTU − 3.
    func maximumWriteLength() -> Int
}

/// Events from the transport, always delivered on the main actor.
@MainActor
protocol Y1TransportEvents: AnyObject {
    func radioChanged()
    func discovered(_ machine: NearbyY1)
    func scanFailed(_ reason: String)
    func connected()
    func disconnected(error: String?)
    func servicesDiscovered(ok: Bool)
    func read(_ id: String, value: [UInt8], ok: Bool)
    func wrote(_ id: String, ok: Bool, at: Int)
    func notified(_ id: String, value: [UInt8], at: Int)
    func subscribed(_ id: String, ok: Bool)
}

/// Finds a Y1, connects to it and talks to it over Bluetooth Low Energy. A port of the Android `Y1Connection`, with
/// the same order of reads and writes and the same checks.
@MainActor
@Observable
final class Y1Connection: Y1TransportEvents {
    private(set) var state = LinkState()
    private(set) var control = ControlState()
    private(set) var playTapReady = true
    /// Called after the app has handled each event.
    @ObservationIgnored var events: ((Y1Event) -> Void)? = nil

    @ObservationIgnored private let transport: Y1Transport
    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private var polling = false
    @ObservationIgnored private var askedAgain = false
    @ObservationIgnored private var staleAlert = false
    @ObservationIgnored private var receivedStatus = false
    @ObservationIgnored private var receivedAlert = false
    @ObservationIgnored private var device: NearbyY1? = nil
    @ObservationIgnored private var silentConnect = false
    @ObservationIgnored private var session = 0
    @ObservationIgnored private var scanTimer: Task<Void, Never>? = nil
    @ObservationIgnored private var connectTimer: Task<Void, Never>? = nil
    @ObservationIgnored private var readTimeout: Task<Void, Never>? = nil
    @ObservationIgnored private var pollTimer: Task<Void, Never>? = nil
    @ObservationIgnored private var playTapTimer: Task<Void, Never>? = nil
    @ObservationIgnored private var delayStartedAt: Int?
    @ObservationIgnored private var leavePauses = 0
    @ObservationIgnored private var writeDelay: Task<Void, Never>? = nil

    /// The time two taps count as one: Android's default double-tap timeout.
    static let doubleTapMs = 300
    static let setupFailed = "Couldn't connect to the Y1. Try again."
    static let lostTrack = "Lost track of the Y1. Check it before reconnecting."

    init(transport: Y1Transport, defaults: UserDefaults = .standard) {
        self.transport = transport
        self.defaults = defaults
        transport.events = self
        refresh()
    }

    func refresh() {
        let radio = transport.radio
        if radio != .On { disconnect() }
        state.radio = radio
    }

    func radioChanged() { refresh() }

    func search() {
        refresh()
        if silentConnect { disconnect() }
        if state.radio != .On || device != nil { return }
        stopSearch()
        // Neo may already hold the link, and a connected Y1 can stop advertising.
        let verifiedId = defaults.string(forKey: "last_y1.verified_address")
        let verifiedName = defaults.string(forKey: "last_y1.verified_name")
        let connectedDevices = transport.connectedMachines().compactMap { machine -> NearbyY1? in
            if machine.name.hasPrefix("NESP-") { return machine }
            if machine.id == verifiedId, let verifiedName { return NearbyY1(id: machine.id, name: verifiedName) }
            return nil
        }
        state.scanning = true
        state.nearby = connectedDevices
        state.message = nil
        transport.startScan()
        let scan = session
        scanTimer = after(12_000) { [weak self] in
            guard let self, self.state.scanning, self.session == scan else { return }
            self.stopSearch()
            if self.state.nearby.isEmpty {
                self.state.message = "No Y1 found. Check the machine is nearby and disconnect it from Neo before searching again."
            }
        }
    }

    func discovered(_ machine: NearbyY1) {
        guard state.scanning, machine.name.hasPrefix("NESP-") else { return }
        if !state.nearby.contains(where: { $0.id == machine.id }) { state.nearby.append(machine) }
    }

    func scanFailed(_ reason: String) {
        guard state.scanning else { return }
        stopSearch()
        state.message = "Search failed (\(reason)). Try again."
    }

    func stopSearch() {
        scanTimer?.cancel()
        scanTimer = nil
        if state.scanning { transport.stopScan() }
        state.scanning = false
    }

    func connect(_ machine: NearbyY1) { connect(machine, silent: false) }

    /// Quietly reconnects on launch without disabling Connect or showing errors if the Y1 is off.
    func connectSilently(_ machine: NearbyY1) {
        refresh()
        if state.radio != .On || device != nil { return }
        connect(machine, silent: true)
    }

    private func connect(_ machine: NearbyY1, silent: Bool) {
        disconnect()
        refresh()
        if state.radio != .On { return }
        silentConnect = silent
        state.pending = silent ? nil : machine.name
        state.message = nil
        device = machine
        receivedStatus = false
        receivedAlert = false
        session += 1
        let attempt = session
        if !transport.connect(machine.id) {
            fail("Could not open the Bluetooth connection.")
            return
        }
        connectTimer = after(silent ? 5_000 : 15_000) { [weak self] in
            guard let self, self.session == attempt, self.state.connected == nil else { return }
            self.fail("Connection timed out.")
        }
    }

    // MARK: Transport events

    func connected() {
        guard device != nil else { return }
        if !transport.discoverServices() { fail(Self.setupFailed, "could not discover services") }
    }

    func disconnected(error: String?) {
        guard let device else { return }
        if let error { log(error) }
        fail(control.mustStop(state.feedReport.state) ? "Lost \(device.name). Check the machine." : "Disconnected from \(device.name).")
    }

    func servicesDiscovered(ok: Bool) {
        guard device != nil else { return }
        if !ok || !transport.hasCharacteristic(Y1Uuid.deviceInfo, Y1Uuid.model) || !transport.read(Y1Uuid.deviceInfo, Y1Uuid.model) {
            fail(Self.setupFailed, "could not read the model")
        }
    }

    func read(_ id: String, value: [UInt8], ok: Bool) {
        guard let device else { return }
        switch id {
        case Y1Uuid.model:
            clearReadTimeout()
            guard ok, let model = MachineModel(rawValue: Self.text(value)) else {
                fail("This device did not identify as a Nisplay Y1.")
                return
            }
            state.model = model
            defaults.set(device.id, forKey: "last_y1.verified_address")
            defaults.set(device.name, forKey: "last_y1.verified_name")
            read(Y1Uuid.deviceInfo, Y1Uuid.firmware)
        case Y1Uuid.firmware:
            clearReadTimeout()
            state.firmware = ok ? Self.text(value) : nil
            // iOS negotiates the MTU on its own when it connects. The longest write stands in for Android's request.
            state.mtu = transport.maximumWriteLength() + 3
            if !subscribe("fff2") { fail(Self.setupFailed, "could not subscribe to fff2") }
        case "fff2":
            if state.connected != nil {
                // The answer to askForStatus. A command that was already sent keeps its own deadline.
                if !control.sent { clearReadTimeout() }
                polling = false
                if receivedStatus && !control.statusUnclear {
                    // A notification overtook the read. Do not replace it with an older snapshot.
                    advanceControl()
                } else {
                    if ok { report(value) } else { unreadable("read failed") }
                    if control.idleCheckAt != nil && control.statusUnclear && control.leaving && control.pending == nil {
                        control = control.stopUnconfirmed()
                    }
                }
                askedAgain = control.statusUnclear
                schedulePoll()
                return
            }
            clearReadTimeout()
            if !receivedStatus || control.statusUnclear {
                if ok { report(value) } else { unreadable("read failed") }
            }
            read(Y1Uuid.control, "fff3")
        case "fff3":
            clearReadTimeout()
            if !ok || (noBallAlert(value) == nil && !receivedAlert) {
                fail(Self.setupFailed, "could not read the alert status")
                return
            }
            if !receivedAlert { alert(value) }
            connectTimer?.cancel()
            silentConnect = false
            state.pending = nil
            state.connected = device.name
            state.connectedId = device.id
            control = ControlState(available: ["fff1", "fff5", "fff3"].allSatisfy { transport.canWrite(Y1Uuid.control, $0) },
                                   lastBallAt: state.feedReport.state == .Active ? monotonicMillis() : nil,
                                   unreadable: control.unreadable)
            poll()
        case Y1Uuid.batteryLevel:
            clearReadTimeout()
            polling = false
            let raw = value.first.map(Int.init)
            let valid = ok && raw != nil && (0...100).contains(raw!) &&
                (value.count == 1 || (value.count == 4 && value.dropFirst().allSatisfy { $0 == 0 }))
            // Y1 reports 0 until the battery is measured.
            if valid && raw == 0 {
                state.batteryPercent = nil
            } else if valid {
                state.batteryPercent = raw
                state.message = nil
            } else {
                state.batteryPercent = nil
                state.message = "Battery reading unavailable."
            }
            advanceControl()
            schedulePoll()
        default:
            break
        }
    }

    func subscribed(_ id: String, ok: Bool) {
        guard device != nil else { return }
        if !ok {
            fail(Self.setupFailed, "subscription to \(id) failed")
        } else if id == "fff2" {
            if !subscribe("fff3") { fail(Self.setupFailed, "could not subscribe to fff3") }
        } else {
            read(Y1Uuid.control, "fff2")
        }
    }

    func notified(_ id: String, value: [UInt8], at: Int) {
        guard device != nil else { return }
        switch id {
        case "fff2": receivedStatus = true; report(value)
        case "fff3": receivedAlert = true; alert(value)
        default: break
        }
        events?(.notified(at: at, channel: id, value: value))
    }

    func wrote(_ id: String, ok: Bool, at: Int) {
        guard device != nil else { return }
        // Report the response first, so a write that it starts comes after it.
        events?(.written(at: at, channel: id, ok: ok))
        guard let command = control.pending, control.sent, !control.acknowledged, id == command.channel else { return }
        if !ok {
            if command == .Acknowledge && !state.noBall {
                staleAlert = false
                control.pending = nil
                control.sent = false
                clearReadTimeout()
                advanceControl()
            } else {
                fail(Self.failure(command), "\(command.name) write rejected")
            }
            return
        }
        if command == .Acknowledge {
            state.noBall = false
            staleAlert = false
        }
        control = control.onWriteResponse(monotonicMillis())
        if !control.sent { clearReadTimeout() }
        advanceControl()
    }

    private func report(_ value: [UInt8]) {
        let previous = state.feedReport
        let now = monotonicMillis()
        let report = previous.update(value, now)
        let feed = report.state
        if feed == .Unknown {
            unreadable("report \(value.map { String(format: "%02x", $0) }.joined(separator: " "))")
            return
        }
        askedAgain = false
        state.feedReport = report
        if control.pending == .Apply && feed != .Idle {
            fail(Self.failure(.Apply), "left idle while applying: \(feed)")
            return
        }
        let before = control
        control = control.onReport(report, previous, now)
        // The command's deadline must not cut off a status read that is still under way.
        if before.sent && !control.sent {
            if polling { armTimeout(Self.lostTrack, "status read timed out") } else { clearReadTimeout() }
        }
        if previous.state != feed && (feed == .Paused || feed == .Idle) { deferNextPlayTap() }
        if !before.retryingPause && control.retryingPause {
            deferNextPlayTap()
            log("retry Pause after unexpected Active")
        }
        advanceControl()
    }

    private func alert(_ value: [UInt8]) {
        guard let raised = noBallAlert(value) else { return }
        if !raised {
            staleAlert = false
            state.noBall = false
        } else if state.connected == nil && state.feedReport.state == .Active {
            // A real empty-hopper alert stops the machine to Idle. An Active machine's latched 18 01 is stale.
            staleAlert = true
        } else {
            staleAlert = false
            state.noBall = true
            if control.pending == .TestPlay && !control.sent { advanceControl() }
        }
    }

    // MARK: Commands

    private func read(_ service: String, _ id: String) {
        if !transport.read(service, id) { fail(Self.setupFailed, "could not read \(id)") }
        else { armTimeout(Self.setupFailed, "read of \(id) timed out") }
    }

    private func subscribe(_ id: String) -> Bool {
        let started = transport.hasCharacteristic(Y1Uuid.control, id) && transport.subscribe(Y1Uuid.control, id)
        if started { armTimeout("Machine status subscription timed out.") }
        return started
    }

    func modelLimit(_ program: Y1Program) -> String? {
        guard let connected = state.model else { return "Y1 playback controls are unavailable on this connection." }
        guard program.model == connected else {
            return "This drill is for the \(program.model.label). The connected machine is a \(connected.label)."
        }
        return program.valid ? nil : "This drill has values the \(connected.label) can't take."
    }

    func controlLimit(_ program: Y1Program) -> String? {
        if let limit = modelLimit(program) { return limit }
        if !control.available { return "Y1 playback controls are unavailable on this connection." }
        let maxVisits = ((min(512, state.mtu - 3) - 4) / 20).atLeast(0)
        if maxVisits == 0 { return "Reconnect the Y1 to negotiate a larger Bluetooth packet." }
        if program.entries.count > maxVisits { return "This connection supports up to \(maxVisits) visits. Shorten the sequence." }
        return nil
    }

    func apply(_ program: Y1Program) {
        if controlLimit(program) != nil || !control.permits(.Apply, state.feedReport.state, state.noBall) { return }
        control = control.begin(.Apply, state.feedReport.state, state.noBall).with { $0.program = program; $0.y1Count = nil }
        deferNextPlayTap()
        advanceControl()
    }

    // Checks whether a test shot can be sent now. It sends nothing.
    func prepareTestShot(_ program: Result<Y1Program, Error>) -> TestShotOutcome {
        if state.connected == nil { return .disconnected }
        let built: Y1Program
        switch program {
        case .success(let value): built = value
        case .failure(let error): return .invalid(error.localizedDescription)
        }
        if !built.testShot || built.entries.count != 1 || built.entries.first?.count != 1 {
            return .invalid("Choose one shot to test.")
        }
        if let limit = controlLimit(built) { return .busy(limit) }
        if state.noBall { return .busy("Y1 reports no ball detected.") }
        if !control.permits(.TestShot, state.feedReport.state, state.noBall) { return .busy("Wait until the Y1 is idle.") }
        return .prepared(built)
    }

    /// A test shot that could not be sent or confirmed, for the app to show once.
    private(set) var testShotError: String?

    func takeTestShotError() -> String? {
        defer { testShotError = nil }
        return testShotError
    }

    func sendTestShot(_ program: Y1Program) {
        if !program.testShot || program.entries.count != 1 || program.entries.first?.count != 1
            || modelLimit(program) != nil || !control.permits(.TestShot, state.feedReport.state, state.noBall) { return }
        control = control.with { $0.pending = .TestShot; $0.program = program; $0.y1Count = nil }
        advanceControl()
    }

    func playback(_ command: Y1Command, _ program: Y1Program? = nil) {
        switch command {
        case .Pause: request(command)
        case .Play, .Exit: if playTapReady && control.program == program { request(command) }
        default: return
        }
    }

    // A double tap on Apply or Pause must not become a new Play when the Y1 replies quickly.
    private func deferNextPlayTap() {
        playTapReady = false
        playTapTimer?.cancel()
        playTapTimer = after(Self.doubleTapMs) { [weak self] in self?.playTapReady = true }
    }

    func leaveSession() {
        // A paused machine needs at most one recovery Pause if it starts feeding during Exit.
        leavePauses = state.feedReport.state == .Paused || (control.pending == .Pause && control.sent) ? 1 : 0
        control.leaving = true
        advanceControl()
    }

    func finishLeaving() {
        control.leaving = false
        control.y1Count = nil
        control.lastBallAt = nil
        control.canRetryPause = false
        control.retryingPause = false
    }

    private func request(_ command: Y1Command) {
        if !control.permits(command, state.feedReport.state, state.noBall) { return }
        if command == .Pause { deferNextPlayTap() }
        control = control.begin(command, state.feedReport.state, state.noBall)
        advanceControl()
    }

    func dismissNoBall() {
        if !state.noBall { return }
        if !control.available { state.noBall = false; return }
        if control.permits(.Acknowledge, state.feedReport.state, state.noBall) {
            request(.Acknowledge)
        } else {
            staleAlert = true
            state.noBall = false
        }
    }

    private func advanceControl() {
        guard device != nil, !polling, state.connected != nil else { return }
        let feed = state.feedReport.state
        // Pause and Exit share FFF1. Wait for the Exit write response before retrying a false Paused.
        if control.pending == .Exit && control.acknowledged && feed == .Active {
            clearReadTimeout()
            let leaving = control.leaving
            control = control.stopUnconfirmed()
            control.lastBallAt = monotonicMillis()
            if !leaving { return }
            control.leaving = true
        }
        if control.canRetryPause { control = control.retryPauseIfNeeded(feed) }
        if control.pending == nil {
            clearReadTimeout()
            clearWriteDelay()
            if control.idleCheckAt != nil {
                schedulePoll()
                return
            }
            if !control.leaving {
                if staleAlert && control.available { control.pending = .Acknowledge }
                else { return }
            } else {
                if feed == .Idle && !control.configured { return }
                guard let next = control.stopCommand(feed), control.available else {
                    control = control.stopUnconfirmed()
                    return
                }
                control = control.begin(next, feed, state.noBall)
            }
        }
        guard let command = control.pending, !control.sent else { return }
        if command == .Pause && control.leaving && leavePauses >= 2 {
            control = control.stopUnconfirmed()
            return
        }
        // Check a tap that waited behind a battery read against the latest notification.
        let beforeCommand = control.beforeWrite()
        let alert = command == .Acknowledge ? (state.noBall || staleAlert) : state.noBall
        if !beforeCommand.permits(command, state.feedReport.state, alert) {
            clearWriteDelay()
            if command.isTest { testShotError = "Test shot cancelled. Check the Y1 and try again." }
            control = beforeCommand
            advanceControl()
            return
        }
        let now = monotonicMillis()
        let delay = control.writeDelayMs(now, waitingSince: delayStartedAt)
        if delay > 0 {
            if delayStartedAt == nil { delayStartedAt = now }
            scheduleWriteDelay(delay)
            return
        }
        clearWriteDelay()
        if command == .Apply || command.isTest {
            guard let program = control.program, modelLimit(program) == nil, program.testShot == command.isTest,
                  !command.isTest || (program.entries.count == 1 && program.entries.first?.count == 1) else {
                fail(Self.failure(command), "Program does not match the connected machine.")
                return
            }
        }
        let payload = command.payload(control.program)
        let at = monotonicMillis()
        if !transport.write(Y1Uuid.control, command.channel, payload) {
            fail(Self.failure(command), "could not send \(command.name)")
            return
        }
        control.sent = true
        if command == .Pause && control.leaving { leavePauses += 1 }
        events?(.wrote(at: at, command: command, value: payload))
        armTimeout(Self.failure(command), "\(command.name) not confirmed")
    }

    private func schedulePoll() {
        let current = session
        pollTimer?.cancel()
        pollTimer = after(control.pollDelayMs(monotonicMillis())) { [weak self] in
            guard let self, self.session == current, self.device != nil else { return }
            self.poll()
        }
    }

    // The last state that could be read still stands, so a feeding machine keeps its Pause button.
    private func unreadable(_ what: String) {
        log("unreadable status, \(what), keeping \(state.feedReport.state)")
        control = control.onUnreadable()
        advanceControl()
    }

    // The Y1 only reports changes, so a paused or idle one would not repeat a status that could not be read.
    private func askForStatus() {
        receivedStatus = false
        if !transport.read(Y1Uuid.control, "fff2") {
            if control.idleCheckAt != nil {
                control = control.onUnreadable().stopUnconfirmed()
            }
            schedulePoll()
            return
        }
        polling = true
        if !control.sent { armTimeout(Self.lostTrack, "status read timed out") }
    }

    private func poll() {
        if polling { return }
        if control.needsStatusRead(askedAgain: askedAgain) { askForStatus(); return }
        if control.pending != nil { schedulePoll(); return }
        askedAgain = false
        if !transport.hasCharacteristic(Y1Uuid.battery, Y1Uuid.batteryLevel) {
            if !state.batteryMissing {
                state.batteryPercent = nil
                state.batteryMissing = true
                state.message = "Battery reading unavailable."
            }
            schedulePoll()
            return
        }
        if !transport.read(Y1Uuid.battery, Y1Uuid.batteryLevel) {
            state.batteryPercent = nil
            state.message = "Battery read interrupted. Retrying…"
            schedulePoll()
            return
        }
        polling = true
        armTimeout("Battery read timed out. Reconnect to refresh.")
    }

    private func armTimeout(_ message: String, _ detail: String? = nil) {
        clearReadTimeout()
        let current = session
        readTimeout = after(12_000) { [weak self] in
            guard let self, self.session == current, self.device != nil else { return }
            if self.control.acknowledged && (self.control.pending == .Pause || self.control.pending == .Exit) {
                self.log("stop status timed out after write response")
                self.control = self.control.stopUnconfirmed()
                // Commands wait for a status read, so it needs its own deadline once the command's is gone.
                if self.polling { self.armTimeout(Self.lostTrack, "status read timed out") }
                self.advanceControl()
            } else {
                self.fail(self.control.pending != nil && self.control.statusUnclear ? Self.lostTrack : message, detail)
            }
        }
    }

    private func clearReadTimeout() {
        readTimeout?.cancel()
        readTimeout = nil
    }

    private func scheduleWriteDelay(_ ms: Int) {
        writeDelay?.cancel()
        let current = session
        writeDelay = after(ms) { [weak self] in
            guard let self, self.session == current, self.device != nil else { return }
            self.writeDelay = nil
            self.advanceControl()
        }
    }

    private func clearWriteDelay() {
        delayStartedAt = nil
        writeDelay?.cancel()
        writeDelay = nil
    }

    private func fail(_ message: String, _ detail: String? = nil) {
        if let detail { log(detail) }
        let stopping = control.leaving || control.pending == .Pause || control.pending == .Exit
        let silent = silentConnect
        disconnect()
        if !silent { state.message = stopping ? StopWarning : message }
    }

    func disconnect() {
        stopSearch()
        clearReadTimeout()
        clearWriteDelay()
        connectTimer?.cancel()
        pollTimer?.cancel()
        silentConnect = false
        polling = false
        askedAgain = false
        staleAlert = false
        if control.pending?.isTest == true { testShotError = "Test shot unconfirmed. Check the Y1 before trying again." }
        control = ControlState()
        let wasConnected = device != nil
        device = nil
        session += 1
        if wasConnected { transport.disconnect() }
        state.connected = nil
        state.connectedId = nil
        state.pending = nil
        state.nearby = []
        state.message = nil
        state.feedReport = state.feedReport.update(.Unknown, monotonicMillis())
        state.batteryPercent = nil
        state.batteryMissing = false
        state.noBall = false
        state.firmware = nil
        state.mtu = 23
        state.model = nil
    }

    private func after(_ ms: Int, _ action: @escaping @MainActor () -> Void) -> Task<Void, Never> {
        Task { @MainActor in
            try? await Task.sleep(nanoseconds: UInt64(ms) * 1_000_000)
            if !Task.isCancelled { action() }
        }
    }

    private func log(_ detail: String) {
        #if DEBUG
        print("Y1Connection: \(detail)")
        #endif
    }

    private static func text(_ value: [UInt8]) -> String {
        var bytes = value
        while bytes.last == 0 { bytes.removeLast() }
        return String(decoding: bytes, as: UTF8.self)
    }

    static func failure(_ command: Y1Command) -> String {
        switch command {
        case .Apply: "Couldn't load the drill. Check the Y1 before reconnecting."
        case .TestShot, .TestPlay: "Couldn't send the test shot. Check the Y1 before reconnecting."
        case .Play: "The Y1 didn't start. Check it before reconnecting."
        case .Pause: "The Y1 didn't pause. Check it before reconnecting."
        case .Exit: "The Y1 didn't stop. Check it before reconnecting."
        case .Acknowledge: "Couldn't clear the Y1's alert. Check it before reconnecting."
        }
    }
}
