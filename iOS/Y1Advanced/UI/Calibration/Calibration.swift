import SwiftUI

/// Trajectory Calibration. It changes only the app's predictions, never the Y1.
struct CalibrationScreen: View {
    let machineName: String?
    let sport: Sport
    let existing: CalibrationProfile?
    var showIntroInitially = false
    var onDismissIntro: () -> Void = {}
    /// Counts the calibration shots the app sent. A change marks the current shot as launched.
    var shotSent = 0
    let onFireStep: (CalibrationStep) -> Void
    let onSave: (CalibrationProfile) -> Void
    var onReset: (() -> Void)? = nil
    let back: () -> Void

    @Environment(\.palette) private var palette
    @State private var index = 0
    @State private var showHelp: Bool
    @State private var confirmReset = false
    @State private var saved: CalibrationProfile?
    @State private var marks: [CGPoint?]
    @State private var launched: [Bool]
    @State private var lastSent: Int

    private var steps: [CalibrationStep] { TrajectoryCalibration.steps(sport) }

    init(machineName: String?, sport: Sport = .Tennis, existing: CalibrationProfile?, showIntroInitially: Bool = false,
         onDismissIntro: @escaping () -> Void = {}, shotSent: Int = 0, onFireStep: @escaping (CalibrationStep) -> Void,
         onSave: @escaping (CalibrationProfile) -> Void, onReset: (() -> Void)? = nil, back: @escaping () -> Void) {
        self.machineName = machineName; self.sport = sport; self.existing = existing; self.showIntroInitially = showIntroInitially
        self.onDismissIntro = onDismissIntro; self.onFireStep = onFireStep; self.onSave = onSave; self.onReset = onReset
        self.back = back
        self.shotSent = shotSent
        _lastSent = State(initialValue: shotSent)
        _showHelp = State(initialValue: showIntroInitially)
        let steps = TrajectoryCalibration.steps(sport)
        _marks = State(initialValue: steps.map { step in
            existing?.samples.first { $0.sport == sport && $0.matches(step.visit) }
                .map { CGPoint(x: CGFloat($0.actualX), y: CGFloat($0.actualZ)) }
        })
        _launched = State(initialValue: Array(repeating: false, count: steps.count))
    }

    var body: some View {
        Group {
            if let saved {
                CalibrationSummary(profile: saved, machineName: machineName, shots: steps.count, redo: { self.saved = nil; index = 0 }, done: back)
            } else {
                stepPage
            }
        }
        .onChange(of: shotSent) { _, sent in
            if sent != lastSent {
                lastSent = sent
                launched[index] = true
            }
        }
    }

    private var stepPage: some View {
        let bag = ShotGeometry.calibrationBag(sport)
        let expected = steps.map { ShotGeometry.flight($0.visit, bag, profile: existing) }
        let step = steps[index]
        let mark = marks[index]
        let last = index == steps.count - 1
        return VStack(spacing: 0) {
            PageTitle(title: TrajectoryCalibration.title, back: back, section: machineName) {
                HStack(spacing: 0) {
                    IconButton(.info, "How to calibrate", tint: palette.onSurfaceVariant) { showHelp = true }
                    if onReset != nil && existing != nil {
                        IconButton(.restart, "Reset calibration", tint: palette.onSurfaceVariant) { confirmReset = true }
                    }
                }
            }
            CalibrationCourt(frame: CourtFrame(sport), flight: expected[index], mark: mark) { marks[index] = $0 }
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 0) {
                    Text(step.label).textStyle(Typo.titleMedium).foregroundStyle(palette.onSurface)
                    Text(mark.map(bounceText) ?? " ").textStyle(NumberStyle.small).foregroundStyle(palette.onSurfaceVariant)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                Text("\(index + 1) / \(steps.count)").textStyle(NumberStyle.small).foregroundStyle(palette.onPrimaryContainer)
                    .padding(.horizontal, 10).padding(.vertical, 4)
                    .background(RoundedRectangle(cornerRadius: Radius.extraSmall, style: .continuous).fill(palette.primaryContainer))
            }
            .padding(EdgeInsets(top: 12, leading: 20, bottom: 10, trailing: 16))
            Divider().overlay(palette.outlineVariant)
            HStack(spacing: 8) {
                IconButton(.chevronLeft, "Previous shot") { index -= 1 }
                    .disabled(index == 0).opacity(index == 0 ? 0.38 : 1)
                let fire = { onFireStep(step) }
                if !launched[index] && mark == nil {
                    ColouredButton(action: fire, fill: palette.primary, content: palette.onPrimary, minHeight: 56) {
                        HStack(spacing: 6) {
                            Icon(.play)
                            Text("Launch").textStyle(Typo.labelLarge)
                        }
                        .frame(maxWidth: .infinity)
                    }
                } else {
                    SecondaryButton(label: "Launch", action: fire, minHeight: 56, icon: .replay)
                }
                let next = { if last { save() } else { index += 1 } }
                if mark != nil {
                    ColouredButton(action: next, fill: palette.primary, content: palette.onPrimary, minHeight: 56) {
                        HStack(spacing: 6) {
                            Text(last ? "Save" : "Next").textStyle(Typo.labelLarge)
                            Icon(last ? .check : .chevronRight)
                        }
                        .frame(maxWidth: .infinity)
                    }
                } else if last {
                    SecondaryButton(label: "Save", action: next, enabled: marks.contains { $0 != nil }, minHeight: 56)
                } else {
                    SecondaryButton(label: "Skip", action: next, minHeight: 56)
                }
            }
            .padding(14)
        }
        // The swipe back leaves the page; Android's Back steps to the previous shot first, which the chevron does here.
        .materialDialog(isPresented: Binding(get: { confirmReset && onReset != nil }, set: { confirmReset = $0 })) {
            AlertDialog(title: "Reset trajectory calibration?") {
                DialogDismissButton("Cancel") { confirmReset = false }
                TextButton("Reset") { confirmReset = false; onReset?() }
            }
        }
        .materialDialog(isPresented: Binding(get: { showHelp }, set: { if !$0 { dismissHelp() } })) {
            AlertDialog(title: "How to calibrate", text: {
                VStack(alignment: .leading, spacing: 14) {
                    CalibrationDemo(frame: CourtFrame(sport))
                        .frame(height: 180)
                        .clipShape(RoundedRectangle(cornerRadius: Radius.small, style: .continuous))
                    if sport == .Padel {
                        GuideRow(number: 1, text: "Stand the Y1 in the middle of the back glass, its back against the glass, facing the net.")
                        GuideRow(number: 2, text: "Tap Launch and watch where the ball first bounces.")
                        GuideRow(number: 3, text: "Tap that spot on the court, then Next. Skip a ball you missed or one that hit the glass before it bounced.")
                    } else {
                        GuideRow(number: 1, text: "Stand the Y1 in the middle of the baseline, its back on the line, facing the net.")
                        GuideRow(number: 2, text: "Tap Launch and watch where the ball bounces.")
                        GuideRow(number: 3, text: "Tap that spot on the court, then Next. Skip a ball you missed.")
                    }
                }
            }) {
                TextButton("Got it", action: dismissHelp)
            }
        }
    }

    private func dismissHelp() {
        showHelp = false
        onDismissIntro()
    }

    private func save() {
        let samples = marks.enumerated().compactMap { i, at -> CalibrationSample? in
            guard let at else { return nil }
            let v = steps[i].visit
            return CalibrationSample(stepIndex: i, actualX: Float(at.x), actualZ: Float(at.y), wheelA: v.wheelA, wheelB: v.wheelB,
                                     pan: v.pan, elevation: v.elevation, sport: sport)
        }
        let profile = ShotGeometry.fitCalibration(machineName ?? "default", samples, sport)
        onSave(profile)
        saved = profile
    }
}

private extension CalibrationSample {
    func matches(_ visit: MachineVisit) -> Bool {
        wheelA == visit.wheelA && wheelB == visit.wheelB && pan == visit.pan && elevation == visit.elevation
    }
}

private func metres(_ value: CGFloat) -> String { String(format: "%.1f m", locale: Locale(identifier: "en_US"), abs(Double(value))) }

/// `at` is in court metres: x to the right, y from the net towards the receiving baseline.
private func bounceText(_ at: CGPoint) -> String {
    let side = abs(at.x) < 0.05 ? "centre" : at.x < 0 ? "\(metres(at.x)) left" : "\(metres(at.x)) right"
    return metres(at.y) + (at.y < 0 ? " short" : "") + " · " + side
}

private struct GuideRow: View {
    let number: Int
    let text: String
    @Environment(\.palette) private var palette

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            Text("\(number)").textStyle(NumberStyle.small).foregroundStyle(palette.onPrimaryContainer)
                .frame(width: 26, height: 26)
                .background(Circle().fill(palette.primaryContainer))
            // Inherits the dialog's onSurfaceVariant text colour, as on Android.
            Text(text).textStyle(Typo.bodyLarge)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}

/// The whole court seen from above, with the Y1 at the top and the receiving half below the net. Tennis leaves room
/// beside and behind the receiving half for balls that land out. A padel ball cannot land outside the glass, so the
/// view only leaves room to draw the glass.
private struct CourtFrame {
    let sport: Sport
    var padel: Bool { sport == .Padel }
    let halfWidth: CGFloat
    let half: CGFloat
    let span: CGFloat
    let far: CGFloat
    let near: CGFloat
    // Where a mark can go: anywhere in the view in tennis, and inside the glass in padel.
    private let markHalfWidth: CGFloat
    private let markFar: CGFloat
    private let markNear: CGFloat

    init(_ sport: Sport) {
        self.sport = sport
        let padel = sport == .Padel
        halfWidth = CGFloat(ShotGeometry.courtHalfWidth(sport))
        half = CGFloat(ShotGeometry.courtHalf(sport))
        // Metres of room beside and behind the receiving half, and behind the machine's back line or glass.
        let side = padel ? PadelGlassRoom : (sport == .Pickleball ? 1.1 : RunOffSide)
        let behind = padel ? PadelGlassRoom : (sport == .Pickleball ? 1.6 : RunOffBack)
        let behindBag = padel ? PadelGlassRoom : (sport == .Pickleball ? 0.6 : BehindBag)
        span = 2 * (halfWidth + side)
        far = half + behindBag
        near = half + behind
        markHalfWidth = padel ? halfWidth : span / 2
        markFar = padel ? half : far
        markNear = padel ? half : near
    }

    func clamp(_ at: CGPoint) -> CGPoint {
        CGPoint(x: min(max(at.x, -markHalfWidth), markHalfWidth), y: min(max(at.y, -markFar), markNear))
    }
}

// Metres of room beside and behind the receiving half, for balls that land out.
private let RunOffSide: CGFloat = 1.6
private let RunOffBack: CGFloat = 2.4
// Room behind the machine's baseline, so the bag is clear of the top edge.
private let BehindBag: CGFloat = 0.9
// Room outside the padel glass for the glass itself.
private let PadelGlassRoom: CGFloat = 0.35

/// Court metres to canvas: x right, z from the net towards the receiving baseline or glass.
private struct CourtView {
    let frame: CourtFrame
    let scale: CGFloat
    private let centre: CGFloat
    private let top: CGFloat

    init(_ size: CGSize, _ frame: CourtFrame) {
        self.frame = frame
        scale = min(size.width / frame.span, size.height / (frame.far + frame.near))
        centre = size.width / 2
        top = (size.height - (frame.far + frame.near) * scale) / 2
    }

    func pt(_ x: CGFloat, _ z: CGFloat) -> CGPoint { CGPoint(x: centre + x * scale, y: top + (z + frame.far) * scale) }
    func pt(_ x: Float, _ z: Float) -> CGPoint { pt(CGFloat(x), CGFloat(z)) }

    func court(_ at: CGPoint) -> CGPoint {
        frame.clamp(CGPoint(x: (at.x - centre) / scale, y: (at.y - top) / scale - frame.far))
    }
}

private func line(_ context: GraphicsContext, _ color: Color, _ a: CGPoint, _ b: CGPoint, _ width: CGFloat,
                  dash: [CGFloat] = [], cap: CGLineCap = .butt) {
    var p = Path(); p.move(to: a); p.addLine(to: b)
    context.stroke(p, with: .color(color), style: StrokeStyle(lineWidth: width, lineCap: cap, dash: dash))
}

private func circle(_ center: CGPoint, _ r: CGFloat) -> Path {
    Path(ellipseIn: CGRect(x: center.x - r, y: center.y - r, width: 2 * r, height: 2 * r))
}

private func drawWholeCourt(_ context: GraphicsContext, _ size: CGSize, _ view: CourtView, _ colours: CourtPalette, _ pen: CGFloat) {
    switch view.frame.sport {
    case .Tennis: drawTennisCourt(context, size, view, colours, pen)
    case .Padel: drawPadelCourt(context, size, view, colours, pen)
    case .Pickleball: drawPickleballCourt(context, size, view, colours, pen)
    }
    let back = view.pt(0, -view.frame.half)
    let w = max(0.45 * view.scale, 8)
    let d = max(0.6 * view.scale, 11)
    let bag = Path(roundedRect: CGRect(x: back.x - w, y: back.y, width: w * 2, height: d), cornerRadius: w * 0.45)
    context.fill(bag, with: .color(AdvancedRed))
    context.stroke(bag, with: .color(.white.opacity(0.85)), lineWidth: 1.2)
}

private func drawPickleballCourt(_ context: GraphicsContext, _ size: CGSize, _ view: CourtView,
                                 _ colours: CourtPalette, _ pen: CGFloat) {
    let half = CGFloat(PickleballCourt.halfWidth), base = CGFloat(PickleballCourt.half), kitchen = CGFloat(PickleballCourt.kitchen)
    let court = Path(CGRect(origin: view.pt(-half, -base), size: CGSize(width: 2 * half * view.scale, height: 2 * base * view.scale)))
    let zone = Path(CGRect(origin: view.pt(-half, -kitchen), size: CGSize(width: 2 * half * view.scale, height: 2 * kitchen * view.scale)))
    context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(colours.deep))
    context.fill(court, with: .color(colours.surface))
    context.fill(zone, with: .color(colours.service))
    context.stroke(court, with: .color(colours.line), lineWidth: pen)
    for side: CGFloat in [-1, 1] {
        line(context, colours.line, view.pt(-half, side * kitchen), view.pt(half, side * kitchen), pen)
        line(context, colours.line, view.pt(0, side * kitchen), view.pt(0, side * base), pen)
    }
    drawNet(context, view, CGFloat(PickleballCourt.netReach), pen)
}

private func drawTennisCourt(_ context: GraphicsContext, _ size: CGSize, _ view: CourtView, _ colours: CourtPalette, _ pen: CGFloat) {
    let half = CGFloat(TennisCourt.halfWidth)
    let base = CGFloat(TennisCourt.half)
    let singles = CGFloat(TennisCourt.singlesHalfWidth)
    let service = CGFloat(TennisCourt.service)
    context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(colours.deep))
    let courtRect = CGRect(origin: view.pt(-half, -base), size: CGSize(width: 2 * half * view.scale, height: 2 * base * view.scale))
    context.fill(Path(courtRect), with: .color(colours.surface))
    context.fill(Path(CGRect(origin: view.pt(-singles, -service),
                             size: CGSize(width: 2 * singles * view.scale, height: 2 * service * view.scale))),
                 with: .color(colours.service))
    context.stroke(Path(courtRect), with: .color(colours.line), lineWidth: pen)
    for side in [-singles, singles] { line(context, colours.line, view.pt(side, -base), view.pt(side, base), pen) }
    for z in [-service, service] { line(context, colours.line, view.pt(-singles, z), view.pt(singles, z), pen) }
    line(context, colours.line, view.pt(0, -service), view.pt(0, service), pen)
    for end: CGFloat in [-1, 1] { line(context, colours.line, view.pt(0, end * base), view.pt(0, end * (base - 0.25)), pen) }
    drawNet(context, view, CGFloat(TennisCourt.netReach), pen)
}

/// FIP lines: the service lines run from glass to glass, and the centre line reaches 20 cm past them.
private func drawPadelCourt(_ context: GraphicsContext, _ size: CGSize, _ view: CourtView, _ colours: CourtPalette, _ pen: CGFloat) {
    let half = CGFloat(PadelCourt.halfWidth)
    let base = CGFloat(PadelCourt.half)
    let service = CGFloat(PadelCourt.service)
    context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(colours.deep))
    let courtRect = CGRect(origin: view.pt(-half, -base), size: CGSize(width: 2 * half * view.scale, height: 2 * base * view.scale))
    context.fill(Path(courtRect), with: .color(colours.surface))
    context.fill(Path(CGRect(origin: view.pt(-half, -service),
                             size: CGSize(width: 2 * half * view.scale, height: 2 * service * view.scale))),
                 with: .color(colours.service))
    for z in [-service, service] { line(context, colours.line, view.pt(-half, z), view.pt(half, z), pen) }
    let centre = service + CGFloat(PadelCourt.centreLinePast)
    line(context, colours.line, view.pt(0, -centre), view.pt(0, centre), pen)
    // The glass all round, drawn just outside the playing surface.
    let glass = max(0.14 * view.scale, 3)
    context.stroke(Path(courtRect.insetBy(dx: -glass / 2, dy: -glass / 2)), with: .color(colours.glass.opacity(0.85)),
                   lineWidth: glass)
    drawNet(context, view, CGFloat(PadelCourt.netReach), pen)
}

private func drawNet(_ context: GraphicsContext, _ view: CourtView, _ reach: CGFloat, _ pen: CGFloat) {
    let shadow = pen * 0.8
    line(context, Ink.opacity(0.35), view.pt(-reach, 0).offsetBy(dy: shadow), view.pt(reach, 0).offsetBy(dy: shadow), pen * 1.6)
    line(context, .white, view.pt(-reach, 0), view.pt(reach, 0), pen * 1.2, cap: .round)
}

private extension CGPoint {
    func offsetBy(dx: CGFloat = 0, dy: CGFloat = 0) -> CGPoint { CGPoint(x: x + dx, y: y + dy) }
}

/// A drag moves the mark by the finger's movement instead of to the finger, so the finger does not hide the mark.
private struct CalibrationCourt: View {
    let frame: CourtFrame
    let flight: ShotFlight
    let mark: CGPoint?
    let onMark: (CGPoint) -> Void
    @Environment(\.palette) private var palette
    @State private var dragging = false
    @State private var anchor: CGPoint?
    @State private var size: CGSize = .zero

    var body: some View {
        let colours = palette.shotCourt(frame.sport)
        Canvas { context, size in
            let view = CourtView(size, frame)
            drawWholeCourt(context, size, view, colours, 2)
            // In padel the far glass stands at 10 m, so the last label is 8 m.
            for metre in stride(from: 2, through: frame.padel ? 8 : 12, by: 2) {
                let at = view.pt(-frame.halfWidth, CGFloat(metre))
                line(context, colours.target.opacity(0.6), at.offsetBy(dx: -6), at, 1.5)
                context.draw(Text("\(metre) m").textStyle(Typo.labelSmall).foregroundColor(colours.target),
                             at: at.offsetBy(dx: -9), anchor: .trailing)
            }
            var path = Path()
            for (i, p) in flight.points.enumerated() {
                let at = view.pt(p.x, p.z)
                if i == 0 { path.move(to: at) } else { path.addLine(to: at) }
            }
            context.stroke(path, with: .color(.white.opacity(0.7)), style: StrokeStyle(lineWidth: 2, lineCap: .round, dash: [7, 6]))
            let end = flight.points.last!
            if !flight.stopped {
                let ring = max(CGFloat(ShotGeometry.landingRadius) * view.scale, 12)
                let at = view.pt(end.x, end.z)
                context.fill(circle(at, ring), with: .color(.white.opacity(0.14)))
                context.stroke(circle(at, ring), with: .color(.white.opacity(0.85)), style: StrokeStyle(lineWidth: 1.8, dash: [7, 6]))
            }
            if let mark {
                let at = view.pt(mark.x, mark.y)
                if dragging {
                    drawGuides(context, size, at: at, mark: mark, centre: view.pt(0, mark.y), net: view.pt(mark.x, 0), pill: colours.deep)
                }
                context.fill(circle(at, 14), with: .color(AdvancedRed.opacity(dragging ? 0.14 : 0.26)))
                context.stroke(circle(at, 14), with: .color(AdvancedRed), lineWidth: 2.8)
                context.fill(circle(at, 3), with: .color(AdvancedRed))
                context.fill(circle(at, 1.5), with: .color(.white))
            }
        }
        .onGeometryChange(for: CGSize.self) { $0.size } action: { size = $0 }
        .contentShape(Rectangle())
        .blocksContentSwipeBack()
        .gesture(DragGesture(minimumDistance: 0)
            .onChanged { value in
                let view = CourtView(size, frame)
                let moved = hypot(value.translation.width, value.translation.height) > 10
                if !moved { return }
                if anchor == nil {
                    dragging = true
                    // The drag starts from the current mark, or from where the finger went down.
                    let start = mark ?? view.court(value.startLocation)
                    anchor = start
                }
                guard let anchor else { return }
                onMark(frame.clamp(CGPoint(x: anchor.x + value.translation.width / view.scale,
                                           y: anchor.y + value.translation.height / view.scale)))
            }
            .onEnded { value in
                if anchor == nil { onMark(CourtView(size, frame).court(value.location)) }
                anchor = nil
                dragging = false
            })
        .accessibilityElement()
        .accessibilityLabel(frame.padel ? "Court with the bag against the far back glass. Tap where the ball bounced."
                            : "Court with the bag on the far baseline. Tap where the ball bounced.")
        .accessibilityValue(mark.map { "Marked " + bounceText($0) } ?? "")
        .accessibilityAddTraits(.allowsDirectInteraction)
    }

    private func drawGuides(_ context: GraphicsContext, _ size: CGSize, at: CGPoint, mark: CGPoint, centre: CGPoint,
                            net: CGPoint, pill: Color) {
        let guide = Color.white.opacity(0.8)
        line(context, guide, at, centre, 1.4, dash: [5, 4])
        line(context, guide, at, net, 1.4, dash: [5, 4])
        let clear: CGFloat = 34
        func label(_ text: String, _ middle: CGPoint) {
            let style = NumberStyle.small.with { $0.size = Typo.labelMedium.size }
            let resolved = context.resolve(Text(text).textStyle(style).foregroundColor(.white))
            let measured = resolved.measure(in: size)
            let w = measured.width + 12, h = measured.height + 6
            let x = min(max(middle.x - w / 2, 4), size.width - w - 4)
            let y = min(max(middle.y - h / 2, 4), size.height - h - 4)
            context.fill(Path(roundedRect: CGRect(x: x, y: y, width: w, height: h), cornerRadius: 6), with: .color(pill.opacity(0.92)))
            context.draw(resolved, at: CGPoint(x: x + 6, y: y + 3), anchor: .topLeading)
        }
        label(metres(mark.y), CGPoint(x: at.x, y: mark.y >= 0 ? min((at.y + net.y) / 2, at.y - clear)
                                                             : max((at.y + net.y) / 2, at.y + clear)))
        if abs(mark.x) >= 0.05 {
            let x = mark.x < 0 ? max((at.x + centre.x) / 2, at.x + clear) : min((at.x + centre.x) / 2, at.x - clear)
            label(metres(mark.x), CGPoint(x: x, y: at.y - 18))
        }
    }
}

/// The guide's loop: a ball flies, bounces away from the predicted spot, and a tap marks it.
private struct CalibrationDemo: View {
    let frame: CourtFrame
    @Environment(\.palette) private var palette

    var body: some View {
        let colours = palette.shotCourt(frame.sport)
        TimelineView(.animation) { timeline in
            let t = CGFloat(timeline.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 3.6) / 3.6)
            Canvas { context, size in
                let view = CourtView(size, frame)
                drawWholeCourt(context, size, view, colours, 1.3)
                let bag = view.pt(0, -frame.half + 0.6)
                let expected = frame.padel ? view.pt(CGFloat(0), 5.5) : view.pt(CGFloat(0), 7)
                let actual = frame.padel ? view.pt(CGFloat(1), 6.6) : view.pt(CGFloat(1.2), 8.4)
                line(context, .white.opacity(0.7), bag, expected, 1.3, dash: [5, 4])
                context.stroke(circle(expected, 7), with: .color(.white.opacity(0.85)), style: StrokeStyle(lineWidth: 1.3, dash: [5, 4]))
                // Animation stages: the ball flies from 0 to 0.35 and bounces from 0.35 to 0.5, a tap shows at 0.55, then
                // the mark holds.
                if t < 0.35 {
                    let u = t / 0.35
                    context.fill(circle(CGPoint(x: bag.x + (actual.x - bag.x) * u, y: bag.y + (actual.y - bag.y) * u), 3.5),
                                 with: .color(.white))
                } else if t < 0.5 {
                    let u = (t - 0.35) / 0.15
                    context.stroke(circle(actual, 3.5 + u * 9), with: .color(.white.opacity(1 - u)), lineWidth: 1.5)
                }
                if (0.55...0.7).contains(t) {
                    let u = (t - 0.55) / 0.15
                    context.fill(circle(actual, 9 + u * 12), with: .color(.white.opacity(0.35 * (1 - u))))
                }
                if t >= 0.55 {
                    context.fill(circle(actual, 9), with: .color(AdvancedRed.opacity(0.26)))
                    context.stroke(circle(actual, 9), with: .color(AdvancedRed), lineWidth: 2)
                    context.fill(circle(actual, 1.4), with: .color(.white))
                }
            }
        }
        .accessibilityHidden(true)
    }
}

private struct CalibrationSummary: View {
    let profile: CalibrationProfile
    let machineName: String?
    let shots: Int
    let redo: () -> Void
    let done: () -> Void
    @Environment(\.palette) private var palette
    @State private var appeared = false

    var body: some View {
        let before = ShotGeometry.calibrationMiss(nil, profile.samples)
        let after = ShotGeometry.calibrationMiss(profile, profile.samples)
        // A middle-court ball, straight: speed 9 at 45° in tennis. In padel that ball reaches the glass, so speed 7.
        let bag = ShotGeometry.calibrationBag(profile.sport)
        let speed = profile.sport == .Pickleball ? 6 : (profile.sport == .Padel ? 7 : 9)
        func reach(_ p: CalibrationProfile?) -> Double {
            let end = ShotGeometry.flight(speed, 45, 0, 0, bag, profile: p).points.last!
            return hypot(Double(end.x), Double(end.z - ShotGeometry.bagZ(bag)))
        }
        let distance = (reach(profile) / reach(nil) - 1) * 100
        let us = Locale(identifier: "en_US")
        let aimCentre = abs(profile.aimOffsetDeg) < 0.05 ? "Centre"
            : profile.aimOffsetDeg < 0 ? String(format: "%.1f° left", locale: us, -profile.aimOffsetDeg)
            : String(format: "%.1f° right", locale: us, profile.aimOffsetDeg)
        let card = RoundedRectangle(cornerRadius: Radius.medium, style: .continuous)
        return VStack(spacing: 0) {
            PageTitle(title: TrajectoryCalibration.title, back: done, section: machineName)
            ScrollView {
                VStack(spacing: 0) {
                    SavedCheck().padding(.top, 28)
                    Text("Calibration saved!").textStyle(Typo.headlineSmall).foregroundStyle(palette.onSurface)
                        .multilineTextAlignment(.center).accessibilityAddTraits(.isHeader)
                        .padding(.top, 18)
                        .entrance(appeared, delay: summaryTitleDelay)
                    AverageMiss(before: before, after: after)
                        .padding(.top, 28)
                        .entrance(appeared, delay: summaryMissDelay)
                    VStack(alignment: .leading, spacing: 0) {
                        Text("Details").textStyle(Typo.titleSmall).foregroundStyle(palette.onSurfaceVariant)
                            .accessibilityAddTraits(.isHeader)
                            .padding(.leading, 4).padding(.bottom, 8)
                        VStack(spacing: 0) {
                            SummaryRow(label: "Distance", value: signed(distance, 0, " %"))
                            SummaryRow(label: "Launch angle", value: signed(profile.angleOffsetDeg, 1, "°"))
                            SummaryRow(label: "Aim width", value: "\(roundToInt(profile.aimScale * 100)) %")
                            SummaryRow(label: "Aim centre", value: aimCentre)
                            SummaryRow(label: "Spin", value: "\(roundToInt(profile.spinScale * 100)) %")
                            SummaryRow(label: "Marked bounces", value: "\(profile.samples.count) of \(shots)",
                                       divider: false)
                        }
                        .background(card.fill(palette.surface))
                        .clipShape(card)
                        .overlay(card.stroke(palette.outlineVariant.opacity(0.7), lineWidth: 1))
                    }
                    .padding(.top, 32)
                    .entrance(appeared, delay: summaryDetailsDelay)
                }
                .frame(maxWidth: .infinity)
                .padding(.horizontal, 20).padding(.bottom, 24)
            }
            Divider().overlay(palette.outlineVariant)
            HStack(spacing: 10) {
                SecondaryButton(label: "Redo", action: redo, icon: .replay)
                ColouredButton(action: done, fill: palette.primary, content: palette.onPrimary, minHeight: 54) {
                    HStack(spacing: 6) {
                        Icon(.check)
                        Text("Done").textStyle(Typo.labelLarge)
                    }
                    .frame(maxWidth: .infinity)
                }
            }
            .padding(14)
        }
        .onAppear { appeared = true }
    }
}

private let summaryTitleDelay = 0.26
private let summaryMissDelay = 0.38
private let summaryDetailsDelay = 0.5

private extension View {
    /// Fades in and rises a little, `delay` seconds after the summary opens.
    func entrance(_ shown: Bool, delay: Double) -> some View {
        opacity(shown ? 1 : 0)
            .offset(y: shown ? 0 : 14)
            .animation(.timingCurve(0, 0, 0.2, 1, duration: 0.36).delay(delay), value: shown)
    }
}

/// The circle pops in, the check draws itself, the phone gives a confirm tap, and one soft ring spreads out.
private struct SavedCheck: View {
    @Environment(\.palette) private var palette
    @State private var pop = 0.0
    @State private var tick = 0.0
    @State private var ring = 0.0
    private let size: CGFloat = 92

    var body: some View {
        ZStack {
            Circle().stroke(palette.success, lineWidth: 2)
                .modifier(RingPulse(progress: ring))
            ZStack {
                Circle().fill(palette.successContainer)
                CheckStroke().trim(from: 0, to: tick)
                    .stroke(palette.success, style: StrokeStyle(lineWidth: size * 0.075, lineCap: .round, lineJoin: .round))
            }
            .scaleEffect(pop)
        }
        .frame(width: size, height: size)
        .accessibilityElement()
        .accessibilityLabel("Saved")
        .task {
            withAnimation(.spring(response: 0.36, dampingFraction: 0.55)) { pop = 1 }
            try? await Task.sleep(for: .milliseconds(160))
            withAnimation(.timingCurve(0.4, 0, 0.2, 1, duration: 0.3)) { tick = 1 }
            try? await Task.sleep(for: .milliseconds(300))
            confirmHaptic()
            withAnimation(.timingCurve(0, 0, 0.2, 1, duration: 0.7)) { ring = 1 }
        }
    }
}

private struct CheckStroke: Shape {
    func path(in r: CGRect) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: r.minX + r.width * 0.29, y: r.minY + r.height * 0.52))
        path.addLine(to: CGPoint(x: r.minX + r.width * 0.44, y: r.minY + r.height * 0.67))
        path.addLine(to: CGPoint(x: r.minX + r.width * 0.72, y: r.minY + r.height * 0.37))
        return path
    }
}

/// Grows and fades while `progress` runs from 0 to 1; hidden before and after.
private struct RingPulse: ViewModifier, Animatable {
    nonisolated var progress: Double
    nonisolated var animatableData: Double {
        get { progress }
        set { progress = newValue }
    }

    func body(content: Content) -> some View {
        content.scaleEffect(1 + 0.4 * progress)
            .opacity(progress > 0 && progress < 1 ? 0.3 * (1 - progress) : 0)
    }
}

/// The miss before and after the fit. The after value counts down from the before value.
private struct AverageMiss: View {
    let before: Double
    let after: Double
    @Environment(\.palette) private var palette
    @State private var shown: Double

    init(before: Double, after: Double) {
        self.before = before
        self.after = after
        _shown = State(initialValue: before)
    }

    var body: some View {
        let us = Locale(identifier: "en_US")
        VStack(spacing: 8) {
            Text("Average miss").textStyle(Typo.titleSmall).foregroundStyle(palette.onSurfaceVariant)
            HStack(spacing: 20) {
                MissValue(value: before, label: "Before", tint: palette.onSurfaceVariant)
                Icon(.arrowForward, size: 22).foregroundStyle(palette.onSurfaceVariant).padding(.bottom, 18)
                MissValue(value: shown, label: "After", tint: palette.onSurface)
            }
        }
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(String(format: "Average miss: %.1f m before, %.1f m after", locale: us, before, after))
        .task {
            try? await Task.sleep(for: .milliseconds(Int((summaryMissDelay + 0.22) * 1000)))
            withAnimation(.timingCurve(0.4, 0, 0.2, 1, duration: 0.7)) { shown = after }
        }
    }
}

/// Animatable, so the number counts while it changes.
private struct MissValue: View, Animatable {
    nonisolated var value: Double
    let label: String
    let tint: Color
    @Environment(\.palette) private var palette
    nonisolated var animatableData: Double {
        get { value }
        set { value = newValue }
    }

    var body: some View {
        VStack(spacing: 0) {
            Text(String(format: "%.1f m", locale: Locale(identifier: "en_US"), value))
                .textStyle(NumberStyle.large).foregroundStyle(tint).lineLimit(1)
            Text(label).textStyle(Typo.labelMedium).foregroundStyle(palette.onSurfaceVariant)
        }
    }
}

private func signed(_ value: Double, _ decimals: Int, _ unit: String) -> String {
    let text = String(format: "%.\(decimals)f", locale: Locale(identifier: "en_US"), abs(value))
    if Double(text) == 0 { return "0\(unit)" }
    return value < 0 ? "−\(text)\(unit)" : "+\(text)\(unit)"
}

private struct SummaryRow: View {
    let label: String
    let value: String
    var divider = true
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Text(label).textStyle(Typo.bodyLarge).foregroundStyle(palette.onSurface)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Text(value).textStyle(NumberStyle.small).foregroundStyle(palette.onSurface)
            }
            .frame(minHeight: 52)
            .padding(.horizontal, 16)
            .accessibilityElement(children: .combine)
            if divider { Divider().overlay(palette.outlineVariant.opacity(0.7)).padding(.horizontal, 16) }
        }
    }
}
