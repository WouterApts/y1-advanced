import SwiftUI

private let LineScale: CGFloat = 2
// Both courts are seen from the same place, with the bag beside the centre mark.
private let Eye = ScenePoint(x: 4.5, y: -6.5, z: 3)
private let BagFootPoint = ScenePoint(x: 1.6, y: 0.45)
/// A multiple of the bag's drawn height.
private let Focal: CGFloat = 2.5
/// Stops as (share of the width, haze alpha).
private let LeftHaze: [(CGFloat, Double)] = [(0, 0.5), (0.22, 0.2), (0.42, 0)]
/// The glass edges' alpha, as a share of the line colour's.
private let GlassRim: Double = 0.9

/// Lengths are measured to the outer edges of the lines. Lines are drawn `LineScale` times their real width, growing
/// inwards, so they show at this size.
private struct CourtScene {
    let surface: [ScenePoint]
    let lines: [[ScenePoint]]
    /// Metres from the near end over which the court fades into haze.
    let fade: ClosedRange<CGFloat>
    var walls: [[ScenePoint]] = []
    var zones: [[ScenePoint]] = []
}

private let TennisScene: CourtScene = {
    let length = 2 * CGFloat(TennisCourt.half), net = CGFloat(TennisCourt.half), doubles = CGFloat(TennisCourt.halfWidth)
    let singles = CGFloat(TennisCourt.singlesHalfWidth), service = CGFloat(TennisCourt.service)
    let w = 0.05 * LineScale, base = 0.10 * LineScale, mark = 0.10 * LineScale
    return CourtScene(
        surface: sceneRect(-doubles, 0, doubles, length),
        lines: [
            sceneRect(-doubles, 0, doubles, base), sceneRect(-doubles, length - base, doubles, length),
            sceneRect(-doubles, 0, -doubles + w, length), sceneRect(doubles - w, 0, doubles, length),
            sceneRect(-singles, 0, -singles + w, length), sceneRect(singles - w, 0, singles, length),
            sceneRect(-singles, net - service, singles, net - service + w),
            sceneRect(-singles, net + service - w, singles, net + service),
            sceneRect(-w / 2, net - service + w, w / 2, net + service - w),
            sceneRect(-w / 2, base, w / 2, base + mark), sceneRect(-w / 2, length - base - mark, w / 2, length - base),
        ],
        fade: 5...11)
}()

private let PadelScene: CourtScene = {
    let half = CGFloat(PadelCourt.half), side = CGFloat(PadelCourt.halfWidth), service = CGFloat(PadelCourt.service)
    let length = 2 * half, w = 0.05 * LineScale
    let glass = CGFloat(PadelCourt.glassHeight), past = CGFloat(PadelCourt.centreLinePast)
    // The side glass at each end, in two panels. The back glass is behind the camera or lost in the haze.
    let walls = [CGFloat(0), length].flatMap { end -> [[ScenePoint]] in
        let dir: CGFloat = end == 0 ? 1 : -1
        return [-side, side].flatMap { x in
            [sceneWall(x, end, x, end + 2 * dir, glass), sceneWall(x, end + 2 * dir, x, end + 4 * dir, glass)]
        }
    }
    return CourtScene(
        surface: sceneRect(-side, 0, side, length),
        lines: [
            sceneRect(-side, half - service, side, half - service + w),
            sceneRect(-side, half + service - w, side, half + service),
            sceneRect(-w / 2, half - service - past, w / 2, half + service + past),
            sceneRect(-side, 0, side, 0.05), sceneRect(-side, length - 0.05, side, length),
        ],
        fade: 5...10, walls: walls)
}()

private let PickleballScene: CourtScene = {
    let scale: CGFloat = 1.16, shift: CGFloat = 0.58
    let half = CGFloat(PickleballCourt.half) * scale, side = CGFloat(PickleballCourt.halfWidth) * scale
    let kitchen = CGFloat(PickleballCourt.kitchen) * scale
    let length = 2 * half, w = 0.05 * LineScale
    let left = -side + shift, right = side + shift
    return CourtScene(
        surface: sceneRect(left, 0, right, length),
        lines: [sceneRect(left, 0, right, w), sceneRect(left, length - w, right, length),
                sceneRect(left, 0, left + w, length), sceneRect(right - w, 0, right, length),
                sceneRect(left, half - kitchen, right, half - kitchen + w),
                sceneRect(left, half + kitchen - w, right, half + kitchen),
                sceneRect(shift - w / 2, 0, shift + w / 2, half - kitchen),
                sceneRect(shift - w / 2, half + kitchen, shift + w / 2, length)],
        fade: 5...10, zones: [sceneRect(left, half - kitchen, right, half + kitchen)])
}()

private func depthFade(_ y: CGFloat, _ range: ClosedRange<CGFloat>) -> Double {
    let t = ((y - range.lowerBound) / (range.upperBound - range.lowerBound)).clamped(0, 1)
    return Double(t * t * (3 - 2 * t))
}

private let BottomSlant: CGFloat = 30
private let BottomFeather: CGFloat = 18
let HeroFadeDepth: CGFloat = BottomSlant + BottomFeather + 8
/// How many screen pixels one pixel of the grain tile covers. Android draws the tile in device pixels (it is a
/// drawable-nodpi bitmap), so the grain stays this fine on every screen.
let GrainScale: CGFloat = 1.6

/// The tennis or padel court behind the machine on Home, drawn in perspective. `foot` is where the bag's base stands,
/// in this view's coordinates.
struct HomeCourt: View {
    let sport: Sport
    let foot: CGPoint
    let bagHeight: CGFloat
    @Environment(\.palette) private var palette
    @Environment(\.displayScale) private var displayScale

    var body: some View {
        let colours = palette.homeCourt(sport)
        // The tile is a 1x image, so one of its pixels is a point: scale it down to GrainScale screen pixels.
        let grainScale = GrainScale / max(1, displayScale)
        let light = palette.isLight
        let scene = switch sport {
        case .Tennis: TennisScene
        case .Padel: PadelScene
        case .Pickleball: PickleballScene
        }
        Canvas { context, size in
            let camera = SceneCamera(eye: Eye, target: BagFootPoint, focal: Focal * bagHeight, anchor: foot)
            context.drawLayer { layer in
                layer.fill(Path(CGRect(origin: .zero, size: size)), with: .color(colours.surround))
                if let surface = camera.path(scene.surface) { layer.fill(surface, with: .color(colours.court)) }
                for zone in scene.zones {
                    if let path = camera.path(zone) { layer.fill(path, with: .color(colours.kitchen ?? colours.court)) }
                }
                for line in scene.lines { if let path = camera.path(line) { layer.fill(path, with: .color(colours.line)) } }
                // Drawn without anti-aliasing, so neighbouring strips meet without gaps.
                let steps = 28
                let step = (scene.fade.upperBound - scene.fade.lowerBound) / CGFloat(steps)
                for i in 0...steps {
                    let near = scene.fade.lowerBound + CGFloat(i) * step
                    let far = i == steps ? 400 : near + step
                    let alpha = i == steps ? 1 : depthFade(near + step / 2, scene.fade)
                    if let strip = camera.path(sceneRect(-400, near, 400, far)) {
                        layer.fill(strip, with: .color(colours.haze.opacity(alpha)), style: FillStyle(antialiased: false))
                    }
                }
                for wall in scene.walls {
                    let clear = 1 - depthFade(wall.map(\.y).reduce(0, +) / CGFloat(wall.count), scene.fade)
                    guard clear > 0.02, let path = camera.path(wall) else { continue }
                    layer.fill(path, with: .color(colours.walls.opacity(clear)))
                    layer.stroke(path, with: .color(colours.line.opacity(GlassRim * clear)), lineWidth: 1.5)
                }
                // The bag's shadow: a radial fade squashed flat.
                let radius = bagHeight * 0.5
                let shadowAt = CGPoint(x: foot.x, y: foot.y + bagHeight * 0.03)
                var flat = layer
                flat.translateBy(x: shadowAt.x, y: shadowAt.y)
                flat.scaleBy(x: 1, y: 0.12)
                flat.fill(Path(ellipseIn: CGRect(x: -radius, y: -radius, width: 2 * radius, height: 2 * radius)),
                          with: .radialGradient(Gradient(easedColors: [.black.opacity(light ? 0.34 : 0.5), .clear]),
                                                center: .zero, startRadius: 0, endRadius: radius))
                let haze = colours.haze
                let all = Path(CGRect(origin: .zero, size: size))
                layer.fill(all, with: .linearGradient(Gradient(easedStops: [
                    .init(color: haze.opacity(0.9), location: 0), .init(color: haze.opacity(0.42), location: 0.3),
                    .init(color: haze.opacity(0), location: 0.58)]),
                    startPoint: .zero, endPoint: CGPoint(x: 0, y: size.height)))
                layer.fill(all, with: .linearGradient(Gradient(easedStops: LeftHaze.map { .init(color: haze.opacity($0.1), location: $0.0) }),
                                                      startPoint: .zero, endPoint: CGPoint(x: size.width, y: 0)))
                layer.fill(all, with: .tiledImage(Image("court_grain"), scale: grainScale))
                let shadowTop: CGFloat = 6
                layer.fill(Path(CGRect(x: 0, y: 0, width: size.width, height: shadowTop)),
                           with: .linearGradient(Gradient(easedColors: [.black.opacity(light ? 0.05 : 0.2), .clear]),
                                                 startPoint: .zero, endPoint: CGPoint(x: 0, y: shadowTop)))
                // The foot of the court fades out along a slant, lower on the left.
                let edgeMid = CGPoint(x: size.width / 2, y: size.height - BottomSlant / 2)
                let length = hypot(-BottomSlant, size.width)
                let normal = CGPoint(x: -BottomSlant / length, y: size.width / length)
                layer.blendMode = .destinationIn
                layer.fill(all, with: .linearGradient(Gradient(easedColors: [.black, .clear]),
                                                      startPoint: CGPoint(x: edgeMid.x - normal.x * BottomFeather,
                                                                          y: edgeMid.y - normal.y * BottomFeather),
                                                      endPoint: edgeMid))
            }
        }
        .accessibilityHidden(true)
    }
}

/// A pill of frosted glass over the court. The system material blurs whatever is behind it, which is what Android
/// draws by hand from a recorded layer of the court.
struct FrostedPill<Content: View, Outline: InsettableShape>: View {
    var minHeight: CGFloat = 34
    var horizontalPadding: CGFloat = 12
    let shape: Outline
    @ViewBuilder let content: () -> Content
    @Environment(\.palette) private var palette

    init(minHeight: CGFloat = 34, horizontalPadding: CGFloat = 12, shape: Outline,
         @ViewBuilder content: @escaping () -> Content) {
        self.minHeight = minHeight
        self.horizontalPadding = horizontalPadding
        self.shape = shape
        self.content = content
    }

    var body: some View {
        HStack(spacing: 0) { content() }
            .padding(.horizontal, horizontalPadding)
            .frame(minHeight: minHeight)
            .background(shape.fill(palette.glassVeil))
            .background(.ultraThinMaterial, in: shape)
            .overlay(shape.strokeBorder(LinearGradient(easedColors: [palette.glassRim, palette.glassRim.opacity(0.45)],
                                                       startPoint: .top, endPoint: .bottom), lineWidth: 1))
    }
}

extension FrostedPill where Outline == Capsule {
    init(minHeight: CGFloat = 34, horizontalPadding: CGFloat = 12, @ViewBuilder content: @escaping () -> Content) {
        self.init(minHeight: minHeight, horizontalPadding: horizontalPadding, shape: Capsule(), content: content)
    }
}

struct FrostedDisc<Content: View>: View {
    let size: CGFloat
    @ViewBuilder let content: () -> Content
    @Environment(\.palette) private var palette

    var body: some View {
        ZStack { content() }
            .frame(width: size, height: size)
            .background(Circle().fill(palette.glassVeil))
            .background(.ultraThinMaterial, in: Circle())
            .overlay(Circle().strokeBorder(LinearGradient(easedColors: [palette.glassRim, palette.glassRim.opacity(0.45)],
                                                          startPoint: .top, endPoint: .bottom), lineWidth: 1))
    }
}
