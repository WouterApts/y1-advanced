import SwiftUI

/// Both drill editors set their names a little smaller, with room before the preview and bag buttons.
let EditorTitleScale: CGFloat = 0.9
let EditorTitleGap: CGFloat = 16

/// One Y1 program holds 25 visits on a full-size Bluetooth packet.
let MaxSequenceSteps = RandomGraph.LoopLength

/// The coordinate space the editors use to follow a finger dragged from a court target.
let EditorSpace = "editor"
private let PaneSpace = "drillEditorPane"

/// The court and the expandable panel shared by the Sequence and Drill pattern editors. Dragging the panel's header,
/// or tapping it, slides the panel over the court; the court keeps its place and is clipped.
struct DrillEditorPane<Actions: View, Court: View, Content: View>: View {
    @Binding var expanded: Bool
    let title: String
    let expandLabel: String
    var leading: AnyView? = nil
    var contentInset: CGFloat = 16
    var aspect: CGFloat = CourtAspect
    @ViewBuilder let actions: () -> Actions
    @ViewBuilder let court: () -> Court
    /// Gets the height of court still showing, so a list can size its rows as if the panel were open.
    @ViewBuilder let content: (CGFloat) -> Content
    @Environment(\.palette) private var palette
    @State private var dragged: CGFloat?
    @State private var dragBase: CGFloat?

    var body: some View {
        GeometryReader { geo in
            let contentWidth = max(geo.size.width - 32, 0)
            let wide = contentWidth > geo.size.height
            let extent = wide ? geo.size.width / 2 : min(geo.size.height / 2, min(contentWidth, 460) / aspect)
            let visible = min(max(dragged ?? (expanded ? 0 : extent), 0), extent)
            ZStack(alignment: .topLeading) {
                // Keep the court mounted at its full size and clip the covered part, so it never pops in/out or
                // re-layouts its targets while the panel slides over it.
                court()
                    .frame(width: wide ? extent : geo.size.width, height: wide ? geo.size.height : extent)
                    .frame(width: wide ? visible : geo.size.width, height: wide ? geo.size.height : visible,
                           alignment: .topLeading)
                    .clipped()
                    .allowsHitTesting(visible > 0)
                    .accessibilityHidden(visible <= 0)
                VStack(spacing: 0) {
                    header(wide: wide, extent: extent)
                    content(wide ? 0 : extent - visible)
                        .padding(.horizontal, contentInset)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
                }
                .background(palette.sequencePanel)
                .padding(wide ? .leading : .top, visible)
            }
            .coordinateSpace(name: PaneSpace)
        }
    }

    private func header(wide: Bool, extent: CGFloat) -> some View {
        let label = expanded ? "Show court" : expandLabel
        return HStack(spacing: 0) {
            HStack(spacing: 0) {
                leading
                Text(title).textStyle(Typo.titleLarge).foregroundStyle(palette.onSurface).lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Capsule().fill(palette.outline)
                .frame(width: wide ? 5 : 40, height: wide ? 26 : 5)
                .padding(.horizontal, leading == nil ? 8 : 4)
            // Equal side widths keep the handle centred as the controls change.
            actions().frame(maxWidth: .infinity, alignment: .trailing)
        }
        .padding(.horizontal, leading != nil ? 4 : 16)
        .frame(minHeight: 48)
        .contentShape(Rectangle())
        .onTapGesture { toggle() }
        // Measure translation in the stationary outer pane so moving the header never feeds back into the gesture.
        .gesture(DragGesture(minimumDistance: 6, coordinateSpace: .named(PaneSpace))
            .onChanged { value in
                let base = dragBase ?? (expanded ? 0 : extent)
                if dragBase == nil { dragBase = base }
                let delta = wide ? value.translation.width : value.translation.height
                dragged = min(max(base + delta, 0), extent)
            }
            .onEnded { value in
                let base = dragBase ?? (expanded ? 0 : extent)
                let delta = wide ? value.translation.width : value.translation.height
                let speed = wide ? value.velocity.width : value.velocity.height
                let end = min(max(base + delta, 0), extent)
                // Match Android's AnchoredDraggable: fling past 180 pt/s, or drag past 40% of the travel.
                let open: Bool
                if abs(speed) >= 180 {
                    open = speed < 0
                } else if expanded {
                    open = end < extent * 0.4
                } else {
                    open = end < extent * 0.6
                }
                dragBase = nil
                withAnimation(.fastOutSlowIn(duration: 0.22)) {
                    expanded = open
                    dragged = nil
                }
            })
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isButton)
        .accessibilityHint(label)
        .accessibilityValue(expanded ? "Expanded" : "Collapsed")
        .accessibilityAction { toggle() }
    }

    private func toggle() {
        dragBase = nil
        withAnimation(.fastOutSlowIn(duration: 0.22)) {
            dragged = nil
            expanded.toggle()
        }
    }
}

private let CourtWidth = 2 * CGFloat(TennisCourt.halfWidth)
private let RunOffSide: CGFloat = 0.47
private let RunOffBack: CGFloat = 0.75
private let SinglesInset: CGFloat = 1.37
let CourtAspect = (CourtWidth + 2 * RunOffSide) / (CGFloat(TennisCourt.half) + RunOffBack)
// The outer columns stand on the singles sidelines.
private let ColumnFractions = (0..<CourtPosition.columns).map { 0.1245 + CGFloat($0) * 0.1878 }

private let PadelWidth = 2 * CGFloat(PadelCourt.halfWidth)
private let PadelRunOff: CGFloat = 0.35
private let PadelAspect = (PadelWidth + 2 * PadelRunOff) / (CGFloat(PadelCourt.half) + PadelRunOff)
// Columns are 2 m apart, and the outer ones are 1 m from the side glass.
private let PadelColumnFractions = (0..<CourtPosition.columns).map { 0.1 + CGFloat($0) * 0.2 }

private let PickleballWidth = 2 * CGFloat(PickleballCourt.halfWidth)
private let PickleballRunOff: CGFloat = 0.35
private let PickleballAspect = (PickleballWidth + 2 * PickleballRunOff) / (CGFloat(PickleballCourt.half) + PickleballRunOff)

func courtAspect(_ sport: Sport) -> CGFloat {
    switch sport {
    case .Tennis: CourtAspect
    case .Padel: PadelAspect
    case .Pickleball: PickleballAspect
    }
}

/// A finger dragged from one of the court's targets, in the `EditorSpace` coordinate space.
struct TargetDrag {
    var moved: (Int, CGPoint) -> Void
    var dropped: (Int) -> Void
    var cancelled: () -> Void = {}
}

/// The editors' flat court with its fifteen numbered targets. A tap on a target within reach adds it.
struct TargetCourt: View {
    let steps: [Step]
    var sport: Sport = .Tennis
    var reachable: Set<Int> = Set(1...15)
    var drag: TargetDrag? = nil
    let add: (Int) -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let padel = sport == .Padel
        let colours = palette.shotCourt(sport)
        let pickleball = sport == .Pickleball
        let width = pickleball ? PickleballWidth : (padel ? PadelWidth : CourtWidth)
        let depth = CGFloat(ShotGeometry.courtHalf(sport))
        let runOffSide = pickleball ? PickleballRunOff : (padel ? PadelRunOff : RunOffSide)
        let runOffBack = pickleball ? PickleballRunOff : (padel ? PadelRunOff : RunOffBack)
        let columns = sport == .Tennis ? ColumnFractions : PadelColumnFractions
        let bounds = CourtPosition.bounds(sport).map { CGFloat($0) }
        let rowCentres = CourtPosition.all.filter { $0.column == 0 }.map { CGFloat($0.depthCentre(sport)) }
        GeometryReader { geo in
            let maxCourtWidth = min(geo.size.width, 460)
            let metre = min(maxCourtWidth / (width + 2 * runOffSide), geo.size.height / (depth + runOffBack))
            let courtWidth = metre * width
            let courtLeft = (geo.size.width - courtWidth) / 2
            let courtSpan = metre * (width + 2 * runOffSide)
            ZStack(alignment: .topLeading) {
                Canvas { context, size in
                    func x(_ metres: CGFloat) -> CGFloat { courtLeft + metres * metre }
                    func y(_ metres: CGFloat) -> CGFloat { metres * metre }
                    func line(_ color: Color, _ a: CGPoint, _ b: CGPoint, _ w: CGFloat, dash: [CGFloat] = []) {
                        var p = Path(); p.move(to: a); p.addLine(to: b)
                        context.stroke(p, with: .color(color), style: StrokeStyle(lineWidth: w, dash: dash))
                    }
                    let pen: CGFloat = 2.5
                    let left = x(0), right = x(width), base = y(depth)
                    context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(colours.deep))
                    let court = CGRect(x: left, y: 0, width: right - left, height: base)
                    if pickleball {
                        let kitchen = y(CGFloat(PickleballCourt.kitchen))
                        let centre = x(width / 2)
                        context.fill(Path(court), with: .color(colours.surface))
                        context.fill(Path(CGRect(x: left, y: 0, width: right - left, height: kitchen)), with: .color(colours.service))
                        context.stroke(Path(court), with: .color(colours.line), lineWidth: pen)
                        line(colours.line, CGPoint(x: left, y: kitchen), CGPoint(x: right, y: kitchen), pen)
                        line(colours.line, CGPoint(x: centre, y: kitchen), CGPoint(x: centre, y: base), pen)
                    } else if padel {
                        let service = y(CGFloat(PadelCourt.service))
                        let centre = x(width / 2)
                        context.fill(Path(court), with: .color(colours.surface))
                        context.fill(Path(CGRect(x: left, y: 0, width: right - left, height: service)), with: .color(colours.service))
                        context.stroke(Path(court), with: .color(colours.line), lineWidth: pen)
                        line(colours.line, CGPoint(x: left, y: service), CGPoint(x: right, y: service), pen)
                        line(colours.line, CGPoint(x: centre, y: 0),
                             CGPoint(x: centre, y: y(CGFloat(PadelCourt.service + PadelCourt.centreLinePast))), pen)
                        let wall: CGFloat = 3
                        line(colours.glass, CGPoint(x: left - wall, y: base + wall / 2), CGPoint(x: right + wall, y: base + wall / 2), wall)
                        for side in [left - wall / 2, right + wall / 2] {
                            line(colours.glass, CGPoint(x: side, y: base), CGPoint(x: side, y: base - y(4)), wall)
                        }
                    } else {
                        let centre = x(CourtWidth / 2)
                        let service = y(CGFloat(TennisCourt.service))
                        context.fill(Path(court), with: .color(colours.surface))
                        context.fill(Path(CGRect(x: x(SinglesInset), y: 0, width: x(CourtWidth - SinglesInset) - x(SinglesInset),
                                                 height: service)), with: .color(colours.service))
                        context.stroke(Path(court), with: .color(colours.line), lineWidth: pen)
                        for side in [SinglesInset, CourtWidth - SinglesInset] {
                            line(colours.line, CGPoint(x: x(side), y: 0), CGPoint(x: x(side), y: base), pen)
                        }
                        line(colours.line, CGPoint(x: x(SinglesInset), y: service), CGPoint(x: x(CourtWidth - SinglesInset), y: service), pen)
                        line(colours.line, CGPoint(x: centre, y: 0), CGPoint(x: centre, y: service), pen)
                        line(colours.line, CGPoint(x: centre, y: base - y(0.25)), CGPoint(x: centre, y: base), pen)
                    }
                    line(.white, CGPoint(x: 0, y: 2), CGPoint(x: size.width, y: 2), 4)
                    // Padel's deepest band starts at the service line, which already marks it.
                    for bound in bounds[1..<CourtPosition.rows] where !(padel && bound == CGFloat(PadelCourt.service)) {
                        line(colours.target.opacity(0.6), CGPoint(x: left, y: y(bound)), CGPoint(x: right, y: y(bound)), 1.5, dash: [6, 6])
                    }
                    // The court fades in over its first metre from the net.
                    context.blendMode = .destinationIn
                    context.fill(Path(CGRect(origin: .zero, size: size)),
                                 with: .linearGradient(Gradient(easedColors: [.clear, .white]), startPoint: .zero,
                                                       endPoint: CGPoint(x: 0, y: y(1))))
                }
                .compositingGroup()
                ForEach(Array(bounds[1..<CourtPosition.rows].enumerated()), id: \.offset) { _, metres in
                    // Round to the nearest half metre, for padel's 3.5 m.
                    let halves = Int((metres * 2).rounded())
                    Text(halves % 2 == 0 ? "\(halves / 2) m" : "\(halves / 2).5 m")
                        .textStyle(Typo.labelSmall).foregroundStyle(colours.target)
                        .fixedSize()
                        // Right-aligned just inside the court's right sideline, the label's foot on its line.
                        .frame(maxWidth: .infinity, alignment: .trailing)
                        .padding(.trailing, courtLeft + 6)
                        .offset(y: metre * metres - 18)
                        .accessibilityHidden(true)
                }
                let minColDist = zip(columns, columns.dropFirst()).map { ($1 - $0) * courtWidth }.min() ?? 56
                let minRowDist = zip(rowCentres, rowCentres.dropFirst()).map { ($1 - $0) * metre }.min() ?? 56
                let spacing = min(minColDist, minRowDist)
                let discSize = min(48, max(34, spacing - 7))
                let hit = min(max(courtSpan / 6, discSize), min(spacing, 62))
                ForEach(Array(rowCentres.enumerated()), id: \.offset) { row, rowDepth in
                    ForEach(0..<CourtPosition.columns, id: \.self) { col in
                        let target = row * CourtPosition.columns + col + 1
                        TargetButton(target: target, visits: steps.filter { $0.target == target }.count,
                                     available: reachable.contains(target), colours: colours,
                                     discSize: discSize, size: hit, drag: drag) { add(target) }
                            .position(x: courtLeft + metre * (columns[col] * width), y: metre * rowDepth)
                    }
                }
            }
        }
    }
}

private struct TargetButton: View {
    let target: Int
    let visits: Int
    let available: Bool
    let colours: CourtPalette
    let discSize: CGFloat
    let size: CGFloat
    let drag: TargetDrag?
    let add: () -> Void

    var body: some View {
        let used = visits > 0
        let scale = discSize / 48
        let labelStyle = scale < 0.99 ? NumberStyle.pillLarge.scaled(scale) : NumberStyle.pillLarge
        let disc = Text("\(target)").textStyle(labelStyle)
            .foregroundStyle(Color.white.opacity(used || available ? 1 : 0.45))
            .frame(width: discSize, height: discSize)
            .background(Circle().fill(used ? AdvancedRed : colours.idleColor.opacity(available ? 1 : 0.32)))
            .overlay(Circle().strokeBorder(Color.white.opacity(used ? 1 : available ? 0.9 : 0.32), lineWidth: used ? 2 : 1.5))
            .frame(width: size, height: size)
            .contentShape(Circle())
        ZStack {
            if let drag, available {
                disc
                    .blocksContentSwipeBack()
                    .onTapGesture(perform: add)
                    .gesture(DragGesture(minimumDistance: 8, coordinateSpace: .named(EditorSpace))
                        .onChanged { drag.moved(target, $0.location) }
                        .onEnded { _ in drag.dropped(target) })
            } else {
                Button(action: add) { disc }.buttonStyle(.plain).disabled(!available)
            }
            if visits > 1 {
                Text("\(visits)×").textStyle(Typo.labelSmall.with { $0.weight = .black }).foregroundStyle(AdvancedRed)
                    .lineLimit(1).fixedSize()
                    .padding(.horizontal, 5).padding(.vertical, 1.5)
                    .background(RoundedRectangle(cornerRadius: Radius.extraSmall, style: .continuous).fill(.white)
                        .shadow(color: .black.opacity(0.2), radius: 1, y: 0.5))
                    .scaleEffect(scale < 0.95 ? max(0.86, scale) : 1)
                    .offset(x: -17 * scale, y: 17 * scale)
                    .allowsHitTesting(false)
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Add target \(target)")
        .accessibilityValue(used ? (visits == 1 ? "In sequence once" : "In sequence \(visits) times")
                            : available ? "" : "Out of reach from this bag position")
        .accessibilityAddTraits(.isButton)
        .accessibilityAction { if available { add() } }
    }
}

private func statLabels(showAim: Bool) -> [String] {
    ["Count", "Speed"] + (showAim ? ["Aim"] : []) + ["Angle", "Spin", "Feed"]
}

let StepRowStart: CGFloat = 6
let StepRowEnd: CGFloat = 12
let StepRowGap: CGFloat = 8
let StepNumberWidth: CGFloat = 24
let StepHandleWidth: CGFloat = 48

struct StepRowContent: View {
    let index: Int
    let step: Step
    var showAim = false
    @Environment(\.palette) private var palette

    var body: some View {
        HStack(spacing: StepRowGap) {
            Text("\(index + 1)").textStyle(NumberStyle.small).foregroundStyle(palette.onSurfaceVariant)
                .frame(width: StepNumberWidth)
                .accessibilityLabel("Shot \(index + 1)")
            TargetBadge(number: step.target).accessibilityLabel("Target \(step.target)")
            StepStats(step: step, showAim: showAim)
        }
        .padding(.leading, StepRowStart).padding(.trailing, StepRowEnd)
    }
}

/// A step's values in the columns the header names.
private struct StepStats: View {
    let step: Step
    let showAim: Bool
    @Environment(\.palette) private var palette
    @Environment(\.feedSeconds) private var feedSeconds

    private var values: [(Text, String)] {
        let style = NumberStyle.medium
        let feedLabel = feedSeconds ? "\(ProgramLevels.seconds(step.feed))\(SecondsUnit)" : "\(step.feed)"
        let spin = step.spin < 0 ? "−\(-step.spin)" : "\(step.spin)"
        let count = Text("\(step.count)").textStyle(style)
            + Text("×").font(.system(size: style.size * NumberStyle.suffixScale, weight: NumberStyle.suffixWeight))
                .foregroundColor(palette.onSurfaceVariant)
        let stats = ["\(step.speed)"] + (showAim ? [levelText(step.heading, "°")] : []) + ["\(step.angle)°", spin, feedLabel]
        return [(count, "\(step.count)×")] + stats.map { (Text($0).textStyle(style), $0) }
    }

    var body: some View {
        let labels = statLabels(showAim: showAim)
        let values = self.values
        HStack(spacing: 0) {
            ForEach(values.indices, id: \.self) { i in
                values[i].0.foregroundColor(palette.onSurface).lineLimit(1).minimumScaleFactor(0.6)
                    .frame(maxWidth: .infinity)
                    .accessibilityLabel("\(labels[i]) \(values[i].1)")
            }
        }
    }
}

/// The column labels over the step rows.
struct StepHeader: View {
    var showAim = false
    @Environment(\.palette) private var palette

    var body: some View {
        HStack(spacing: 0) {
            label("#").frame(width: StepNumberWidth)
            Spacer().frame(width: StepRowGap)
            Icon(.adjust, size: 18).foregroundStyle(palette.onSurface).frame(width: 38)
            Spacer().frame(width: StepRowGap)
            ForEach(statLabels(showAim: showAim), id: \.self) { label($0).frame(maxWidth: .infinity) }
        }
        .padding(.leading, StepRowStart).padding(.trailing, StepRowEnd + (showAim ? 0 : StepHandleWidth))
        .frame(height: 34)
        .background(RoundedRectangle(cornerRadius: Radius.small, style: .continuous).fill(palette.sequenceHeader))
        .padding(.bottom, 6)
        .accessibilityHidden(true)
    }

    private func label(_ text: String) -> some View {
        Text(text).textStyle(Typo.labelMedium).foregroundStyle(palette.onSurface).lineLimit(1).minimumScaleFactor(0.75)
    }
}
