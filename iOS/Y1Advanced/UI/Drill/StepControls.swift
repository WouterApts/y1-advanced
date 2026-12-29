import SwiftUI

/// The page that edits one step of a sequence. In a sequence of more than one of `shots` it can move to another shot
/// without closing: `goTo` opens a shot by its place in the sequence, from 0.
struct EditStep: View {
    let step: Step
    let index: Int
    let change: (Step) -> Void
    let close: () -> Void
    let remove: () -> Void
    let bag: BagPosition
    var customBag: CustomBagPosition? = nil
    var onBag: ((BagPosition, CustomBagPosition?) -> Void)? = nil
    var onTestShot: (Step) -> Void = { _ in }
    var testingShot = false
    var title: String? = nil
    var removeLabel = "Remove shot"
    var copy: (() -> Void)? = nil
    var shots = 0
    var goTo: ((Int) -> Void)? = nil
    var active = true
    var tipShown: Binding<Bool> = .constant(false)
    @State private var fineAim = FineSteps.aim()
    @State private var fineAngle = FineSteps.angle()

    var body: some View {
        let shown = ProgramLevels.supported(step)
        let aim: (Step) -> Void = { change(ShotGeometry.follow($0, bag, customBag)) }
        // Leaving the shot keeps what it shows, as Done does.
        func leave(_ then: () -> Void) {
            if shown != step { aim(shown) }
            then()
        }
        return ShotEditor(step: step, bag: bag, customBag: customBag, fineAim: fineAim, fineAngle: fineAngle, change: change) {
            PageTitle(title: title ?? "Edit Shot \(index)", back: close, titleBadge: { LiveTargetBadge(target: step.target) }) {
                if let onBag { BagPositionButton(bag: bag, select: onBag, customBag: customBag) }
            }
        } actions: {
            if let goTo, shots > 1 { ShotStrip(shots: shots, index: index) { i in leave { goTo(i) } } }
            ShotActionRow(removeLabel: removeLabel, remove: remove, copyLabel: "Copy shot", copy: copy,
                          testingShot: testingShot, test: { onTestShot(shown) }, done: { leave(close) })
        }
        .fineStepsTip(fineAim, fineAngle, enabled: active, shown: tipShown)
    }
}

/// One shot's 3D flight above its settings, between a `header` and `actions`. The session's Quick Edit uses it too.
struct ShotEditor<Header: View, Actions: View>: View {
    let step: Step
    let bag: BagPosition
    var customBag: CustomBagPosition? = nil
    let fineAim: FineSteps
    let fineAngle: FineSteps
    let change: (Step) -> Void
    @ViewBuilder let header: () -> Header
    @ViewBuilder let actions: () -> Actions
    @Environment(\.palette) private var palette

    var body: some View {
        let shown = ProgramLevels.supported(step)
        VStack(spacing: 0) {
            header()
            FlightCourt(speed: shown.speed, angle: shown.angle, aim: shown.heading, spin: shown.spin, bag: bag, customBag: customBag)
            ScrollView {
                VStack(spacing: 2) {
                    ShotParameters(step: step, fineAim: fineAim, fineAngle: fineAngle,
                                   change: { change(ShotGeometry.follow($0, bag, customBag)) })
                }
                    .padding(.horizontal, 20).padding(.vertical, 10)
            }
            Divider().overlay(palette.outlineVariant)
            actions()
        }
        .frame(maxWidth: 580)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(palette.surface.ignoresSafeArea())
    }
}

/// Shot `index` of `shots`, between arrows to the shots before and after it. `goTo` takes a place from 0.
private struct ShotStrip: View {
    let shots: Int
    let index: Int
    let goTo: (Int) -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let current = index - 1
        HStack {
            ShotArrow(forward: false, enabled: current > 0) { goTo(current - 1) }
            (Text("\(index)") + Text(" / \(shots)").foregroundColor(palette.onSurfaceVariant))
                .textStyle(NumberStyle.medium).foregroundStyle(palette.onSurface)
                .frame(maxWidth: .infinity)
                .accessibilityLabel("Shot \(index) of \(shots)")
            ShotArrow(forward: true, enabled: current < shots - 1) { goTo(current + 1) }
        }
        .padding(.horizontal, 14).padding(.top, 10)
    }
}

/// A round grey arrow button, as the app's other round buttons.
private struct ShotArrow: View {
    let forward: Bool
    let enabled: Bool
    let action: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        Button(action: action) {
            Icon(forward ? .chevronRight : .chevronLeft).frame(width: 44, height: 44)
        }
        .buttonStyle(RaisedButtonStyle(fill: palette.surfaceContainerHighest, content: palette.onSurface, grey: true,
                                       padding: EdgeInsets(), minHeight: 44, circle: true))
        .disabled(!enabled)
        .accessibilityLabel(forward ? "Next shot" : "Previous shot")
    }
}

struct ShotActionRow: View {
    let removeLabel: String
    let remove: () -> Void
    let copyLabel: String
    let copy: (() -> Void)?
    var testingShot = false
    let test: () -> Void
    let done: () -> Void
    @Environment(\.palette) private var palette
    @Environment(\.activeSport) private var sport

    var body: some View {
        // Keep "Test shot" on one line. Narrow phones drop its icon.
        let roomy = copy == nil || screenWidth() >= 400
        HStack(spacing: 8) {
            IconButton(.trash, removeLabel, tint: palette.primary, action: remove)
            if let copy { IconButton(.copy, copyLabel, tint: palette.onSurfaceVariant, action: copy) }
            SecondaryButton(label: testingShot ? "Testing…" : "Test shot", action: test, enabled: !testingShot, minHeight: 56,
                            padding: EdgeInsets(top: 0, leading: testingShot ? 6 : 12, bottom: 0, trailing: testingShot ? 6 : 12),
                            icon: roomy ? sport.icon : nil, busy: testingShot)
            ColouredButton(action: done, fill: palette.primary, content: palette.onPrimary,
                           padding: EdgeInsets(top: 6, leading: 6, bottom: 6, trailing: 6), minHeight: 56, fillWidth: true) {
                Icon(.check)
                Spacer().frame(width: 6)
                Text("Done").textStyle(Typo.labelLarge)
            }
        }
        .padding(14)
    }
}

private let BadgeSize: CGFloat = 38

struct TargetBadge: View {
    let number: Int
    @Environment(\.palette) private var palette

    var body: some View {
        Text("\(number)").textStyle(NumberStyle.pillLarge).foregroundStyle(palette.onPrimaryContainer)
            .frame(width: BadgeSize, height: BadgeSize)
            .background(Circle().fill(palette.primaryContainer))
    }
}

struct LiveTargetBadge: View {
    let target: Int

    var body: some View {
        TargetBadge(number: target)
            .id(target)
            .transition(.asymmetric(insertion: .scale(scale: 0.6).combined(with: .opacity), removal: .opacity))
            .animation(.default, value: target)
            .padding(.trailing, 4)
            .accessibilityLabel("Target \(target)")
    }
}

struct ShotParameters: View {
    let step: Step
    let fineAim: FineSteps
    let fineAngle: FineSteps
    let change: (Step) -> Void
    var onSliding: (String, Bool) -> Void = { _, _ in }
    @Environment(\.palette) private var palette

    var body: some View {
        let levels = ProgramLevels.self
        let shown = levels.supported(step)
        LevelSlider(label: "Speed", value: shown.speed, levels: Array(levels.speed), owner: step.id, onSliding: { onSliding("Speed", $0) }) { v in
            change(step.with { $0.speed = v })
        }
        LevelSlider(label: "Aim", value: shown.heading, values: levels.aim, unit: "°", fine: fineAim, owner: step.id,
                    onSliding: { onSliding("Aim", $0) }) { v in
            change(step.with { $0.aim = v })
        }
        LevelSlider(label: "Angle", value: shown.angle, levels: levels.angle, unit: "°", fine: fineAngle, owner: step.id,
                    onSliding: { onSliding("Angle", $0) }) { v in
            change(step.with { $0.angle = v })
        }
        LevelSlider(label: "Spin", value: shown.spin, levels: Array(levels.spin), owner: step.id, onSliding: { onSliding("Spin", $0) }) { v in
            change(step.with { $0.spin = v })
        }
        Divider().overlay(palette.outlineVariant).padding(.top, 2).padding(.bottom, 8)
        HStack {
            Text("Count").textStyle(Typo.titleMedium).frame(maxWidth: .infinity, alignment: .leading)
            CountButton(increase: false, enabled: shown.count > levels.count.lowerBound, size: 40) {
                change(step.with { $0.count = shown.count - 1 })
            }
            Text("\(shown.count)").textStyle(sliderNumber).frame(width: 56)
            CountButton(increase: true, enabled: shown.count < levels.count.upperBound, size: 40) {
                change(step.with { $0.count = shown.count + 1 })
            }
        }
        .frame(minHeight: 44)
        LevelSlider(label: "Feed", value: shown.feed, levels: Array(levels.feed), owner: step.id, onSliding: { onSliding("Feed", $0) }) { v in
            change(step.with { $0.feed = v })
        }
    }
}

/// How long a stepper is held before it repeats, its first gap, and the shortest gap it speeds up to.
private let CountHoldMillis = 400
private let CountRepeatMillis = 170
private let CountFastestMillis = 35

/// Steps as soon as it is pressed, and repeats faster and faster while held. `click` must check its own bounds,
/// because a held button can step once more as `enabled` turns false.
struct CountButton: View {
    let increase: Bool
    let enabled: Bool
    var description: String? = nil
    var size: CGFloat = 48
    var iconSize: CGFloat = 24
    let click: () -> Void
    @GestureState private var pressed = false
    @State private var repeater: Task<Void, Never>?
    @Environment(\.palette) private var palette

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Radius.small)
        Icon(increase ? .add : .remove, size: iconSize)
            .foregroundStyle(enabled ? palette.onPrimaryContainer : palette.onSurface.opacity(0.38))
            .frame(width: size, height: size)
            .background(shape.fill(enabled ? palette.primaryContainer : palette.onSurface.opacity(0.12)))
            .scaleEffect(pressed && enabled ? 1.08 : 1)
            .animation(.easeOut(duration: pressed ? 0.065 : 0.1), value: pressed)
            .contentShape(shape)
            // @GestureState resets automatically if a UIKit edge swipe or system gesture cancels touches.
            .gesture(DragGesture(minimumDistance: 0)
                .updating($pressed) { _, state, _ in state = true })
            .onChange(of: pressed) { _, down in
                if down {
                    guard enabled else { return }
                    click()
                    repeater?.cancel()
                    repeater = Task { @MainActor in
                        try? await Task.sleep(for: .milliseconds(CountHoldMillis))
                        var gap = CountRepeatMillis
                        while !Task.isCancelled && enabled {
                            click()
                            tickHaptic()
                            try? await Task.sleep(for: .milliseconds(gap))
                            gap = max(CountFastestMillis, gap * 85 / 100)
                        }
                    }
                } else {
                    repeater?.cancel()
                    repeater = nil
                }
            }
            .onChange(of: enabled) { _, ok in
                if !ok {
                    repeater?.cancel()
                    repeater = nil
                }
            }
            .onDisappear {
                repeater?.cancel()
                repeater = nil
            }
            .accessibilityElement()
            .accessibilityLabel(description ?? (increase ? "Increase Count" : "Decrease Count"))
            .accessibilityAddTraits(.isButton)
            .accessibilityAction { if enabled { click() } }
    }
}

struct BallLimitStepper: View {
    let limit: Int?
    let change: (Int?) -> Void
    var large = false
    @Environment(\.palette) private var palette

    var body: some View {
        let buttonSize: CGFloat = large ? 48 : 40
        HStack(spacing: large ? 0 : 8) {
            CountButton(increase: false, enabled: limit != nil, description: "Fewer balls", size: buttonSize) {
                change(BallLimit.fewer(limit))
            }
            if large { Spacer(minLength: 0) }
            // A fixed size, so nothing moves between Unlimited and a number.
            Group {
                if let limit {
                    Text("\(limit)").textStyle(large ? NumberStyle.large : NumberStyle.medium).lineLimit(1)
                } else {
                    Text("Unlimited").textStyle(large ? Typo.titleLarge : Typo.titleMedium).foregroundStyle(palette.onSurfaceVariant)
                        .lineLimit(1)
                }
            }
            .frame(minWidth: large ? 0 : 92, minHeight: 36)
            .accessibilityValue(limit.map { "\($0) balls" } ?? "Unlimited")
            if large { Spacer(minLength: 0) }
            CountButton(increase: true, enabled: BallLimit.more(limit) != nil, description: "More balls", size: buttonSize) {
                if let more = BallLimit.more(limit) { change(more) }
            }
        }
    }
}

/// A level's text with a narrower minus and a smaller decimal point, as Android's levelLabel.
private func levelLabel(_ value: Float, _ unit: String, _ style: TextStyle) -> Text {
    levelText(value, unit).reduce(Text("")) { text, c in
        switch c {
        case "−": text + Text(String(c)).font(style.with { $0.size *= 0.85 }.font)
        case ".": text + Text(String(c)).font(style.with { $0.size *= NumberStyle.pointScale }.font)
        default: text + Text(String(c))
        }
    }
}

private let sliderNumber = TextStyle(size: 26, lineHeight: 30, weight: .black, tabular: true, android: true)

/// Scales the slider font to the slot width so numbers sit comfortably inside the highlight on both iPhones and iPad.
private func sliderStyle(slot: CGFloat, text: String) -> TextStyle {
    var size = (slot * 0.47).clamped(22, 27)
    if text.hasPrefix("−") {
        if text.count >= 5 { size *= 0.80 }
        else if text.count == 4 { size *= 0.88 }
    }
    return sliderNumber.with { $0.size = size; $0.lineHeight = size + 4 }
}
private let LabelWidth: CGFloat = 84

private struct FeedSecondsKey: EnvironmentKey {
    static let defaultValue = false
}

extension EnvironmentValues {
    var feedSeconds: Bool {
        get { self[FeedSecondsKey.self] }
        set { self[FeedSecondsKey.self] = newValue }
    }
}

extension Detail {
    func showingFeedSeconds(_ enabled: Bool) -> Detail {
        guard enabled, name == "Feed" else { return self }
        let amounts = value.split(separator: "–").map { Int($0) }
        guard !amounts.isEmpty, amounts.allSatisfy({ $0 != nil }) else { return self }
        return Detail(name, span(amounts.compactMap { $0 }.map(ProgramLevels.seconds)) + SecondsUnit)
    }
}

/// The small steps of a slider, which a tap on its number switches on and off.
@MainActor
@Observable
final class FineSteps {
    let values: [Float]
    var on = false
    /// Where the slider's number is on its editor, for the tip that explains the tap.
    var number: CGRect?

    init(_ values: [Float]) { self.values = values }

    var step: Float { values[1] - values[0] }
    func modeName(_ unit: String) -> String { "\(levelText(step, unit)) mode" }

    static func aim() -> FineSteps { FineSteps(ProgramLevels.fineAim) }
    static func width() -> FineSteps { FineSteps(RunMode.fineWidths) }
    static func angle() -> FineSteps { FineSteps(ProgramLevels.fineAngle.map { Float($0) }) }
}

private let ZoomSeconds = 0.28

/// How far the window of a zoomed-in slider reaches past its slot on either side.
private let ZoomedWindowMargin: CGFloat = 4

/// A scale of `values` that slides under a fixed window. With `fine`, a tap on the number in the window zooms in to
/// smaller steps. A fine value between two `values` keeps a place of its own on the normal scale until `owner` changes.
/// The owner is the shot the slider belongs to: a scale that still moves when another one opens does not change it.
struct LevelSlider: View {
    let label: String
    let value: Float
    let values: [Float]
    var unit = ""
    var enabled = true
    let fine: FineSteps?
    let owner: AnyHashable?
    var onSliding: (Bool) -> Void = { _ in }
    let change: (Float) -> Void
    /// The fine value that has a place of its own on the normal scale.
    @State private var between: Float?
    /// 0 is the normal scale and 1 the fine one.
    @State private var zoom: CGFloat
    /// The zooms that are still running. A number does not move under a tap while there is one.
    @State private var zooming = 0
    @Environment(\.palette) private var palette
    @Environment(\.feedSeconds) private var feedSeconds

    init(label: String, value: Float, values: [Float], unit: String = "", enabled: Bool = true, fine: FineSteps? = nil,
         owner: AnyHashable? = nil, onSliding: @escaping (Bool) -> Void = { _ in }, change: @escaping (Float) -> Void) {
        self.label = label; self.value = value; self.values = values; self.unit = unit; self.enabled = enabled
        self.fine = fine; self.owner = owner; self.onSliding = onSliding; self.change = change
        _zoom = State(initialValue: fine?.on == true ? 1 : 0)
    }

    init(label: String, value: Int, levels: [Int], unit: String = "", enabled: Bool = true, fine: FineSteps? = nil,
         owner: AnyHashable? = nil, onSliding: @escaping (Bool) -> Void = { _ in }, change: @escaping (Int) -> Void) {
        self.init(label: label, value: Float(value), values: levels.map(Float.init), unit: unit, enabled: enabled, fine: fine,
                  owner: owner, onSliding: onSliding) {
            change(roundToInt($0))
        }
    }

    private var zoomedIn: Bool { fine?.on == true }
    private var showsSeconds: Bool { feedSeconds && label == "Feed" }

    private var normalValues: [Float] {
        guard fine != nil else { return values }
        let extra: Float? = values.contains(value) ? (zoomedIn ? nil : between) : value
        guard let extra, !values.contains(extra) else { return values }
        return (values + [extra]).sorted()
    }

    /// The scale that can be moved now.
    private var activeValues: [Float] {
        if let fine, fine.on { return fine.values }
        return normalValues
    }

    private var spoken: String {
        let raw = showsSeconds ? Float(ProgramLevels.seconds(Int(value))) : value
        let text = levelText(raw, showsSeconds ? "s" : unit)
        if let fine, fine.on { return "\(text), \(fine.modeName(unit))" }
        return text
    }

    var body: some View {
        HStack(spacing: 0) {
            title
            GeometryReader { geo in
                let slot = (geo.size.width / 5).clamped(48, 64)
                ZStack {
                    RoundedRectangle(cornerRadius: Radius.medium).fill(palette.onSurface.opacity(0.065)).frame(height: 40)
                    window(slot)
                    scale(normalValues, isFine: false, width: geo.size.width, slot: slot)
                    // Both scales move as one while it zooms: the normal steps spread out and the fine ones appear
                    // between them.
                    if let fine { scale(fine.values, isFine: true, width: geo.size.width, slot: slot) }
                }
            }
            .frame(height: 56)
            .blocksContentSwipeBack(enabled)
        }
        .padding(.vertical, 4)
        .opacity(enabled ? 1 : 0.42)
        .allowsHitTesting(enabled)
        .onChange(of: zoomedIn) { _, on in
            zooming += 1
            withAnimation(.fastOutSlowIn(duration: ZoomSeconds)) { zoom = on ? 1 : 0 } completion: { zooming -= 1 }
        }
        .onChange(of: value, initial: true) { _, new in if !zoomedIn && !values.contains(new) { between = new } }
        .onChange(of: owner) { _, _ in between = zoomedIn || values.contains(value) ? nil : value }
        .accessibilityElement()
        .accessibilityLabel(label)
        .accessibilityValue(spoken)
        .accessibilityAdjustableAction { direction in
            guard enabled else { return }
            let levels = activeValues
            let next = nearest(value, in: levels) + (direction == .increment ? 1 : -1)
            if levels.indices.contains(next) { change(levels[next]) }
        }
        .accessibilityActions {
            if let fine, enabled {
                Button(fine.on ? "Use default mode" : "Use \(fine.modeName(unit))", action: switchSteps)
            }
        }
    }

    private var title: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(label).textStyle(Typo.titleMedium).lineLimit(2)
            if let fine, fine.on {
                Text(fine.modeName(unit)).textStyle(Typo.labelMedium).foregroundStyle(palette.primary)
                    .lineLimit(1).fixedSize()
                    .transition(.opacity)
            }
        }
        .animation(.fastOutSlowIn(duration: ZoomSeconds), value: zoomedIn)
        .frame(width: LabelWidth - 6, alignment: .leading)
        .padding(.trailing, 6)
        .contentShape(Rectangle())
        .onTapGesture { switchSteps() }
    }

    /// The window grows a little and gets an outline as it zooms in.
    private func window(_ slot: CGFloat) -> some View {
        let shape = RoundedRectangle(cornerRadius: Radius.small)
        return shape.fill(palette.primaryContainer)
            .overlay(shape.strokeBorder(palette.primary, lineWidth: 1.5).opacity(Double(zoom)))
            .frame(width: slot + 2 * ZoomedWindowMargin * zoom, height: 48)
            .background {
                Color.clear.frame(width: slot, height: 48)
                    .onGeometryChange(for: CGRect.self) { $0.frame(in: .named(FineTipSpace)) } action: { fine?.number = $0 }
            }
    }

    private func scale(_ levels: [Float], isFine: Bool, width: CGFloat, slot: CGFloat) -> some View {
        let active = isFine == zoomedIn
        let ratio: Float = fine.map { (values[1] - values[0]) / $0.step } ?? 1
        // Written out with its type, because the compiler cannot work it out inside the call below.
        let onNumber: (() -> Void)? = fine == nil ? nil : { switchSteps() }
        return LevelScale(value: value, values: levels, unit: unit, showsSeconds: showsSeconds, width: width, slot: slot,
                          enabled: enabled, owner: owner, active: active, isFine: isFine, ratio: CGFloat(ratio), zoom: zoom,
                          still: zooming == 0, onSliding: onSliding, onNumber: onNumber, change: change)
            .allowsHitTesting(active)
            .zIndex(active ? 1 : 0)
    }

    private func switchSteps() {
        guard let fine, enabled else { return }
        confirmHaptic()
        if fine.on { between = values.contains(value) ? nil : value }
        fine.on.toggle()
    }
}

private func nearest(_ value: Float, in levels: [Float]) -> Int {
    levels.firstIndex(of: value) ?? levels.indices.min { abs(levels[$0] - value) < abs(levels[$1] - value) } ?? 0
}

/// The first slot starts centred, so a fling should stop a whole number of slots from the start.
private struct LevelSnap: ScrollTargetBehavior {
    let slot: CGFloat

    func updateTarget(_ target: inout ScrollTarget, context: TargetContext) {
        target.rect.origin.x = (target.rect.origin.x / slot).rounded() * slot
    }
}

/// The sliding numbers of a `LevelSlider`. Only an `active` scale can be moved, and a tap in the window calls `onNumber`.
/// A slider with fine steps has two of them, and the inactive one follows the value out of sight.
private struct LevelScale: View {
    let value: Float
    let values: [Float]
    let unit: String
    let showsSeconds: Bool
    let width: CGFloat
    let slot: CGFloat
    let enabled: Bool
    let owner: AnyHashable?
    let active: Bool
    let isFine: Bool
    /// How many fine steps fit in a normal one.
    let ratio: CGFloat
    let zoom: CGFloat
    /// Whether no zoom is running, so each number is where a tap would find it.
    let still: Bool
    let onSliding: (Bool) -> Void
    let onNumber: (() -> Void)?
    let change: (Float) -> Void
    @State private var scroll = ScrollPosition()
    @State private var movingPosition: CGFloat?
    @State private var phase = ScrollPhase.idle
    /// The owner the finger moved the scale for.
    @State private var movedOwner: AnyHashable?
    @Environment(\.palette) private var palette

    /// Only a finger or a fling can change the shot. Animated moves follow the shot instead.
    private var scrolling: Bool { phase == .interacting || phase == .tracking || phase == .decelerating }
    private var index: Int { nearest(value, in: values) }

    // The first geometry report can still say zero after the scroll view has moved to its initial anchor.
    // At rest the shot determines both the position and the highlight. Only motion needs a fractional index.
    private var position: CGFloat { movingPosition ?? CGFloat(index) }
    private var centred: Int { Int(position.rounded()).clamped(0, values.count - 1) }

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            // Native scrolling supplies the gesture and inertia. Each step adds one slot of travel.
            Color.clear.frame(width: width + CGFloat(values.count - 1) * slot, height: 56)
        }
        .scrollDisabled(!enabled || !active)
        .defaultScrollAnchor(UnitPoint(x: CGFloat(index) / CGFloat(max(1, values.count - 1)), y: 0), for: .initialOffset)
        .scrollTargetBehavior(LevelSnap(slot: slot))
        .scrollPosition($scroll)
        .overlay {
            ZStack {
                ForEach(Array(values.enumerated()), id: \.element) { i, level in number(i, level) }
            }
            .allowsHitTesting(false)
        }
        .contentShape(Rectangle())
        .onTapGesture(coordinateSpace: .local) { point in tap(point.x - width / 2) }
        .onScrollGeometryChange(for: CGFloat.self) { geometry in
            geometry.contentOffset.x / slot
        } action: { _, new in
            if phase == .tracking { return }
            if phase != .idle {
                movingPosition = new
            } else if abs(new - CGFloat(index)) * slot > 1 {
                scroll.scrollTo(x: CGFloat(index) * slot)
            }
        }
        .onScrollPhaseChange { _, next, context in
            // A touch moves the scale for the shot that is open now. A fling goes on for the shot it began with.
            let wasScrolling = scrolling
            phase = next
            let actual = context.geometry.contentOffset.x / slot
            movingPosition = next == .idle || next == .tracking ? nil : actual
            if next == .interacting || next == .tracking { movedOwner = owner }
            guard wasScrolling != scrolling else { return }
            if active { onSliding(scrolling) }
            // Go back to the value if the caller kept the old one.
            if next == .idle && Int(actual.rounded()) != index { scroll.scrollTo(x: CGFloat(index) * slot) }
        }
        // A finger picks each level it passes, as Android's slider does.
        .onChange(of: centred) { _, new in
            guard active, phase == .interacting || phase == .decelerating,
                  enabled, movedOwner == owner, values[new] != value else { return }
            tickHaptic()
            change(values[new])
        }
        // Follow outside changes.
        .onChange(of: index) { _, new in
            if !active { scroll.scrollTo(x: CGFloat(new) * slot) }
            else if !scrolling { move(to: new) }
        }
        // A fling from the shot before must not take this one's place.
        .onChange(of: owner) { _, _ in if active && scrolling { move(to: index) } }
        .onChange(of: active) { _, _ in scroll.scrollTo(x: CGFloat(index) * slot) }
        .onChange(of: slot) { _, _ in scroll.scrollTo(x: CGFloat(index) * slot) }
        .onDisappear {
            phase = .idle
            movingPosition = nil
            if active { onSliding(false) }
        }
        .mask(LinearGradient(easedStops: [.init(color: .clear, location: 0), .init(color: .black, location: 0.2),
                                         .init(color: .black, location: 0.8), .init(color: .clear, location: 1)],
                             startPoint: .leading, endPoint: .trailing))
    }

    /// One level on the scale. It is a separate function because the compiler cannot type-check the body in time with
    /// this inline.
    @ViewBuilder private func number(_ i: Int, _ level: Float) -> some View {
        let offset = CGFloat(i) - position
        if abs(offset) <= 6 {
            let color: Color = i == centred ? palette.onPrimaryContainer : palette.onSurfaceVariant
            let shownValue: Float = showsSeconds ? Float(ProgramLevels.seconds(Int(level))) : level
            let shownUnit: String = showsSeconds ? "s" : unit
            let style: TextStyle = sliderStyle(slot: slot, text: levelText(shownValue, shownUnit))
            levelLabel(shownValue, shownUnit, style).textStyle(style)
                .foregroundStyle(color)
                .lineLimit(1).fixedSize()
                .frame(width: slot, height: 56)
                .modifier(LevelPlace(zoom: zoom, offset: offset, slot: slot, ratio: ratio, isFine: isFine, active: active,
                                     centred: i == centred))
                .offset(x: offset * slot)
        }
    }

    /// A tap this far from the middle of the window.
    private func tap(_ x: CGFloat) {
        guard enabled, active else { return }
        // The window of a zoomed-in slider reaches into the slots beside it.
        let reach = slot / 2 + (isFine ? ZoomedWindowMargin : 0)
        if let onNumber, abs(x) < reach {
            onNumber()
            return
        }
        // While it zooms, the numbers are not yet where a tap would find them.
        guard still else { return }
        let i = Int((position + x / slot).rounded())
        guard values.indices.contains(i) else { return }
        if values[i] != value { tickHaptic(); change(values[i]) }
        move(to: i)
    }

    private func move(to i: Int) {
        withAnimation { scroll.scrollTo(x: CGFloat(i) * slot) }
    }
}

/// Places one number `offset` slots from the window, spread out or drawn together by the `zoom` from 0 to 1.
private struct LevelPlace: ViewModifier, Animatable {
    nonisolated var zoom: CGFloat
    let offset: CGFloat
    let slot: CGFloat
    let ratio: CGFloat
    let isFine: Bool
    let active: Bool
    let centred: Bool

    nonisolated var animatableData: CGFloat {
        get { zoom }
        set { zoom = newValue }
    }

    func body(content: Content) -> some View {
        // The distance between two levels, in slots.
        let spread: CGFloat = pow(ratio, isFine ? zoom - 1 : zoom)
        // As Android: full size in the middle, 0.6 from one slot away, fading with distance.
        let scale: CGFloat = 1 - 0.4 * min(1, abs(offset))
        let fade: CGFloat = max(0.25, 1 - 0.22 * abs(offset) * spread)
        let visible: CGFloat = isFine ? max(0, (zoom - 0.7) / 0.3) : 1 - zoom
        // The two scales of a zoom share the number in the window, so only the active one draws it.
        let part: CGFloat = centred ? (active ? 1 : 0) : visible
        return content
            .scaleEffect(scale)
            .offset(x: offset * (spread - 1) * slot)
            .opacity(Double(fade * part))
    }
}

/// Whether the tip about the fine steps still has to be shown, and what to do once it has been.
struct FineTip {
    var due = false
    var seen: @MainActor () -> Void = {}
}

private struct FineTipKey: EnvironmentKey {
    static var defaultValue: FineTip { FineTip() }
}

extension EnvironmentValues {
    var fineTip: FineTip {
        get { self[FineTipKey.self] }
        set { self[FineTipKey.self] = newValue }
    }
}

private let FineTipSpace = "fineTip"

/// Shown once, over a shot editor: explains the tap on the numbers of `aim` and `angle`, with one highlight around both.
private struct FineStepsTip: ViewModifier {
    let aim: FineSteps?
    let angle: FineSteps
    let enabled: Bool
    @Binding var shown: Bool
    @Environment(\.fineTip) private var tip

    func body(content: Content) -> some View {
        let targets = targets
        content
            .accessibilityHidden(!targets.isEmpty)
            .overlay(alignment: .topLeading) {
                if let first = targets.first {
                    FeatureTip(targets: targets,
                               highlight: targets.dropFirst().reduce(first.bounds) { $0.union($1.bounds) }.insetBy(dx: -6, dy: -6),
                               title: "Fine-tune aim and angle",
                               message: "Tap a selected number for finer control. Tap it again to go back to the default mode.",
                               done: tip.seen)
                }
            }
            .coordinateSpace(.named(FineTipSpace))
            .onChange(of: targets.isEmpty, initial: true) { _, none in shown = !none }
            .onDisappear { shown = false }
    }

    private var targets: [TipTarget] {
        guard enabled, tip.due, let aim else { return [] }
        return [target(aim, "aim"), target(angle, "angle")].compactMap { $0 }
    }

    private func target(_ steps: FineSteps, _ name: String) -> TipTarget? {
        guard let bounds = steps.number, !bounds.isEmpty else { return nil }
        return TipTarget(bounds: bounds, action: "Use \(steps.modeName("°")) for \(name)") {
            tip.seen()
            steps.on = true
        }
    }
}

extension View {
    /// The tip about the fine steps, over a shot editor with these sliders. `shown` tells the editor's back handler that
    /// the tip is up, because a page has one handler.
    func fineStepsTip(_ aim: FineSteps?, _ angle: FineSteps, enabled: Bool = true, shown: Binding<Bool>) -> some View {
        modifier(FineStepsTip(aim: aim, angle: angle, enabled: enabled, shown: shown))
    }
}
