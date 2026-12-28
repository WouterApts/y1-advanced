import SwiftUI

let DrillCardRadius: CGFloat = 12
let CardHeaderGap: CGFloat = 12
let CardActionHeight: CGFloat = 48
let SectionGap: CGFloat = 10
let CardCourtWidth: CGFloat = 104
private let BagSideLineWidth: CGFloat = 132
/// How far the open card's rule stays clear of the card's sides, on top of the card's padding.
let RuleInset: CGFloat = 6
let InlinePreviewHeight: CGFloat = 190
private let CardPressScale: CGFloat = 0.98
let CardMillis = 220
let ArrivalHold = 900
let ArrivalFade = 1100
let DrillArrivalMillis = ArrivalHold + ArrivalFade
let ArrivalWash = 0.55
let BadgeOverhang: CGFloat = 7

/// The card's open and close animation: Compose's FastOutSlowIn over 220 ms.
let CardAnimation = Animation.fastOutSlowIn(duration: Double(CardMillis) / 1000)

/// A deleted card fades while the others close the gap. It starts once the dialog that asked has faded.
let DeleteAnimation = Animation.fastOutSlowIn(duration: 0.2).delay(0.1)

/// Tracks a card's press-down bop (65 ms down, 100 ms up, matching Android's `rememberPressScale`). Touch-down inside a
/// ScrollView waits 90 ms (matching Compose's `TapIndicationDelay`) so starting a scroll never shrinks the card, while a
/// confirmed tap always plays the crisp bop.
@MainActor
@Observable
final class CardPressState {
    private(set) var pressed = false
    @ObservationIgnored private var pressedAt: ContinuousClock.Instant?
    @ObservationIgnored private var pressDelayTask: Task<Void, Never>?
    @ObservationIgnored private var releaseTask: Task<Void, Never>?

    func setPressed(_ down: Bool) {
        if down {
            releaseTask?.cancel()
            releaseTask = nil
            guard !pressed, pressDelayTask == nil else { return }
            pressDelayTask = Task { @MainActor in
                try? await Task.sleep(for: .milliseconds(90))
                guard !Task.isCancelled else { return }
                pressDelayTask = nil
                pressedAt = .now
                pressed = true
            }
        } else {
            pressDelayTask?.cancel()
            pressDelayTask = nil
            guard pressed else { return }
            let start = pressedAt ?? .now
            releaseTask?.cancel()
            releaseTask = Task { @MainActor in
                try? await Task.sleep(until: start.advanced(by: .milliseconds(65)), clock: .continuous)
                guard !Task.isCancelled else { return }
                pressed = false
                pressedAt = nil
            }
        }
    }

    /// Runs a confirmed tap action and guarantees the press-bop plays cleanly.
    func performTap(_ action: () -> Void) {
        pressDelayTask?.cancel()
        pressDelayTask = nil
        if !pressed {
            pressedAt = .now
            pressed = true
            setPressed(false)
        }
        action()
    }

    func reset() {
        pressDelayTask?.cancel()
        pressDelayTask = nil
        releaseTask?.cancel()
        releaseTask = nil
        pressed = false
        pressedAt = nil
    }
}

/// Forwards a Button's pressed state to `CardPressState` without drawing a default highlight.
struct CardPressTracker: ButtonStyle {
    let press: CardPressState

    func makeBody(configuration: Configuration) -> some View {
        configuration.label.onChange(of: configuration.isPressed) { _, down in press.setPressed(down) }
    }
}

/// Keep the contents at their natural height as the visible portion grows down from the header.
private struct CardReveal: Layout {
    var fraction: CGFloat
    var animatableData: CGFloat {
        get { fraction }
        set { fraction = newValue }
    }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = proposal.width ?? 0
        guard let details = subviews.first else { return CGSize(width: width, height: 0) }
        let size = details.sizeThatFits(ProposedViewSize(width: proposal.width, height: nil))
        return CGSize(width: proposal.width ?? size.width, height: size.height * fraction)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        subviews.first?.place(at: bounds.origin, anchor: .topLeading,
                              proposal: ProposedViewSize(width: bounds.width, height: nil))
    }
}

/// One card for a drill, used on My Drills and in trainings. Only the first value of `arriving` counts. `selectedEdge`
/// draws a selected card's edge in the primary colour; VoiceOver hears `selectedLabel` either way.
struct DrillCard<Actions: View>: View {
    let drill: Drill
    let selected: Bool
    let expanded: Bool
    let toggle: () -> Void
    var preset: Preset? = nil
    var inlinePreview = false
    var selectedLabel = "Selected"
    var selectedEdge = true
    var toggleLabel: String? = nil
    var arriving = false
    var onLongClick: (() -> Void)? = nil
    var longClickLabel: String? = nil
    var balls: Int? = nil
    @ViewBuilder var actions: (Bool) -> Actions
    @State private var playing: PreviewVisit?
    @State private var arrival: Double = 0
    @State private var lift: CGFloat = 0
    @State private var retainDetails = false
    /// Whether the targets are wider than their row.
    @State private var trailScrolls = false
    @State private var press = CardPressState()
    @Environment(\.palette) private var palette
    @Environment(\.cardSettings) private var settings

    var body: some View {
        let dynamic = drill.graph != nil
        let single = drill.steps.isEmpty && !dynamic
        let shots = preset?.shots ?? (drill.shot.map { [$0] } ?? [])
        let stats = single ? shotStats(shots) : []
        let mode = single && shots.count == 1 ? shots[0].runMode : nil
        let targets = cardTargets(drill)
        let showTargets = stats.isEmpty && (!targets.isEmpty || dynamic)
        let name = drill.name.ifBlank("Untitled drill")
        let spots = cardLandingSpots(drill, preset)
        let sport = drill.sport
        let previewShown = inlinePreview && drill.runnable
        let active = expanded && previewShown ? playing.flatMap { playingIndex($0, targets, dynamic) } : nil
        let marked = selected && selectedEdge
        let borderWidth: CGFloat = marked ? 1.5 : 1
        let borderColor = marked ? palette.primary : palette.outlineVariant
        let mark: DynamicMark? = dynamic ? DynamicMark.current : nil
        let shape = RoundedRectangle(cornerRadius: DrillCardRadius)
        // On the parts without buttons of their own, so a hold that ends on Start can never also press it.
        let hold = ScrollSafeLongPress(enabled: onLongClick != nil) {
            press.reset()
            onLongClick?()
        }
        VStack(alignment: .leading, spacing: 0) {
            Button {
                press.performTap(toggle)
            } label: {
                DrillCardHeader(name: name, placement: drill.placement, customBag: drill.customBag,
                                spots: spots, sport: sport, stats: stats, tags: drill.tags, mark: mark, mode: mode, balls: balls,
                                expanded: expanded, tagNote: expanded && !showTargets ? drill.note : "")
                    .contentShape(Rectangle())
            }
            .buttonStyle(CardPressTracker(press: press))
            .gesture(hold)
            .accessibilityHint(toggleLabel ?? (expanded ? "Hide actions" : "Show actions"))
            .accessibilityValue(selected ? selectedLabel : "")
            .accessibilityAction(named: longClickLabel ?? "") { onLongClick?() }
            CardReveal(fraction: expanded ? 1 : 0) {
                if expanded || retainDetails {
                    VStack(alignment: .leading, spacing: 0) {
                        // Nothing else marks where the opened part begins.
                        Divider().overlay(palette.outlineVariant).padding(.top, SectionGap).padding(.horizontal, RuleInset)
                        if showTargets || previewShown {
                            VStack(spacing: SectionGap) {
                                if showTargets {
                                    // A line before the note only when targets are cut off there and the row scrolls.
                                    WithDrillNote(name: name, note: drill.note, separator: trailScrolls) {
                                        TargetTrail(targets: targets, dynamic: dynamic, active: active, popIn: true,
                                                    onScrollable: { trailScrolls = $0 })
                                            .gesture(hold)
                                    }
                                    .frame(maxWidth: .infinity, alignment: previewShown ? .leading : .center)
                                }
                                if previewShown {
                                    InlineDrillPreview(drill: drill, preset: preset) { playing = $0.visit }
                                        .contentShape(Rectangle())
                                        .gesture(hold)
                                }
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.top, SectionGap)
                        }
                        HStack(spacing: 6) { actions(previewShown) }
                            .frame(height: CardActionHeight)
                            .padding(.top, SectionGap)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .transition(.identity)
                }
            }
            .clipped()
            .allowsHitTesting(expanded)
            .accessibilityHidden(!expanded)
        }
        .padding(.horizontal, 12).padding(.vertical, 13)
        .background(DynamicMarkBackground(mark: mark, green: palette.shotCourt(sport).surface, wash: palette.secondaryContainer,
                                          fromRight: settings.courtSide == .Left))
        .background(palette.secondaryContainer.opacity(arrival * ArrivalWash))
        .background(palette.surface)
        .clipShape(shape)
        .overlay(shape.strokeBorder(mark == .Tint && !marked ? palette.secondary.opacity(0.45) : borderColor, lineWidth: borderWidth))
        .overlay(shape.strokeBorder(palette.secondary.opacity(arrival), lineWidth: 2))
        .shadow(color: .black.opacity(expanded ? 0.16 : 0), radius: expanded ? 4 : 0, y: expanded ? 2 : 0)
        .animation(CardAnimation, value: expanded)
        .geometryGroup()
        .scaleEffect(press.pressed ? CardPressScale : 1)
        .animation(.fastOutSlowIn(duration: press.pressed ? 0.065 : 0.1), value: press.pressed)
        .offset(y: lift)
        .task(id: expanded) {
            if expanded {
                retainDetails = true
            } else if retainDetails {
                do { try await Task.sleep(for: .milliseconds(CardMillis + 50)) } catch { return }
                retainDetails = false
                playing = nil
            }
        }
        .onDisappear { press.reset() }
        .modifier(ArrivalTimeline(arriving: arriving, arrival: $arrival, lift: $lift))
    }
}

func playingIndex(_ visit: PreviewVisit, _ targets: [TargetPreview], _ dynamic: Bool) -> Int? {
    dynamic ? targets.firstIndex { $0.target == visit.target.target } : visit.stepIndex
}

extension EnvironmentValues {
    /// Whether a long press has just opened the card's menu. The finger lifting must then not press anything on the card.
    @Entry var cardMenuOpen = false
}

struct LibraryDrillCard: View {
    let drill: Drill
    let selected: Bool
    let expanded: Bool
    let inlinePreview: Bool
    let toggle: () -> Void
    let edit: () -> Void
    let duplicate: () -> Void
    let start: (Int) -> Void
    let delete: () -> Void
    let addToTraining: () -> Void
    let collections: () -> Void
    var arriving = false
    @State private var menu = false
    @Environment(\.palette) private var palette

    var body: some View {
        let name = drill.name.ifBlank("Untitled drill")
        // Lifting the finger after a long press must not also open or close the card behind the dialog.
        DrillCard(drill: drill, selected: selected, expanded: expanded, toggle: { if !menu { toggle() } },
                  inlinePreview: inlinePreview, selectedLabel: "Selected for training", selectedEdge: false,
                  arriving: arriving, onLongClick: { menu = true }, longClickLabel: "More actions") { previewShown in
            DrillMenu(name: name, collections: collections, addToTraining: addToTraining, duplicate: duplicate, delete: delete)
            if !previewShown { DrillPreviewButton(drill: drill, start: start) }
            SecondaryButton(label: "Edit", action: edit, minHeight: CardActionHeight,
                            padding: EdgeInsets(top: 0, leading: 12, bottom: 0, trailing: 12), icon: .edit)
            ColouredButton(action: { start(Int.random(in: .min ... .max)) }, fill: palette.primary, content: palette.onPrimary,
                           padding: EdgeInsets(top: 0, leading: 12, bottom: 0, trailing: 12), minHeight: CardActionHeight,
                           fillWidth: true) {
                Icon(.play)
                Spacer().frame(width: 4)
                Text("Start").textStyle(Typo.labelLarge)
            }
            .disabled(!drill.runnable)
        }
        .environment(\.cardMenuOpen, menu)
        .cardActions(isPresented: $menu, name: name,
                     section: drill.graph != nil ? "Dynamic drill" : drill.shot != nil ? "Quick Shot" : "Sequence drill", [
            CardAction(label: "Add to collection", icon: .createFolder, run: collections),
            CardAction(label: "Add to training", icon: .playlistAdd, run: addToTraining),
            CardAction(label: "Copy", icon: .copy, run: duplicate),
            CardAction(label: "Delete", icon: .trash, destructive: true, run: delete),
        ])
    }
}

/// The top of a closed drill card: the court with each bounce, and beside it the name over the bag's position, a quick
/// shot's stats and the tags. The session screen also uses this header.
struct DrillCardHeader: View {
    let name: String
    let placement: BagPosition
    let customBag: CustomBagPosition?
    let spots: [LandingSpot]
    let sport: Sport
    let stats: [Detail]
    let tags: [String]
    let mark: DynamicMark?
    var mode: RunMode? = nil
    var balls: Int? = nil
    var caption: String? = nil
    var expanded = false
    /// Quick Shots have no target trail, so an open card's note goes beside the mode and tags.
    var tagNote = ""
    @State private var textWidth: CGFloat = 0
    @State private var closedRestHeight: CGFloat = 0
    @State private var eyebrowHeight: CGFloat = 0
    @Environment(\.cardSettings) private var settings

    var body: some View {
        let courtLeft = settings.courtSide == .Left
        let sideHeight = CardCourtWidth / LandingCourt.aspect(sport)
        let style = cardNameStyle(name, width: textWidth, room: sideHeight - closedRestHeight - eyebrowHeight)
        HStack(alignment: .top, spacing: CardHeaderGap) {
            if courtLeft { court(courtLeft, height: sideHeight) }
            VStack(alignment: .leading, spacing: 0) {
                Group {
                    if mark == .Eyebrow { DynamicEyebrow() }
                }
                .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { eyebrowHeight = $0 }
                Text(name).textStyle(style).lineLimit(2).truncationMode(.tail)
                    .fixedSize(horizontal: false, vertical: true)
                rest(open: expanded)
                    .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { if !expanded { closedRestHeight = $0 } }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { textWidth = $0 }
            if !courtLeft { court(courtLeft, height: sideHeight) }
        }
    }

    private func court(_ courtLeft: Bool, height: CGFloat) -> some View {
        // Explicit width and height + geometryGroup keep the 2D court Canvas locked to the card's press scale.
        LandingCourt(spots: spots, sport: sport)
            .frame(width: CardCourtWidth, height: height)
            .overlay(alignment: courtLeft ? .bottomLeading : .bottomTrailing) {
                if mark == .CourtBadge {
                    DynamicBadge().offset(x: courtLeft ? -BadgeOverhang : BadgeOverhang, y: BadgeOverhang)
                }
            }
            .geometryGroup()
    }

    private func rest(open: Bool) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            BagPositionLine(position: placement, customBag: customBag, style: settings.bagStyle).padding(.top, 4)
            if !stats.isEmpty { StatsRow(stats: stats, fit: true).padding(.top, SectionGap) }
            if let caption { Caption(caption).padding(.top, 4) }
            if mode != nil || balls != nil || mark == .Tag || !tags.isEmpty {
                // A quick shot's settings already take room, so its closed card keeps one row of tags.
                WithDrillNote(name: name, note: open ? tagNote : "") {
                    DrillTagsRow(dynamic: mark == .Tag, tags: tags, balls: balls, mode: mode, expanded: open,
                                 lines: stats.isEmpty ? 2 : 1)
                }
                .padding(.top, stats.isEmpty ? SectionGap : 8)
            }
        }
    }
}

/// The drill name styles and two steps smaller, so a two-line name can still shrink to end beside the court.
private let CardNameStyles = Typo.drillNames + [0.75, 0.7].map { Typo.drillNames[0].scaled($0) }
/// How many steps a name may shrink to end beside the court.
private let CardNameShrink = 2
/// Where a name that wraps at full size starts: 90 % of the full size.
private let CardNameWrapped = 2
/// Where a name still on two lines starts: 80 % of the full size.
private let CardNameTwoLines = 4

/// The card name's size: the largest drill name size that fits two lines, at most 90 % when it wraps and 80 % when it
/// still needs two lines, and up to two steps smaller when that lets the text end beside the court.
func cardNameStyle(_ name: String, width: CGFloat, room: CGFloat) -> TextStyle {
    guard width > 0 else { return Typo.drillNames[0] }
    func lines(_ i: Int) -> MeasuredText { measureText(name, CardNameStyles[i], width: width, maxLines: 2) }
    let last = Typo.drillNames.count - 1
    let fits = Typo.drillNames.indices.first { !lines($0).overflow } ?? last
    let wrapped = lines(fits).lineCount > 1 ? max(fits, CardNameWrapped) : fits
    let twoLines = lines(wrapped).lineCount > 1
    let start = twoLines ? max(wrapped, CardNameTwoLines) : wrapped
    let end = min(start + CardNameShrink, twoLines ? CardNameStyles.count - 1 : last)
    let chosen = (start...max(start, end)).first { lines($0).height <= room } ?? start
    return CardNameStyles[chosen]
}

/// A small green label above the name.
private struct DynamicEyebrow: View {
    @Environment(\.palette) private var palette

    var body: some View {
        HStack(spacing: 4) {
            Icon(.shuffle, size: 14)
            Text("DYNAMIC").textStyle(Typo.labelSmall.with { $0.tracking = 1.2; $0.weight = .semibold })
        }
        .foregroundStyle(palette.secondary)
        .padding(.bottom, 2)
    }
}

/// A green shuffle badge on the court's outer corner.
struct DynamicBadge: View {
    @Environment(\.palette) private var palette

    var body: some View {
        Icon(.shuffle, size: 17).foregroundStyle(.white)
            .frame(width: 24, height: 24)
            .background(Circle().fill(palette.secondary))
            .padding(2)
            .background(Circle().fill(.white))
            .accessibilityLabel("Dynamic")
    }
}

/// Where the bag stands, written out after the bag icon. With the graphic style a centred position shows as a small side
/// view instead, as tall as the written line. With `onClick`, tapping it opens the bag setup.
struct BagPositionLine: View {
    let position: BagPosition
    let customBag: CustomBagPosition?
    let style: BagStyle
    var onClick: (() -> Void)? = nil

    var body: some View {
        let height = Typo.titleSmall.lineHeight
        let content = Group {
            if style == .Graphic && customBag == nil && position.x == 0 {
                BagSideLine(position: position).frame(width: BagSideLineWidth, height: height)
            } else {
                BagLine(position: position, customBag: customBag, bag: inlineBagHeight(height))
            }
        }
        if let onClick {
            Button(action: onClick) { content.contentShape(Rectangle()) }
                .buttonStyle(.plain)
                .accessibilityHint("View bag setup")
        } else {
            content
        }
    }
}

/// Where the bag stands, written out on one line after a bag icon `bag` tall.
private struct BagLine: View {
    let position: BagPosition
    let customBag: CustomBagPosition?
    let bag: CGFloat
    @Environment(\.palette) private var palette

    var body: some View {
        HStack(spacing: 6) {
            BagIcon(width: bag * BagAspect, height: bag)
            Group {
                if let customBag { customBag.compactSummary(divider: palette.onSurfaceVariant.opacity(0.35)) }
                else { Text(position.description) }
            }
            .textStyle(Typo.titleSmall).foregroundStyle(palette.onSurfaceVariant).lineLimit(1)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Bag position: " + (customBag.map { "\($0.name), \($0.detailSummary)" } ?? position.description))
    }
}

private struct StatSize {
    let label: TextStyle
    let value: TextStyle
    let gap: CGFloat
}

// From the full size down to compact sizes so all five quick-shot parameters stay on one line even on narrow phones.
private let StatSizes = [
    StatSize(label: Typo.labelMedium, value: NumberStyle.small, gap: 14),
    StatSize(label: Typo.labelMedium.with { $0.size = 12; $0.lineHeight = 15 },
             value: NumberStyle.small.with { $0.size = 15; $0.lineHeight = 19 }, gap: 12),
    StatSize(label: Typo.labelMedium.with { $0.size = 11; $0.lineHeight = 14 },
             value: NumberStyle.small.with { $0.size = 14; $0.lineHeight = 18 }, gap: 10),
    StatSize(label: Typo.labelMedium.with { $0.size = 10; $0.lineHeight = 13 },
             value: NumberStyle.small.with { $0.size = 13; $0.lineHeight = 16 }, gap: 7),
    StatSize(label: Typo.labelMedium.with { $0.size = 9.5; $0.lineHeight = 12 },
             value: NumberStyle.small.with { $0.size = 12; $0.lineHeight = 15 }, gap: 5),
]
/// Two rows read better a step under the full size.
private let StatGridSize = 1

private struct Stat: View {
    let detail: Detail
    let size: StatSize
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(detail.name).textStyle(size.label).foregroundStyle(palette.onSurfaceVariant).lineLimit(1)
            Text(detail.value).textStyle(size.value).lineLimit(1)
        }
    }
}

/// A quick shot's settings, each label over its value. With `fit`, each setting takes its own width, in the largest
/// text that fits them all on one line; when even the smallest does not fit, they form two rows with aligned columns.
struct StatsRow: View {
    let stats: [Detail]
    @Environment(\.feedSeconds) private var feedSeconds
    private var shown: [Detail] { stats.map { $0.showingFeedSeconds(feedSeconds) } }
    var fit = false
    @State private var room: CGFloat = 0

    var body: some View {
        Group {
            if !fit {
                HStack(alignment: .top, spacing: 0) {
                    ForEach(shown, id: \.name) { Stat(detail: $0, size: StatSizes[0]).frame(maxWidth: .infinity, alignment: .leading) }
                }
            } else {
                fitted
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { room = $0 }
    }

    @ViewBuilder private var fitted: some View {
        let widths = StatSizes.map { size in shown.map { max(textWidth($0.name, size.label), textWidth($0.value, size.value)) } }
        let line = room <= 0 ? 0 : StatSizes.indices.first { i in
            widths[i].reduce(0, +) + StatSizes[i].gap * CGFloat(stats.count - 1) <= room
        }
        if let line {
            HStack(alignment: .top, spacing: StatSizes[line].gap) {
                ForEach(shown, id: \.name) { Stat(detail: $0, size: StatSizes[line]) }
            }
        } else {
            let size = StatSizes[StatGridSize]
            let columns = (stats.count + 1) / 2
            let columnWidths = (0..<columns).map { c in max(widths[StatGridSize][c], widths[StatGridSize].at(c + columns) ?? 0) }
            if columnWidths.reduce(0, +) + size.gap * CGFloat(columns - 1) <= room {
                VStack(alignment: .leading, spacing: 6) {
                    ForEach(0..<2, id: \.self) { row in
                        HStack(alignment: .top, spacing: size.gap) {
                            ForEach(0..<columns, id: \.self) { c in
                                if let detail = shown.at(row * columns + c) {
                                    Stat(detail: detail, size: size).frame(width: columnWidths[c], alignment: .leading)
                                }
                            }
                        }
                    }
                }
            } else {
                FlowLayout(spacing: size.gap, lineSpacing: 6) {
                    ForEach(shown, id: \.name) { Stat(detail: $0, size: size) }
                }
            }
        }
    }
}

/// Compact settings for Home, spread over the full row: at least 8 apart, at most 40, so on a phone the last setting
/// ends at the right edge. Keep each label and its value together if the settings wrap.
struct SelectionStats: View {
    let stats: [Detail]
    @Environment(\.feedSeconds) private var feedSeconds
    private var shown: [Detail] { stats.map { $0.showingFeedSeconds(feedSeconds) } }
    let mode: RunMode
    @Environment(\.palette) private var palette

    var body: some View {
        let size = StatSizes[StatGridSize]
        FlowLayout(spacing: 8, maxSpacing: 40) {
            ForEach(shown, id: \.name) { Stat(detail: $0, size: size) }
            VStack(alignment: .leading, spacing: 0) {
                Text("Mode").textStyle(size.label).foregroundStyle(palette.onSurfaceVariant).lineLimit(1)
                ModeTag(mode: mode).padding(.top, 3)
            }
        }
    }
}

struct DrillMenu: View {
    let name: String
    let collections: () -> Void
    let addToTraining: () -> Void
    let duplicate: () -> Void
    let delete: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        ActionMenu(label: "More actions for \(name)", tint: palette.onSurfaceVariant) {
            ActionMenuItem(label: "Add to collection", icon: .createFolder, action: collections)
            ActionMenuItem(label: "Add to training", icon: .playlistAdd, action: addToTraining)
            ActionMenuItem(label: "Copy", icon: .copy, action: duplicate)
            Divider()
            ActionMenuItem(label: "Delete", icon: .trash, destructive: true, action: delete)
        }
    }
}

struct DrillPreviewPanel: View {
    let drill: Drill
    let preset: Preset?
    let inlinePreview: Bool
    var previewHeight: CGFloat = InlinePreviewHeight
    var alignment: HorizontalAlignment = .leading
    var patternSeed: Int? = nil
    var showNote = false
    var showBag = false
    @State private var playing: PreviewVisit?
    @State private var trailScrolls = false
    @Environment(\.palette) private var palette

    var body: some View {
        let dynamic = drill.graph != nil
        let single = drill.steps.isEmpty && !dynamic
        let stats = single ? shotStats(preset?.shots ?? (drill.shot.map { [$0] } ?? [])) : []
        let targets = cardTargets(drill)
        let previewShown = inlinePreview && drill.runnable
        let active = previewShown ? playing.flatMap { playingIndex($0, targets, dynamic) } : nil
        let note = showNote ? drill.note : ""
        let hasHeader = drill.shot != nil || !stats.isEmpty || !targets.isEmpty || dynamic
        VStack(alignment: alignment, spacing: 0) {
            if hasHeader {
                WithDrillNote(name: drill.name.ifBlank("Untitled drill"), note: note,
                              separator: !targets.isEmpty && trailScrolls) {
                    if let mode = drill.shot?.runMode { SelectionStats(stats: stats, mode: mode) }
                    else if !stats.isEmpty { StatsRow(stats: stats) }
                    else if !targets.isEmpty || dynamic {
                        TargetTrail(targets: targets, dynamic: dynamic, active: active, onScrollable: { trailScrolls = $0 })
                    }
                }
            } else if !note.trimmed.isEmpty {
                HStack {
                    Spacer()
                    DrillNoteButton(name: drill.name.ifBlank("Untitled drill"), note: note)
                }
            }
            if previewShown {
                ZStack(alignment: .bottomLeading) {
                    InlineDrillPreview(drill: drill, preset: preset, height: previewHeight, patternSeed: patternSeed) { playing = $0.visit }
                    if showBag {
                        BagPositionLine(position: drill.placement, customBag: drill.customBag, style: .Text)
                            .padding(.horizontal, 8).padding(.vertical, 4)
                            .background(RoundedRectangle(cornerRadius: Radius.extraSmall, style: .continuous)
                                .fill(palette.surface.opacity(0.88)))
                            .padding(.leading, 10).padding(.bottom, 8).padding(.trailing, 10)
                    }
                }
                .padding(.top, SectionGap)
            } else if showBag {
                BagPositionLine(position: drill.placement, customBag: drill.customBag, style: .Text)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.top, SectionGap)
            }
        }
    }
}

struct InlineDrillPreview: View {
    let drill: Drill
    let preset: Preset?
    var height: CGFloat = InlinePreviewHeight
    var patternSeed: Int? = nil
    let onShot: (PreviewShot) -> Void
    @State private var endless: EndlessPreview?
    @State private var shots: [PreviewShot] = []
    @State private var loadedFor: Drill?
    @Environment(\.palette) private var palette

    var body: some View {
        // Keep the court backdrop immediately so the card reveals cleanly without a blank frame while shots load.
        ZStack {
            RoundedRectangle(cornerRadius: Radius.small).fill(palette.surfaceContainerLow)
            if !shots.isEmpty {
                PresetFlightCourt(shots: shots, bag: drill.placement, customBag: drill.customBag, compactHeight: true,
                                  horizontalOnly: true, next: endless?.next, onShot: onShot, cornerRadius: Radius.small,
                                  height: height)
            }
        }
        .frame(height: height)
        .onAppear(perform: load)
        .onChange(of: drill) { _, _ in load() }
    }

    private func load() {
        guard loadedFor != drill else { return }
        loadedFor = drill
        if let seed = patternSeed, drill.graph != nil {
            var random = KotlinRandom(seed: seed)
            endless = nil
            let loop = prepareTraining(drill, nil, seed: seed).drill
            shots = loop.map { drillPreviewShots($0, &random) } ?? []
            return
        }
        if let seed = patternSeed, let shot = drill.shot, shot.runMode.random {
            var random = KotlinRandom(seed: seed)
            let lanes = patternPreviewShots(shot, drill.placement, drill.customBag)
            let visits = randomVisits(shot.randomAims(), &random)
            shots = visits.flatMap { visit -> [PreviewShot] in
                guard let lane = lanes.first(where: { $0.aim == visit.aim }) else { return [] }
                return Array(repeating: lane, count: visit.count)
            }
            endless = nil
            return
        }
        let preview = endlessPreview(drill)
        endless = preview
        var random = KotlinRandom(seed: Int64.random(in: .min ... .max))
        shots = preview?.shots ?? cardPreviewShots(drill, preset, &random)
    }
}

/// Keeps the note button fixed at the trailing edge even when the content beside it scrolls.
struct WithDrillNote<Content: View>: View {
    let name: String
    let note: String
    var separator = false
    @ViewBuilder let content: () -> Content
    @Environment(\.palette) private var palette

    var body: some View {
        if note.trimmed.isEmpty {
            content()
        } else {
            HStack(spacing: 12) {
                content().frame(maxWidth: .infinity, alignment: .leading)
                if separator { Rectangle().fill(palette.outlineVariant).frame(width: 1, height: 30) }
                DrillNoteButton(name: name, note: note)
            }
        }
    }
}

/// Opens the drill's note. `floating` puts the button on a small raised disc, as over a 3D preview.
struct DrillNoteButton: View {
    let name: String
    let note: String
    var floating = false
    @State private var reading = false
    @Environment(\.palette) private var palette
    @Environment(\.cardMenuOpen) private var cardMenuOpen

    var body: some View {
        Button { if !cardMenuOpen { reading = true } } label: {
            Icon(.note).foregroundStyle(palette.onSurfaceVariant)
                .padding(floating ? 6 : 0)
                .background {
                    if floating { Circle().fill(palette.surface).shadow(color: .black.opacity(0.2), radius: 2, y: 1) }
                }
                .contentShape(Circle())
        }
        .buttonStyle(PressScaleStyle(scale: 0.92))
        .accessibilityLabel("View note for \(name)")
        .materialDialog(isPresented: $reading) {
            DrillNoteDialog(name: name, note: note) { reading = false }
        }
    }
}
