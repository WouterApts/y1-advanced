import XCTest
@testable import Y1Core

extension KotlinRandom {
    /// Kotlin's `shuffled(random)`.
    mutating func shuffled<T>(_ list: [T]) -> [T] {
        var out = list
        for i in stride(from: out.count - 1, through: 1, by: -1) {
            let j = nextInt(i + 1)
            out.swapAt(i, j)
        }
        return out
    }
}

final class RandomGraphTests: XCTestCase {
    private let group = DrillState(members: [Step(13, feed: 3), Step(14, count: 2), Step(15, angle: 55)], x: 140, y: 60,
                                   id: "baseline", chances: [("baseline", 80), ("left", 15), ("right", 5)])
    private let left = DrillState(members: [Step(2)], x: 80, y: 150, id: "left", chances: [("middle", 100)])
    private let right = DrillState(members: [Step(4)], x: 200, y: 150, id: "right", chances: [("middle", 100)])
    private let middle = DrillState(members: [Step(3)], x: 140, y: 240, id: "middle", chances: [("back", 100)])
    private let back = DrillState(members: [Step(13, speed: 9, feed: 2)], x: 40, y: 180, id: "back", chances: [("baseline", 100)])
    private var graph: RandomGraph { RandomGraph(states: [group, left, right, middle, back], startId: "baseline") }

    private func generate(_ g: RandomGraph, _ n: Int, _ seed: Int) -> [Step] {
        var r = KotlinRandom(seed: seed)
        return try! g.generate(n, random: &r)
    }

    func testReloadPreservesGraphAndExactlyReproducesSessionFromSeed() throws {
        let drill = Drill("Random recovery", graph: graph)
        let restored = try JSONDecoder().decode(Drill.self, from: JSONEncoder().encode(drill))
        XCTAssertEqual(drill, restored)
        XCTAssertTrue(restored.runnable)
        let visits = generate(restored.graph!, 25, 9)
        XCTAssertEqual(25, visits.count)
        XCTAssertEqual(25, Set(visits.map(\.id)).count)
        XCTAssertEqual(visits, generate(graph, 25, 9))
        XCTAssertNotEqual(visits, generate(graph, 25, 11))
        XCTAssertTrue(visits.allSatisfy { step in graph.targets.contains { $0.with { $0.id = step.id } == step } })
        XCTAssertEqual("Dynamic drill", selectionOf(drill, nil)!.kind)
    }

    func testGeneratingMoreThanOneProgramHoldsIsRejected() {
        var r = KotlinRandom(seed: 1)
        XCTAssertThrowsError(try graph.generate(26, random: &r))
    }

    func testBallLimitsStartUnlimitedAndGoUpInFivesTo200() {
        XCTAssertEqual([nil, 5, 10, 15], Array(BallLimit.choices.prefix(4)))
        XCTAssertEqual(200, BallLimit.choices.last!)
        XCTAssertEqual(41, BallLimit.choices.count)
        XCTAssertEqual(0, BallLimit.indexOf(nil))
        XCTAssertEqual(10, BallLimit.indexOf(50))
        XCTAssertEqual(BallLimit.indexOf(10), BallLimit.indexOf(7))
        XCTAssertEqual(BallLimit.choices.count - 1, BallLimit.indexOf(250))
    }

    func testBallLimitStepsStayAboveTheBallsAlreadyShot() {
        XCTAssertEqual(5, BallLimit.more(nil))
        XCTAssertEqual(55, BallLimit.more(50))
        XCTAssertNil(BallLimit.more(200))
        XCTAssertEqual(45, BallLimit.fewer(50))
        XCTAssertNil(BallLimit.fewer(5))
        XCTAssertNil(BallLimit.fewer(nil))
        XCTAssertEqual(25, BallLimit.more(nil, floor: 23))
        XCTAssertEqual(25, BallLimit.more(10, floor: 23))
        XCTAssertEqual(30, BallLimit.more(25, floor: 23))
        XCTAssertNil(BallLimit.fewer(25, floor: 23))
        XCTAssertEqual(55, BallLimit.more(50, floor: 50))
        XCTAssertNil(BallLimit.more(nil, floor: 200))
        XCTAssertEqual(10, BallLimit.more(7))
        XCTAssertEqual(5, BallLimit.fewer(7))
    }

    func testGroupMembersAreUniformAndOutgoingRoutesFollowPercentages() throws {
        var rng = KotlinRandom(seed: 7)
        var memberCounts: [Int: Int] = [:]
        var exitCounts: [Int: Int] = [:]
        for _ in 0..<20_000 {
            let pair = try graph.generate(2, random: &rng)
            memberCounts[pair[0].target, default: 0] += 1
            exitCounts[pair[1].target >= 13 ? 0 : pair[1].target, default: 0] += 1
        }
        for target in [13, 14, 15] { XCTAssertTrue((6300...7000).contains(memberCounts[target]!)) }
        XCTAssertTrue((15500...16500).contains(exitCounts[0]!))
        XCTAssertTrue((2700...3300).contains(exitCounts[2]!))
        XCTAssertTrue((850...1150).contains(exitCounts[4]!))
    }

    func testStartsAtChosenNodeAndHonorsDeterministicPathsAndSelfLoops() {
        let repeating = RandomGraph(states: [back.with { $0.setChances([]) }], startId: nil)
        XCTAssertEqual(Array(repeating: 13, count: 25), generate(repeating, 25, 1).map(\.target))
        let visits = generate(graph.with { $0.startId = "right" }, 4, 12)
        XCTAssertEqual([4, 3, 13], visits.prefix(3).map(\.target))
        XCTAssertTrue((13...15).contains(visits.last!.target))
        XCTAssertFalse(Drill("Empty", graph: RandomGraph()).runnable)
    }

    func testGroupingAndDeletingRedirectEdgesAndPreserveStartAndSettings() {
        let grouped = graph.with { $0.startId = right.id }.group([left.id, right.id])
        XCTAssertEqual(left.id, grouped.start!.id)
        let state = grouped.start!
        XCTAssertEqual(left.members + right.members, state.members)
        XCTAssertEqual(["baseline": 80, "left": 20], grouped.states.first!.chances)
        XCTAssertEqual(left.exitMap, state.exitMap)
        let split = grouped.ungroup(state)
        XCTAssertEqual(Set(graph.targets), Set(split.targets))
        XCTAssertEqual(state.exitMap, split.states.first { $0.members == right.members }!.exitMap)
        let reduced = grouped.removeMember(state, memberId: left.members[0].id)
        let removed = reduced.removeMember(reduced.start!, memberId: right.members[0].id)
        XCTAssertEqual(group.id, removed.start!.id)
        XCTAssertEqual([group.id: 100], removed.start!.exitMap)
        XCTAssertEqual(25, generate(removed, 25, 20).count)
    }

    func testCopyingAGroupMemberCreatesAnIndependentNodeAndRemapsItsRepeatChance() {
        let member = group.members[1]
        let node = group.copyShot(member, x: 280, y: 60)
        let pattern = graph.with { $0.states = graph.states + [node] }.withBadges()
        XCTAssertNotEqual(group.id, node.id)
        XCTAssertNotEqual(member.id, node.members[0].id)
        XCTAssertEqual([member.with { $0.id = node.members[0].id }], node.members)
        XCTAssertEqual([node.id: 80, left.id: 15, right.id: 5], node.exitMap)
        XCTAssertEqual(node.exits.map(\.0), [node.id, left.id, right.id])
        XCTAssertEqual(group.exitMap, pattern.start!.exitMap)
        XCTAssertTrue(pattern.states.dropLast().allSatisfy { $0.exitMap[node.id] == nil })
    }

    func testFirstConnectionTakesOneHundredAndExtraConnectionsStartAtZero() throws {
        let first = left.with { $0.setChances([]) }.connect(back.id)
        XCTAssertEqual([back.id: 100], first.exitMap)
        XCTAssertEqual(first, first.connect(left.id))
        let linked = back.connect(left.id)
        XCTAssertEqual([group.id: 100, left.id: 0], linked.exitMap)
        XCTAssertEqual(linked, linked.connect(left.id))
        let saved = graph.replace(linked)
        let restored = try JSONDecoder().decode(RandomGraph.self, from: JSONEncoder().encode(saved))
        XCTAssertEqual(saved, restored)
        XCTAssertEqual(generate(graph, 25, 7), generate(restored, 25, 7))
    }

    func testConnectionEditsCommitOnlyTheExactDistributionAtOneHundred() {
        let source = group.connect(back.id)
        var draft = source.exits
        func set(_ key: String, _ value: Int?) {
            if let i = draft.firstIndex(where: { $0.0 == key }) {
                if let value { draft[i].1 = value } else { draft.remove(at: i) }
            } else if let value { draft.append((key, value)) }
        }
        set(left.id, 30)
        XCTAssertNil(source.withChances(draft))
        set(group.id, 50)
        XCTAssertNil(source.withChances(draft))
        set(group.id, 65)
        let saved = source.withChances(draft)!
        XCTAssertEqual([group.id: 65, left.id: 30, right.id: 5, back.id: 0], saved.exitMap)
        set(left.id, nil)
        XCTAssertNil(saved.withChances(draft))
        XCTAssertEqual(30, saved.exitMap[left.id])
        XCTAssertEqual(15, source.exitMap[left.id])
    }

    func testEachTargetStartsAtAInCreationOrderAndClosesGapsAfterRemoval() {
        let first = left.with { $0.badgeNumber = 8 }
        let second = left.with { $0.id = "second"; $0.badgeNumber = 12 }
        let third = left.with { $0.id = "third"; $0.badgeNumber = 35 }
        let other = right.with { $0.id = "other" }
        let pattern = RandomGraph(states: [third, right, first, other, second]).withBadges()
        XCTAssertEqual(["C", "A", "A", "B", "B"], pattern.states.map(pattern.badge))
        let removed = pattern.removeMember(first, memberId: first.members[0].id)
        XCTAssertEqual(["B", "A", "B", "A"], removed.states.map(removed.badge))
        let many = RandomGraph(states: (1...27).map { n in left.with { $0.id = "\(n)" } }).withBadges()
        XCTAssertEqual("AA", many.badge(many.states.last!))
    }

    func testOnlyMatchingTargetsAndGroupsShowLetters() {
        let sameTarget = left.with { $0.id = "fast"; $0.members = [Step(2, speed: 9)] }
        let pair = RandomGraph(states: [left, sameTarget]).withBadges()
        XCTAssertEqual(["Target 2A", "Target 2B"], pair.states.map(pair.shotName))
        let reversed = group.with { $0.id = "reversed"; $0.members = group.members.reversed() }
        let extraMember = group.with { $0.id = "extra"; $0.members = group.members + [Step(13)] }
        let mixed = pair.with { $0.states = pair.states + [group, right, reversed, extraMember] }.withBadges()
        XCTAssertEqual(["A", "B", "A", "", "B", ""], mixed.states.map(mixed.badge))
        let remaining = mixed.with { $0.states = mixed.states.filter { !["fast", "reversed"].contains($0.id) } }
        XCTAssertTrue(remaining.states.allSatisfy { remaining.badge($0).isEmpty })
    }

    func testMemberNumbersOnlyAddALetterForRepeatedTargetsInTheGroup() {
        let mixed = group.with { $0.members = [Step(1), Step(13), Step(1), Step(4), Step(13)] }
        XCTAssertEqual(["1A", "13A", "1B", "4", "13B"], mixed.members.map(mixed.memberNumber))
        XCTAssertEqual(["13", "14", "15"], group.members.map(group.memberNumber))
    }

    func testRepeatedTargetRetainsTheCountOfEachVisit() {
        let first = Step(3, count: 1, speed: 1, angle: 45, interval: 3, feed: 3)
        let middle = first.with { $0.target = 4; $0.id = "middle-shot" }
        let last = first.with { $0.count = 3; $0.id = "last-shot" }
        let route = RandomGraph(states: [
            DrillState(members: [first], x: 0, y: 0, id: "first", chances: [("middle", 100)]),
            DrillState(members: [middle], x: 1, y: 0, id: "middle", chances: [("last", 100)]),
            DrillState(members: [last], x: 2, y: 0, id: "last"),
        ])
        let visits = generate(route, 3, 1)
        XCTAssertEqual([3, 4, 3], visits.map(\.target))
        XCTAssertEqual([1, 1, 3], visits.map(\.count))
        XCTAssertTrue(visits.allSatisfy { $0.speed == 1 })
    }

    func testEndlessPreviewPlaysEachShotsBallsThenFollowsTheConnectionsWithoutEnd() {
        let drill = Drill("Random recovery", graph: graph)
        let preview = endlessPreview(drill, random: RandomBox(KotlinRandom(seed: 3)))!
        XCTAssertEqual(8, preview.shots.count)
        XCTAssertEqual(13, preview.shots[0].visit!.target.target)
        var index = 0
        var played = [preview.shots[0].visit!]
        for _ in 0..<300 {
            index = preview.next(index)
            played.append(preview.shots[index].visit!)
        }
        for i in 0..<(played.count - 1) {
            let now = played[i], after = played[i + 1]
            if now.target.target == 14 && now.ball == 1 { XCTAssertEqual([14, 2], [after.target.target, after.ball]) }
            if [2, 4].contains(now.target.target) { XCTAssertEqual(3, after.target.target) }
            if now.target.target == 3 { XCTAssertEqual([13, 1], [after.target.target, after.ball]) }
        }
        XCTAssertTrue(Set(played.map(\.target.target)).isSuperset(of: [2, 3, 4, 13, 14, 15]))
        XCTAssertNil(endlessPreview(Drill("Sequence", steps: [Step(3)])))
    }

    func testCompressedGenerationMergesConsecutiveIdenticalShotsUpToMaxCount() throws {
        let baseline = DrillState(members: [Step(13, count: 1)], x: 0, y: 0, id: "base", chances: [("base", 80), ("short", 20)])
        let shortBall = DrillState(members: [Step(2, count: 1)], x: 1, y: 0, id: "short", chances: [("base", 100)])
        let drillGraph = RandomGraph(states: [baseline, shortBall], startId: "base")
        func compressed(_ g: RandomGraph, _ slots: Int, _ seed: Int) throws -> [GeneratedVisit] {
            var r = KotlinRandom(seed: seed)
            return try g.generateCompressed(slots, maxCount: 20, random: &r)
        }
        let run = try compressed(drillGraph, 25, 9)
        XCTAssertEqual(25, run.count)
        XCTAssertTrue(run.reduce(0) { $0 + $1.step.count } > 45)
        XCTAssertTrue(run.allSatisfy { (1...20).contains($0.step.count) })
        for i in 0..<(run.count - 1) where run[i].stateId == run[i + 1].stateId && run[i].memberId == run[i + 1].memberId {
            XCTAssertTrue(run[i].step.count + run[i + 1].step.count > 20)
        }
        XCTAssertEqual(run, try compressed(drillGraph, 25, 9))
        let solo = RandomGraph(states: [DrillState(members: [Step(7, count: 3)], x: 0, y: 0, id: "solo")], startId: "solo")
        XCTAssertEqual([18, 18, 18, 18], try compressed(solo, 4, 1).map(\.step.count))
        let a = DrillState(members: [Step(13, feed: 6)], x: 0, y: 0, id: "a", chances: [("b", 100)])
        let b = DrillState(members: [Step(13, feed: 2)], x: 1, y: 0, id: "b", chances: [("a", 100)])
        let alternating = try compressed(RandomGraph(states: [a, b], startId: "a"), 6, 1)
        XCTAssertEqual(["a", "b", "a", "b", "a", "b"], alternating.map(\.stateId))
        XCTAssertEqual(Array(repeating: 1, count: 6), alternating.map(\.step.count))
    }

    /// A drill with 1 to 5 shots or groups, each sending its 100 % to a few of them, some at 0 %.
    private func randomDrill(_ random: inout KotlinRandom) -> RandomGraph {
        let ids = (0..<random.nextInt(from: 1, until: 6)).map { "s\($0)" }
        let states: [DrillState] = ids.map { id in
            let members = (0..<random.nextInt(from: 1, until: 4)).map { _ in
                Step(random.nextInt(from: 1, until: 16), count: random.nextInt(from: 1, until: 5))
            }
            let routes = Array(random.shuffled(ids).prefix(random.nextInt(from: 1, until: ids.count + 1)))
            let cuts = ((0..<(routes.count - 1)).map { _ in random.nextInt(from: 0, until: 101) } + [0, 100]).sorted()
            return DrillState(members: members, x: 0, y: 0, id: id,
                              chances: routes.enumerated().map { ($0.element, cuts[$0.offset + 1] - cuts[$0.offset]) })
        }
        return RandomGraph(states: states, startId: random.element(of: ids))
    }

    func testEveryGeneratedMoveFollowsAConnectionWithAChance() throws {
        var random = KotlinRandom(seed: 2026)
        for _ in 0..<500 {
            let drill = randomDrill(&random)
            let seed = random.nextLong()
            var r1 = KotlinRandom(seed: seed), r2 = KotlinRandom(seed: seed)
            let visits = try drill.generateVisits(25, random: &r1)
            let slots = try drill.generateCompressed(25, maxCount: 20, random: &r2)
            for run in [visits, slots] {
                XCTAssertEqual(drill.start!.id, run[0].stateId)
                for i in 0..<(run.count - 1) {
                    let chance = drill.states.first { $0.id == run[i].stateId }!.exitMap[run[i + 1].stateId] ?? 0
                    XCTAssertTrue(chance > 0)
                }
                for visit in run {
                    XCTAssertTrue(drill.states.first { $0.id == visit.stateId }!.members.contains { $0.id == visit.memberId })
                }
            }
        }
    }

    func testMergingRepeatsKeepsTheOrderOfEveryBall() throws {
        var random = KotlinRandom(seed: 77)
        for _ in 0..<300 {
            let drill = randomDrill(&random)
            let seed = random.nextLong()
            var r1 = KotlinRandom(seed: seed), r2 = KotlinRandom(seed: seed)
            let slots = try drill.generateCompressed(25, maxCount: 20, random: &r1)
            let balls = slots.flatMap { slot in Array(repeating: slot.stateId + "/" + slot.memberId, count: slot.step.count) }
            let walk = try drill.generateVisits(25, random: &r2)
                .flatMap { visit in Array(repeating: visit.stateId + "/" + visit.memberId, count: visit.step.count) }
            let shared = min(balls.count, walk.count)
            XCTAssertEqual(Array(walk.prefix(shared)), Array(balls.prefix(shared)))
        }
    }
}
