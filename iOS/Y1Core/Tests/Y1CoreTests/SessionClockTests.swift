import XCTest
@testable import Y1Core

final class SessionClockTests: XCTestCase {
    private func hexBytes(_ hex: String) -> [UInt8] {
        stride(from: 0, to: hex.count, by: 2).map {
            let start = hex.index(hex.startIndex, offsetBy: $0)
            return UInt8(hex[start..<hex.index(start, offsetBy: 2)], radix: 16)!
        }
    }

    func testVisitsRepeatInOrderAtEachVisitsFeedPace() {
        let visits = [SessionVisit(9, 2), SessionVisit(1)]
        let clock = SessionClock(sinceMs: 100)
        XCTAssertEqual(0, clock.at(3099, visits).total)
        let first = clock.at(3100, visits)
        XCTAssertEqual(1, first.ballsAtVisit)
        XCTAssertEqual(2500, first.remainingMs(visits))
        let second = first.at(5600, visits)
        XCTAssertEqual(1, second.visit)
        XCTAssertEqual(11_000, second.remainingMs(visits))
        let nextCycle = second.at(16600, visits)
        XCTAssertEqual(3, nextCycle.total)
        XCTAssertEqual(0, nextCycle.visit)
        XCTAssertEqual(3000, nextCycle.remainingMs(visits))
        XCTAssertEqual(nextCycle, clock.at(16600, visits))
    }

    func testPreviewWaitsMatchTheGapsRecordedOnCourt() {
        // Median seconds between ball reports on 16 December 2026: Feed, new shot, second ball of the same shot.
        let recorded: [(Int, Double, Double?)] = [(1, 10.98, 10.46), (3, 8.97, nil), (4, 7.98, nil), (5, 6.96, 6.48),
                                                  (7, 4.98, nil), (8, 3.98, nil), (9, 3.04, 2.49)]
        for (feed, shot, again) in recorded {
            XCTAssertEqual(shot, Double(SessionVisit(feed).waitMs(0)) / 1000, accuracy: 0.05, "Feed \(feed)")
            if let again { XCTAssertEqual(again, Double(SessionVisit(feed).waitMs(1)) / 1000, accuracy: 0.05, "Feed \(feed) repeat") }
        }
        for feed in ProgramLevels.feed { XCTAssertEqual(ProgramLevels.seconds(feed) * 1000, SessionVisit(feed).waitMs(0)) }
    }

    func testAVisitLastsAsLongAsItsBalls() {
        for feed in ProgramLevels.feed {
            for count in 1...19 {
                for extra in 0...3 {
                    let visit = SessionVisit(feed, count, extraSeconds: extra)
                    XCTAssertEqual((0..<count).reduce(0) { $0 + visit.waitMs($1) }, visit.durationMs)
                    XCTAssertEqual(count, SessionClock(sinceMs: 0).at(visit.durationMs, [visit]).total)
                    XCTAssertEqual(count - 1, SessionClock(sinceMs: 0).at(visit.durationMs - 1, [visit]).total)
                }
            }
        }
    }

    func testExtraSecondsLengthenTheWaitUpToFeedOnes() {
        XCTAssertEqual(SessionVisit(9).waitMs(0) + 2_000, SessionVisit(9, extraSeconds: 2).waitMs(0))
        XCTAssertEqual(SessionVisit(9).waitMs(1) + 2_000, SessionVisit(9, extraSeconds: 2).waitMs(1))
        // The Y1's pause stops at Feed 1's, so the preview does too.
        XCTAssertEqual(SessionVisit(1).waitMs(0), SessionVisit(2, extraSeconds: 5).waitMs(0))
    }

    func testPauseAndFeedChangeKeepTheCountAndFractionOfTheNextBall() {
        let slow = SessionVisit(1)
        let fast = SessionVisit(9)
        let paused = SessionClock(sinceMs: 0).at(27_500, [slow]).with { $0.sinceMs = nil }
        XCTAssertEqual(2, paused.total)
        XCTAssertEqual(paused, paused.at(85_000, [slow]))
        let resumed = paused.changePace(slow, fast).with { $0.sinceMs = 90_000 }
        XCTAssertEqual(1500, resumed.remainingMs([fast]))
        XCTAssertEqual(2, resumed.at(91_499, [fast]).total)
        XCTAssertEqual(3, resumed.at(91_500, [fast]).total)
    }

    func testDelayedUpdateMatchesIndividualBallUpdatesWithRepeatPlacements() {
        let visits = [SessionVisit(2), SessionVisit(6, 3), SessionVisit(8)]
        let start = SessionClock(sinceMs: 0)
        let finish = 1_000_000
        var clock = start
        for now in stride(from: 300, through: finish, by: 300) { clock = clock.at(now, visits) }
        XCTAssertEqual(clock.at(finish, visits), start.at(finish, visits))
    }

    func testMachineClockAccumulatesOnlyConfirmedActiveTimeAcrossReports() {
        let active = FeedReport.decode([0x18, 0x01, 0x28, 0x02])
        let idle = FeedReport.decode([0x18, 0x03])
        let unknown = FeedReport.decode([0x18, 0x01, 0x28])
        XCTAssertEqual(.Unknown, unknown)
        let playing = FeedReport().update(active, 2000).update(active, 2500)
        let stopped = playing.update(idle, 6000)
        XCTAssertEqual(4000, stopped.elapsedAt(20000))
        let interrupted = stopped.update(active, 25000).update(unknown, 26000)
        XCTAssertEqual(5000, interrupted.elapsedAt(60000))
    }

    func testProgramProgressKeepsTheClockRunningUntilTheMachineReportsPause() {
        XCTAssertEqual(.Active, FeedReport.decode([0x18, 1, 0x28, 3]))
        XCTAssertEqual(.Active, FeedReport.decode([0x18, 1, 0x28, 3, 0x30, 1, 0x38, 1]))
        XCTAssertEqual(.Active, FeedReport.decode([0x18, 1, 0x20, 1, 0x28, 3, 0x30, 2, 0x38, 1]))
        XCTAssertEqual(.Paused, FeedReport.decode([0x18, 2, 0x20, 1, 0x28, 3, 0x30, 2, 0x38, 1]))
        XCTAssertEqual(.Paused, FeedReport.decode([0x18, 2, 0x28, 3, 0x30, 4]))
        XCTAssertEqual(.Unknown, FeedReport.decode([0x18, 1, 0x28, 3, 0x30, 2, 0x38]))
        XCTAssertEqual(.Unknown, FeedReport.decode([0x18, 1, 0x28, 0x80]))
    }

    func testReportsFollowProtobufRulesInsteadOfOneRecordedLayout() {
        func parse(_ hex: String) -> FeedReport { FeedReport().update(bytes(hex), 0) }
        let third = FeedReport(state: .Active, visitIndex: 1, visitCount: 3, programCount: 2, countAtVisit: 1)
        XCTAssertEqual(third, parse("18012001280330023801"))
        for same in [
            "38013002280320011801", // Another order.
            "180120012803300238014005", // Then field 8, a number.
            "0a03616263" + "18012001280330023801", // Field 1, text, first.
            "18012001" + "4901020304050607080d01020304" + "280330023801", // Fixed 64 and 32 bit fields between them.
            "18012001280330023801" + "f8ffffff0f" + "ffffffffffffffffff01", // The highest field number and value.
        ] { XCTAssertEqual(third, parse(same), same) }
        // Zeros are left out, so a state can come alone, and Idle can still carry the last progress.
        XCTAssertEqual(FeedReport(state: .Active, visitIndex: 0), parse("1801"))
        XCTAssertEqual(FeedReport(state: .Paused, visitIndex: 0), parse("1802"))
        XCTAssertEqual(FeedReport(state: .Paused, visitIndex: 0, visitCount: 3, countAtVisit: 1), parse("180228033801"))
        XCTAssertEqual(FeedReport(state: .Idle), parse("18032001280330023801"))
        XCTAssertNil(parse("1801").visitFor(3))
        for bad in [
            "", "28033002", // No state.
            "1800", "1804", "188102", // A state we do not know.
            "18", "180120", "18012803300238", // Cut off.
            "1801280330024a05ff", "180128034901", // Cut off inside an unknown field.
            "18012a0101", "1d01000000", // A known field of another type.
            "18012880808080" + "10", // More than 32 bits.
            "18818080808080808080" + "02", "1801408080808080808080" + "8002", // More than 64 bits.
            "18010001", "18014b4c", "1801" + String(repeating: "ff", count: 11), // Field 0, a group, an endless number.
        ] { XCTAssertEqual(FeedReport(), parse(bad), bad) }
    }

    func testElapsedTimeCountsOnlyWhilePlaying() {
        let visits = [SessionVisit(9)]
        let paused = SessionClock(sinceMs: 0).at(4_000, visits).with { $0.sinceMs = nil }
        XCTAssertEqual(4_000, paused.elapsedAt(60_000))
        let resumed = paused.with { $0.sinceMs = 60_000 }
        XCTAssertEqual(6_500, resumed.elapsedAt(62_500))
        XCTAssertEqual(6_500, resumed.at(62_500, visits).elapsedAt(62_500))
        XCTAssertEqual("1:05", elapsedText(65_999))
        XCTAssertEqual("1:00:01", elapsedText(3_601_000))
    }

    func testTwoTargetLoopUsesTheReportedVisitAcrossPauseAndResume() {
        var report = FeedReport()
        func update(_ hex: String, _ at: Int) -> Int? {
            report = report.update(hexBytes(hex), at)
            return report.visitFor(2)
        }
        XCTAssertNil(update("1801200228023002", 0))
        XCTAssertEqual(0, update("1801280230013801", 8500))
        XCTAssertEqual(1, update("1802200128023001", 12000))
        XCTAssertEqual(1, update("1801200128023001", 17000))
        XCTAssertEqual(1, update("18012001280230023801", 21500))
        XCTAssertEqual(0, update("1801280230033801", 30500))
        XCTAssertEqual(0, update("1802280230033801", 31000))
        XCTAssertNil(report.visitFor(3))
        XCTAssertEqual(26000, report.elapsedAt(32000))
        XCTAssertNil(update("1803", 33000))
    }

    func testRepeatedTargetKeepsItsOwnVisitIndex() {
        let third = FeedReport().update([0x18, 1, 0x20, 2, 0x28, 3, 0x30, 4, 0x38, 2], 1000)
        XCTAssertEqual(2, third.visitFor(3))
        let first = third.update([0x18, 1, 0x28, 3], 2000)
        XCTAssertEqual(0, first.visitFor(3))
        XCTAssertEqual(1000, first.elapsedAt(2000))
    }

    func testNoBallAlertFollowsTheRecordedValues() {
        XCTAssertEqual(true, noBallAlert([0x18, 0x01]))
        XCTAssertEqual(false, noBallAlert([]))
        XCTAssertNil(noBallAlert([0x18, 0x03]))
    }

    func testDynamicFeedChangeUpdatesEveryReplicaOfSelectedNodeAndScalesActiveReplica() {
        let visits = [SessionVisit(1), SessionVisit(5), SessionVisit(1), SessionVisit(3), SessionVisit(1)]
        let visitNodes = [0, 1, 0, 2, 0]
        let feeds = [1, 5, 1, 3, 1]
        let clock = SessionClock(sinceMs: 0)
        let (updatedFeeds, updatedClock) = changeSessionFeed(visits, feeds, clock, 5_500, 0, 9, visitNodes)
        XCTAssertEqual([9, 5, 9, 3, 9], updatedFeeds)
        func applied(_ f: [Int]) -> [SessionVisit] { visits.enumerated().map { i, v in v.with { $0.feed = f[i] } } }
        XCTAssertEqual(1500, updatedClock.remainingMs(applied(updatedFeeds)))
        let nextVisits = applied(updatedFeeds)
        let (otherFeeds, otherClock) = changeSessionFeed(nextVisits, updatedFeeds, updatedClock, 5_500, 1, 8, visitNodes)
        XCTAssertEqual([9, 8, 9, 3, 9], otherFeeds)
        XCTAssertEqual(1500, otherClock.remainingMs(applied(otherFeeds)))
    }

    func testSequenceFeedChangeUpdatesOnlyTheSelectedVisit() {
        let visits = [SessionVisit(4), SessionVisit(4), SessionVisit(4)]
        let (updated, _) = changeSessionFeed(visits, [4, 4, 4], SessionClock(sinceMs: 0), 0, 1, 7)
        XCTAssertEqual([4, 7, 4], updated)
    }

    func testClockGuardsOutOfBoundsVisitAndEmptyVisits() {
        let single = [SessionVisit(9, 1)]
        let stale = SessionClock(total: 3, visit: 4, ballsAtVisit: 2, partialMs: 500, sinceMs: 1000, runMs: 5000)
        XCTAssertEqual(3000, stale.remainingMs(single))
        let settled = stale.at(2000, single)
        XCTAssertEqual(0, settled.visit)
        XCTAssertEqual(0, settled.ballsAtVisit)
        XCTAssertEqual(1000, settled.partialMs)
        XCTAssertEqual(3, settled.total)
        XCTAssertEqual(4, stale.at(4000, single).total)
        XCTAssertEqual(0, stale.remainingMs([]))
        XCTAssertEqual(0, stale.at(2000, []).visit)
    }

    func testPausedClockNormalizesStaleVisitAndOversizedPartialTime() {
        let single = [SessionVisit(9, 2)]
        let staleVisit = SessionClock(total: 4, visit: 3, ballsAtVisit: 1, partialMs: 900, sinceMs: nil, runMs: 6000)
        let normalizedVisit = staleVisit.at(20_000, single)
        XCTAssertEqual(0, normalizedVisit.visit)
        XCTAssertEqual(0, normalizedVisit.ballsAtVisit)
        XCTAssertEqual(0, normalizedVisit.partialMs)
        XCTAssertNil(normalizedVisit.sinceMs)
        XCTAssertEqual(4, normalizedVisit.total)

        let staleBalls = SessionClock(total: 4, visit: 0, ballsAtVisit: 5, partialMs: 400, sinceMs: nil, runMs: 6000)
        let normalizedBalls = staleBalls.at(20_000, single)
        XCTAssertEqual(0, normalizedBalls.ballsAtVisit)
        XCTAssertEqual(0, normalizedBalls.partialMs)

        let oversized = SessionClock(total: 1, visit: 0, ballsAtVisit: 0, partialMs: 99_000, sinceMs: nil)
        XCTAssertEqual(3000, oversized.remainingMs(single))
        XCTAssertEqual(0, oversized.normalized(single).partialMs)

        let (feeds, afterFeed) = changeSessionFeed(single, [9], staleVisit, 20_000, 0, 1)
        XCTAssertEqual([1], feeds)
        XCTAssertEqual(0, afterFeed.visit)
        XCTAssertEqual(0, afterFeed.ballsAtVisit)
        XCTAssertEqual(0, afterFeed.partialMs)
    }

    func testChangePaceScalesAndClampsPartialTime() {
        let slow = SessionVisit(1)
        let fast = SessionVisit(9)
        XCTAssertEqual(1_500, SessionClock(partialMs: 5_500).changePace(slow, fast).partialMs)
        XCTAssertEqual(3_000, SessionClock(partialMs: 99_000).changePace(slow, fast).partialMs)
        XCTAssertEqual(0, SessionClock(partialMs: -200).changePace(slow, fast).partialMs)
        // Halfway to a second ball of the same shot, which has the shorter wait.
        XCTAssertEqual(1_250, SessionClock(ballsAtVisit: 1, partialMs: 5_250).changePace(slow, fast).partialMs)
    }

    func testSessionStateFingerprintResetsMismatchAndPausesOnRestore() {
        let drillA = Drill("Drill A", id: "drill-a", steps: [Step(1, feed: 5), Step(3, feed: 7)])
        let drillB = Drill("Drill B", id: "drill-b", steps: [Step(2, feed: 5), Step(4, feed: 7)])
        let visitsA = [SessionVisit(5), SessionVisit(7)]
        let visitsB = [SessionVisit(5), SessionVisit(7)]
        let fpA = sessionFingerprint(drillA, nil, visitsA, nil, [])
        let fpB = sessionFingerprint(drillB, nil, visitsB, nil, [])
        XCTAssertNotEqual(fpA, fpB)

        let running = SessionState(fingerprint: fpA, feeds: [9, 7], nodeFeeds: [], selected: 1,
                                   clock: SessionClock(total: 1, visit: 0, ballsAtVisit: 0, partialMs: 0, sinceMs: 1_000, runMs: 2_000),
                                   played: true)
        let saved = prepareSessionStateForSave(running, visitsA, 4_000)
        XCTAssertNil(saved.clock.sinceMs)
        XCTAssertEqual(5_000, saved.clock.runMs)
        XCTAssertEqual(2, saved.clock.total)

        let restoredPreview = restoreSessionState(running, fpA, visitsA, nil, 0, nil)
        XCTAssertNil(restoredPreview.clock.sinceMs)
        XCTAssertEqual([9, 7], restoredPreview.feeds)
        XCTAssertEqual(1, restoredPreview.selected)
        XCTAssertTrue(restoredPreview.played)

        let restoredY1 = restoreSessionState(saved, fpA, visitsA, nil, 0, 12_000)
        XCTAssertEqual(12_000, restoredY1.clock.sinceMs)
        XCTAssertEqual(5_000, restoredY1.clock.runMs)

        let mismatched = restoreSessionState(saved, fpB, visitsB, nil, 0, nil)
        XCTAssertEqual(fpB, mismatched.fingerprint)
        XCTAssertEqual([5, 7], mismatched.feeds)
        XCTAssertEqual(0, mismatched.clock.total)
        XCTAssertEqual(0, mismatched.clock.runMs)
        XCTAssertFalse(mismatched.played)
    }

    func testFeedChangeRealignsMismatchedFeedArrayAndHandlesEmptyVisits() {
        let visits = [SessionVisit(3), SessionVisit(5), SessionVisit(7)]
        XCTAssertEqual([3, 5, 9], changeSessionFeed(visits, [3], SessionClock(sinceMs: 0), 0, 2, 9).0)
        XCTAssertEqual([2, 5, 7], changeSessionFeed(visits, [3, 5, 7, 8, 9], SessionClock(sinceMs: 0), 0, 0, 2).0)
        XCTAssertEqual([], changeSessionFeed([], [3], SessionClock(sinceMs: 0), 0, 0, 6).0)
    }
}

final class TrainingSessionModelTests: XCTestCase {
    private func setup() -> (TrainingPlan, Y1Program, ControlState, LinkState) {
        let plan = prepareTraining(Drill("3 → 4 → 3", steps: [Step(3, id: "a"), Step(4, id: "b"), Step(3, id: "c", count: 3)]),
                                   nil, seed: 42)
        let program = try! plan.program.get()
        return (plan, program, ControlState(available: true, program: program), LinkState(connected: "Test Y1"))
    }

    func testChangingPaceAndReducingCountKeepsProgressAndAdvancesCompletedShots() {
        MainActor.assumeIsolated {
            let steps = [Step(3, count: 3, feed: 1), Step(3, feed: 9)]
            let model = prepareTraining(Drill("Test", steps: steps), nil, seed: 0).sessionModel(nil, machineTime: nil)
            model.togglePreview(now: 0)
            model.pauseClock(now: 16_250)
            model.syncSequence([steps[0].with { $0.feed = 9 }, steps[1]], now: 18_000)
            XCTAssertEqual(1_250, model.state.clock.partialMs)
            model.syncSequence([steps[0].with { $0.count = 1 }, steps[1]], now: 20_000)
            let state = model.state
            XCTAssertEqual(1, state.clock.visit)
            XCTAssertEqual(0, state.clock.ballsAtVisit)
            XCTAssertEqual(1, state.clock.total)
            XCTAssertEqual(16_250, state.clock.runMs)
            XCTAssertEqual([1, 1], model.visits(state).map(\.count))
            XCTAssertNil(state.clock.sinceMs)
        }
    }

    func testNextWaitsForIdleAndLinkLossCancelsIt() {
        let (plan, _, loaded, _) = setup()
        MainActor.assumeIsolated {
            let model = plan.sessionModel(nil, machineTime: { 0 })
            XCTAssertTrue(model.requestLeave(.Next, control: loaded, connected: true, feed: .Idle))
            XCTAssertNil(model.leaveAfterReport(active: true, control: loaded.with { $0.leaving = true }, connected: true, feed: .Idle))
            XCTAssertEqual(.Next, model.leaveAfterReport(active: true, control: ControlState(leaving: true), connected: true, feed: .Idle))
            XCTAssertNil(model.pendingLeave)

            XCTAssertTrue(model.requestLeave(.Finish, control: loaded, connected: true, feed: .Idle))
            XCTAssertNil(model.leaveAfterReport(active: true, control: ControlState(), connected: false, feed: .Unknown))
            XCTAssertNil(model.pendingLeave)
            XCTAssertFalse(model.requestLeave(.Back, control: loaded, connected: false, feed: .Unknown))
        }
    }

    func testAllLeaveActionsWaitForIdleEvenAfterLosingTheDrill() {
        let (plan, _, _, _) = setup()
        MainActor.assumeIsolated {
            for action in [PendingLeave.Back, .Previous, .Next, .Finish] {
                for feed in [FeedState.Active, .Paused] {
                    let model = plan.sessionModel(nil, machineTime: { 0 })
                    let lost = ControlState(available: true)
                    let leaving = lost.with { $0.leaving = true }
                    XCTAssertTrue(model.requestLeave(action, control: lost, connected: true, feed: feed))
                    XCTAssertNil(model.leaveAfterReport(active: true, control: leaving, connected: true, feed: feed))
                    XCTAssertNil(model.leaveAfterReport(active: true, control: leaving, connected: true, feed: .Unknown))
                    XCTAssertNil(model.leaveAfterReport(active: true, control: leaving.with { $0.pending = .Exit },
                                                        connected: true, feed: .Idle))
                    XCTAssertEqual(action, model.leaveAfterReport(active: true, control: leaving, connected: true, feed: .Idle))
                    XCTAssertTrue(model.requestLeave(action, control: lost, connected: true, feed: feed))
                    XCTAssertNil(model.leaveAfterReport(active: true, control: leaving.stopUnconfirmed(), connected: true, feed: feed))
                    XCTAssertNil(model.pendingLeave)
                }
            }
        }
    }

    func testAReloadPlaysOnlyOnceAndNeverAfterALinkDrop() {
        let (plan, program, loaded, connected) = setup()
        MainActor.assumeIsolated {
            let model = plan.sessionModel(nil, machineTime: { 0 })
            let applying = loaded.with { $0.pending = .Apply }
            model.reloaded(5)
            XCTAssertFalse(model.playAfterReport(active: true, program: program, link: connected, control: applying, ready: true))
            XCTAssertFalse(model.playAfterReport(active: true, program: program, link: connected, control: loaded, ready: false))
            XCTAssertTrue(model.playAfterReport(active: true, program: program, link: connected, control: loaded, ready: true))
            XCTAssertFalse(model.playAfterReport(active: true, program: program, link: connected, control: loaded, ready: true))
            model.reloaded(1)
            XCTAssertFalse(model.playAfterReport(active: true, program: program, link: LinkState(), control: ControlState(), ready: true))
            XCTAssertFalse(model.playAfterReport(active: true, program: program, link: connected, control: loaded, ready: true))
        }
    }

    func testReloadAndRepeatedReportsCreditOnlyNewBallsAndTime() {
        let (plan, _, _, _) = setup()
        MainActor.assumeIsolated {
            let model = plan.sessionModel(nil, machineTime: { 100 })
            var reported: [[Int]] = []
            let report: (Int, Int) -> Void = { reported.append([$0, $1]) }
            model.countReported(3)
            model.reportProgress(nil, now: 1100, tell: report)
            model.reloaded(3)
            model.reportProgress(nil, now: 1100, tell: report)
            model.reportProgress(2, now: 2100, tell: report)
            model.reportProgress(2, now: 2100, tell: report)
            XCTAssertEqual([[3, 1000], [2, 1000]], reported)
        }
    }
}
