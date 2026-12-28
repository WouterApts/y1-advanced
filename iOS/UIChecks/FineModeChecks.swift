import XCTest

/// Taps, drags and flings the sliders on a simulator. Screenshots go to the folder in SHOTS.
final class FineModeChecks: XCTestCase {
    private let app = XCUIApplication()

    override func setUp() { continueAfterFailure = true }

    @MainActor private func open(_ screen: String) {
        app.terminate()
        app.launchArguments = ["-screenshotScreen", screen]
        app.launch()
        sleep(2)
    }

    @MainActor private func shot(_ name: String) {
        guard let folder = ProcessInfo.processInfo.environment["SHOTS"] else { return }
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: URL(fileURLWithPath: "\(folder)/\(name).png"))
    }

    @MainActor private func slider(_ name: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@ AND value != ''", name)).firstMatch
    }
    @MainActor private func value(_ name: String) -> String { slider(name).value as? String ?? "none" }

    /// A point this many slots and points from the middle of the slider's window.
    @MainActor private func point(_ name: String, _ slots: CGFloat, _ extra: CGFloat = 0) -> XCUICoordinate {
        let f = slider(name).frame
        let width = f.width - 84
        let slot = min(max(width / 5, 48), 64)
        return app.coordinate(withNormalizedOffset: .zero)
            .withOffset(CGVector(dx: f.minX + 84 + width / 2 + slots * slot + extra, dy: f.midY))
    }
    @MainActor private func slot(_ name: String) -> CGFloat { min(max((slider(name).frame.width - 84) / 5, 48), 64) }
    @MainActor private func tap(_ name: String, _ slots: CGFloat, _ extra: CGFloat = 0) {
        point(name, slots, extra).tap()
        usleep(700_000)
    }
    @MainActor private func check(_ name: String, _ expected: String, _ step: String, line: UInt = #line) {
        XCTAssertEqual(value(name), expected, step, line: line)
    }

    @MainActor func testQuickShot() {
        open("check-quick")
        shot("quick-0-normal")
        check("Angle", "30°", "start")
        tap("Angle", 1); check("Angle", "35°", "tap a neighbour in default mode")
        tap("Angle", -1); check("Angle", "30°", "and back")
        tap("Speed", 1); check("Speed", "11", "a slider without fine mode")
        tap("Speed", 0); check("Speed", "11", "its number does nothing")
        tap("Angle", 0); check("Angle", "30°, 1° mode", "tap the number")
        shot("quick-1-angle-fine")
        tap("Angle", 1); check("Angle", "31°, 1° mode", "next fine step")
        tap("Angle", 2); check("Angle", "33°, 1° mode", "two fine steps")
        shot("quick-2-angle-33")
        tap("Angle", 0.5, 2); check("Angle", "33°", "a tap on the outline leaves fine mode")
        shot("quick-3-angle-33-normal")
        tap("Angle", 1); check("Angle", "35°", "the next normal step")
        tap("Angle", -1); check("Angle", "33°", "33 keeps its place")
        tap("Angle", -1); check("Angle", "30°", "the normal step before it")
        tap("Angle", 0)
        point("Angle", 1.5).press(forDuration: 0.05, thenDragTo: point("Angle", -1.5), withVelocity: .slow, thenHoldForDuration: 0.4)
        sleep(1)
        let dragged = value("Angle")
        print("CHECK dragged to \(dragged)")
        XCTAssertTrue(["32°, 1° mode", "33°, 1° mode", "34°, 1° mode"].contains(dragged), dragged)
        shot("quick-4-angle-dragged")
        point("Angle", 1.8).press(forDuration: 0.01, thenDragTo: point("Angle", -1.8), withVelocity: .fast, thenHoldForDuration: 0)
        sleep(3)
        let flung = value("Angle")
        print("CHECK flung to \(flung)")
        XCTAssertNotEqual(dragged, flung)
        tap("Angle", 0)
        print("CHECK after fine mode \(value("Angle"))")
        XCTAssertFalse(value("Angle").contains("mode"))
        shot("quick-5-angle-after-fling")
        check("Aim", "5°", "two lines")
        tap("Aim", 0); check("Aim", "5°, 0.5° mode", "aim")
        tap("Aim", 1); check("Aim", "5.5°, 0.5° mode", "half a degree")
        shot("quick-6-aim-fine")
        tap("Aim", 0); check("Aim", "5.5°", "back")
        shot("quick-7-aim-normal")
        slider("Aim").swipeUp()
    }

    @MainActor func testSingleShotShowsNegativeHalfSteps() {
        open("check-single")
        check("Aim", "−3.5°", "start on a fine value")
        shot("single-0")
        tap("Aim", 0); check("Aim", "−3.5°, 0.5° mode", "fine")
        shot("single-1-fine")
        tap("Aim", -2); check("Aim", "−4.5°, 0.5° mode", "two steps left")
        tap("Aim", 0); tap("Aim", 1); check("Aim", "−2.5°", "the next normal step")
        shot("single-2")
    }

    @MainActor func testTip() {
        open("check-tip")
        shot("tip-0")
        XCTAssertTrue(app.buttons["Got it"].exists && app.buttons["Got it"].isHittable)
        XCTAssertTrue(app.buttons["Use 0.5° mode for aim"].exists)
        app.buttons["Use 1° mode for angle"].tap()
        sleep(1)
        check("Angle", "30°, 1° mode", "a tap on the tip's number")
        XCTAssertFalse(app.buttons["Got it"].exists)
        shot("tip-1-after")
        open("quick-shot")
        XCTAssertFalse(app.buttons["Got it"].exists, "the tip is shown once")
    }

    @MainActor func testSequence() {
        open("check-sequence")
        shot("sequence-0")
        app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH 'Edit shot 1'")).firstMatch.tap()
        sleep(1)
        shot("sequence-1-tip")
        XCTAssertTrue(app.buttons["Got it"].exists)
        // Back closes only the tip.
        let left = app.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.75)).withOffset(CGVector(dx: 3, dy: 0))
        left.press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.75)))
        sleep(1)
        XCTAssertFalse(app.buttons["Got it"].exists, "swiping back closes the tip")
        XCTAssertTrue(slider("Angle").exists, "and keeps the shot open")
        check("Angle", "27°", "shot 1")
        tap("Angle", 0); check("Angle", "27°, 1° mode", "fine")
        app.buttons["Next shot"].tap()
        sleep(1)
        check("Angle", "45°, 1° mode", "shot 2")
        shot("sequence-2-next")
        tap("Angle", 0); tap("Angle", 1); check("Angle", "50°", "shot 2 has no place for 27")
        app.buttons["Previous shot"].tap()
        sleep(1)
        check("Angle", "27°", "shot 1 again")
        shot("sequence-3-previous")
        // A drag across the slider is not a swipe back.
        point("Speed", -1).press(forDuration: 0.05, thenDragTo: point("Speed", 1), withVelocity: .slow, thenHoldForDuration: 0.3)
        sleep(1)
        XCTAssertTrue(slider("Angle").exists)
        left.press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.75)))
        sleep(1)
        XCTAssertFalse(app.buttons["Next shot"].exists, "swiping back closes the shot")
        shot("sequence-4-closed")
    }

    @MainActor func testDynamic() {
        open("check-dynamic")
        shot("dynamic-0")
        app.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS 'arget 3'")).firstMatch.tap()
        sleep(1)
        shot("dynamic-1-tip")
        XCTAssertTrue(app.buttons["Got it"].exists)
        app.buttons["Got it"].tap()
        sleep(1)
        XCTAssertFalse(app.buttons["Got it"].exists)
        check("Angle", "27°", "a fine value")
        tap("Angle", 0); check("Angle", "27°, 1° mode", "fine")
        shot("dynamic-2-fine")
    }

    /// A session that comes back by itself opens over the editor: nothing may cover it, and the edits must still be there after it.
    @MainActor private func recover(_ screen: String, _ openSomething: () -> Void, _ covering: () -> Bool) {
        open(screen)
        let first = app.descendants(matching: .any).matching(NSPredicate(format: "label == 'Edit shot 1, target 3'")).firstMatch
        XCTAssertTrue(first.waitForExistence(timeout: 5), "the editor is open")
        first.tap()
        sleep(1)
        app.buttons["Remove shot"].tap()
        sleep(1)
        let edited = app.descendants(matching: .any).matching(NSPredicate(format: "label == 'Edit shot 1, target 8'")).firstMatch
        XCTAssertTrue(edited.exists, "the first shot is gone")
        openSomething()
        sleep(1)
        XCTAssertTrue(covering(), "something covers the editor")
        shot("\(screen)-0-covered")
        let reconnect = app.buttons["Reconnect"]
        XCTAssertTrue(reconnect.waitForExistence(timeout: 30), "the session opens")
        sleep(1)
        shot("\(screen)-1-session")
        XCTAssertTrue(reconnect.isHittable, "nothing covers the session")
        XCTAssertFalse(covering(), "the dialog or sheet is closed")
        swipeBack()
        shot("\(screen)-2-back")
        XCTAssertTrue(edited.exists && edited.isHittable, "the edit is still there")
        XCTAssertFalse(covering(), "and nothing opens again")
        swipeBack()
        shot("\(screen)-3-question")
        XCTAssertTrue(app.staticTexts["Save changes?"].exists, "Back still asks about the edit")
    }

    @MainActor private func swipeBack() {
        app.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.75)).withOffset(CGVector(dx: 3, dy: 0))
            .press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.75)))
        sleep(1)
    }

    @MainActor func testARecoveredSessionOpensOverADialog() {
        recover("check-recover-dialog", { swipeBack() }, { app.staticTexts["Save changes?"].exists })
    }

    @MainActor func testARecoveredSessionOpensOverASheet() {
        let button = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH 'Bag position'"))
        recover("check-recover-sheet", { button.firstMatch.tap() }, { app.staticTexts["Bag position"].exists && !app.buttons["Reconnect"].isHittable })
    }

    @MainActor private func fling(_ screen: String) -> (a: Int, b: Int) {
        open(screen)
        point("Angle", 1.8).press(forDuration: 0.01, thenDragTo: point("Angle", -1.8), withVelocity: .fast, thenHoldForDuration: 0)
        sleep(4)
        let state = app.staticTexts.matching(identifier: "state").firstMatch.label
        shot(screen)
        let numbers = state.split(separator: " ").compactMap { Int($0) }
        print("CHECK \(screen): \(state), slider \(value("Angle"))")
        XCTAssertEqual(numbers.last, 1, "the other shot opened")
        return (numbers[0], numbers[1])
    }

    /// Without an owner the slider works as before the fix, which shows that the check catches the fault.
    @MainActor func testAFlingLeavesTheNextShotAlone() {
        let old = fling("check-fling-old")
        XCTAssertNotEqual(old.b, 30, "without an owner the fling should reach the next shot")
        for screen in ["check-fling", "check-fling-fine"] {
            let result = fling(screen)
            XCTAssertNotEqual(result.a, 10, screen)
            XCTAssertEqual(result.b, 30, screen)
            XCTAssertTrue(value("Angle").hasPrefix("30°"), "\(screen) \(value("Angle"))")
        }
    }
}
