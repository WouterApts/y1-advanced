import SwiftUI

/// Court metres for the painted scenes: x across, y from the near end towards the far end, z up.
struct ScenePoint {
    var x: CGFloat
    var y: CGFloat
    var z: CGFloat = 0

    static func - (a: ScenePoint, b: ScenePoint) -> ScenePoint { ScenePoint(x: a.x - b.x, y: a.y - b.y, z: a.z - b.z) }
    func dot(_ o: ScenePoint) -> CGFloat { x * o.x + y * o.y + z * o.z }
    func cross(_ o: ScenePoint) -> ScenePoint { ScenePoint(x: y * o.z - z * o.y, y: z * o.x - x * o.z, z: x * o.y - y * o.x) }
    func unit() -> ScenePoint { let l = sqrt(dot(self)); return ScenePoint(x: x / l, y: y / l, z: z / l) }
}

/// A pinhole camera at `eye` that looks at `target` and puts the centre of view at `anchor`.
struct SceneCamera {
    private let eye: ScenePoint
    private let focal: CGFloat
    private let anchor: CGPoint
    private let forward: ScenePoint
    private let right: ScenePoint
    private let up: ScenePoint
    private static let near: CGFloat = 0.2

    init(eye: ScenePoint, target: ScenePoint, focal: CGFloat, anchor: CGPoint) {
        self.eye = eye
        self.focal = focal
        self.anchor = anchor
        forward = (target - eye).unit()
        right = forward.cross(ScenePoint(x: 0, y: 0, z: 1)).unit()
        up = right.cross(forward)
    }

    /// Nil when `point` is behind the camera.
    func project(_ point: ScenePoint) -> CGPoint? {
        let d = point - eye
        let z = d.dot(forward)
        if z <= Self.near { return nil }
        return CGPoint(x: anchor.x + focal * d.dot(right) / z, y: anchor.y - focal * d.dot(up) / z)
    }

    /// Clipped where it passes behind the camera. Nil when nothing is in front of it.
    func path(_ points: [ScenePoint]) -> Path? {
        let view = points.map { p -> ScenePoint in
            let d = p - eye
            return ScenePoint(x: d.dot(right), y: d.dot(up), z: d.dot(forward))
        }
        var kept: [ScenePoint] = []
        for (i, a) in view.enumerated() {
            let b = view[(i + 1) % view.count]
            if a.z > Self.near { kept.append(a) }
            if (a.z > Self.near) != (b.z > Self.near) {
                let t = (Self.near - a.z) / (b.z - a.z)
                kept.append(ScenePoint(x: a.x + (b.x - a.x) * t, y: a.y + (b.y - a.y) * t, z: Self.near))
            }
        }
        if kept.count < 3 { return nil }
        var path = Path()
        for (i, p) in kept.enumerated() {
            let point = CGPoint(x: anchor.x + focal * p.x / p.z, y: anchor.y - focal * p.y / p.z)
            if i == 0 { path.move(to: point) } else { path.addLine(to: point) }
        }
        path.closeSubpath()
        return path
    }
}

/// A circle to draw on a canvas.
func circlePath(_ centre: CGPoint, _ radius: CGFloat) -> Path {
    Path(ellipseIn: CGRect(x: centre.x - radius, y: centre.y - radius, width: 2 * radius, height: 2 * radius))
}

/// A rectangle on the ground.
func sceneRect(_ x0: CGFloat, _ y0: CGFloat, _ x1: CGFloat, _ y1: CGFloat) -> [ScenePoint] {
    [ScenePoint(x: x0, y: y0), ScenePoint(x: x1, y: y0), ScenePoint(x: x1, y: y1), ScenePoint(x: x0, y: y1)]
}

/// An upright panel from (x0, y0) to (x1, y1), `height` tall.
func sceneWall(_ x0: CGFloat, _ y0: CGFloat, _ x1: CGFloat, _ y1: CGFloat, _ height: CGFloat) -> [ScenePoint] {
    [ScenePoint(x: x0, y: y0), ScenePoint(x: x1, y: y1), ScenePoint(x: x1, y: y1, z: height), ScenePoint(x: x0, y: y0, z: height)]
}
