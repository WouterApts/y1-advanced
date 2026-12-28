import Foundation
import Observation

enum PendingLeave: String, Codable, Sendable { case Back, Next, Previous, Finish }

extension TrainingPlan {
    @MainActor
    func sessionModel(_ preset: Preset?, machineTime: (() -> Int)?, recovered: SessionProgress? = nil) -> TrainingSessionModel {
        let original: [SessionVisit]
        if let drill, let shot = drill.shot {
            original = [SessionVisit(shot.feed.clamped(to: ProgramLevels.feed))]
        } else if let drill {
            original = drill.steps.enumerated().map { index, step in
                SessionVisit(step.feed.clamped(to: ProgramLevels.feed), step.count.clamped(to: ProgramLevels.count),
                             extraSeconds: extraSeconds.at(index) ?? 0)
            }
        } else {
            let visits = preset?.visits ?? []
            original = visits.isEmpty ? [SessionVisit(BasicShot().feed)] : visits
        }
        let dynamicNodes = !nodes.isEmpty && visitNodes.count == original.count ? nodes : nil
        let startId = graph?.start?.members.first?.id
        let first = dynamicNodes.map { ($0.firstIndex { $0.id == startId } ?? -1).atLeast(0) } ?? 0
        return TrainingSessionModel(fingerprint: sessionFingerprint(drill, preset, original, dynamicNodes, visitNodes),
                                    original: original, nodes: dynamicNodes, initialSelected: first, visitNodes: visitNodes,
                                    machineTime: machineTime, recovered: recovered)
    }
}

/// Session state for one drill being played: the clock, the visit playing, the feeds and the ball limit.
/// Android keeps this in a ViewModel with a SavedStateHandle; here it lives as long as the session screen.
@MainActor
@Observable
final class TrainingSessionModel {
    private(set) var state: SessionState
    private(set) var pendingLeave: PendingLeave? = nil
    private(set) var playWhenLoaded = false
    let nodes: [SessionNode]?
    let visitNodes: [Int]
    private let original: [SessionVisit]
    private let machineTime: (() -> Int)?
    @ObservationIgnored private var cachedFeeds: [Int]? = nil
    @ObservationIgnored private var cachedCounts: [Int]? = nil
    @ObservationIgnored private var cachedVisits: [SessionVisit]

    init(fingerprint: String, original: [SessionVisit], nodes: [SessionNode]?, initialSelected: Int, visitNodes: [Int],
         machineTime: (() -> Int)?, restoring saved: SessionState? = nil, recovered: SessionProgress? = nil) {
        self.original = original
        self.nodes = nodes
        self.visitNodes = visitNodes
        self.machineTime = machineTime
        self.cachedVisits = original
        let baseline = machineTime?()
        state = saved.map { restoreSessionState($0, fingerprint, original, nodes, initialSelected, baseline) }
            ?? defaultSessionState(fingerprint, original, nodes, initialSelected, baseline)
        // A replacement upload starts its own counter. Carry the credited balls without reporting them twice.
        if saved == nil, machineTime != nil, let recovered {
            state.carried = recovered.balls
            state.toldBalls = recovered.balls
            state.toldMs = recovered.ms
            state.clock.runMs = recovered.ms
            state.pausedAtLimit = recovered.pausedAtLimit
            state.played = recovered.balls > 0
        }
    }

    /// The state to keep if the app is closed mid-session, with the clock settled and paused.
    func stateForSaving(now: Int? = nil) -> SessionState {
        prepareSessionStateForSave(state, original, now ?? machineTime?() ?? monotonicMillis())
    }

    func requestLeave(_ action: PendingLeave, control: ControlState, connected: Bool, feed: FeedState) -> Bool {
        playWhenLoaded = false
        let waitForIdle = connected && (control.mustStop(feed) || control.leaving)
        pendingLeave = waitForIdle ? action : nil
        return waitForIdle
    }

    func leaveAfterReport(active: Bool, control: ControlState, connected: Bool, feed: FeedState) -> PendingLeave? {
        let action = pendingLeave
        if !active || !connected || !control.leaving {
            if action != nil { pendingLeave = nil }
            return nil
        }
        if feed != .Idle || control.mustStop(feed) { return nil }
        pendingLeave = nil
        return action ?? .Back
    }

    // A Play tap can wait for Apply. Link loss, an alert or leaving cancels it.
    func playAfterReport(active: Bool, program: Y1Program?, link: LinkState?, control: ControlState, ready: Bool) -> Bool {
        if !playWhenLoaded { return false }
        let allowed = active && program != nil && link?.connected != nil && link?.noBall == false &&
            !control.leaving && pendingLeave == nil
        if allowed && control.pending != nil { return false }
        let loaded = allowed && control.configured && control.program == program
        if loaded && !ready { return false }
        playWhenLoaded = false
        return loaded
    }

    func markPlayed() { if !state.played { state.played = true } }
    func countReported(_ count: Int?) {
        if let count, state.lastCount != count { state.lastCount = count }
    }
    func reloaded(_ count: Int) {
        state.carried += count
        state.lastCount = nil
        playWhenLoaded = true
    }

    // Preview and live playback have separate clocks, but share the edited sequence.
    func syncSequence(_ steps: [Step], now: Int) {
        if steps.isEmpty || steps.count != original.count || nodes != nil { return }
        let before = visits(state)
        let after = steps.map { SessionVisit($0.feed.clamped(to: ProgramLevels.feed), $0.count.clamped(to: ProgramLevels.count)) }
        if before == after { return }
        let settled = state.clock.at(now, before)
        let i = settled.visit
        let clock = settled.ballsAtVisit >= after[i].count
            ? settled.with { $0.visit = (i + 1) % after.count; $0.ballsAtVisit = 0; $0.partialMs = 0 }
            : settled.changePace(before[i], after[i])
        state.feeds = after.map(\.feed)
        state.counts = after.map(\.count)
        state.clock = clock
    }

    func visits(_ state: SessionState) -> [SessionVisit] {
        if state.feeds != cachedFeeds || state.counts != cachedCounts {
            cachedVisits = state.visitsOf(original)
            cachedFeeds = state.feeds
            cachedCounts = state.counts
        }
        return cachedVisits
    }

    func changeFeed(_ slot: Int, _ feed: Int, now: Int) {
        let (feeds, clock) = changeSessionFeed(visits(state), state.feeds, state.clock, now, slot, feed,
                                               nodes != nil ? visitNodes : [])
        var nodeFeeds = state.nodeFeeds
        if nodes != nil && nodeFeeds.indices.contains(slot) { nodeFeeds[slot] = feed }
        state.feeds = feeds
        state.nodeFeeds = nodeFeeds
        state.clock = clock
    }

    func togglePreview(now: Int) {
        let clock = state.clock
        state.clock = clock.sinceMs == nil ? clock.with { $0.sinceMs = now }
            : clock.at(now, visits(state)).with { $0.sinceMs = nil }
    }

    func pauseClock(now: Int) {
        playWhenLoaded = false
        if state.clock.sinceMs != nil { state.clock = state.clock.at(now, visits(state)).with { $0.sinceMs = nil } }
    }

    func resumeMachineClock() {
        if let machineTime, state.clock.sinceMs == nil { state.clock.sinceMs = machineTime() }
    }

    /// Waits until the next ball is due while `running`, then moves the clock on.
    func advanceClock(running: Bool, time: () -> Int) async {
        let clock = state.clock
        guard let since = clock.sinceMs, !original.isEmpty else { return }
        let visits = visits(state)
        let now = time()
        if now < since {
            state.clock = clock.with { $0.sinceMs = now }
            return
        }
        if running {
            let wait = (since + clock.remainingMs(visits) - now).atLeast(0)
            try? await Task.sleep(nanoseconds: UInt64(wait) * 1_000_000)
            if Task.isCancelled { return }
        }
        if state.clock == clock { state.clock = clock.at(time(), visits) }
    }

    func rearmLimit() { if state.pausedAtLimit { state.pausedAtLimit = false } }

    func reachLimit(now: Int, preview: Bool) -> Bool {
        if state.pausedAtLimit { return false }
        let clock = preview ? state.clock.at(now, visits(state)).with { $0.sinceMs = nil } : state.clock
        state.pausedAtLimit = true
        state.clock = clock
        return true
    }

    func reportProgress(_ count: Int?, now: Int, tell: (Int, Int) -> Void) {
        let balls = state.machineCount(count) ?? 0
        let ms = state.clock.elapsedAt(now)
        let newBalls = (balls - state.toldBalls).atLeast(0)
        let newMs = (ms - state.toldMs).atLeast(0)
        if balls != state.toldBalls || ms != state.toldMs {
            state.toldBalls = balls
            state.toldMs = ms
        }
        if newBalls > 0 || newMs > 0 { tell(newBalls, newMs) }
    }
}

/// Saved under a fingerprint of the drill's visits and nodes, so a restore that does not match resets instead of
/// using stale indices.
struct SessionState: Codable, Hashable, Sendable, Copyable {
    var fingerprint: String
    var feeds: [Int]
    var nodeFeeds: [Int]
    var selected: Int
    var clock: SessionClock
    var carried: Int = 0
    var lastCount: Int? = nil
    var toldBalls: Int = 0
    var toldMs: Int = 0
    var pausedAtLimit: Bool = false
    var played: Bool = false
    var counts: [Int] = []

    func visitsOf(_ original: [SessionVisit]) -> [SessionVisit] {
        original.enumerated().map { i, visit in
            SessionVisit(feeds.at(i) ?? visit.feed, counts.at(i) ?? visit.count, extraSeconds: visit.extraSeconds)
        }
    }

    func machineCount(_ count: Int?) -> Int? {
        if let reported = count ?? lastCount { return carried + reported }
        return carried > 0 ? carried : nil
    }
}

func sessionFingerprint(_ drill: Drill?, _ preset: Preset?, _ original: [SessionVisit], _ dynamicNodes: [SessionNode]?,
                        _ visitNodes: [Int]) -> String {
    var out = (drill?.id ?? "") + "|" + (preset?.id ?? "") + "|"
    out += original.map { "\($0.feed)x\($0.count)" + ($0.extraSeconds > 0 ? "+\($0.extraSeconds)" : "") }.joined(separator: ",")
    out += "|"
    out += (dynamicNodes ?? []).map { "\($0.id):\($0.feed)" }.joined(separator: ",")
    out += "|"
    out += visitNodes.map(String.init).joined(separator: ",")
    return out
}

func defaultSessionState(_ fingerprint: String, _ original: [SessionVisit], _ dynamicNodes: [SessionNode]?,
                         _ initialSelected: Int, _ machineBaselineMs: Int?) -> SessionState {
    let slotCount = dynamicNodes?.count ?? original.count
    return SessionState(fingerprint: fingerprint, feeds: original.map(\.feed), nodeFeeds: (dynamicNodes ?? []).map(\.feed),
                        selected: initialSelected.clamped(0, (slotCount - 1).atLeast(0)),
                        clock: SessionClock(sinceMs: machineBaselineMs))
}

func prepareSessionStateForSave(_ state: SessionState, _ original: [SessionVisit], _ now: Int) -> SessionState {
    let visits = state.visitsOf(original)
    // Settle the elapsed time and pause before saving, so time away is never counted on restore.
    let settled = state.clock.at(now, visits).with { $0.sinceMs = nil }
    return state.with { $0.clock = settled }
}

func restoreSessionState(_ saved: SessionState, _ expectedFingerprint: String, _ original: [SessionVisit],
                         _ dynamicNodes: [SessionNode]?, _ initialSelected: Int, _ machineBaselineMs: Int?) -> SessionState {
    let nodeCount = dynamicNodes?.count ?? 0
    if saved.fingerprint != expectedFingerprint || saved.feeds.count != original.count || saved.nodeFeeds.count != nodeCount {
        return defaultSessionState(expectedFingerprint, original, dynamicNodes, initialSelected, machineBaselineMs)
    }
    let visits = saved.visitsOf(original)
    let slotCount = dynamicNodes?.count ?? visits.count
    // Restored preview sessions come back paused. Y1 mode takes its clock from the live feed report again.
    let restoredClock = saved.clock.normalized(visits).with { $0.sinceMs = machineBaselineMs }
    return saved.with {
        $0.selected = saved.selected.clamped(0, (slotCount - 1).atLeast(0))
        $0.clock = restoredClock
    }
}

/// Settles `clock` first, so the current ball's remaining wait scales if its pace changed.
func changeSessionFeed(_ visits: [SessionVisit], _ feeds: [Int], _ clock: SessionClock, _ now: Int, _ selected: Int,
                       _ feed: Int, _ visitNodes: [Int] = []) -> ([Int], SessionClock) {
    let baseFeeds = feeds.count == visits.count ? feeds : visits.map(\.feed)
    if visits.isEmpty { return (baseFeeds, clock) }
    let settled = clock.at(now, visits)
    let affected: (Int) -> Bool = visitNodes.count == visits.count && !visitNodes.isEmpty
        ? { visitNodes[$0] == selected } : { $0 == selected }
    var nextClock = settled
    if visits.indices.contains(settled.visit) && affected(settled.visit) {
        let current = visits[settled.visit]
        nextClock = settled.changePace(current, current.with { $0.feed = feed })
    }
    var nextFeeds = baseFeeds
    for i in nextFeeds.indices where affected(i) { nextFeeds[i] = feed }
    return (nextFeeds, nextClock)
}
