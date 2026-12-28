import SwiftUI

private let ChanceIncrement = 5

/// The shot editor of a dynamic drill: shot settings and connections.
struct RandomShotDialog: View {
    let graph: RandomGraph
    let source: DrillState
    let step: Step
    let bag: BagPosition
    var customBag: CustomBagPosition? = nil
    var onBag: ((BagPosition, CustomBagPosition?) -> Void)? = nil
    let selectMember: (Step) -> Void
    let update: (RandomGraph) -> Void
    let remove: () -> Void
    let copyShot: (DrillState, Step) -> Void
    var onTestShot: (Step) -> Void = { _ in }
    var testingShot = false
    var active = true
    var tipShown: Binding<Bool> = .constant(false)
    var showConnections = false
    let close: (RandomGraph) -> Void

    @Environment(\.palette) private var palette
    @State private var activeSliders: [String: Bool] = [:]
    @State private var settledSource: DrillState?
    @State private var settledTitle: String?
    @State private var connections: Bool?
    @State private var extras: [String: Int]?
    @State private var chances: [(String, Int)]?
    @State private var showTotalError = false
    @State private var fineAim = FineSteps.aim()
    @State private var fineAngle = FineSteps.angle()

    var body: some View {
        let supported = ProgramLevels.supported(step)
        let grouped = source.members.count > 1
        let starting = source.id == graph.start?.id
        let title = [grouped ? "Edit Group" : "Edit Shot", graph.badge(source)].filter { !$0.isEmpty }.joined(separator: " ")
        // Keep group target names steady while a slider moves, and update them once it settles.
        let sliding = activeSliders.values.contains(true)
        let settled = !sliding || settledSource?.members.count != source.members.count
        let chipSource = settled ? source : (settledSource ?? source)
        let shownTitle = settled ? title : (settledTitle ?? title)
        let showingConnections = connections ?? showConnections
        let currentChances = chances ?? source.exits
        let currentExtras = extras ?? source.extraSeconds
        let total = currentChances.reduce(0) { $0 + $1.1 }
        VStack(spacing: 0) {
            PageTitle(title: shownTitle, back: { close(graph) }, titleBadge: {
                if grouped { Icon(.workspaces).foregroundStyle(palette.secondary) } else { LiveTargetBadge(target: step.target) }
            }) {
                HStack(spacing: 6) {
                    StartShotButton(starting: starting) { update(graph.with { $0.startId = source.id }) }
                    if let onBag { BagPositionButton(bag: bag, select: onBag, customBag: customBag) }
                }
            }
            SecondaryTabRow(labels: ["Shot settings", "Connections"], selected: showingConnections ? 1 : 0,
                            background: palette.surface) { index in
                if index == 1 { connections = true } else if total == 100 { connections = false } else { showTotalError = true }
            }
            if !showingConnections {
                FlightCourt(speed: supported.speed, angle: supported.angle, aim: supported.heading, spin: supported.spin, bag: bag,
                            customBag: customBag)
                if grouped {
                    // A slim row leaves room for Feed.
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(chipSource.members) { member in
                                MemberChip(label: "Target \(chipSource.memberNumber(member))", chosen: member.id == step.id) {
                                    if let current = source.members.first(where: { $0.id == member.id }) { selectMember(current) }
                                }
                            }
                        }
                        .padding(.horizontal, 20)
                    }
                    .frame(height: 40)
                    Divider().overlay(palette.outlineVariant)
                }
            }
            ScrollView {
                VStack(spacing: 0) {
                    if showingConnections {
                        ConnectionChances(graph: graph, source: source, chances: currentChances, extras: currentExtras) { id, percent in
                            var next = currentChances
                            if let i = next.firstIndex(where: { $0.0 == id }) { next[i].1 = percent } else { next.append((id, percent)) }
                            chances = next
                        } setExtra: { id, seconds in
                            var next = currentExtras
                            next[id] = seconds > 0 ? seconds : nil
                            extras = next
                        } unlink: { id in
                            var nextExtras = currentExtras
                            nextExtras[id] = nil
                            extras = nextExtras
                            var next = currentChances.filter { $0.0 != id }
                            if !next.contains(where: { $0.0 != source.id }) {
                                if let i = next.firstIndex(where: { $0.0 == source.id }) { next[i].1 = 100 } else { next.append((source.id, 100)) }
                            }
                            chances = next
                        }
                    } else {
                        ShotParameters(step: step, fineAim: fineAim, fineAngle: fineAngle, change: { changeShot($0) }) { slider, isSliding in
                            if isSliding && !sliding {
                                settledSource = source
                                settledTitle = title
                            }
                            activeSliders[slider] = isSliding
                        }
                        .id(step.id)
                    }
                }
                .padding(.horizontal, 20).padding(.vertical, 4)
            }
            .id(showingConnections)
            .frame(maxHeight: .infinity)
            Divider().overlay(palette.outlineVariant)
            if showingConnections {
                HStack {
                    Text("Total").textStyle(Typo.titleMedium).foregroundStyle(palette.onSurface)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    Text("\(total)%").textStyle(NumberStyle.medium).foregroundStyle(palette.onSurface)
                }
                .padding(.horizontal, 20).padding(.top, 12)
                PrimaryButton(label: "Done", action: { finish(supported: supported, chances: currentChances) }, icon: .check)
                    .padding(12)
            } else {
                ShotActionRow(removeLabel: "Remove shot", remove: remove, copyLabel: "Copy shot",
                              copy: { finish(supported: supported, chances: currentChances, copy: true) },
                              testingShot: testingShot, test: { onTestShot(supported) },
                              done: { finish(supported: supported, chances: currentChances) })
            }
        }
        .frame(maxWidth: 580)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(palette.surface)
        .fineStepsTip(fineAim, fineAngle, enabled: active && !showingConnections, shown: tipShown)
        .materialDialog(isPresented: $showTotalError) {
            AlertDialog(title: "Percentages must total 100%", text: { Text("The current total is \(total)%.") }) {
                TextButton("Edit percentages") { showTotalError = false }
            }
        }
        .onChange(of: source.id) {
            connections = nil
            chances = nil
            extras = nil
            activeSliders = [:]
        }
    }

    private func finish(supported: Step, chances: [(String, Int)], copy: Bool = false) {
        guard let validated = source.withRoutes(chances, extras ?? source.extraSeconds) else {
            showTotalError = true
            return
        }
        let showingConnections = connections ?? showConnections
        let next = !showingConnections && supported != step
            ? validated.with { $0.members = validated.members.map { $0.id == step.id ? ShotGeometry.follow(supported, bag, customBag) : $0 } }
            : validated
        if copy, let member = next.members.first(where: { $0.id == step.id }) {
            copyShot(next, member)
        } else {
            close(next == source ? graph : graph.replace(next))
        }
    }

    private func changeShot(_ next: Step) {
        update(graph.replace(source.with { s in
            s.members = source.members.map { $0.id == next.id ? ShotGeometry.follow(next, bag, customBag) : $0 }
        }))
    }
}

/// Material's filter chip, as the group's target picker uses it.
private struct MemberChip: View {
    let label: String
    let chosen: Bool
    let action: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: 8, style: .continuous)
        Button(action: action) {
            HStack(spacing: 6) {
                if chosen { Icon(.check, size: 16).foregroundStyle(palette.secondary) }
                Text(label).textStyle(Typo.materialLabel)
                    .oneLineButtonText()
                    .foregroundStyle(chosen ? palette.onSecondaryContainer : palette.onSurfaceVariant)
            }
            .padding(.leading, chosen ? 8 : 16).padding(.trailing, 16)
            .frame(height: 32)
            .background(shape.fill(chosen ? palette.secondaryContainer : .clear))
            .overlay(shape.strokeBorder(chosen ? palette.secondary : palette.outlineVariant, lineWidth: chosen ? 2 : 1))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(chosen ? .isSelected : [])
    }
}

/// Only the flag shows. The dynamic drill guide says what it means.
private struct StartShotButton: View {
    let starting: Bool
    let select: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Radius.small, style: .continuous)
        if starting {
            Icon(.flag, size: 20).foregroundStyle(palette.secondary)
                .frame(width: 40, height: 40)
                .background(shape.fill(palette.secondaryContainer))
                .overlay(shape.strokeBorder(palette.secondary, lineWidth: 1.5))
                .accessibilityElement(children: .ignore)
                .accessibilityLabel("Starting shot")
                .accessibilityValue("Active")
        } else {
            GreyButton(action: select, radius: Radius.small, padding: EdgeInsets(), minHeight: 40) {
                Icon(.flagOutlined, size: 20).foregroundStyle(palette.onSurface).frame(width: 40, height: 40)
            }
            .accessibilityLabel("Set as starting shot")
            .accessibilityValue("Not starting shot")
        }
    }
}

private struct ConnectionChances: View {
    let graph: RandomGraph
    let source: DrillState
    let chances: [(String, Int)]
    let extras: [String: Int]
    let set: (String, Int) -> Void
    let setExtra: (String, Int) -> Void
    @State private var visibility: [String: Bool] = [:]
    let unlink: (String) -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let destinations = [source] + graph.states.filter { state in state.id != source.id && chances.contains { $0.0 == state.id } }
        VStack(spacing: 0) {
            ForEach(destinations) { destination in
                let repeating = destination.id == source.id
                let name = repeating ? "Repeat" : graph.shotName(destination)
                let percent = chances.first { $0.0 == destination.id }?.1 ?? 0
                let seconds = extras[destination.id] ?? 0
                let visible = visibility[destination.id] ?? (seconds > 0)
                VStack(spacing: 0) {
                    HStack(spacing: 0) {
                        Button {
                            withAnimation(.easeInOut(duration: 0.16)) { visibility[destination.id] = !visible }
                        } label: {
                            HStack(spacing: 10) {
                                Icon(repeating ? .replay : .arrowForward, size: 20).foregroundStyle(palette.onSurfaceVariant)
                                Text(name).textStyle(Typo.titleMedium).foregroundStyle(palette.onSurface)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                Text("\(percent)%").textStyle(NumberStyle.medium).foregroundStyle(palette.onSurface)
                            }
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityValue(seconds > 0 ? "Plus \(seconds) seconds" : "No extra time")
                        if !repeating {
                            IconButton(.linkOff, "Disconnect \(name)", tint: palette.primary) { unlink(destination.id) }
                        }
                    }
                    .frame(minHeight: 48)
                    ChanceSlider(value: percent, label: "Chance for \(name)") { set(destination.id, $0) }
                    if visible && !destination.members.isEmpty {
                        ExtraTime(destination: destination, name: name, seconds: seconds) { setExtra(destination.id, $0) }
                            .transition(.asymmetric(insertion: .opacity.animation(.easeOut(duration: 0.12).delay(0.04)),
                                                    removal: .opacity.animation(.easeOut(duration: 0.08))))
                    }
                    Divider().overlay(palette.outlineVariant)
                }
            }
            ConnectionTip(icon: .info, text: "Long-press a node on the board and drag to another node to connect.")
            ConnectionTip(icon: .timerOutlined, text: "Tap a connection to add time before its shot, such as time to recover after a lob.",
                          top: 10)
        }
    }
}

private struct ConnectionTip: View {
    let icon: AppIcon
    let text: String
    var top: CGFloat = 14
    @Environment(\.palette) private var palette

    var body: some View {
        HStack(spacing: 10) {
            Icon(icon, size: 18).foregroundStyle(palette.onSurfaceVariant)
            Caption(text).frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.top, top)
    }
}

/// Seconds added before `destination`'s shot when it follows this one, with the time between balls that gives.
private struct ExtraTime: View {
    let destination: DrillState
    let name: String
    let seconds: Int
    let change: (Int) -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let feeds = destination.members.map { $0.feed.clamped(to: ProgramLevels.feed) }
        let most = min(ProgramLevels.extraSeconds.upperBound, ProgramLevels.longestTiming - (10 - (feeds.max() ?? 1))).atLeast(0)
        let between = feeds.map { ProgramLevels.timing($0, extra: seconds) + 2 }
        let value = seconds == 0 ? "0\(SecondsUnit)" : "+\(seconds)\(SecondsUnit)"
        HStack(spacing: 0) {
            VStack(alignment: .leading, spacing: 0) {
                Text("Extra time").textStyle(Typo.bodyLarge).foregroundStyle(palette.onSurface)
                Caption("\(span(between))\(SecondsUnit) between balls")
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.leading, 30).padding(.trailing, 10)
            .accessibilityElement(children: .combine)
            IconButton(.remove, "Less extra time before \(name)", tint: seconds > 0 ? palette.onSurface : palette.onSurface.opacity(0.38)) {
                change(seconds - 1)
            }
            .disabled(seconds <= 0)
            Text(value).textStyle(NumberStyle.medium).foregroundStyle(palette.onSurface)
                .frame(minWidth: 44).multilineTextAlignment(.center)
            IconButton(.add, "More extra time before \(name)", tint: seconds < most ? palette.onSurface : palette.onSurface.opacity(0.38)) {
                change(seconds + 1)
            }
            .disabled(seconds >= most)
        }
        .padding(.bottom, 4)
    }
}

/// Connection chance slider (0–100% in 5% steps). Slightly inset from the horizontal margins so 0% and 100% stay
/// clear of phone cases and bezel gestures, while its full-width tap-and-drag track snaps immediately to the finger.
private struct ChanceSlider: View {
    let value: Int
    let label: String
    let change: (Int) -> Void
    @Environment(\.palette) private var palette
    @GestureState private var dragging = false

    private static let trackInset: CGFloat = 10
    private static let thumbWidth: CGFloat = 34
    private static let thumbHeight: CGFloat = 26
    private static let trackHeight: CGFloat = 6

    var body: some View {
        GeometryReader { geo in
            let inset = Self.trackInset + Self.thumbWidth / 2
            let span = max(1, geo.size.width - 2 * inset)
            let fraction = CGFloat(value.clamped(0, 100)) / 100
            let thumbX = inset + span * fraction
            let trackWidth = max(0, geo.size.width - 2 * Self.trackInset)
            ZStack(alignment: .leading) {
                Capsule()
                    .fill(palette.surfaceContainerHighest)
                    .frame(width: trackWidth, height: Self.trackHeight)
                    .offset(x: Self.trackInset)
                Capsule()
                    .fill(palette.secondary)
                    .frame(width: max(0, thumbX - Self.trackInset), height: Self.trackHeight)
                    .offset(x: Self.trackInset)
                Capsule()
                    .fill(.white)
                    .overlay(Capsule().strokeBorder(palette.outlineVariant.opacity(0.65), lineWidth: 0.75))
                    .shadow(color: .black.opacity(dragging ? 0.22 : 0.16), radius: dragging ? 4 : 3, y: 1.5)
                    .frame(width: Self.thumbWidth, height: Self.thumbHeight)
                    .scaleEffect(dragging ? 1.07 : 1)
                    .animation(.easeOut(duration: 0.1), value: dragging)
                    .position(x: thumbX, y: geo.size.height / 2)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .contentShape(Rectangle())
            .gesture(DragGesture(minimumDistance: 0)
                .updating($dragging) { _, state, _ in state = true }
                .onChanged { drag in
                    let pct = ((drag.location.x - inset) / span).clamped(0, 1) * 100
                    let snapped = (Int((pct / Double(ChanceIncrement)).rounded()) * ChanceIncrement).clamped(0, 100)
                    if snapped != value {
                        tickHaptic()
                        change(snapped)
                    }
                })
        }
        .frame(height: 44)
        .blocksContentSwipeBack()
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(label)
        .accessibilityValue("\(value)%")
        .accessibilityAdjustableAction { direction in
            switch direction {
            case .increment: change(min(100, value + ChanceIncrement))
            case .decrement: change(max(0, value - ChanceIncrement))
            @unknown default: break
            }
        }
    }
}
