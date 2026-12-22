import SwiftUI

/// The saved custom bag positions and what can be done with them, as Android's LocalCustomBagPositions.
struct CustomBagPositionsState {
    var positions: [CustomBagPosition] = []
    var save: @MainActor (CustomBagPosition) -> Void = { _ in }
    var remove: @MainActor (String) -> Void = { _ in }
    var usageCount: @MainActor (String) -> Int = { _ in 0 }
}

private struct CustomBagPositionsKey: EnvironmentKey {
    // Computed, so the default holds no shared state that Swift 6 would have to prove safe.
    static var defaultValue: CustomBagPositionsState { CustomBagPositionsState() }
}

extension EnvironmentValues {
    var customBagPositions: CustomBagPositionsState {
        get { self[CustomBagPositionsKey.self] }
        set { self[CustomBagPositionsKey.self] = newValue }
    }
}

func formatMetres(_ value: Float) -> String {
    let tenths = roundToInt(abs(value) * 10)
    if tenths == 0 { return "0" }
    return tenths % 10 == 0 ? "\(tenths / 10)" : "\(tenths / 10).\(tenths % 10)"
}

func customBagSideShort(_ x: Float) -> String {
    abs(x) < 0.05 ? "Centre" : x < 0 ? "Left \(formatMetres(x))m" : "Right \(formatMetres(x))m"
}

func customBagSideFull(_ x: Float) -> String {
    abs(x) < 0.05 ? "Centre" : x < 0 ? "Left \(formatMetres(x)) m" : "Right \(formatMetres(x)) m"
}

func customBagDepthFull(_ fromBack: Float, _ sport: Sport) -> String {
    let backName = sport == .Padel ? "Back glass" : "Baseline"
    return fromBack < 0.05 ? "0 m (\(backName))" : "\(formatMetres(fromBack)) m"
}

func customBagAngleText(_ angleDeg: Int) -> String {
    angleDeg > 0 ? "+\(angleDeg)°" : angleDeg < 0 ? "−\(-angleDeg)°" : "0°"
}

extension CustomBagPosition {
    /// Side, depth and rotation, split by faint bars. A narrow no-break space keeps the side with its distance.
    var compactParts: [String] {
        [customBagSideShort(x).replacingOccurrences(of: " ", with: "\u{202F}"), "\(formatMetres(fromBack))m",
         customBagAngleText(angleDeg)]
    }

    func compactSummary(divider: Color) -> Text {
        compactParts.enumerated().reduce(Text("")) { text, part in
            part.offset == 0 ? text + Text(part.element)
                : text + Text("\u{2002}|\u{2002}").foregroundColor(divider) + Text(part.element)
        }
    }

    var compactSummaryText: String { compactParts.joined(separator: "\u{2002}|\u{2002}") }

    var detailSummary: String { "\(customBagSideFull(x)) · \(formatMetres(fromBack)) m · \(customBagAngleText(angleDeg))" }
}

// 12 pt down to 8 pt in half steps, without the badge's tracking, so more of the line fits at each size. The tight
// line height lets the name and this line share a drill card's 36 point bag view.
private let CustomBagStyles = stride(from: 24, through: 16, by: -1).map { half -> TextStyle in
    let size = CGFloat(half) / 2
    return NumberStyle.badge.with { $0.size = size; $0.lineHeight = size + 2; $0.tracking = 0 }
}

/// A custom position's side, depth and rotation on one line, in the largest of the styles that fits the width.
private struct CustomBagParameters: View {
    let position: CustomBagPosition
    let color: Color
    @Environment(\.palette) private var palette

    var body: some View {
        ViewThatFits(in: .horizontal) {
            ForEach(CustomBagStyles.indices, id: \.self) { i in
                position.compactSummary(divider: palette.onSurfaceVariant.opacity(0.35))
                    .textStyle(CustomBagStyles[i]).foregroundColor(color).lineLimit(1).fixedSize()
            }
            position.compactSummary(divider: palette.onSurfaceVariant.opacity(0.35))
                .textStyle(CustomBagStyles.last!).foregroundColor(color).lineLimit(1).truncationMode(.tail)
        }
        .accessibilityLabel(position.compactSummaryText)
    }
}

/// An inline side view has no frame around it, so its ground line runs almost from end to end.
private struct SideView {
    let baseline: CGFloat
    let end: CGFloat
    let net: CGFloat

    init(_ width: CGFloat, inline: Bool = false) {
        baseline = inline ? 3 : 14
        end = inline ? width : width - 10
        net = end - (inline ? 6 : 10)
    }

    func x(_ fraction: CGFloat) -> CGFloat { baseline + (net - baseline) * fraction }
}

private func tFraction(_ sport: Sport) -> CGFloat {
    switch sport {
    case .Tennis: 0.68
    case .Padel: 0.5
    case .Pickleball: CGFloat((PickleballCourt.half - PickleballCourt.kitchen) / PickleballCourt.half)
    }
}
func centredBagPositions(_ sport: Sport) -> [BagPosition] { sport.bagPositions.filter { $0.x == 0 } }
private func metreMarks(_ sport: Sport) -> [BagPosition] { Array(centredBagPositions(sport).dropFirst().dropLast()) }
private func backLabel(_ sport: Sport) -> String { sport == .Padel ? "Glass" : "B" }

private struct SideLabel { let fraction: CGFloat; let text: String }

private func sideLabelWidth(_ label: String) -> CGFloat { label.count > 3 ? 56 : 40 }

private func sideLabels(_ sport: Sport) -> [SideLabel] {
    [SideLabel(fraction: 0, text: backLabel(sport)), SideLabel(fraction: tFraction(sport), text: sport == .Pickleball ? "Kitchen" : "T"), SideLabel(fraction: 1, text: "Net")]
}

private func sideFraction(_ position: BagPosition) -> CGFloat {
    let t = tFraction(position.sport)
    let padelMetre = t / CGFloat(PadelCourt.half - PadelCourt.service)
    let pickleballMetre = t / CGFloat(PickleballCourt.half - PickleballCourt.kitchen)
    switch position {
    case .BASELINE, .GLASS, .PADEL_LEFT, .PADEL_RIGHT, .PICKLEBALL_BASELINE: return 0
    case .M1: return t * 1 / 5
    case .M2: return t * 2 / 5
    case .M3: return t * 3 / 5
    case .M4: return t * 4 / 5
    case .T, .PADEL_T, .PADEL_SERVICE_LEFT, .PADEL_SERVICE_RIGHT, .PICKLEBALL_KITCHEN: return t
    case .CLOSE: return 1
    case .PADEL_M1: return padelMetre
    case .PADEL_M2: return padelMetre * 2
    case .PICKLEBALL_M1: return pickleballMetre
    case .PICKLEBALL_M2: return pickleballMetre * 2
    case .PICKLEBALL_M3: return pickleballMetre * 3
    }
}

func bagShape(_ x: CGFloat, _ ground: CGFloat, _ halfWidth: CGFloat, _ height: CGFloat) -> Path {
    var p = Path()
    p.move(to: CGPoint(x: x - halfWidth, y: ground))
    p.addLine(to: CGPoint(x: x - halfWidth, y: ground - height))
    p.addLine(to: CGPoint(x: x + halfWidth * 0.32, y: ground - height))
    p.addLine(to: CGPoint(x: x + halfWidth, y: ground))
    p.closeSubpath()
    return p
}

/// Where a side view's stripes end, as a share of the ground's distance from the top.
private let StripeTop: CGFloat = 0.78
private let MarkTop: CGFloat = 0.86
/// A bag's width over its height.
let BagAspect: CGFloat = 0.64
private let InlineBagShare: CGFloat = 0.74
private let SideViewPen: CGFloat = 1.5

/// The height of the bag in a BagSideLine that is `line` tall, so a bag icon in a line of text can match it.
func inlineBagHeight(_ line: CGFloat) -> CGFloat { (line - SideViewPen) * InlineBagShare }

/// Where the bag stands: a side view for a centred position, or the position's name for the others.
struct BagCourt: View {
    let position: BagPosition
    var labels = true
    var customBag: CustomBagPosition? = nil
    var select: ((BagPosition) -> Void)? = nil
    @Environment(\.palette) private var palette

    var body: some View {
        if customBag != nil || position.x != 0 {
            offCentre
        } else {
            sideView
        }
    }

    private var offCentre: some View {
        let sport = customBag?.sport ?? position.sport
        let pose = ShotGeometry.bagPose(position, customBag)
        let accessibility = "Bag position: " + (customBag.map { "\($0.name), \($0.detailSummary)" } ?? position.description)
        return HStack(spacing: 6) {
            TopDownBagCourt(pose: pose, sport: sport).aspectRatio(1.06, contentMode: .fit)
            if let customBag {
                VStack(alignment: .leading, spacing: 0) {
                    Text(customBag.name).textStyle(Typo.bagName).foregroundStyle(palette.onSurface).lineLimit(1)
                    CustomBagParameters(position: customBag, color: palette.onSurfaceVariant)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            } else {
                Text(position.description).textStyle(Typo.titleSmall).foregroundStyle(palette.onSurface).lineLimit(1)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
        .padding(.horizontal, 6).padding(.vertical, 3)
        .background(RoundedRectangle(cornerRadius: Radius.small).fill(palette.onSurfaceVariant.opacity(0.06)))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(accessibility)
    }

    private var sideView: some View {
        let ink = palette.onSurfaceVariant
        let compact = select == nil
        let sport = position.sport
        // At the net the bag stands on the player's side, so the side view shows that half mirrored.
        let mirrored = compact && position == .CLOSE
        return GeometryReader { geo in
            let width = geo.size.width
            let view = SideView(width)
            ZStack(alignment: .topLeading) {
                VStack(spacing: 0) {
                    SideViewCanvas(position: position, compact: compact, mirrored: mirrored, ink: ink)
                    if labels {
                        ZStack(alignment: .topLeading) {
                            ForEach(sideLabels(sport), id: \.text) { mark in
                                let fraction = mark.fraction, label = mark.text
                                let lw = sideLabelWidth(label)
                                let at = mirrored ? width - view.x(fraction) : view.x(fraction)
                                Text(label).textStyle(compact ? Typo.labelSmall : Typo.labelMedium).foregroundStyle(ink)
                                    .lineLimit(1).frame(width: lw)
                                    .offset(x: max(0, at - lw / 2))
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
                .padding(.vertical, 4)
                if let select {
                    let entries = centredBagPositions(sport)
                    let centres = entries.map { view.x(sideFraction($0)) / width }
                    HStack(spacing: 0) {
                        ForEach(entries.indices, id: \.self) { i in
                            let left = i == 0 ? 0 : (centres[i] + centres[i - 1]) / 2
                            let right = i == entries.count - 1 ? 1 : (centres[i] + centres[i + 1]) / 2
                            Color.clear.contentShape(Rectangle())
                                .frame(width: max(0, (right - left) * width))
                                .onTapGesture { select(entries[i]) }
                                .accessibilityLabel(entries[i].description)
                                .accessibilityAddTraits(position == entries[i] ? [.isButton, .isSelected] : .isButton)
                        }
                    }
                }
            }
        }
        .background(RoundedRectangle(cornerRadius: Radius.small).fill(ink.opacity(0.06)))
        .accessibilityElement(children: compact ? .ignore : .contain)
        .accessibilityLabel(compact ? "Bag position: \(position.description)" : "")
    }
}

/// A centred bag position as a small side view without a frame, to sit in a line of text. The caller sets its size.
struct BagSideLine: View {
    let position: BagPosition
    @Environment(\.palette) private var palette

    var body: some View {
        SideViewCanvas(position: position, compact: true, mirrored: position == .CLOSE, ink: palette.onSurfaceVariant, inline: true)
            .accessibilityLabel("Bag position: \(position.description)")
    }
}

private struct SideViewCanvas: View {
    let position: BagPosition
    let compact: Bool
    let mirrored: Bool
    let ink: Color
    var inline = false

    var body: some View {
        Canvas { context, size in
            let sport = position.sport
            let width = size.width
            let view = SideView(width, inline: inline)
            func at(_ fraction: CGFloat) -> CGFloat { mirrored ? width - view.x(fraction) : view.x(fraction) }
            let pen = SideViewPen
            let radius: CGFloat = 5.5
            let ground = max(0, size.height - (compact ? pen : radius + pen))
            let lineEnd = mirrored ? width - view.end : view.end
            let baseX = at(0)
            func line(_ a: CGPoint, _ b: CGPoint, _ color: Color, _ width: CGFloat) {
                var p = Path(); p.move(to: a); p.addLine(to: b)
                context.stroke(p, with: .color(color), lineWidth: width)
            }
            // The baseline's stripe and the ground are one stroke, so they meet in a square corner without a notch.
            var base = Path()
            base.move(to: CGPoint(x: baseX, y: ground * StripeTop))
            base.addLine(to: CGPoint(x: baseX, y: ground))
            base.addLine(to: CGPoint(x: lineEnd, y: ground))
            context.stroke(base, with: .color(ink), style: StrokeStyle(lineWidth: pen, lineJoin: .miter))
            let tX = at(tFraction(sport))
            line(CGPoint(x: tX, y: ground), CGPoint(x: tX, y: ground * StripeTop), ink, pen)
            if sport == .Padel {
                let x = baseX - pen
                line(CGPoint(x: x, y: ground + pen / 2), CGPoint(x: x, y: 0), ink.opacity(0.45), 3)
            }
            for mark in metreMarks(sport) {
                let x = at(sideFraction(mark))
                line(CGPoint(x: x, y: ground), CGPoint(x: x, y: ground * MarkTop), ink, pen * 0.67)
            }
            let netX = at(1)
            line(CGPoint(x: netX, y: ground), CGPoint(x: netX, y: ground * 0.26), ink, 3)
            if !compact {
                for item in centredBagPositions(sport) where item != position {
                    let c = CGPoint(x: view.x(sideFraction(item)), y: ground)
                    context.stroke(Path(ellipseIn: CGRect(x: c.x - radius, y: c.y - radius, width: 2 * radius, height: 2 * radius)),
                                   with: .color(ink.opacity(0.7)), lineWidth: pen)
                }
            }
            // An inline view is as short as a line of text, so its bag takes more of the height to stay easy to see.
            let height = min(ground * (inline ? InlineBagShare : 0.64), 32)
            let halfWidth = height * BagAspect / 2
            let x: CGFloat = mirrored ? netX + halfWidth + 4
                : position == .CLOSE ? netX - halfWidth - 4
                : view.x(sideFraction(position)) - pen / 2 + halfWidth
            context.fill(bagShape(x, ground, halfWidth, height), with: .color(AdvancedRed))
        }
    }
}

/// `selected` is nil when a custom position or All is active.
struct SideViewBagPicker: View {
    let sport: Sport
    let selected: BagPosition?
    var available: Set<BagPosition>? = nil
    let onSelect: (BagPosition) -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let ink = palette.onSurfaceVariant
        let entries = centredBagPositions(sport)
        let active = available ?? Set(entries)
        let t = tFraction(sport)
        GeometryReader { geo in
            let width = geo.size.width
            let view = SideView(width)
            let marks = entries.map { view.x(sideFraction($0)) / width } + [view.x(1) / width]
            ZStack(alignment: .topLeading) {
                Canvas { context, size in
                    for (i, item) in entries.enumerated() where active.contains(item) {
                        let x0 = i == 0 ? 0 : marks[i] * size.width
                        let x1 = i == entries.count - 1 ? size.width : marks[i + 1] * size.width
                        context.fill(Path(CGRect(x: x0, y: 0, width: x1 - x0, height: size.height)),
                                     with: .color(i % 2 == 0 ? palette.bagZoneLight : palette.bagZoneDark))
                    }
                }
                VStack(spacing: 0) {
                    Canvas { context, size in
                        let pen: CGFloat = 1.5
                        let ground = max(0, size.height - pen)
                        func line(_ a: CGPoint, _ b: CGPoint, _ color: Color, _ w: CGFloat) {
                            var p = Path(); p.move(to: a); p.addLine(to: b)
                            context.stroke(p, with: .color(color), lineWidth: w)
                        }
                        line(CGPoint(x: view.x(0), y: ground), CGPoint(x: view.end, y: ground), ink, pen)
                        for fraction in [0, t] {
                            let x = view.x(fraction)
                            line(CGPoint(x: x, y: ground), CGPoint(x: x, y: ground * 0.76), ink, pen)
                        }
                        if sport == .Padel {
                            let x = view.x(0) - pen
                            line(CGPoint(x: x, y: ground), CGPoint(x: x, y: 0), ink.opacity(0.45), 3)
                        }
                        for mark in metreMarks(sport) {
                            let x = view.x(sideFraction(mark))
                            line(CGPoint(x: x, y: ground), CGPoint(x: x, y: ground * 0.88), ink, pen * 0.67)
                        }
                        let netX = view.x(1)
                        line(CGPoint(x: netX, y: ground), CGPoint(x: netX, y: ground * 0.24), ink, 3)
                    }
                    .overlay {
                        GeometryReader { area in
                            BagBopMarker(selected: selected, entries: entries,
                                         markX: selected.map { view.x(sideFraction($0)) }, areaHeight: area.size.height)
                        }
                        .allowsHitTesting(false)
                    }
                    ZStack(alignment: .topLeading) {
                        ForEach(sideLabels(sport), id: \.text) { mark in
                            let fraction = mark.fraction, label = mark.text
                            let lw = sideLabelWidth(label)
                            Text(label).textStyle(Typo.labelMedium).foregroundStyle(ink).lineLimit(1).frame(width: lw)
                                .offset(x: max(0, view.x(fraction) - lw / 2))
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .padding(.vertical, 4)
                HStack(spacing: 0) {
                    ForEach(entries.indices, id: \.self) { i in
                        let left = i == 0 ? 0 : marks[i]
                        let right = i == entries.count - 1 ? 1 : marks[i + 1]
                        let item = entries[i]
                        Color.clear.contentShape(Rectangle())
                            .frame(width: max(0.001, right - left) * width)
                            .onTapGesture {
                                guard active.contains(item) else { return }
                                tickHaptic()
                                onSelect(item)
                            }
                            .accessibilityLabel(item.description)
                            .accessibilityAddTraits(selected == item ? [.isButton, .isSelected] : .isButton)
                            .accessibilityHidden(!active.contains(item))
                    }
                }
            }
        }
        .background(palette.bagZoneLight)
        .clipShape(RoundedRectangle(cornerRadius: Radius.small))
        .overlay(RoundedRectangle(cornerRadius: Radius.small).strokeBorder(palette.outlineVariant.opacity(0.7), lineWidth: 1))
    }
}

/// The red bag drawn over the side-view picker that springs in from 0.76 to 1.0 whenever a position is picked,
/// matching Android's `spring(dampingRatio = .46f, stiffness = Spring.StiffnessMedium)`.
private struct BagBopMarker: View {
    let selected: BagPosition?
    let entries: [BagPosition]
    let markX: CGFloat?
    let areaHeight: CGFloat
    @State private var trigger = 0

    var body: some View {
        let ground = max(0, areaHeight - 1.5)
        let height = min(ground * 0.66, 34)
        let halfWidth = height * 0.32
        // Keep keyframeAnimator mounted even when `selected` is nil so transitioning from All/Custom into a position bops in.
        Color.clear
            .keyframeAnimator(initialValue: CGFloat(1), trigger: trigger) { _, scale in
                ZStack(alignment: .topLeading) {
                    if let selected, let markX, entries.contains(selected) {
                        bagShape(halfWidth, height, halfWidth, height)
                            .fill(AdvancedRed)
                            .frame(width: 2 * halfWidth, height: height)
                            .scaleEffect(scale, anchor: .bottom)
                            .offset(x: markX - 0.75, y: ground - height)
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            } keyframes: { _ in
                MoveKeyframe(0.76)
                SpringKeyframe(1, duration: 0.42, spring: .init(mass: 1, stiffness: 1500, damping: 35.6))
            }
            .onChange(of: selected) { old, new in
                if let new, new != old, entries.contains(new) { trigger += 1 }
            }
    }
}

/// Seen from the player's side: the back at the top, the net at the bottom.
struct TopDownBagCourt: View {
    let pose: BagPose
    let sport: Sport
    @Environment(\.palette) private var palette

    var body: some View {
        let ink = palette.onSurfaceVariant
        let halo = palette.surface
        Canvas { context, size in
            let halfWidth = CGFloat(ShotGeometry.courtHalfWidth(sport))
            let halfLength = CGFloat(ShotGeometry.courtHalf(sport))
            let pad: CGFloat = 3
            let availW = max(1, size.width - 2 * pad), availH = max(1, size.height - 2 * pad)
            let scale = min(availW / (2 * halfWidth), availH / halfLength)
            let courtW = 2 * halfWidth * scale, courtH = halfLength * scale
            let left = (size.width - courtW) / 2, top = (size.height - courtH) / 2
            func mapX(_ x: Float) -> CGFloat { left + (CGFloat(x).clamped(-halfWidth, halfWidth) + halfWidth) * scale }
            func mapY(_ z: Float) -> CGFloat { top + (CGFloat(z) + halfLength).clamped(0, halfLength) * scale }
            func line(_ a: CGPoint, _ b: CGPoint, _ color: Color, _ w: CGFloat, round: Bool = false) {
                var p = Path(); p.move(to: a); p.addLine(to: b)
                context.stroke(p, with: .color(color), style: StrokeStyle(lineWidth: w, lineCap: round ? .round : .butt))
            }
            let pen: CGFloat = 1
            let rect = CGRect(x: left, y: top, width: courtW, height: courtH)
            context.fill(Path(rect), with: .color(ink.opacity(0.08)))
            context.stroke(Path(rect), with: .color(ink.opacity(0.6)), lineWidth: pen)
            if sport == .Pickleball {
                let kitchenY = mapY(-PickleballCourt.kitchen)
                context.fill(Path(CGRect(x: left, y: kitchenY, width: courtW, height: top + courtH - kitchenY)),
                             with: .color(ink.opacity(0.07)))
                line(CGPoint(x: left, y: kitchenY), CGPoint(x: left + courtW, y: kitchenY), ink.opacity(0.5), pen * 0.85)
                line(CGPoint(x: mapX(0), y: top), CGPoint(x: mapX(0), y: kitchenY), ink.opacity(0.5), pen * 0.85)
            } else if sport == .Padel {
                let serviceY = mapY(-PadelCourt.service)
                let centreTop = mapY(-(PadelCourt.service + PadelCourt.centreLinePast))
                line(CGPoint(x: left, y: serviceY), CGPoint(x: left + courtW, y: serviceY), ink.opacity(0.5), pen * 0.85)
                line(CGPoint(x: mapX(0), y: centreTop), CGPoint(x: mapX(0), y: top + courtH), ink.opacity(0.5), pen * 0.85)
                line(CGPoint(x: left, y: top), CGPoint(x: left + courtW, y: top), ink.opacity(0.75), pen * 1.7)
            } else {
                let leftSingles = mapX(-TennisCourt.singlesHalfWidth), rightSingles = mapX(TennisCourt.singlesHalfWidth)
                let serviceY = mapY(-TennisCourt.service)
                line(CGPoint(x: leftSingles, y: top), CGPoint(x: leftSingles, y: top + courtH), ink.opacity(0.45), pen * 0.8)
                line(CGPoint(x: rightSingles, y: top), CGPoint(x: rightSingles, y: top + courtH), ink.opacity(0.45), pen * 0.8)
                line(CGPoint(x: leftSingles, y: serviceY), CGPoint(x: rightSingles, y: serviceY), ink.opacity(0.5), pen * 0.85)
                line(CGPoint(x: mapX(0), y: serviceY), CGPoint(x: mapX(0), y: top + courtH), ink.opacity(0.5), pen * 0.85)
            }
            line(CGPoint(x: left, y: top + courtH), CGPoint(x: left + courtW, y: top + courtH), ink, pen * 1.8, round: true)
            let bag = CGPoint(x: mapX(pose.x), y: mapY(pose.z))
            let ray = courtH * 0.34
            let rayEnd = CGPoint(x: bag.x + ray * CGFloat(sin(pose.yaw)), y: bag.y + ray * CGFloat(cos(pose.yaw)))
            line(bag, rayEnd, AdvancedRed.opacity(0.85), 1.6, round: true)
            context.fill(Path(ellipseIn: CGRect(x: bag.x - 3.8, y: bag.y - 3.8, width: 7.6, height: 7.6)), with: .color(halo))
            context.fill(Path(ellipseIn: CGRect(x: bag.x - 2.9, y: bag.y - 2.9, width: 5.8, height: 5.8)), with: .color(AdvancedRed))
        }
    }
}

struct BagIcon: View {
    var width: CGFloat = 15
    var height: CGFloat = 18
    var color: Color = AdvancedRed

    var body: some View {
        Canvas { context, size in
            context.fill(bagShape(size.width / 2, size.height, size.width / 2, size.height), with: .color(color))
        }
        .frame(width: width, height: height)
    }
}

struct BagSelectionCheck: View {
    var body: some View {
        Icon(.check, size: 18).foregroundStyle(.white).frame(width: 24, height: 24).background(Circle().fill(AdvancedRed))
    }
}

/// A sheet's top row: a title and a close button.
struct SheetHeader: View {
    let title: String
    var lines = 1
    let close: () -> Void

    var body: some View {
        HStack {
            Text(title).textStyle(Typo.headlineSmall).lineLimit(lines).accessibilityAddTraits(.isHeader)
                .frame(maxWidth: .infinity, alignment: .leading)
            IconButton(.close, "Close", action: close)
        }
        .padding(.leading, 24).padding(.trailing, 8)
    }
}

/// Where the bag stands on the court: the bag icon beside its side offset, depth from the baseline and rotation.
struct BagSetupStats: View {
    let bag: BagPosition
    let customBag: CustomBagPosition?
    @Environment(\.palette) private var palette

    var body: some View {
        let sport = customBag?.sport ?? bag.sport
        let pose = ShotGeometry.bagPose(bag, customBag)
        let fromBack = customBag?.fromBack ?? (pose.z - ShotGeometry.bagBack + ShotGeometry.courtHalf(sport)).atLeast(0)
        let depth = customBag == nil && bag == .CLOSE ? "At the net" : customBagDepthFull(fromBack, sport)
        let angle = customBagAngleText(customBag?.angleDeg ?? roundToInt(Float(pose.yaw * 180 / .pi)))
        HStack(spacing: 12) {
            BagIcon(width: 16, height: 20)
                .frame(width: 38, height: 38)
                .background(Circle().fill(palette.surface))
            SetupStat(label: "Side", value: customBagSideFull(customBag?.x ?? pose.x)).layoutPriority(0.9)
            SetupStat(label: "From back", value: depth).layoutPriority(1.35)
            SetupStat(label: "Rotation", value: angle).layoutPriority(0.75)
        }
        .padding(.horizontal, 14).padding(.vertical, 12)
        .background(RoundedRectangle(cornerRadius: Radius.medium).fill(palette.surfaceContainerLow))
        .padding(.horizontal, 16).padding(.vertical, 14)
    }
}

private struct SetupStat: View {
    let label: String
    let value: String
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(label).textStyle(Typo.labelMedium).foregroundStyle(palette.onSurfaceVariant).lineLimit(1)
            Text(value).textStyle(NumberStyle.small).foregroundStyle(palette.onSurface).lineLimit(2)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// The bag position menu button and the sheets behind it.
struct BagPositionButton: View {
    let bag: BagPosition
    let select: (BagPosition, CustomBagPosition?) -> Void
    var customBag: CustomBagPosition? = nil
    var compact = true
    @State private var picking = false
    @State private var editing: EditingPosition?
    @Environment(\.customBagPositions) private var custom
    @Environment(\.palette) private var palette

    struct EditingPosition: Identifiable {
        let position: CustomBagPosition
        let creatingNew: Bool
        var id: String { position.id }
    }

    var body: some View {
        let sport = customBag?.sport ?? bag.sport
        let current = customBag != nil ? "Custom" : bag.description
        let labelWidth = (sport.bagPositions.map(\.description) + ["Custom"]).map { textWidth($0, Typo.titleSmall) }.max() ?? 0
        Group {
            if compact {
                MenuValueButton(action: { picking = true }) {
                    BagIcon().accessibilityLabel(customBag.map { "Bag position: \($0.name)" } ?? "Bag position")
                    Spacer().frame(width: 8)
                    Text(current).lineLimit(1).frame(minWidth: labelWidth)
                    Icon(.dropDown, size: 22)
                }
            } else {
                GreyButton(action: { picking = true }, minHeight: 52) {
                    Text(current)
                    Icon(.dropDown, size: 22)
                }
            }
        }
        .sheet(isPresented: $picking) {
            BagPositionSheet(sport: sport, selectedBag: bag, selectedCustom: customBag, savedCustom: custom.positions,
                             close: { picking = false },
                             selectBuiltIn: { select($0, nil) },
                             selectCustom: { chosen in
                                 picking = false
                                 select(sport.newDrillBag ?? .BASELINE, chosen)
                             },
                             editCustom: { target in
                                 picking = false
                                 editing = EditingPosition(position: target, creatingNew: false)
                             },
                             createCustom: {
                                 picking = false
                                 editing = EditingPosition(position: newPosition(sport), creatingNew: true)
                             })
        }
        .sheet(item: $editing) { edit in
            let initial = edit.position
            let isSaved = !edit.creatingNew && custom.positions.contains { $0.id == initial.id }
            CustomBagPositionSheet(
                initial: initial, editing: !edit.creatingNew,
                takenNames: custom.positions.filter { edit.creatingNew || $0.id != initial.id }.map(\.name),
                usageCount: isSaved ? custom.usageCount(initial.id) : 0,
                onDelete: isSaved ? { custom.remove(initial.id); editing = nil } : nil,
                close: { editing = nil },
                save: { saved in
                    custom.save(saved)
                    if edit.creatingNew || customBag?.id == saved.id { select(sport.newDrillBag ?? .BASELINE, saved) }
                    editing = nil
                })
        }
    }

    private func newPosition(_ sport: Sport) -> CustomBagPosition {
        let pose = ShotGeometry.bagPose(bag, customBag)
        let half = ShotGeometry.courtHalf(sport)
        let maxX = customBagMaxX(sport), maxDepth = customBagMaxDepth(sport)
        return CustomBagPosition(
            name: uniqueName("Custom", custom.positions.map(\.name)),
            x: Float(roundToInt(pose.x.clamped(-maxX, maxX) * 10)) / 10,
            fromBack: Float(roundToInt((pose.z - ShotGeometry.bagBack + half).clamped(0, maxDepth) * 10)) / 10,
            angleDeg: roundToInt(Float(pose.yaw * 180 / .pi / 5)) * 5,
            sport: sport)
    }
}

private struct BagPositionSheet: View {
    let sport: Sport
    let selectedBag: BagPosition
    let selectedCustom: CustomBagPosition?
    let savedCustom: [CustomBagPosition]
    let close: () -> Void
    let selectBuiltIn: (BagPosition) -> Void
    let selectCustom: (CustomBagPosition) -> Void
    let editCustom: (CustomBagPosition) -> Void
    let createCustom: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let orphaned = selectedCustom.flatMap { active in savedCustom.contains { $0.id == active.id } ? nil : active }
        let customRows = (orphaned.map { [$0] } ?? []) + savedCustom
        let corners = sport.bagPositions.filter { $0.x != 0 }
        let activeBuiltIn = selectedCustom == nil ? selectedBag : nil
        let activeCentred = activeBuiltIn.flatMap { $0.x == 0 ? $0 : nil }
        let fallback = sport.newDrillBag ?? .BASELINE
        ScrollView {
            VStack(spacing: 0) {
                SheetHeader(title: "Bag position", close: close).padding(.top, 16).padding(.bottom, 6)
                HStack {
                    Text("Court position").textStyle(Typo.titleSmall).foregroundStyle(palette.onSurfaceVariant)
                    Spacer()
                    HStack(spacing: 6) {
                        BagIcon(width: 12, height: 15)
                        Text(selectedCustom?.name ?? selectedBag.description).textStyle(Typo.titleSmall).lineLimit(1)
                    }
                }
                .padding(.horizontal, 24)
                SideViewBagPicker(sport: sport, selected: activeCentred, onSelect: selectBuiltIn)
                    .frame(height: 72)
                    .padding(.horizontal, 24)
                    .padding(.top, 8)
                if !corners.isEmpty {
                    FlowLayout(spacing: 8, lineSpacing: 8) {
                        ForEach(corners, id: \.self) { corner in
                            FilterChip(label: corner.description, selected: activeBuiltIn == corner) {
                                selectBuiltIn(corner)
                            } leading: {
                                BagIcon(width: 12, height: 15)
                            }
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 24)
                    .padding(.top, 6)
                }
                Divider().overlay(palette.outlineVariant).padding(.top, 18).padding(.bottom, 10)
                HStack {
                    Text("Custom").textStyle(Typo.titleSmall).foregroundStyle(palette.onSurfaceVariant)
                    Spacer()
                    ColouredButton(action: createCustom, fill: palette.secondary, content: palette.onSecondary,
                                   padding: EdgeInsets(top: 0, leading: 14, bottom: 0, trailing: 14), minHeight: 36, circle: true) {
                        Icon(.add, size: 18)
                        Spacer().frame(width: 4)
                        Text("New").textStyle(Typo.titleSmall)
                    }
                    .frame(height: 36)
                }
                .padding(.horizontal, 24)
                .padding(.bottom, 4)
                ForEach(Array(customRows.enumerated()), id: \.element.id) { index, saved in
                    let chosen = selectedCustom?.id == saved.id
                    if index > 0 { Divider().overlay(palette.outlineVariant).padding(.leading, 82).padding(.trailing, 24) }
                    HStack(spacing: 0) {
                        TopDownBagCourt(pose: ShotGeometry.bagPose(fallback, saved), sport: saved.sport).frame(width: 44, height: 38)
                        Spacer().frame(width: 14)
                        VStack(alignment: .leading, spacing: 0) {
                            Text(saved.name).textStyle(Typo.titleMedium)
                                .foregroundStyle(chosen ? palette.onPrimaryContainer : palette.onSurface).lineLimit(1)
                            Caption(saved.detailSummary)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        if chosen { BagSelectionCheck().padding(.trailing, 4) }
                        IconButton(.edit, "Edit \(saved.name)", tint: palette.onSurfaceVariant) { editCustom(saved) }
                    }
                    .padding(EdgeInsets(top: 8, leading: 24, bottom: 8, trailing: 12))
                    .frame(minHeight: 64)
                    .background(chosen ? palette.primaryContainer : palette.surface)
                    .contentShape(Rectangle())
                    .onTapGesture { selectCustom(saved) }
                    .accessibilityAddTraits(chosen ? [.isButton, .isSelected] : .isButton)
                }
            }
            .padding(.bottom, 18)
        }
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .presentationBackground(palette.surface)
    }
}

/// Material's FilterChip: an outlined chip that fills when selected and shows a check in place of its icon.
struct FilterChip<Leading: View>: View {
    let label: String
    let selected: Bool
    let action: () -> Void
    @ViewBuilder var leading: () -> Leading
    @Environment(\.palette) private var palette

    var body: some View {
        Button(action: action) {
            HStack(spacing: 8) {
                if selected { Icon(.check, size: 16).foregroundStyle(palette.secondary) } else { leading() }
                Text(label).textStyle(Typo.labelLarge.with { $0.size = 14; $0.weight = .medium })
                    .oneLineButtonText()
                    .foregroundStyle(selected ? palette.onSecondaryContainer : palette.onSurfaceVariant)
            }
            .padding(.leading, 8).padding(.trailing, 16)
            .frame(height: 32)
            .background(RoundedRectangle(cornerRadius: Radius.extraSmall).fill(selected ? palette.secondaryContainer : palette.surface))
            .overlay(RoundedRectangle(cornerRadius: Radius.extraSmall)
                .strokeBorder(selected ? palette.secondary : palette.outlineVariant, lineWidth: selected ? 1.5 : 1))
        }
        .buttonStyle(CardPressStyle(scale: 0.96))
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

private struct CustomBagPositionSheet: View {
    let initial: CustomBagPosition
    let editing: Bool
    let takenNames: [String]
    var usageCount = 0
    var onDelete: (() -> Void)? = nil
    let close: () -> Void
    let save: (CustomBagPosition) -> Void
    @State private var x: Float = 0
    @State private var fromBack: Float = 0
    @State private var angleDeg = 0
    @State private var name = ""
    @State private var confirmDelete = false
    @State private var loaded = false
    @Environment(\.palette) private var palette

    var body: some View {
        let sport = initial.sport
        let fallback = sport.backPosition
        let maxX = customBagMaxX(sport), maxDepth = customBagMaxDepth(sport)
        let trimmed = name.trimmed
        let draft = CustomBagPosition(id: initial.id, name: trimmed.isEmpty ? initial.name : trimmed, x: x, fromBack: fromBack,
                                      angleDeg: angleDeg, sport: sport)
        let duplicate = !trimmed.isEmpty && takenNames.contains { $0.equalsIgnoringCase(trimmed) }
        VStack(spacing: 0) {
            HStack {
                Text(editing ? "Edit bag position" : "New bag position").textStyle(Typo.headlineSmall)
                    .accessibilityAddTraits(.isHeader).frame(maxWidth: .infinity, alignment: .leading)
                if onDelete != nil {
                    IconButton(.trash, "Delete \(initial.name)", tint: palette.primary) { confirmDelete = true }
                }
                IconButton(.close, "Close", action: close)
            }
            .padding(.leading, 24).padding(.trailing, 8).padding(.top, 16).padding(.bottom, 8)
            CustomBagPreviewCourt(bag: fallback, customBag: draft)
            ScrollView {
                VStack(spacing: 8) {
                    PositionSliderRow(label: "Side", value: customBagSideFull(x), current: x, range: -maxX...maxX) { raw in
                        let snapped = Float(roundToInt(raw * 10)) / 10
                        x = abs(snapped) < 0.05 ? 0 : snapped
                    }
                    PositionSliderRow(label: "From back", value: customBagDepthFull(fromBack, sport), current: fromBack, range: 0...maxDepth) { raw in
                        fromBack = (Float(roundToInt(raw * 10)) / 10).clamped(0, maxDepth)
                    }
                    PositionSliderRow(label: "Rotation", value: customBagAngleText(angleDeg), current: Float(angleDeg), range: -180...180) { raw in
                        angleDeg = (roundToInt(raw / 5) * 5).clamped(-180, 180)
                    }
                    OutlinedTextField(label: "Position name", text: $name, isError: duplicate,
                                      supporting: duplicate ? "You already have a position with this name." : nil,
                                      selectAllOnFocus: true)
                        .padding(.horizontal, 24)
                        .padding(.top, 2)
                    HStack(spacing: 10) {
                        SecondaryButton(label: "Cancel", action: close)
                        PrimaryButton(label: editing ? "Save" : "Save position", action: { save(draft.with { $0.name = trimmed }) },
                                      enabled: !trimmed.isEmpty && !duplicate)
                    }
                    .padding(.horizontal, 24)
                    .padding(.top, 8)
                }
                .padding(.top, 14)
            }
        }
        .padding(.bottom, 16)
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .presentationBackground(palette.surface)
        .onAppear {
            guard !loaded else { return }
            loaded = true
            x = initial.x.clamped(-maxX, maxX)
            fromBack = initial.fromBack.clamped(0, maxDepth)
            angleDeg = initial.angleDeg.clamped(-180, 180)
            name = initial.name
        }
        .materialDialog(isPresented: $confirmDelete) {
            AlertDialog(title: "Delete “\(initial.name)”?") {
                if usageCount > 0 { Text("Used by \(usageCount) \(usageCount == 1 ? "saved drill" : "saved drills").") }
            } buttons: {
                DialogDismissButton("Keep") { confirmDelete = false }
                TextButton("Delete") { confirmDelete = false; onDelete?() }
            }
        }
    }
}

private struct PositionSliderRow: View {
    let label: String
    let value: String
    let current: Float
    let range: ClosedRange<Float>
    let onChange: (Float) -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Text(label).textStyle(Typo.titleSmall)
                Spacer()
                Text(value).textStyle(NumberStyle.small).foregroundStyle(palette.onSurfaceVariant)
            }
            .padding(.horizontal, 24)
            Slider(value: Binding(get: { current }, set: { onChange($0) }), in: range)
                .tint(palette.primary)
                .padding(.horizontal, 36)
        }
    }
}
