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

    var body: some View {
        let shown = ProgramLevels.supported(step)
        let aim: (Step) -> Void = { change(ShotGeometry.follow($0, bag, customBag)) }
        // Leaving the shot keeps what it shows, as Done does.
        func leave(_ then: () -> Void) {
            if shown != step { aim(shown) }
            then()
        }
        return ShotEditor(step: step, bag: bag, customBag: customBag, change: change) {
            PageTitle(title: title ?? "Edit Shot \(index)", back: close, titleBadge: { LiveTargetBadge(target: step.target) }) {
                if let onBag { BagPositionButton(bag: bag, select: onBag, customBag: customBag) }
            }
        } actions: {
            if let goTo, shots > 1 { ShotStrip(shots: shots, index: index) { i in leave { goTo(i) } } }
            ShotActionRow(removeLabel: removeLabel, remove: remove, copyLabel: "Copy shot", copy: copy,
                          testingShot: testingShot, test: { onTestShot(shown) }, done: { leave(close) })
        }
    }
}

/// One shot's 3D flight above its settings, between a `header` and `actions`. The session's Quick Edit uses it too.
struct ShotEditor<Header: View, Actions: View>: View {
    let step: Step
    let bag: BagPosition
    var customBag: CustomBagPosition? = nil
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
                VStack(spacing: 2) { ShotParameters(step: step, change: { change(ShotGeometry.follow($0, bag, customBag)) }) }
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
    let change: (Step) -> Void
    var onSliding: (String, Bool) -> Void = { _, _ in }
    @Environment(\.palette) private var palette

    var body: some View {
        let levels = ProgramLevels.self
        let shown = levels.supported(step)
        LevelSlider(label: "Speed", value: shown.speed, levels: Array(levels.speed), onSliding: { onSliding("Speed", $0) }) { v in
            change(step.with { $0.speed = v })
        }
        LevelSlider(label: "Aim", value: shown.heading, values: levels.aim, unit: "°", onSliding: { onSliding("Aim", $0) }) { v in
            change(step.with { $0.aim = v })
        }
        LevelSlider(label: "Angle", value: shown.angle, levels: levels.angle, unit: "°", onSliding: { onSliding("Angle", $0) }) { v in
            change(step.with { $0.angle = v })
        }
        LevelSlider(label: "Spin", value: shown.spin, levels: Array(levels.spin), onSliding: { onSliding("Spin", $0) }) { v in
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
        LevelSlider(label: "Feed", value: shown.feed, levels: Array(levels.feed), onSliding: { onSliding("Feed", $0) }) { v in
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

/// A scale of levels that scrolls under a highlighted slot; the level in the slot is the value.
struct LevelSlider: View {
    let label: String
    let value: Float
    let values: [Float]
    var unit = ""
    var enabled = true
    var onSliding: (Bool) -> Void = { _ in }
    let change: (Float) -> Void
    /// The fractional index at the centre of the window, read from the scroll offset, as Android's `position()`.
    @State private var position: CGFloat?
    /// A finger moves the scale or it coasts after a fling. The scale's own moves do not count, as on Android.
    @State private var scrolling = false
    /// Whether the scale has been put on the value since it appeared.
    @State private var placed = false
    @Environment(\.palette) private var palette
    @Environment(\.feedSeconds) private var feedSeconds

    init(label: String, value: Float, values: [Float], unit: String = "", enabled: Bool = true,
         onSliding: @escaping (Bool) -> Void = { _ in }, change: @escaping (Float) -> Void) {
        self.label = label; self.value = value; self.values = values; self.unit = unit; self.enabled = enabled
        self.onSliding = onSliding; self.change = change
    }

    init(label: String, value: Int, levels: [Int], unit: String = "", enabled: Bool = true,
         onSliding: @escaping (Bool) -> Void = { _ in }, change: @escaping (Int) -> Void) {
        self.init(label: label, value: Float(value), values: levels.map(Float.init), unit: unit, enabled: enabled,
                  onSliding: onSliding) {
            change(roundToInt($0))
        }
    }

    private var index: Int {
        values.firstIndex(of: value) ?? values.indices.min { abs(values[$0] - value) < abs(values[$1] - value) } ?? 0
    }

    /// The level in the middle of the window.
    private var centred: Int {
        guard let position, !values.isEmpty else { return index }
        return Int(position.rounded()).clamped(0, values.count - 1)
    }

    private var showsSeconds: Bool { feedSeconds && label == "Feed" }

    private func shown(_ raw: Float) -> Float { showsSeconds ? Float(ProgramLevels.seconds(Int(raw))) : raw }

    var body: some View {
        HStack(spacing: 0) {
            Text(label).textStyle(Typo.titleMedium).lineLimit(2).frame(width: LabelWidth - 6, alignment: .leading).padding(.trailing, 6)
            GeometryReader { geo in
                let slot = (geo.size.width / 5).clamped(48, 64)
                let at = position ?? CGFloat(index)
                ZStack {
                    RoundedRectangle(cornerRadius: Radius.medium).fill(palette.onSurface.opacity(0.065)).frame(height: 40)
                    RoundedRectangle(cornerRadius: Radius.small).fill(palette.primaryContainer).frame(width: slot, height: 48)
                    ScrollViewReader { proxy in
                        ScrollView(.horizontal, showsIndicators: false) {
                            // Not lazy, so every level has its exact place before the first scroll. The longest list
                            // has 19 levels.
                            HStack(spacing: 0) {
                                ForEach(values.indices, id: \.self) { i in
                                    levelItem(i, at: at, slot: slot, proxy: proxy).id(i)
                                }
                            }
                            .scrollTargetLayout()
                        }
                        .scrollDisabled(!enabled)
                        .contentMargins(.horizontal, (geo.size.width - slot) / 2, for: .scrollContent)
                        .scrollTargetBehavior(.viewAligned)
                        .onScrollGeometryChange(for: CGFloat.self) { geometry in
                            (geometry.contentOffset.x + geometry.contentInsets.leading) / slot
                        } action: { _, new in
                            // The first report means the scale has its size: start on the value without flashing
                            // the first item at full scale.
                            if !placed {
                                placed = true
                                Task { @MainActor in
                                    proxy.scrollTo(index, anchor: .center)
                                    position = CGFloat(index)
                                }
                            } else {
                                position = new
                            }
                        }
                        .onScrollPhaseChange { _, phase in
                            let moving = phase == .interacting || phase == .tracking || phase == .decelerating
                            guard moving != scrolling else { return }
                            scrolling = moving
                            onSliding(moving)
                            // Go back to the value if the caller kept the old one.
                            if !moving && centred != index { move(proxy, to: index) }
                        }
                        // A finger picks each level it passes, as Android's slider does.
                        .onChange(of: centred) { _, new in
                            guard scrolling, enabled, values[new] != value else { return }
                            tickHaptic()
                            change(values[new])
                        }
                        // Follow outside changes.
                        .onChange(of: value) { _, _ in if !scrolling && centred != index { move(proxy, to: index) } }
                        .onChange(of: geo.size.width) { _, _ in proxy.scrollTo(index, anchor: .center) }
                        .mask(LinearGradient(easedStops: [.init(color: .clear, location: 0), .init(color: .black, location: 0.2),
                                                     .init(color: .black, location: 0.8), .init(color: .clear, location: 1)],
                                             startPoint: .leading, endPoint: .trailing))
                    }
                }
            }
            .frame(height: 56)
            .blocksContentSwipeBack(enabled)
        }
        .padding(.vertical, 4)
        .opacity(enabled ? 1 : 0.42)
        .allowsHitTesting(enabled)
        .onDisappear { onSliding(false); placed = false }
        .accessibilityElement()
        .accessibilityLabel(label)
        .accessibilityValue(levelText(shown(value), showsSeconds ? "s" : unit))
        .accessibilityAdjustableAction { direction in
            guard enabled else { return }
            let next = direction == .increment ? index + 1 : index - 1
            if values.indices.contains(next) { change(values[next]) }
        }
    }

    /// One level on the scale. It is a separate function because the compiler cannot type-check the body in time with
    /// this inline.
    private func levelItem(_ i: Int, at: CGFloat, slot: CGFloat, proxy: ScrollViewProxy) -> some View {
        // As Android: full size in the middle, 0.6 from one slot away, fading with distance.
        let distance: CGFloat = abs(CGFloat(i) - at)
        let scale: CGFloat = 1 - 0.4 * min(1, distance)
        let fade: Double = Double(max(0.25, 1 - 0.22 * distance))
        let color: Color = i == centred ? palette.onPrimaryContainer : palette.onSurfaceVariant
        let shownValue = shown(values[i])
        let shownUnit = showsSeconds ? "s" : unit
        let style = sliderStyle(slot: slot, text: levelText(shownValue, shownUnit))
        return levelLabel(shownValue, shownUnit, style).textStyle(style)
            .foregroundStyle(color)
            .lineLimit(1).fixedSize()
            .frame(width: slot, height: 56)
            .contentShape(Rectangle())
            .onTapGesture { pick(i, proxy) }
            .scaleEffect(scale)
            .opacity(fade)
    }

    private func move(_ proxy: ScrollViewProxy, to i: Int) {
        withAnimation { proxy.scrollTo(i, anchor: .center) }
    }

    private func pick(_ i: Int, _ proxy: ScrollViewProxy) {
        guard enabled else { return }
        if values[i] != value { tickHaptic(); change(values[i]) }
        move(proxy, to: i)
    }
}
