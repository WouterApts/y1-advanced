import SwiftUI

let SideViewHeight: CGFloat = 42
/// Keeps a long custom bag summary from crowding out the name.
private let BagFrameMaxWidth: CGFloat = 172
/// The most two lines of the name take, when a size allows it.
private let NameCap: CGFloat = 52
/// The smallest size at which one line still comes before two. Two lines within NameCap can be a step larger.
private let OneLineLeast: CGFloat = 21

/// Level with the title. The court's width follows from its sport.
private let HomeCourtHeight: CGFloat = 67
private let HomeCourtInset: CGFloat = 3
/// The least white space between the name and the court. A name that would come closer takes a smaller size.
private let HomeCourtGap: CGFloat = 18

/// A step smaller than the drill cards' dots, for the smaller court.
private let HomeDotRadius: CGFloat = 3.5

/// The selected drill on Home, below the training context: the name, where the bag stands level with the foot of the
/// landing court on their right, then a full-width line under all three. That line holds a quick shot's settings, or the
/// Dynamic tag and the drill's tags.
struct SelectionSummary: View {
    let selection: Selection
    @Environment(\.cardSettings) private var settings

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            SelectedLine(training: selection.training)
            if let training = selection.training, training.size == 0 {
                EmptyTrainingRow(training: training)
            } else {
                let source = selection.drill ?? selection.preset?.cardDrill()
                let spots = source.map { cardLandingSpots($0, selection.preset) } ?? []
                let sport = selection.customBag?.sport ?? selection.placement.sport
                let sideView = settings.bagStyle == .Graphic && selection.customBag == nil && selection.placement.x == 0
                SelectionLayout(courtWidth: HomeCourtHeight * LandingCourt.aspect(sport)) {
                    VStack(alignment: .leading, spacing: 0) {
                        SelectionName(name: selection.name)
                            .frame(maxWidth: .infinity, alignment: .leading)
                        Spacer(minLength: 0)
                        HStack(alignment: sideView ? .bottom : .center, spacing: 10) {
                            FramedBagLine(selection: selection)
                            if let balls = selection.balls { BallLimitTag(balls: balls).fixedSize() }
                        }
                        .padding(.top, sideView ? 22 : 6)
                        if let note = selection.note { Caption(note).padding(.top, 4) }
                    }
                    VStack(alignment: .leading, spacing: 0) {
                        if let mode = selection.runMode {
                            SelectionStats(stats: selection.stats, mode: mode)
                        } else if selection.randomized || !selection.tags.isEmpty {
                            DrillTagsRow(dynamic: selection.randomized, tags: selection.tags)
                        }
                    }
                    LandingCourt(spots: spots, sport: sport, dotRadius: HomeDotRadius)
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// The court beside the name and bag line, and the settings or tags below all three, the full width.
private struct SelectionLayout: Layout {
    let courtWidth: CGFloat

    private func arrange(_ width: CGFloat, _ views: Subviews, at origin: CGPoint? = nil) -> CGFloat {
        let textWidth = max(0, width - courtWidth - HomeCourtGap)
        let details = ProposedViewSize(width: textWidth, height: nil)
        let footer = ProposedViewSize(width: width, height: nil)
        let top = max(HomeCourtHeight + HomeCourtInset, views[0].sizeThatFits(details).height)
        let bottom = views[1].sizeThatFits(footer).height
        let height = top + (bottom > 0 ? 9 + bottom : 0)
        if let origin {
            // The full height puts the bag line at the foot, level with the court.
            views[0].place(at: origin, proposal: ProposedViewSize(width: textWidth, height: top))
            views[1].place(at: CGPoint(x: origin.x, y: origin.y + height - bottom), proposal: footer)
            // The court starts at the top of the title's capitals.
            views[2].place(at: CGPoint(x: origin.x + width, y: origin.y + HomeCourtInset), anchor: .topTrailing,
                           proposal: ProposedViewSize(width: courtWidth, height: HomeCourtHeight))
        }
        return height
    }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout Void) -> CGSize {
        let width = proposal.replacingUnspecifiedDimensions().width
        return CGSize(width: width, height: arrange(width, subviews))
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout Void) {
        _ = arrange(bounds.width, subviews, at: bounds.origin)
    }
}

/// Where the bag stands. A custom or off-centre position shows the small court with the bag and its aim. A centred one is
/// in the style chosen in Settings: the side view on its own, or the written line on a light grey ground.
private struct FramedBagLine: View {
    let selection: Selection
    @Environment(\.palette) private var palette
    @Environment(\.cardSettings) private var settings

    var body: some View {
        if selection.customBag != nil || selection.placement.x != 0 {
            BagCourt(position: selection.placement, customBag: selection.customBag)
                .frame(maxWidth: BagFrameMaxWidth, alignment: .leading).frame(height: SideViewHeight)
        } else if settings.bagStyle == .Graphic {
            BagPositionLine(position: selection.placement, customBag: nil, style: settings.bagStyle)
        } else {
            BagPositionLine(position: selection.placement, customBag: selection.customBag, style: settings.bagStyle)
                .padding(8)
                .background(RoundedRectangle(cornerRadius: Radius.small).fill(palette.onSurfaceVariant.opacity(0.06)))
                .frame(maxWidth: BagFrameMaxWidth, alignment: .leading)
        }
    }
}

/// Prefer two whole lines within NameCap, allowing a third line for long names.
private struct SelectionName: View {
    let name: String
    @State private var width: CGFloat = 0

    var body: some View {
        let (style, lines) = width > 0 ? fitName(width) : (Typo.selectionNames.first!, 2)
        Text(name).textStyle(style).lineLimit(lines).truncationMode(.tail)
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity, alignment: .leading)
            .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 }
    }

    private func fitName(_ width: CGFloat) -> (TextStyle, Int) {
        let styles = Typo.selectionNames
        func layout(_ style: TextStyle, _ lines: Int) -> MeasuredText { measureText(name, style, width: width, maxLines: lines) }
        func whole(_ m: MeasuredText) -> Bool { !m.overflow && m.breaksBetweenWords(name) }
        let small = styles.filter { $0.size <= Typo.drillNames.first!.size }
        let least = small.first { let m = layout($0, 2); return whole(m) && m.height <= NameCap }
            ?? small.first { whole(layout($0, 2)) }
            ?? small.first { !layout($0, 2).overflow }
        if let least {
            // One line at a slightly smaller size comes before two lines, so a name does not wrap for a few pixels.
            if let one = styles.first(where: { $0.size >= OneLineLeast && !layout($0, 1).overflow }) { return (one, 1) }
            return (styles.first { let m = layout($0, 2); return whole(m) && m.height <= NameCap } ?? least, 2)
        }
        return (small.first { !layout($0, 3).overflow } ?? small.last!, 3)
    }
}

/// The tags, after the ones that always show: a quick shot's mode first, then the ball limit and Dynamic.
struct DrillTagsRow: View {
    let dynamic: Bool
    let tags: [String]
    var balls: Int? = nil
    var mode: RunMode? = nil
    var expanded = false
    var lines = 1

    var body: some View {
        let leadingWidth = (mode.map { textWidth($0.label, Typo.labelSmall) + 16 } ?? 0)
            + (balls.map { textWidth("\($0)", NumberStyle.badge) + 30 + TagLineGap } ?? 0)
            + (dynamic ? textWidth("Dynamic", Typo.labelSmall) + 32 + TagLineGap : 0)
        TagLine(tags: tags, expanded: expanded, lines: lines, leadingWidth: leadingWidth) {
            if let mode { ModeTag(mode: mode) }
            if let balls { BallLimitTag(balls: balls) }
            if dynamic { DynamicTag() }
        }
    }
}

/// A quick shot's mode, such as Single or Sweep.
struct ModeTag: View {
    let mode: RunMode
    @Environment(\.palette) private var palette

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Radius.extraSmall)
        Text(mode.label).textStyle(Typo.labelSmall).foregroundStyle(palette.onSurface).lineLimit(1)
            .padding(.horizontal, 8).padding(.vertical, 3)
            .background(shape.fill(palette.surface))
            .overlay(shape.strokeBorder(palette.outline, lineWidth: 1))
            .accessibilityLabel("\(mode.label) pattern")
    }
}

struct BallLimitTag: View {
    let balls: Int
    @Environment(\.palette) private var palette

    var body: some View {
        HStack(spacing: 4) {
            Icon(.ball, size: 14).foregroundStyle(palette.onSurfaceVariant)
            Text("\(balls)").textStyle(NumberStyle.badge).foregroundStyle(palette.onSurface).lineLimit(1)
        }
        .padding(EdgeInsets(top: 2, leading: 5, bottom: 2, trailing: 7))
        .background(RoundedRectangle(cornerRadius: Radius.extraSmall).fill(palette.surfaceContainerHigh))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(balls) balls")
    }
}

struct DynamicTag: View {
    @Environment(\.palette) private var palette

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Radius.extraSmall)
        HStack(spacing: 4) {
            Icon(.shuffle, size: 14)
            Text("Dynamic").textStyle(Typo.labelSmall).lineLimit(1)
        }
        .foregroundStyle(palette.secondary)
        .padding(EdgeInsets(top: 3, leading: 6, bottom: 3, trailing: 8))
        .background(shape.fill(palette.secondaryContainer))
        .overlay(shape.strokeBorder(palette.secondary, lineWidth: 1))
    }
}

/// `next` is the target the Y1 feeds next, and `fed` is how many of its balls have gone. `played` are the targets done
/// in this pass.
struct TrailProgress: Equatable {
    var next: Int?
    var fed = 0
    var played: Set<Int> = []
    var feeding = false
}

struct TargetTrail: View {
    let targets: [TargetPreview]
    let dynamic: Bool
    var active: Int? = nil
    var progress: TrailProgress? = nil
    var popIn = false
    /// Told whether the targets are wider than their row, so it scrolls.
    var onScrollable: ((Bool) -> Void)? = nil
    /// Tapping a pill of a sequence edits that shot.
    var onEdit: ((Int) -> Void)? = nil
    @Environment(\.palette) private var palette

    var body: some View {
        let focus = progress?.next ?? active
        ScrollViewReader { proxy in
            HStack(spacing: 0) {
                if dynamic {
                    Icon(.shuffle).foregroundStyle(palette.secondary).accessibilityLabel("Dynamic, in random order")
                    Spacer().frame(width: 6)
                }
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: dynamic ? 5 : 3) {
                        ForEach(targets.indices, id: \.self) { i in
                            if !dynamic && i > 0 { TrailArrow().modifier(PopIn(index: i, enabled: popIn)) }
                            tappable(i, pill(i, targets[i])).id(i)
                        }
                    }
                    .padding(.horizontal, 2)
                    .padding(.vertical, 2)
                }
                .fixedSize(horizontal: false, vertical: true)
                .onScrollGeometryChange(for: Bool.self) { $0.contentSize.width > $0.containerSize.width + 0.5 } action: { _, new in
                    onScrollable?(new)
                }
            }
            .onChange(of: focus) { _, new in
                guard let new else { return }
                withAnimation { proxy.scrollTo(new, anchor: .center) }
            }
        }
    }

    @ViewBuilder private func tappable(_ i: Int, _ pill: some View) -> some View {
        if !dynamic, let onEdit {
            Button { onEdit(i) } label: { pill.contentShape(Capsule()) }
                .buttonStyle(CardPressStyle(scale: 0.92))
                .accessibilityHint("Edit shot \(i + 1)")
        } else {
            pill
        }
    }

    @ViewBuilder private func pill(_ i: Int, _ item: TargetPreview) -> some View {
        let next = progress != nil && i == progress?.next
        let played = progress?.played.contains(i) ?? false
        let previewing = progress == nil && i == active
        // In a session every badge keeps room for "3/3", so a rising count never moves the row.
        let ball: Int? = progress.map { next ? $0.fed : 0 }
        TargetPreviewChip(item: item, ball: ball, played: played)
            .overlay {
                if next { NextRing(pulsing: progress?.feeding ?? false) }
                else if previewing { Capsule().strokeBorder(palette.primary, lineWidth: 2) }
            }
            .modifier(PopIn(index: i, enabled: popIn))
            .accessibilityValue(next ? (ball.map { $0 > 0 && item.count > 1 ? "Next, ball \($0 + 1) of \(item.count)" : "Next" } ?? "Next")
                                : played ? "Played" : previewing ? "Playing in the preview" : "")
    }
}

private struct NextRing: View {
    let pulsing: Bool
    @State private var dim = false
    @Environment(\.palette) private var palette

    var body: some View {
        Capsule().strokeBorder(palette.primary.opacity(pulsing && dim ? 0.3 : 1), lineWidth: 2)
            .onAppear { if pulsing { withAnimation(.easeInOut(duration: 0.65).repeatForever(autoreverses: true)) { dim = true } } }
            .onChange(of: pulsing) { _, on in
                if on { withAnimation(.easeInOut(duration: 0.65).repeatForever(autoreverses: true)) { dim = true } }
                else { withAnimation(.default) { dim = false } }
            }
    }
}

/// The target pops up in turn when the trail first shows, the way the machine feeds them.
private struct PopIn: ViewModifier {
    let index: Int
    let enabled: Bool
    @State private var shown = false

    func body(content: Content) -> some View {
        if enabled {
            content
                .scaleEffect(shown ? 1 : 0.35)
                .opacity(shown ? 1 : 0)
                .onAppear {
                    withAnimation(.spring(response: 0.35, dampingFraction: 0.5).delay(0.05 + Double(index) * 0.035)) { shown = true }
                }
        } else {
            content
        }
    }
}

struct TrailArrow: View {
    @Environment(\.palette) private var palette

    var body: some View {
        Canvas { context, size in
            var p = Path()
            p.move(to: .zero); p.addLine(to: CGPoint(x: size.width, y: size.height / 2)); p.addLine(to: CGPoint(x: 0, y: size.height))
            p.closeSubpath()
            context.fill(p, with: .color(palette.onSurfaceVariant.opacity(0.6)))
        }
        .frame(width: 6, height: 8)
        .accessibilityHidden(true)
    }
}

/// A quiet line above the name: SELECTED in red capitals and, for a training, a red training icon and its name.
private struct SelectedLine: View {
    let training: TrainingContext?
    @Environment(\.palette) private var palette

    var body: some View {
        HStack(spacing: 0) {
            Text("SELECTED").textStyle(Typo.labelMedium.with { $0.weight = .bold; $0.tracking = 1.2 })
                .foregroundStyle(AdvancedRed).lineLimit(1)
            if let training {
                Text("\u{2002}·\u{2002}").textStyle(Typo.labelMedium).foregroundStyle(palette.onSurfaceVariant.opacity(0.7))
                Icon(.playlistPlay, size: 18).foregroundStyle(AdvancedRed).accessibilityLabel("Training")
                if training.size > 0 {
                    Text(training.name).textStyle(Typo.labelMedium.with { $0.weight = .semibold })
                        .foregroundStyle(palette.onSurface).lineLimit(1).padding(.leading, 4)
                }
            }
        }
        .padding(.bottom, 1)
    }
}

/// A training with no drills yet: its name, large, with a 0 drills tag.
private struct EmptyTrainingRow: View {
    let training: TrainingContext
    @Environment(\.palette) private var palette

    var body: some View {
        HStack(spacing: 10) {
            Text(training.name).textStyle(Typo.titleLarge).foregroundStyle(palette.onSurface).lineLimit(2)
            Text("0 drills").textStyle(NumberStyle.badge).foregroundStyle(palette.onSurfaceVariant).lineLimit(1)
                .padding(.horizontal, 7).padding(.vertical, 2)
                .background(RoundedRectangle(cornerRadius: Radius.extraSmall).fill(palette.surfaceContainerHigh))
        }
    }
}

struct TrainingProgressBar: View {
    let size: Int
    let current: Int
    let done: Set<Int>
    var doneColor: Color? = nil
    var currentColor: Color = AdvancedRed
    var trackColor: Color? = nil
    @Environment(\.palette) private var palette

    var body: some View {
        HStack(spacing: 3) {
            ForEach(0..<max(0, size), id: \.self) { i in
                Capsule().fill(i == current ? currentColor : done.contains(i) ? (doneColor ?? palette.success)
                               : (trackColor ?? palette.outlineVariant))
            }
        }
        .frame(height: 4)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Drill \(current + 1) of \(size)" + (done.isEmpty ? "" : ", \(done.count) played"))
    }
}

struct TargetPreviewChip: View {
    let item: TargetPreview
    var ball: Int? = nil
    var played = false
    @Environment(\.palette) private var palette

    var body: some View {
        let description = item.count > 1 ? "Target \(item.target), \(item.count) balls" : "Target \(item.target)"
        let fill = played ? palette.primary : palette.primaryContainer
        let ink = played ? palette.onPrimary : palette.onPrimaryContainer
        Group {
            if item.count <= 1 {
                Text("\(item.target)").textStyle(NumberStyle.pill).foregroundStyle(ink)
                    .frame(width: 30, height: 30)
                    .background(Circle().fill(fill))
            } else {
                HStack(spacing: 4) {
                    Text("\(item.target)").textStyle(NumberStyle.pill).foregroundStyle(ink)
                    let badgeWidth = ball == nil ? 22 : textWidth("\(item.count)/\(item.count)", NumberStyle.badge) + 10
                    Text(ball.map { $0 > 0 ? "\($0)/\(item.count)" : "\(item.count)×" } ?? "\(item.count)×")
                        .textStyle(NumberStyle.badge).foregroundStyle(ink)
                        // The row offers only the least width, and "2×" is a little wider: it would break into two lines.
                        .lineLimit(1).fixedSize()
                        .padding(.horizontal, 5)
                        .frame(minWidth: badgeWidth, minHeight: 22)
                        .background(Capsule().fill(played ? palette.onPrimary.opacity(0.24) : palette.surface))
                }
                .padding(.leading, 9).padding(.trailing, 4)
                .frame(height: 30)
                .background(Capsule().fill(fill))
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(description)
    }
}

/// The drill on the session screen: the top of a closed drill card, then below a short rule the targets, which follow
/// the drill's progress. Tapping the card opens the 3D preview and the bag setup.
struct SelectionCard: View {
    let selection: Selection
    /// Opens the 3D preview and the bag setup.
    var onClick: (() -> Void)? = nil
    var progress: TrailProgress? = nil
    /// Tapping a target of a sequence edits that shot.
    var onEditTarget: ((Int) -> Void)? = nil
    @Environment(\.palette) private var palette
    @Environment(\.cardSettings) private var settings

    var body: some View {
        let mark: DynamicMark? = selection.drill?.graph != nil ? DynamicMark.current : nil
        let green = palette.shotCourt(selection.customBag?.sport ?? selection.placement.sport).surface
        let edge = mark == .Tint ? palette.secondary.opacity(0.45) : palette.outlineVariant
        let source = selection.drill ?? selection.preset?.cardDrill()
        let spots = source.map { cardLandingSpots($0, selection.preset) } ?? []
        VStack(alignment: .leading, spacing: 0) {
            DrillCardHeader(name: selection.name, placement: selection.placement, customBag: selection.customBag, spots: spots,
                            sport: selection.customBag?.sport ?? selection.placement.sport,
                            stats: selection.targets.isEmpty ? selection.stats : [], tags: selection.tags, mark: mark,
                            mode: selection.runMode, balls: selection.balls, caption: selection.note)
            if !selection.targets.isEmpty || selection.randomized {
                Divider().overlay(palette.outlineVariant).padding(.top, SectionGap).padding(.horizontal, RuleInset)
                TargetTrail(targets: selection.targets, dynamic: selection.randomized, progress: progress, onEdit: onEditTarget)
                    .padding(.top, SectionGap)
            }
        }
        .padding(.horizontal, 12).padding(.vertical, 13)
        .background(DynamicMarkBackground(mark: mark, green: green, wash: palette.secondaryContainer,
                                          fromRight: settings.courtSide == .Left))
        .background(palette.surface)
        .clipShape(RoundedRectangle(cornerRadius: DrillCardRadius))
        .overlay(RoundedRectangle(cornerRadius: DrillCardRadius).strokeBorder(edge, lineWidth: 1))
        .contentShape(RoundedRectangle(cornerRadius: DrillCardRadius))
        .onTapGesture { onClick?() }
        .accessibilityAction(named: "Preview drill and bag setup") { onClick?() }
    }
}
