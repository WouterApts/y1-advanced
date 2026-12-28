import SwiftUI

private let ReadyStatus = "Ready to play"
private let PlayingStatus = "Playing"
private let PausedStatus = "Paused"

/// The states the session button shows by itself. VoiceOver still gets them as the button's state.
private let ButtonStatuses: Set<String> = [ReadyStatus, PlayingStatus, PausedStatus]

private func waitStatus(_ command: Y1Command) -> String {
    switch command {
    case .Apply: "Loading drill…"
    case .TestShot, .TestPlay: "Testing shot…"
    case .Play: "Starting the Y1…"
    case .Pause: "Pausing the Y1…"
    case .Exit: "Waiting for the machine to stop…"
    case .Acknowledge: "Clearing the alert…"
    }
}
private let StopCheckStatus = "Checking that the machine has stopped…"
private let StatusCheckStatus = "Checking the Y1's status…"

/// Waits that normally end by themselves. They are shown only once they take `SlowWaitMs`.
private let WaitStatuses: Set<String> = Set(
    [Y1Command.Apply, .TestShot, .TestPlay, .Play, .Pause, .Exit, .Acknowledge].map(waitStatus)
        + [StopCheckStatus, StatusCheckStatus])
private let SlowWaitMs = 3000
private let WaveReach: CGFloat = 24
private let LimitButtonSize: CGFloat = 34
private let LimitIconSize: CGFloat = 18

/// The session screen: the drill, Play and Pause, the elapsed time and the ball count.
///
/// Android drives this screen with LaunchedEffects keyed on state. Here each one is a `.task(id:)` or `.onChange`
/// on the same values, so the order of reactions stays the same.
struct TrainingSessionScreen: View {
    let model: TrainingSessionModel
    let drill: Drill?
    let preset: Preset?
    let machine: Y1Connection?
    let back: () -> Void
    var active = true
    var randomized = false
    let compiled: Result<Y1Program, Error>
    let switchMode: (() -> Void)?
    var ballLimit: Int? = nil
    var changeBallLimit: ((Int?) -> Void)? = nil
    var graph: RandomGraph? = nil
    var reconnect: () -> Void = {}
    var editStep: (Int, Step) -> Void = { _, _ in }
    /// The prompt shown on leaving a session whose sequence was changed, given Cancel and Leave. Nil when nothing changed.
    var saveChanges: ((_ cancel: @escaping () -> Void, _ leave: @escaping () -> Void) -> AnyView)? = nil
    var training: SessionTraining? = nil
    var next: (() -> Void)? = nil
    var previous: (() -> Void)? = nil
    var finish: (() -> Void)? = nil
    var progress: ((Int, Int, Int, Y1Program) -> Void)? = nil

    /// Keeps this screen's buttons as they were while it slides away.
    @State private var departed: PendingLeave?
    @State private var now = 0
    @State private var limitPanel = false
    @State private var inspectDrill = false
    @State private var scrolled = false
    @State private var confirmLeave: PendingLeave?
    @State private var reloadToPlay = false
    @State private var slowWait = false
    @State private var disconnectedDuringDrill = false
    @State private var editing: Int?
    @State private var pauseForEdit: Int?
    @Environment(\.palette) private var palette

    private var link: LinkState? { machine?.state }
    private var report: FeedReport? { link?.feedReport }
    private var dynamic: Bool { graph != nil || randomized }
    /// The drill as a sequence whose shots Quick Edit can change, or nil.
    private var sequence: Drill? {
        guard let drill, !dynamic, drill.shot == nil, !drill.steps.isEmpty else { return nil }
        return drill
    }
    private var program: Y1Program? {
        guard let base = try? compiled.get() else { return nil }
        return dynamic || sequence != nil ? base : base.withFeeds(session.feeds)
    }
    private var direct: Bool { machine != nil && program != nil }
    private var control: ControlState { machine?.control ?? ControlState() }
    private var session: SessionState { model.state }
    private var visits: [SessionVisit] { model.visits(session) }
    private var feedState: FeedState { report?.state ?? .Unknown }
    private var untracked: Bool {
        link?.connected != nil && !control.configured && (feedState == .Active || feedState == .Paused)
    }
    private var running: Bool { report.map { $0.state == .Active } ?? (session.clock.sinceMs != nil) }
    /// Feeding, but the reports do not say which ball, so the ball limit cannot stop the machine.
    private var uncounted: Bool {
        running && link?.connected != nil && (untracked || control.statusLost || report?.visitCount == nil)
    }
    private var machineWarning: String {
        if !untracked {
            return "The machine is feeding, but the ball count is unreliable. The automatic limit may not work. You can still pause."
        }
        let reason = disconnectedDuringDrill ? "The machine disconnected during this session and is now reconnected. " : ""
        return reason + (running
            ? "Ball counting and the automatic ball limit are off. You can still pause."
            : "Tap Play to start the selected drill from the beginning.")
    }

    private func sessionNow() -> Int {
        let at = monotonicMillis()
        return machine?.state.feedReport.elapsedAt(at) ?? at
    }

    private func tellProgress() {
        guard let progress, let program, let report else { return }
        let now = monotonicMillis()
        model.reportProgress(control.y1Count, now: report.elapsedAt(now)) { count, ms in
            progress(count, ms, epochMillis() - (now - report.activeEnd(now)), program)
        }
    }

    /// The move to another drill, or to the summary, that is waiting for the Y1 or sliding away.
    private var turning: PendingLeave? { model.pendingLeave.flatMap { $0 != .Back ? $0 : nil } ?? (active ? nil : departed) }
    private var switching: Bool { turning != nil }
    private var canChange: Bool { !running && !untracked && !model.playWhenLoaded && !reloadToPlay && !switching }

    private func navigate(_ action: PendingLeave) {
        if action != .Back { departed = action }
        switch action {
        case .Back: back()
        case .Next: (next ?? back)()
        case .Previous: (previous ?? back)()
        case .Finish: (finish ?? back)()
        }
    }

    private func stopped(_ action: PendingLeave) {
        model.countReported(control.y1Count)
        machine?.finishLeaving()
        tellProgress()
        if saveChanges == nil {
            navigate(action)
        } else {
            if link == nil { model.pauseClock(now: sessionNow()) }
            confirmLeave = action
        }
    }

    private func leaveThen(_ action: PendingLeave) {
        guard active, confirmLeave == nil, model.pendingLeave == nil else { return }
        if model.requestLeave(action, control: control, connected: link?.connected != nil, feed: feedState) {
            machine?.leaveSession()
        } else {
            stopped(action)
        }
    }

    /// Opens Quick Edit on shot `index`. A playing Y1 pauses first, and the editor opens once it reports Paused.
    private func openShot(_ index: Int) {
        guard !untracked else { return }
        if !active || model.playWhenLoaded || reloadToPlay || control.pending != nil || control.leaving || switching ||
            link?.noBall == true { return }
        if running && direct, let link, let machine, let program {
            if control.permits(.Pause, link.feedReport.state, link.noBall) {
                pauseForEdit = index
                machine.playback(.Pause, program)
            }
        } else if !running || link == nil {
            if link == nil { model.pauseClock(now: sessionNow()) }
            editing = index
        }
    }

    var body: some View {
        let dynamicNodes = model.nodes
        let controlLimit = direct ? machine?.controlLimit(program!) : nil
        let ownsSession = control.mustStop(feedState) || control.leaving
        let clock = session.clock
        // Until the Y1 reports a ball of this load, its first report still shows where the previous run stopped.
        let started = report?.state == .Active || report?.state == .Paused
        let nextBall: NextBall? = direct
            ? (!control.configured || !started ? nil : control.y1Count == nil ? NextBall(visit: 0) : report.flatMap { program!.nextBall($0) })
            : (running || clock.runMs > 0) && visits.indices.contains(clock.visit) ? NextBall(visit: clock.visit, fed: clock.ballsAtVisit) : nil
        let stepOf = { (visit: Int) in direct ? program!.entries[visit].selectionIndex : visit }
        let currentSlot = nextBall.map { stepOf($0.visit) }.flatMap { visit in
            dynamicNodes != nil ? (model.visitNodes.indices.contains(visit) ? model.visitNodes[visit] : nil) : visit
        }
        let launched = direct ? session.machineCount(control.y1Count) : clock.total
        let limitReached = !untracked && (ballLimit.map { limit in launched.map { $0 >= limit } ?? false } ?? false)
        let multi = (drill?.shot == nil && drill != nil) || visits.count > 1
        let selection = sessionSelection()
        let trail = nextBall.map { next in trailProgress(next, selection: selection, stepOf: stepOf) }
        let toggleMode: (() -> Void)? = switchMode.map { toggle in { if active { tellProgress(); toggle() } } }
        let status = statusText(controlLimit: controlLimit)
        // One wait can take several commands, such as loading and then playing, so the timer runs across all of them.
        let waiting = link?.connected != nil &&
            (WaitStatuses.contains(status) || model.playWhenLoaded || reloadToPlay || control.leaving)
        // The button already shows ready, playing and paused, and turns grey during a wait. Only a slow wait or a
        // problem gets a line under it.
        let notice = ButtonStatuses.contains(status) || WaitStatuses.contains(status) && !slowWait ? " " : status
        let goNext = next.map { _ in { leaveThen(.Next) } }
        let goPrevious = previous.map { _ in { leaveThen(.Previous) } }
        let goFinish = finish.map { _ in { leaveThen(.Finish) } }

        GeometryReader { geo in
            let landscape = geo.size.width > geo.size.height
            let diameter = training != nil && !landscape ? min(196, geo.size.height * 0.27)
                : min(224, geo.size.height * (landscape ? 0.55 : 0.32))
            let title = titleView(toggleMode: toggleMode, ownsSession: ownsSession)
            let details = detailsView(selection: selection, trail: trail, launched: launched,
                                      limitReached: limitReached, multi: multi, dynamicNodes: dynamicNodes,
                                      currentSlot: currentSlot)
            let controls = controlsView(diameter: diameter, status: status, notice: notice,
                                        controlLimit: controlLimit, launched: launched, limitReached: limitReached,
                                        toggleMode: toggleMode, ownsSession: ownsSession,
                                        goNext: goNext, goPrevious: goPrevious, goFinish: goFinish)
            if landscape {
                HStack(spacing: 0) {
                    VStack(spacing: 0) { title; details.frame(maxHeight: .infinity) }
                        .frame(width: geo.size.width * 0.56)
                    controls.frame(maxWidth: .infinity, maxHeight: .infinity)
                }
            } else {
                VStack(spacing: 0) {
                    title
                    details.frame(maxHeight: .infinity)
                    controls
                }
            }
        }
        .onAppear {
            model.resumeMachineClock()
            now = sessionNow()
        }
        .onDisappear {
            model.pauseClock(now: sessionNow())
        }
        // A lost drill does not, by itself, indicate a lost Bluetooth connection.
        .onChange(of: link?.connected) { old, new in
            if old != nil && new == nil { disconnectedDuringDrill = true }
        }
        // Leaving waits for the Y1 to go idle; this runs the leave once it has.
        .onChange(of: LeaveKey(active: active, leaving: control.leaving, mustStop: control.mustStop(feedState), connected: link?.connected,
                               pendingLeave: model.pendingLeave, feed: feedState), initial: true) { _, _ in
            if link?.connected != nil && (control.configured || feedState == .Idle && control.idleCheckAt == nil) {
                disconnectedDuringDrill = false
            }
            if let action = model.leaveAfterReport(active: active, control: control, connected: link?.connected != nil, feed: feedState) {
                stopped(action)
            }
        }
        // Preview and live playback have separate clocks, but share the edited sequence.
        .onChange(of: sequence?.steps, initial: true) { _, steps in
            if let steps { model.syncSequence(steps, now: sessionNow()) }
        }
        .task(id: ClockKey(active: active, clock: clock, feeds: session.feeds, counts: session.counts, report: report)) {
            if active { await model.advanceClock(running: running, time: sessionNow) }
        }
        .task(id: TickKey(running: running, clock: clock)) {
            now = sessionNow()
            while running && !Task.isCancelled {
                try? await Task.sleep(for: .milliseconds(1000 - clock.elapsedAt(now) % 1000))
                now = sessionNow()
            }
        }
        .task(id: waiting) {
            slowWait = false
            guard waiting else { return }
            try? await Task.sleep(for: .milliseconds(SlowWaitMs))
            if !Task.isCancelled { slowWait = true }
        }
        .onChange(of: control.y1Count, initial: true) { _, count in model.countReported(count) }
        .onChange(of: PlayKey(active: active, reload: reloadToPlay, playWhenLoaded: model.playWhenLoaded, control: control,
                              ready: machine?.playTapReady ?? false, feed: report?.state, noBall: link?.noBall,
                              connected: link?.connected)) { _, _ in
            guard let machine, let program else { return }
            // Process a report once. Applying a replacement must not also consume the Play tap against the old idle state.
            if reloadToPlay {
                if !active || link?.connected == nil || link?.noBall == true || control.leaving || running ||
                    control.statusUnclear || control.stopFailed {
                    reloadToPlay = false
                } else if control.pending == nil && control.idleCheckAt == nil {
                    reloadToPlay = false
                    if !control.configured && report?.state == .Idle { loadAndPlay() }
                }
            } else if model.playWhenLoaded,
                      model.playAfterReport(active: active, program: program, link: link, control: control,
                                            ready: machine.playTapReady) {
                machine.playback(.Play, program)
            }
        }
        // Quick Edit opens once a paused Y1 reports Paused.
        .onChange(of: EditKey(index: pauseForEdit, control: control, running: running, active: active,
                              connected: link?.connected, noBall: link?.noBall)) { _, _ in
            guard let index = pauseForEdit else { return }
            if active && !control.leaving && link?.connected != nil && link?.noBall == false {
                if control.pending == .Pause { return }
                if control.pending == nil && report?.state == .Paused { editing = index }
            }
            pauseForEdit = nil
        }
        .onChange(of: launched) { _, _ in if active { tellProgress() } }
        .onChange(of: feedState) { _, state in if active && state != .Active { tellProgress() } }
        .onChange(of: LimitKey(active: active, reached: limitReached, running: running), initial: true) { _, _ in
            if active && limitReached && running && model.reachLimit(now: sessionNow(), preview: machine == nil) {
                if direct, let program { machine?.playback(.Pause, program) }
                limitPanel = true
            }
        }
        .onChange(of: running, initial: true) { _, on in if on { model.markPlayed() } }
        .backHandler(enabled: active) { leaveThen(.Back) }
        .actionPanel(isPresented: limitPanel && ballLimit != nil, dismiss: { limitPanel = false }) {
            if let ballLimit {
                let close = { limitPanel = false }
                BallLimitPanel(limit: ballLimit, preview: machine == nil, dismiss: close,
                               next: training?.next != nil ? goNext.map { go in { close(); go() } } : nil,
                               finish: training?.next == nil ? goFinish.map { go in { close(); go() } } : nil)
            }
        }
        .sheet(isPresented: $inspectDrill) {
            if let selection { SessionDrillSheet(selection: selection) { inspectDrill = false } }
        }
        .fullScreenCover(item: Binding(get: { quickEditTarget }, set: { if $0 == nil { editing = nil } })) { target in
            QuickEdit(drill: target.drill, index: target.index, close: { editing = nil }) { step in
                if canChange && control.pending == nil && !control.leaving { editStep(target.index, step) }
            }
            .environment(\.palette, palette)
        }
        .materialDialog(item: Binding(get: { active && saveChanges != nil ? confirmLeave : nil },
                                      set: { if $0 == nil { confirmLeave = nil } })) { leaving in
            if let saveChanges {
                saveChanges({ confirmLeave = nil }, {
                    confirmLeave = nil
                    navigate(leaving)
                })
            }
        }
    }

    private struct QuickEditTarget: Identifiable {
        let drill: Drill
        let index: Int
        var id: Int { index }
    }

    private var quickEditTarget: QuickEditTarget? {
        guard active, let sequence, let editing, sequence.steps.indices.contains(editing), !running else { return nil }
        return QuickEditTarget(drill: sequence, index: editing)
    }

    // MARK: Parts

    private func sessionSelection() -> Selection? {
        let summaryDrill = graph != nil ? drill?.with { $0.graph = graph; $0.steps = [] } : drill
        guard var made = selectionOf(summaryDrill, preset, feeds: graph != nil ? nil : session.feeds) else { return nil }
        if randomized {
            made.randomized = true
        } else if preset != nil && sequence != nil {
            // A preset's preview would show the untouched built-in instead of the session's shots.
            made.isSavedDrill = false
            made.preset = nil
        } else if preset != nil && drill != nil {
            made.isSavedDrill = false
        }
        return made
    }

    private func trailProgress(_ next: NextBall, selection: Selection?, stepOf: (Int) -> Int) -> TrailProgress {
        let targets = selection?.targets ?? []
        func pillOf(_ visit: Int) -> Int? {
            let index = stepOf(visit)
            if graph != nil {
                guard let steps = drill?.steps, steps.indices.contains(index) else { return nil }
                return targets.firstIndex { $0.target == steps[index].target }
            }
            return targets.indices.contains(index) ? index : nil
        }
        let pill = pillOf(next.visit)
        let played = graph != nil ? Set<Int>() : Set((0..<next.visit).compactMap(pillOf)).subtracting(pill.map { [$0] } ?? [])
        // A pattern can split one target over several visits. The badge counts only when the visit is the whole target.
        let visitBalls = direct ? program!.entries[next.visit].count : visits[next.visit].count
        let fed = pill.map { targets[$0].count == visitBalls ? next.fed : 0 } ?? 0
        return TrailProgress(next: pill, fed: fed, played: played, feeding: running)
    }

    private func statusText(controlLimit: String?) -> String {
        guard let link else {
            return running ? PlayingStatus : session.clock.runMs == 0 ? ReadyStatus : PausedStatus
        }
        if link.connected == nil { return link.message ?? "Disconnected · Check the Y1" }
        if control.stopFailed { return StopWarning }
        if let controlLimit { return controlLimit }
        if let pending = control.pending { return waitStatus(pending) }
        if link.noBall { return "Y1 reports no ball detected" }
        if control.idleCheckAt != nil { return StopCheckStatus }
        if !running && control.statusLost { return "Can't read the Y1's status. Check the machine." }
        if !running && control.statusUnclear { return StatusCheckStatus }
        if program == nil {
            if case let .failure(error) = compiled { return error.localizedDescription }
            return "Check the shot settings."
        }
        if direct && report?.state == .Idle { return ReadyStatus }
        if running { return PlayingStatus }
        if report?.state == .Paused { return PausedStatus }
        if report?.state == .Idle { return "Y1 idle" }
        return StatusCheckStatus
    }

    private func titleView(toggleMode: (() -> Void)?, ownsSession: Bool) -> some View {
        VStack(spacing: 0) {
            PageTitle(title: training?.name ?? "Drill session", back: { leaveThen(.Back) },
                      section: training.map { "Drill \($0.index + 1) of \($0.size)" }) {
                if let toggleMode, !ownsSession, link == nil || direct {
                    TextButton(link == nil ? "Use Y1" : "Preview", action: toggleMode)
                }
            }
            if let training {
                TrainingProgressBar(size: training.size, current: training.index, done: training.done)
                    .padding(.horizontal, 16).padding(.bottom, 10)
            }
        }
        .headerBand(showDivider: scrolled)
    }

    private func detailsView(selection: Selection?, trail: TrailProgress?, launched: Int?, limitReached: Bool,
                             multi: Bool, dynamicNodes: [SessionNode]?, currentSlot: Int?) -> some View {
        let clock = session.clock
        let setLimit: ((Int?) -> Void)? = changeBallLimit.map { change in
            { limit in if active && canChange { model.rearmLimit(); change(limit) } }
        }
        let hasTrail = selection?.targets.isEmpty == false || selection?.randomized == true
        let showSteps = !visits.isEmpty && multi && !hasTrail
        let showFeed = sequence == nil && !dynamic && !visits.isEmpty
        let countText = untracked ? "—" : direct ? launched.map(String.init) ?? (ballLimit != nil ? "0" : "—") : "\(clock.total)"
        return GeometryReader { geo in
            ScrollView {
                VStack(spacing: 0) {
                    if let selection {
                        SelectionCard(selection: selection, onClick: { if active { inspectDrill = true } }, progress: trail,
                                      onEditTarget: sequence != nil ? { openShot($0) } : nil)
                    }
                    if link == nil {
                        OfflineLine()
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.leading, 4).padding(.top, 12)
                    } else if direct || untracked, let link, let name = link.connected {
                        let sport = selection?.sport ?? .Tennis
                        MachineLine(name: name, percent: link.batteryPercent, batteryReadable: !link.batteryMissing, sport: sport)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.leading, 4).padding(.top, 12)
                        if untracked || uncounted {
                            HStack(alignment: .top, spacing: 6) {
                                Icon(.warning, size: 16).foregroundStyle(Color(argb: 0xFFD58A00))
                                Text(machineWarning)
                                    .textStyle(Typo.bodySmall.with { $0.size = 11; $0.lineHeight = 16; $0.tracking = 0 }).foregroundStyle(palette.onSurface)
                                    .fixedSize(horizontal: false, vertical: true)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.leading, 4).padding(.top, 6)
                        }
                    }
                    Spacer(minLength: 16)
                    SessionStats(elapsedMs: clock.elapsedAt(now), count: countText,
                                 countLabel: direct ? "Y1 count" : "Balls launched", limit: untracked ? nil : ballLimit, done: limitReached,
                                 floor: launched ?? 0, canChange: canChange, changeLimit: setLimit)
                    Spacer(minLength: 16)
                    if showSteps || showFeed {
                        Divider().overlay(palette.outlineVariant).padding(.bottom, 6)
                        if showSteps { PlacementControls(drill: drill, visits: visits, nodes: dynamicNodes, selected: currentSlot) }
                        if showSteps && showFeed { Divider().overlay(palette.outlineVariant).padding(.top, 4).padding(.bottom, 2) }
                        if showFeed {
                            LevelSlider(label: "Feed", value: visits[0].feed, levels: Array(ProgramLevels.feed),
                                        enabled: canChange) { feed in
                                if active && canChange { model.changeFeed(0, feed, now: sessionNow()) }
                            }
                            .padding(.horizontal, 4)
                        }
                    }
                }
                .padding(.horizontal, 16).padding(.vertical, 4)
                .frame(minHeight: geo.size.height)
            }
            .marksScrolled($scrolled)
        }
    }

    private func controlsView(diameter: CGFloat, status: String, notice: String, controlLimit: String?, launched: Int?,
                              limitReached: Bool, toggleMode: (() -> Void)?, ownsSession: Bool,
                              goNext: (() -> Void)?, goPrevious: (() -> Void)?, goFinish: (() -> Void)?) -> some View {
        VStack(spacing: 12) {
            if link == nil {
                SessionAction(icon: running ? .pause : .play, description: running ? "Pause preview" : "Play preview",
                              running: running, diameter: diameter, status: status,
                              enabled: active && !visits.isEmpty && !switching, ready: !visits.isEmpty && !switching) {
                    guard active else { return }
                    model.togglePreview(now: sessionNow())
                    confirmHaptic()
                }
                // An empty line, so the button stands where it does with a Y1.
                Text(notice).textStyle(Typo.bodyMedium).foregroundStyle(palette.onSurfaceVariant)
            } else if direct, link?.connected == nil {
                SessionAction(icon: .bluetooth, description: "Reconnect", running: false, diameter: diameter, status: status,
                              label: "Reconnect", tint: (palette.bluetooth, palette.onBluetooth),
                              enabled: active && !switching, ready: !switching) { if active { reconnect() } }
                Text(status).textStyle(Typo.bodyMedium).foregroundStyle(palette.onSurfaceVariant)
            } else if let machine, let link, link.connected != nil, running {
                // Stopping needs only the live status, even if the selected drill cannot be loaded.
                let ready = !control.leaving && !switching && control.permits(.Pause, feedState, link.noBall)
                // Feeding can be reported before Play is confirmed. A wait for a stop keeps the waves.
                SessionAction(icon: .pause, description: "Pause Y1", running: true, diameter: diameter,
                              status: status, enabled: active && ready, ready: ready,
                              waves: control.pending != .Play) {
                    if active { machine.playback(.Pause) }
                }
                Text(notice).textStyle(Typo.bodyMedium).foregroundStyle(palette.onSurfaceVariant)
            } else if direct, let machine, let program, let link {
                // Only resume a known match. One Play tap replaces any other paused drill.
                let needsReload = untracked || control.configured && control.program != program
                let command: Y1Command = needsReload ? .Exit : !control.configured ? .Apply : .Play
                let label = command == .Play && (feedState == .Paused || launched != nil) ? "Resume Y1" : "Play Y1"
                let ready = !model.playWhenLoaded && !reloadToPlay && machine.playTapReady && controlLimit == nil &&
                    !control.leaving && !switching && !control.statusUnclear && !link.noBall &&
                    control.permits(command, link.feedReport.state, link.noBall)
                SessionAction(icon: .play, description: label, running: false, diameter: diameter,
                              status: status, enabled: active && ready, ready: ready) {
                    guard active else { return }
                    switch command {
                    case .Apply: loadAndPlay()
                    case .Exit:
                        machine.playback(.Exit, control.program)
                        reloadToPlay = machine.control.pending == .Exit
                    default: machine.playback(command, program)
                    }
                }
                // The line keeps its height when empty, so the button does not move.
                Text(notice).textStyle(Typo.bodyMedium).foregroundStyle(palette.onSurfaceVariant)
            } else {
                Text(status).textStyle(Typo.bodyMedium).foregroundStyle(palette.onSurfaceVariant)
                if let toggleMode, !ownsSession {
                    SecondaryButton(label: "Preview offline", action: toggleMode, minHeight: 64, onWash: true, icon: .play)
                }
            }
            if let training {
                let following = training.next
                if limitReached { LimitLine(text: following == nil ? "Training complete" : "Ball limit reached") }
                HStack(spacing: 10) {
                    if training.previous != nil, let goPrevious {
                        PreviousDrillButton(busy: turning == .Previous, enabled: !switching, onClick: goPrevious)
                    }
                    if let following, let goNext {
                        NextDrillButton(next: following, movesBag: training.nextMovesBag, emphasized: limitReached,
                                        busy: turning == .Next, enabled: !switching, onClick: goNext)
                    } else if following == nil, let goFinish {
                        FinishTrainingButton(emphasized: limitReached, busy: turning == .Finish, enabled: !switching, onClick: goFinish)
                    } else if following == nil && limitReached {
                        PrimaryButton(label: "Finish training", action: { leaveThen(.Back) }, icon: .check)
                    }
                }
                .fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(16)
    }

    private func loadAndPlay() {
        guard active, let machine, let program else { return }
        let counted = control.y1Count ?? session.lastCount ?? 0
        machine.apply(program)
        if machine.control.program != program { return }
        model.reloaded(counted)
    }
}

private struct LeaveKey: Equatable {
    let active: Bool, leaving: Bool, mustStop: Bool
    let connected: String?
    let pendingLeave: PendingLeave?
    let feed: FeedState
}

private struct ClockKey: Equatable {
    let active: Bool
    let clock: SessionClock
    let feeds: [Int]
    let counts: [Int]
    let report: FeedReport?
}

private struct EditKey: Equatable {
    let index: Int?
    let control: ControlState
    let running: Bool
    let active: Bool
    let connected: String?
    let noBall: Bool?
}

private struct TickKey: Equatable {
    let running: Bool
    let clock: SessionClock
}

private struct PlayKey: Equatable {
    let active: Bool, reload: Bool, playWhenLoaded: Bool
    let control: ControlState
    let ready: Bool
    let feed: FeedState?
    let noBall: Bool?
    let connected: String?
}

private struct LimitKey: Equatable {
    let active: Bool, reached: Bool, running: Bool
}

// MARK: - Pieces

private struct SessionAction: View {
    let icon: AppIcon
    let description: String
    let running: Bool
    let diameter: CGFloat
    let status: String
    var label: String? = nil
    var tint: (Color, Color)? = nil
    var enabled = true
    var ready = true
    /// Nil shows the waves whenever the button is `running`.
    var waves: Bool? = nil
    let onClick: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let face = !ready ? palette.surface : tint?.0 ?? (running ? AdvancedRed : palette.sessionPlay)
        let ink = !ready ? palette.onSurfaceVariant : tint?.1 ?? (running ? .white : palette.onSessionPlay)
        Button(action: onClick) {
            GeometryReader { geo in
                let side = min(geo.size.width, geo.size.height)
                VStack(spacing: 0) {
                    Icon(icon, size: side * (label == nil ? 0.416 : 0.32))
                    if let label { Text(label).textStyle(Typo.headlineSmall).oneLineButtonText() }
                }
                .foregroundStyle(ink)
                .frame(width: geo.size.width, height: geo.size.height)
            }
            .background(Circle().fill(face))
            .overlay { if !ready { Circle().strokeBorder(palette.outlineVariant, lineWidth: 1) } }
            .contentShape(Circle())
        }
        .buttonStyle(PressScaleStyle())
        .disabled(!enabled)
        .accessibilityLabel(description)
        .accessibilityValue(status)
        .background {
            if waves ?? running { PlaybackWaves(color: palette.primary).padding(-WaveReach).allowsHitTesting(false) }
        }
        .frame(maxWidth: diameter, maxHeight: diameter)
        // The button's place on the screen includes the waves' reach. Where a small screen makes that place smaller, the
        // circle takes all of it and the waves run past its edge, so the circle shrinks last.
        .frame(maxWidth: diameter + WaveReach * 2, maxHeight: .infinity)
        .aspectRatio(1, contentMode: .fit)
    }
}

private struct PlaybackWaves: View {
    let color: Color

    var body: some View {
        TimelineView(.animation) { timeline in
            let phase = timeline.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 3.2) / 3.2
            Canvas { context, size in
                let stroke: CGFloat = 2
                let face = max(0, min(size.width, size.height) / 2 - WaveReach)
                let centre = CGPoint(x: size.width / 2, y: size.height / 2)
                for index in 0..<2 {
                    let progress = (phase + Double(index) * 0.5).truncatingRemainder(dividingBy: 1)
                    let r = max(0, face + WaveReach * progress - stroke / 2)
                    context.stroke(circlePath(centre, r),
                                   with: .color(color.opacity(0.38 * (1 - progress))), lineWidth: stroke)
                }
            }
        }
        .accessibilityHidden(true)
    }
}

private struct SessionStats: View {
    let elapsedMs: Int
    let count: String
    let countLabel: String
    let limit: Int?
    let done: Bool
    let floor: Int
    let canChange: Bool
    let changeLimit: ((Int?) -> Void)?
    @Environment(\.palette) private var palette

    var body: some View {
        HStack {
            SessionStat(label: "Play time") {
                Text(elapsedText(elapsedMs)).textStyle(NumberStyle.large).lineLimit(1)
            }
            .accessibilityElement(children: .combine)
            SessionStat(label: "Balls") {
                if let changeLimit {
                    CountButton(increase: false, enabled: canChange && limit != nil, description: "Decrease ball limit",
                                size: LimitButtonSize, iconSize: LimitIconSize) { changeLimit(BallLimit.fewer(limit, floor: floor)) }
                }
                let shown = limit == nil && elapsedMs == 0 && count == "0" ? "—" : count
                let digits = shown.count + (limit.map { String($0).count } ?? 0)
                let style = digits > 5 ? NumberStyle.largeLong : NumberStyle.large
                // A fixed slot, so − and + stay in place as the count and limit change.
                let slot = textWidth("00", NumberStyle.large) + textWidth("/000", NumberStyle.large.with { $0.size *= NumberStyle.suffixScale })
                (Text(shown) + (limit.map {
                    Text("/\($0)").font(.system(size: style.size * NumberStyle.suffixScale, weight: NumberStyle.suffixWeight))
                        .foregroundColor(palette.onSurfaceVariant)
                } ?? Text("")))
                    .textStyle(style)
                    .foregroundStyle(done ? palette.success : palette.onSurface)
                    .lineLimit(1)
                    .frame(minWidth: slot)
                    .accessibilityLabel("\(countLabel) \(count)" + (limit != nil ? ", ball limit \(limit!)"
                                                                    : changeLimit != nil ? ", ball limit: Unlimited" : ""))
                if let changeLimit {
                    CountButton(increase: true, enabled: canChange && BallLimit.more(limit, floor: floor) != nil,
                                description: "Increase ball limit", size: LimitButtonSize, iconSize: LimitIconSize) {
                        if let more = BallLimit.more(limit, floor: floor) { changeLimit(more) }
                    }
                }
            }
        }
    }
}

private struct SessionStat<Value: View>: View {
    let label: String
    @ViewBuilder let value: () -> Value
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 10) { value() }.frame(height: 40)
            Text(label).textStyle(Typo.labelMedium).foregroundStyle(palette.onSurfaceVariant)
        }
        .frame(maxWidth: .infinity)
    }
}

private struct LimitLine: View {
    let text: String
    @Environment(\.palette) private var palette

    var body: some View {
        HStack(spacing: 6) {
            Icon(.checkCircle, size: 18)
            Text(text).textStyle(Typo.titleSmall)
        }
        .foregroundStyle(palette.success)
    }
}

private struct PreviousDrillButton: View {
    let busy: Bool
    let enabled: Bool
    let onClick: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        // The size goes on the label: a frame outside the button would not stretch its surface.
        GreyButton(action: onClick, edge: (1, palette.footButtonEdge), padding: EdgeInsets(), minHeight: 60) {
            Group { if busy { ProgressView() } else { Icon(.skipPrevious, size: 28) } }
                .frame(width: 60)
                .frame(maxHeight: .infinity)
        }
        .disabled(!enabled || busy)
        .accessibilityLabel("Previous drill")
    }
}

private struct NextDrillButton: View {
    let next: TrainingItem
    let movesBag: Bool
    let emphasized: Bool
    let busy: Bool
    let enabled: Bool
    let onClick: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let ink = emphasized ? palette.onPrimary : palette.onSurface
        let padding = EdgeInsets(top: 6, leading: 18, bottom: 6, trailing: 16)
        let label = HStack(spacing: 10) {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 8) {
                    Text("Next drill").textStyle(Typo.labelMedium).foregroundStyle(ink.opacity(0.78)).lineLimit(1)
                    if movesBag { BagMovePill(place: next.bagName) }
                }
                Text(next.name).textStyle(Typo.titleMedium).lineLimit(1).truncationMode(.tail)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if busy { ProgressView().tint(ink) } else { Icon(.skipNext, size: 28) }
        }
        Group {
            if emphasized {
                ColouredButton(action: onClick, fill: palette.primary, content: palette.onPrimary, padding: padding, minHeight: 60) { label }
            } else {
                GreyButton(action: onClick, edge: (1, palette.footButtonEdge), padding: padding, minHeight: 60) { label }
            }
        }
        .disabled(!enabled || busy)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Next drill: \(next.name)" + (movesBag ? ", move the bag to \(next.bagName)" : ""))
        .accessibilityAddTraits(.isButton)
    }
}

private struct FinishTrainingButton: View {
    let emphasized: Bool
    let busy: Bool
    let enabled: Bool
    let onClick: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let ink = emphasized ? palette.onPrimary : palette.onSurface
        let padding = EdgeInsets(top: 6, leading: 18, bottom: 6, trailing: 16)
        let label = HStack(spacing: 10) {
            Text("Finish training").textStyle(Typo.titleMedium).lineLimit(1).frame(maxWidth: .infinity, alignment: .leading)
            if busy { ProgressView().tint(ink) } else { Icon(.flag, size: 26) }
        }
        Group {
            if emphasized {
                ColouredButton(action: onClick, fill: palette.primary, content: palette.onPrimary, padding: padding, minHeight: 60) { label }
            } else {
                GreyButton(action: onClick, edge: (1, palette.footButtonEdge), padding: padding, minHeight: 60) { label }
            }
        }
        .disabled(!enabled || busy)
    }
}

private struct MachineLine: View {
    let name: String
    let percent: Int?
    let batteryReadable: Bool
    let sport: Sport
    @Environment(\.palette) private var palette

    var body: some View {
        HStack(spacing: 8) {
            Icon(.bluetoothConnected, size: 18).foregroundStyle(palette.success)
            Text(name).textStyle(Typo.titleSmall).foregroundStyle(palette.onSurfaceVariant).lineLimit(1)
            Text("·").textStyle(Typo.titleSmall).foregroundStyle(palette.onSurfaceVariant)
            if percent == nil && batteryReadable {
                ProgressView().controlSize(.small).tint(palette.sportStatus(sport))
                    .frame(width: 14, height: 14)
                    .accessibilityLabel("Reading battery")
            } else {
                BatteryGauge(percent: percent, sport: sport).frame(width: 11, height: 18)
            }
            if let percent { Text("\(percent)%").textStyle(NumberStyle.batterySmall) }
        }
        .accessibilityElement(children: .combine)
    }
}

private struct OfflineLine: View {
    @Environment(\.palette) private var palette

    var body: some View {
        HStack(spacing: 8) {
            Icon(.bluetoothDisabled, size: 18).foregroundStyle(palette.onSurfaceVariant)
            Text("Offline · No Y1 connected").textStyle(Typo.titleSmall).foregroundStyle(palette.onSurfaceVariant).lineLimit(1)
        }
        .accessibilityElement(children: .combine)
    }
}

/// The steps or dynamic shots of the drill, with the one playing marked.
private struct PlacementControls: View {
    let drill: Drill?
    let visits: [SessionVisit]
    let nodes: [SessionNode]?
    let selected: Int?
    @Environment(\.palette) private var palette

    var body: some View {
        let count = nodes?.count ?? visits.count
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 2) {
                ForEach(0..<count, id: \.self) { i in
                    let node = nodes?[i]
                    let steps = drill?.steps ?? []
                    let label = node?.label ?? String(steps.indices.contains(i) ? steps[i].target : i + 1)
                    let chosen = selected == i
                    Text(label).textStyle(NumberStyle.small).lineLimit(1)
                        .foregroundStyle(chosen ? palette.onPrimary : palette.onSurface)
                        .padding(.horizontal, label.count > 2 ? 6 : 0)
                        .frame(minWidth: 40, minHeight: 40)
                        .background(Capsule().fill(chosen ? palette.primary : palette.surface))
                        .overlay(Capsule().strokeBorder(chosen ? palette.primary : palette.outlineVariant, lineWidth: 1))
                        .padding(4)
                        .accessibilityElement(children: .ignore)
                        .accessibilityLabel(node?.description ?? "Step \(i + 1), target \(label)")
                        .accessibilityAddTraits(chosen ? [.isSelected] : [])
                }
            }
            .padding(.vertical, 6)
        }
        .padding(.horizontal, 4)
    }
}
