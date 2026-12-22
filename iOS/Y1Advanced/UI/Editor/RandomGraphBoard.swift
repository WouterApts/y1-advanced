import SwiftUI
import UIKit

private let NodeSize: CGFloat = 48
private let GroupPadding: CGFloat = 6
private let MemberGap: CGFloat = 4

func stateHeight(_ state: DrillState) -> CGFloat { state.members.count == 1 ? NodeSize : NodeSize + GroupPadding * 2 }

/// Scales the dynamic drill board down smoothly on compact screens so more nodes and links stay visible at once.
func graphBoardScale(for width: CGFloat) -> CGFloat {
    guard width > 0 else { return 1 }
    return (0.80 + (width - 375) / (430 - 375) * 0.20).clamped(0.78, 1.0)
}

func stateWidth(_ state: DrillState) -> CGFloat {
    let count = min(state.members.count, 4)
    return count == 1 ? NodeSize : NodeSize * CGFloat(count) + MemberGap * CGFloat(count - 1) + GroupPadding * 2
}

/// A single stationary touch layer over the entire board, mirroring Android's `Box(...).pointerInput` state machine:
/// - Tap a node/member to edit (or select while grouping)
/// - Double-tap background or node (outside grouping) to center on the starting shot
/// - Tap a percentage pill to open its connections
/// - Drag a node (beyond touch slop before the long-press timeout) to move it
/// - Hold a node (for 0.4 s within touch slop) then drag anywhere to link it to another node
/// - Drag the background to pan
///
/// Running all board touches in one stationary UIView avoids SwiftUI gesture-graph conflicts and moving-view coordinate drift.
private struct BoardTouchOverlay: UIViewRepresentable {
    struct Snapshot {
        let states: [DrillState]
        let centres: [String: CGPoint]
        let routePills: [(pill: CGRect, sourceId: String)]
        let grouping: Bool
        let scale: CGFloat
        let onLinkBegan: (DrillState, CGPoint) -> Void
        let onLinkChanged: (CGPoint) -> Void
        let onLinkEnded: (DrillState, CGPoint) -> Void
        let onLinkCancelled: () -> Void
        let onMoveBegan: (DrillState, CGPoint) -> Void
        let onMoveChanged: (CGPoint) -> Void
        let onMoveEnded: (DrillState, CGPoint) -> Void
        let onMoveCancelled: () -> Void
        let onPanBy: (CGPoint) -> Void
        let onPick: (DrillState, Step?) -> Void
        let onOpenConnections: (DrillState) -> Void
        let onDoubleTap: () -> Void
    }

    let snapshot: Snapshot

    func makeUIView(context: Context) -> BoardTouchUIView {
        let view = BoardTouchUIView()
        view.backgroundColor = .clear
        view.isMultipleTouchEnabled = true
        view.snapshot = snapshot
        return view
    }

    func updateUIView(_ uiView: BoardTouchUIView, context: Context) {
        let wasGrouping = uiView.snapshot?.grouping ?? false
        uiView.snapshot = snapshot
        if !wasGrouping && snapshot.grouping {
            uiView.cancelActiveGesture()
        }
    }
}

private final class BoardTouchUIView: UIView {
    private enum Mode {
        case idle
        case pendingNode(source: DrillState, member: Step?, down: CGPoint)
        case pendingBackground(down: CGPoint)
        case moving(source: DrillState)
        case linking(source: DrillState)
        case panning(last: CGPoint)
    }

    private static let longPressMillis = 400
    private static let doubleTapMillis = 220
    private static let nodeTouchSlop: CGFloat = 10
    private static let panTouchSlop: CGFloat = 6

    var snapshot: BoardTouchOverlay.Snapshot?
    private var activeTouch: UITouch?
    private var mode: Mode = .idle
    private var longPressTask: Task<Void, Never>?
    private var singleTapTask: Task<Void, Never>?

    private func hitNode(_ point: CGPoint) -> DrillState? {
        guard let snap = snapshot else { return nil }
        return snap.states.reversed().first { state in
            guard let centre = snap.centres[state.id] else { return false }
            return abs(point.x - centre.x) <= stateWidth(state) / 2 && abs(point.y - centre.y) <= stateHeight(state) / 2
        }
    }

    private func hitMember(in state: DrillState, at point: CGPoint) -> Step? {
        if state.members.count <= 1 { return state.members.first }
        guard let centre = snapshot?.centres[state.id] else { return state.members.first }
        let visible = state.members.count > 4 ? 3 : state.members.count
        let slots = visible + (visible < state.members.count ? 1 : 0)
        let left = centre.x - stateWidth(state) / 2 + GroupPadding
        let stride = NodeSize + MemberGap
        let index = Int(floor((point.x - left + MemberGap / 2) / stride)).clamped(0, slots - 1)
        return index < visible ? state.members[index] : nil
    }

    func cancelActiveGesture() {
        longPressTask?.cancel()
        longPressTask = nil
        let previous = mode
        mode = .idle
        activeTouch = nil
        switch previous {
        case .linking: snapshot?.onLinkCancelled()
        case .moving: snapshot?.onMoveCancelled()
        default: break
        }
    }

    private func boardPoint(of touch: UITouch) -> CGPoint {
        let p = touch.location(in: self)
        let s = max(snapshot?.scale ?? 1, 0.01)
        return CGPoint(x: p.x / s, y: p.y / s)
    }

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let snap = snapshot else { return }
        if activeTouch != nil || (event?.allTouches?.filter { $0.phase != .ended && $0.phase != .cancelled }.count ?? 0) > 1 {
            cancelActiveGesture()
            return
        }
        guard let touch = touches.first else { return }
        let point = boardPoint(of: touch)
        activeTouch = touch
        if let source = hitNode(point) {
            let member = hitMember(in: source, at: point)
            mode = .pendingNode(source: source, member: member, down: point)
            if !snap.grouping {
                longPressTask?.cancel()
                let sourceId = source.id
                longPressTask = Task { @MainActor [weak self] in
                    try? await Task.sleep(for: .milliseconds(Self.longPressMillis))
                    guard !Task.isCancelled, let self, self.activeTouch != nil,
                          case let .pendingNode(src, _, down) = self.mode, src.id == sourceId else { return }
                    self.singleTapTask?.cancel()
                    self.singleTapTask = nil
                    self.mode = .linking(source: src)
                    self.snapshot?.onLinkBegan(src, down)
                }
            }
        } else {
            mode = .pendingBackground(down: point)
        }
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let activeTouch, touches.contains(activeTouch), let snap = snapshot else { return }
        let point = boardPoint(of: activeTouch)
        let invScale = 1 / max(snap.scale, 0.01)
        switch mode {
        case let .pendingNode(source, _, down):
            if !snap.grouping && hypot(point.x - down.x, point.y - down.y) >= Self.nodeTouchSlop * invScale {
                longPressTask?.cancel()
                longPressTask = nil
                singleTapTask?.cancel()
                singleTapTask = nil
                mode = .moving(source: source)
                snap.onMoveBegan(source, down)
                snap.onMoveChanged(point)
            }
        case let .pendingBackground(down):
            if hypot(point.x - down.x, point.y - down.y) >= Self.panTouchSlop * invScale {
                singleTapTask?.cancel()
                singleTapTask = nil
                mode = .panning(last: point)
                snap.onPanBy(CGPoint(x: point.x - down.x, y: point.y - down.y))
            }
        case .moving:
            snap.onMoveChanged(point)
        case .linking:
            snap.onLinkChanged(point)
        case let .panning(last):
            mode = .panning(last: point)
            snap.onPanBy(CGPoint(x: point.x - last.x, y: point.y - last.y))
        case .idle:
            break
        }
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let activeTouch, touches.contains(activeTouch) else { return }
        let point = boardPoint(of: activeTouch)
        let tapCount = activeTouch.tapCount
        longPressTask?.cancel()
        longPressTask = nil
        let finished = mode
        mode = .idle
        self.activeTouch = nil
        guard let snap = snapshot else { return }
        switch finished {
        case let .moving(source):
            snap.onMoveEnded(source, point)
        case let .linking(source):
            snap.onLinkEnded(source, point)
        case .panning, .idle:
            break
        case let .pendingNode(source, member, _):
            if snap.grouping {
                singleTapTask?.cancel()
                singleTapTask = nil
                snap.onPick(source, member)
            } else if tapCount >= 2 {
                singleTapTask?.cancel()
                singleTapTask = nil
                snap.onDoubleTap()
            } else {
                singleTapTask?.cancel()
                singleTapTask = Task { @MainActor [weak self] in
                    try? await Task.sleep(for: .milliseconds(Self.doubleTapMillis))
                    guard !Task.isCancelled, let self else { return }
                    self.singleTapTask = nil
                    self.snapshot?.onPick(source, member)
                }
            }
        case .pendingBackground:
            if let route = snap.routePills.first(where: { $0.pill.insetBy(dx: -10, dy: -10).contains(point) }),
               let state = snap.states.first(where: { $0.id == route.sourceId }) {
                singleTapTask?.cancel()
                singleTapTask = nil
                snap.onOpenConnections(state)
            } else if tapCount >= 2 {
                singleTapTask?.cancel()
                singleTapTask = nil
                snap.onDoubleTap()
            }
        }
    }

    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent?) {
        guard let activeTouch, touches.contains(activeTouch) else { return }
        cancelActiveGesture()
    }
}

/// The board where the user places the shots of a dynamic drill and connects them. Positions are in points with the
/// pan added, as Android's are in dp.
struct RandomGraphBoard: View {
    let graph: RandomGraph
    let pan: CGPoint
    let selected: [String]
    let copiedId: String?
    let centerOnStart: () -> Void
    let grouping: Bool
    let panBy: (CGPoint) -> Void
    let move: (DrillState, CGPoint) -> Void
    let pick: (DrillState, Step?) -> Void
    let openConnections: (DrillState) -> Void
    let connect: (DrillState, DrillState) -> Void

    @Environment(\.palette) private var palette
    @State private var moving: String?
    @State private var linking: String?
    @State private var finger: CGPoint = .zero
    @State private var origin: CGPoint = .zero
    @State private var initialPan: CGPoint = .zero
    @State private var boardSize: CGSize = .zero
    @State private var bob: CGFloat = 0

    var body: some View {
        let centres = centres()
        let hover = linking.flatMap { sourceId in hit(onBoard(finger), centres, excluding: sourceId, padding: 6)?.id }
        let routes = routeShapes(centres)
        GeometryReader { geo in
            let scale = graphBoardScale(for: geo.size.width)
            let logicalSize = CGSize(width: geo.size.width / scale, height: geo.size.height / scale)
            ZStack(alignment: .topLeading) {
                ZStack(alignment: .topLeading) {
                    Canvas { context, size in
                        let grid: CGFloat = 20
                        var x = pan.x.truncatingRemainder(dividingBy: grid)
                        while x < size.width {
                            var y = pan.y.truncatingRemainder(dividingBy: grid)
                            while y < size.height {
                                context.fill(Path(ellipseIn: CGRect(x: x - 1, y: y - 1, width: 2, height: 2)), with: .color(palette.outlineVariant))
                                y += grid
                            }
                            x += grid
                        }
                        for route in routes {
                            let ink = linking != nil || route.percent == 0 ? palette.outline : palette.onSurfaceVariant
                            context.stroke(route.path, with: .color(ink),
                                           style: StrokeStyle(lineWidth: 1.5, dash: route.percent == 0 ? [4, 3] : []))
                            context.fill(route.arrow, with: .color(ink))
                            let pill = Path(roundedRect: route.pill, cornerRadius: route.pill.height / 2)
                            context.fill(pill, with: .color(palette.surface))
                            context.stroke(pill, with: .color(palette.outlineVariant), lineWidth: 1)
                            context.draw(Text(route.label).textStyle(NumberStyle.chance)
                                .foregroundColor(route.percent == 0 ? palette.onSurfaceVariant : palette.onSurface),
                                         at: CGPoint(x: route.pill.midX, y: route.pill.midY))
                        }
                        if let linking, let from = centres[linking] {
                            let end = hover.flatMap { centres[$0] } ?? onBoard(finger)
                            var line = Path(); line.move(to: from); line.addLine(to: end)
                            context.stroke(line, with: .color(palette.secondary), lineWidth: 3)
                            context.fill(Path(ellipseIn: CGRect(x: end.x - 5, y: end.y - 5, width: 10, height: 10)), with: .color(palette.secondary))
                        }
                    }
                    .accessibilityLabel("Drill pattern board")
                    .accessibilityAction(named: "Center on starting shot") { centerOnStart() }

                    ForEach(graph.states) { state in
                        let centre = centres[state.id] ?? .zero
                        let active = selected.contains(state.id) || state.id == linking || state.id == hover
                        StateNode(graph: graph, state: state, active: active, selected: selected.contains(state.id),
                                  starting: state.id == graph.start?.id,
                                  tap: { member in pick(state, member) })
                            .frame(width: stateWidth(state), height: stateHeight(state))
                            .position(centre)
                    }
                }
                .frame(width: logicalSize.width, height: logicalSize.height, alignment: .topLeading)
                .scaleEffect(scale, anchor: .topLeading)
                .frame(width: geo.size.width, height: geo.size.height, alignment: .topLeading)

                if graph.states.isEmpty {
                    Caption("Add a target from the court.").frame(maxWidth: .infinity, maxHeight: .infinity)
                } else if !grouping, linking == nil, graph.states.count > 1,
                          centres.values.allSatisfy({ $0.y < logicalSize.height - 96 }), let hint = boardHint {
                    Caption(hint).padding(.horizontal, 12).padding(.vertical, 6)
                        .background(palette.sequencePanel)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
                        .allowsHitTesting(false)
                }

                BoardTouchOverlay(snapshot: BoardTouchOverlay.Snapshot(
                    states: graph.states,
                    centres: centres,
                    routePills: routes.map { ($0.pill, $0.sourceId) },
                    grouping: grouping,
                    scale: scale,
                    onLinkBegan: { source, point in
                        origin = point
                        finger = point
                        initialPan = pan
                        linking = source.id
                        confirmHaptic()
                    },
                    onLinkChanged: { point in
                        finger = point
                    },
                    onLinkEnded: { source, point in
                        let destination = hit(onBoard(point), self.centres(), excluding: source.id, padding: 6)
                        linking = nil
                        if let destination {
                            connect(source, destination)
                        }
                    },
                    onLinkCancelled: {
                        linking = nil
                    },
                    onMoveBegan: { source, point in
                        moving = source.id
                        origin = point
                        finger = point
                        initialPan = pan
                    },
                    onMoveChanged: { point in
                        finger = point
                    },
                    onMoveEnded: { source, point in
                        if moving == source.id {
                            move(source, CGPoint(x: point.x - origin.x - (pan.x - initialPan.x),
                                                 y: point.y - origin.y - (pan.y - initialPan.y)))
                            moving = nil
                        }
                    },
                    onMoveCancelled: {
                        moving = nil
                    },
                    onPanBy: panBy,
                    onPick: pick,
                    onOpenConnections: openConnections,
                    onDoubleTap: centerOnStart
                ))
                .accessibilityHidden(true)
            }
            .onAppear { boardSize = logicalSize }
            .onChange(of: logicalSize) { _, next in boardSize = next }
        }
        .clipped()
        .background(palette.sequencePanel)
        .task(id: edgeSpeed != .zero) {
            // Near an edge, a dragged node or link pans the board towards that edge.
            var previous = Date()
            while !Task.isCancelled && edgeSpeed != .zero {
                try? await Task.sleep(for: .milliseconds(16))
                let now = Date()
                let seconds = min(now.timeIntervalSince(previous), 0.05)
                previous = now
                let speed = edgeSpeed
                panBy(CGPoint(x: speed.x * 360 * seconds, y: speed.y * 360 * seconds))
            }
        }
        .onChange(of: copiedId) { _, id in
            guard id != nil else { return }
            // Wait for the shot editor to slide away, then bob the new node.
            Task {
                try? await Task.sleep(for: .milliseconds(180))
                withAnimation(.timingCurve(0.4, 0, 0.2, 1, duration: 0.17)) { bob = -10 }
                try? await Task.sleep(for: .milliseconds(170))
                withAnimation(.easeInOut(duration: 0.27)) { bob = 0 }
            }
        }
    }

    private var dragging: Bool { moving != nil || linking != nil }

    private var edgeSpeed: CGPoint {
        guard dragging, hypot(finger.x - origin.x, finger.y - origin.y) >= 10 else { return .zero }
        func speed(_ position: CGFloat, _ size: CGFloat) -> CGFloat {
            let band = min(40, size / 2)
            if band <= 0 { return 0 }
            if position < band { return min((band - position) / band, 1) }
            if position > size - band { return max((size - band - position) / band, -1) }
            return 0
        }
        return CGPoint(x: speed(finger.x, boardSize.width), y: speed(finger.y, boardSize.height))
    }

    private func centres() -> [String: CGPoint] {
        let delta = CGPoint(x: finger.x - origin.x - (pan.x - initialPan.x), y: finger.y - origin.y - (pan.y - initialPan.y))
        var result: [String: CGPoint] = [:]
        for state in graph.states {
            let lift = state.id == copiedId ? bob : 0
            var centre = CGPoint(x: CGFloat(state.x) + pan.x, y: CGFloat(state.y) + lift + pan.y)
            if moving == state.id { centre.x += delta.x; centre.y += delta.y }
            result[state.id] = centre
        }
        return result
    }

    private func hit(_ point: CGPoint, _ centres: [String: CGPoint], excluding: String? = nil, padding: CGFloat = 0) -> DrillState? {
        graph.states.reversed().first { state in
            guard state.id != excluding, let centre = centres[state.id] else { return false }
            return abs(point.x - centre.x) <= stateWidth(state) / 2 + padding &&
                abs(point.y - centre.y) <= stateHeight(state) / 2 + padding
        }
    }

    private func onBoard(_ point: CGPoint) -> CGPoint {
        CGPoint(x: min(max(point.x, 0), boardSize.width), y: min(max(point.y, 0), boardSize.height))
    }

    private struct Route {
        let sourceId: String
        let percent: Int
        let label: String
        let path: Path
        let arrow: Path
        let pill: CGRect
    }

    private var boardHint: String? {
        if graph.states.allSatisfy({ state in state.chances.keys.allSatisfy { $0 == state.id } }) {
            return "Hold and drag to link. Group for random shots."
        }
        if graph.states.contains(where: { state in state.chances.contains { $0.key != state.id && $0.value == 0 } }) {
            return "Tap a percentage to change the odds."
        }
        return nil
    }

    private func routeShapes(_ centres: [String: CGPoint]) -> [Route] {
        let byId = Dictionary(graph.states.map { ($0.id, $0) }, uniquingKeysWith: { first, _ in first })
        var routes: [Route] = []
        for state in graph.states {
            for (to, percent) in state.exits {
                if to == state.id && percent == 0 { continue }
                guard let destination = byId[to],
                      let route = route(state, destination, centres, percent) else { continue }
                routes.append(route)
            }
        }
        return routes
    }

    private func route(_ source: DrillState, _ target: DrillState, _ centres: [String: CGPoint], _ percent: Int) -> Route? {
        guard let a = centres[source.id], let b = centres[target.id] else { return nil }
        let h = stateHeight(source) / 2
        let w = stateWidth(source) / 2
        var path = Path()
        let end: CGPoint
        let beforeEnd: CGPoint
        let caption: CGPoint
        if source.id == target.id {
            let side: CGFloat = a.x + w + 48 < boardSize.width ? 1 : -1
            let start = CGPoint(x: a.x + w * 0.7 * side, y: a.y - h * 0.74)
            end = CGPoint(x: a.x + w * side, y: a.y)
            let outer = a.x + side * (w + 36)
            beforeEnd = CGPoint(x: outer, y: end.y + 5)
            path.move(to: start)
            path.addCurve(to: end, control1: CGPoint(x: outer, y: start.y - 37), control2: beforeEnd)
            caption = CGPoint(x: a.x + side * (w + 19), y: a.y - 30)
        } else {
            let vector = CGPoint(x: b.x - a.x, y: b.y - a.y)
            let length = hypot(vector.x, vector.y)
            if length < 1 { return nil }
            let unit = CGPoint(x: vector.x / length, y: vector.y / length)
            // Curve the link if its percentage would sit behind another shot.
            let blocked = graph.states.contains { state in
                guard state.id != source.id, state.id != target.id, let c = centres[state.id] else { return false }
                return abs(c.x - (a.x + b.x) / 2) < stateWidth(state) / 2 + 20 &&
                    abs(c.y - (a.y + b.y) / 2) < stateHeight(state) / 2 + 12
            }
            let paired = target.exitMap[source.id] != nil
            let bend: CGFloat = blocked ? (!paired && unit.x < 0 ? -84 : 84) : (paired ? min(38, length * 0.22) : 0)
            let control = CGPoint(x: (a.x + b.x) / 2 - unit.y * bend, y: (a.y + b.y) / 2 + unit.x * bend)
            func boundary(_ state: DrillState, _ centre: CGPoint) -> CGPoint {
                let ray = CGPoint(x: control.x - centre.x, y: control.y - centre.y)
                let dist = hypot(ray.x, ray.y)
                if dist < 1e-4 { return centre }
                let direction = CGPoint(x: ray.x / dist, y: ray.y / dist)
                let halfHeight = stateHeight(state) / 2
                let radius = state.members.count == 1 ? halfHeight
                    : roundedRectDistance(stateWidth(state) / 2, halfHeight, 16, direction)
                // Leave extra clearance only at corners that show a badge.
                let atCorner = (0.25...0.97).contains(abs(direction.x))
                let hasBadge: Bool = atCorner && {
                    switch (direction.x < 0, direction.y < 0) {
                    case (true, true): return state.id == graph.start?.id
                    case (false, true): return selected.contains(state.id)
                    case (true, false): return state.members.count == 1 && state.members[0].count > 1
                    case (false, false): return !graph.badge(state).isEmpty
                    }
                }()
                let gap: CGFloat = state.id == target.id && hasBadge ? 11 : 1.5
                return CGPoint(x: centre.x + direction.x * (radius + gap), y: centre.y + direction.y * (radius + gap))
            }
            let start = boundary(source, a)
            end = boundary(target, b)
            beforeEnd = control
            path.move(to: start)
            path.addQuadCurve(to: end, control: control)
            caption = CGPoint(x: (start.x + control.x * 2 + end.x) / 4, y: (start.y + control.y * 2 + end.y) / 4)
        }
        var arrow = Path()
        let tangent = CGPoint(x: end.x - beforeEnd.x, y: end.y - beforeEnd.y)
        let tangentLength = hypot(tangent.x, tangent.y)
        if tangentLength > 0 {
            let back = CGPoint(x: tangent.x / tangentLength * 8, y: tangent.y / tangentLength * 8)
            let wing = CGPoint(x: -back.y * 0.48, y: back.x * 0.48)
            let tail = CGPoint(x: end.x - back.x, y: end.y - back.y)
            arrow.move(to: end)
            arrow.addLine(to: CGPoint(x: tail.x + wing.x, y: tail.y + wing.y))
            arrow.addLine(to: CGPoint(x: tail.x - wing.x, y: tail.y - wing.y))
            arrow.closeSubpath()
        }
        let extra = source.extraTo(target.id)
        let label = extra > 0 ? "\(percent)% · +\(extra)\(SecondsUnit)" : "\(percent)%"
        let labelWidth = textWidth(label, NumberStyle.chance)
        let labelHeight = NumberStyle.chance.lineHeight
        let pill = CGRect(x: caption.x - labelWidth / 2 - 7, y: caption.y - labelHeight / 2 - 3,
                          width: labelWidth + 14, height: labelHeight + 6)
        return Route(sourceId: source.id, percent: percent, label: label, path: path, arrow: arrow, pill: pill)
    }
}

/// `hw` and `hh` are half-extents and `cr` the corner radius; `dir` is a unit vector.
private func roundedRectDistance(_ hw: CGFloat, _ hh: CGFloat, _ cr: CGFloat, _ dir: CGPoint) -> CGFloat {
    let ax = abs(dir.x), ay = abs(dir.y)
    let rectDist = min(ax > 1e-6 ? hw / ax : .greatestFiniteMagnitude, ay > 1e-6 ? hh / ay : .greatestFiniteMagnitude)
    let px = rectDist * ax, py = rectDist * ay
    let ix = max(hw - cr, 0), iy = max(hh - cr, 0)
    if px <= ix || py <= iy { return rectDist }
    // Where the ray meets the quarter-circle corner centred at (ix, iy) with radius cr.
    let b = ix * ax + iy * ay
    let c = ix * ix + iy * iy - cr * cr
    return b + sqrt(max(b * b - c, 0))
}

private struct StateNode: View {
    let graph: RandomGraph
    let state: DrillState
    let active: Bool
    let selected: Bool
    let starting: Bool
    let tap: (Step?) -> Void
    @Environment(\.palette) private var palette

    /// What VoiceOver reads for one target in the node. Kept out of `body`, where it slowed type checking.
    private func nodeLabel(_ member: Step) -> String {
        var parts = ["Target \(state.memberNumber(member))"]
        if member.count > 1 { parts.append("\(member.count) balls") }
        let badge = graph.badge(state)
        if !badge.isEmpty { parts.append(badge) }
        return parts.joined(separator: ", ")
    }

    var body: some View {
        let grouped = state.members.count > 1
        let shape = grouped ? AnyShape(RoundedRectangle(cornerRadius: Radius.medium, style: .continuous)) : AnyShape(Circle())
        let visible = state.members.count > 4 ? 3 : state.members.count
        ZStack {
            HStack(spacing: MemberGap) {
                ForEach(state.members.prefix(visible)) { member in
                    ZStack {
                        if grouped {
                            Circle().fill(palette.surface).overlay(Circle().strokeBorder(palette.outline, lineWidth: 1.5))
                        }
                        Text("\(member.target)").textStyle(NumberStyle.medium).foregroundStyle(palette.onSurface)
                        if grouped && member.count > 1 { CountBadge(count: member.count, halo: palette.secondaryContainer) }
                        if grouped { LetterBadge(letter: state.memberLetter(member)) }
                    }
                    .frame(width: NodeSize, height: NodeSize)
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel(nodeLabel(member))
                    .accessibilityValue(active ? "Selected" : "")
                    .accessibilityAddTraits(.isButton)
                    .accessibilityAction { tap(member) }
                }
                if visible < state.members.count {
                    Text("+\(state.members.count - visible)").textStyle(NumberStyle.small).foregroundStyle(palette.onSurface)
                        .frame(width: NodeSize, height: NodeSize)
                        .accessibilityLabel("All targets in group")
                        .accessibilityAddTraits(.isButton)
                        .accessibilityAction { tap(nil) }
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(shape.fill(grouped || active ? palette.secondaryContainer : palette.surface))
            .overlay(shape.stroke(active ? palette.secondary : palette.outline, lineWidth: active ? 3 : 1.5))
            if !grouped && state.members[0].count > 1 {
                CountBadge(count: state.members[0].count, halo: palette.sequencePanel)
            }
            let lastHasBadge = grouped && state.members.count <= 4 && !state.memberLetter(state.members.last!).isEmpty
            LetterBadge(letter: graph.badge(state), drop: lastHasBadge ? 21 : 5)
            if selected {
                CornerIcon(icon: .check).offset(x: 5, y: -6)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                    .allowsHitTesting(false)
                    .accessibilityLabel("Selected")
            }
            if starting {
                CornerIcon(icon: .flag).offset(x: -6, y: -9)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                    .allowsHitTesting(false)
                    .accessibilityLabel("Starting shot")
            }
        }
    }
}

private struct CornerIcon: View {
    let icon: AppIcon
    @Environment(\.palette) private var palette

    var body: some View {
        Icon(icon, size: 14).foregroundStyle(palette.onSecondary)
            .frame(width: 20, height: 20)
            .background(Circle().fill(palette.secondary))
    }
}

private struct CountBadge: View {
    let count: Int
    let halo: Color
    @Environment(\.palette) private var palette

    var body: some View {
        Text("\(count)×").textStyle(Typo.labelSmall).foregroundStyle(palette.onPrimaryContainer)
            .lineLimit(1).fixedSize()
            .padding(.horizontal, 4)
            .frame(minWidth: 22, minHeight: 22)
            .background(Capsule().fill(palette.primaryContainer))
            .overlay(Capsule().strokeBorder(halo, lineWidth: 2))
            .offset(x: -5, y: 5)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomLeading)
            .allowsHitTesting(false)
    }
}

private struct LetterBadge: View {
    let letter: String
    var drop: CGFloat = 5
    @Environment(\.palette) private var palette

    var body: some View {
        if !letter.isEmpty {
            Text(letter).textStyle(Typo.labelSmall).foregroundStyle(palette.surface)
                .padding(.horizontal, 4)
                .frame(minWidth: 22, minHeight: 22)
                .background(Capsule().fill(palette.onSurface))
                .overlay(Capsule().strokeBorder(palette.sequencePanel, lineWidth: 2))
                .offset(x: 5, y: drop)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                .allowsHitTesting(false)
        }
    }
}
