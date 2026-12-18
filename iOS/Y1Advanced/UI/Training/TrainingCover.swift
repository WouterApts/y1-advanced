import PhotosUI
import SwiftUI
import UIKit

let CoverAspect: CGFloat = 6 / 5

/// Decoded cover pictures, shared by every card. A card is about 240 points wide, so pictures are decoded small.
@MainActor
enum CoverImages {
    private static let cache: NSCache<NSString, UIImage> = {
        let cache = NSCache<NSString, UIImage>()
        cache.countLimit = 12
        CoverPhotos.forget = { key in MainActor.assumeIsolated { CoverImages.forget(key) } }
        return cache
    }()

    static func cached(_ key: String) -> UIImage? { cache.object(forKey: key as NSString) }
    static func forget(_ key: String) { cache.removeObject(forKey: key as NSString) }

    static func load(_ cover: Cover) async -> UIImage? {
        guard let key = cover.key else { return nil }
        if let hit = cached(key) { return hit }
        let image: UIImage? = await Task.detached(priority: .userInitiated) {
            switch cover {
            case .art(let art): return UIImage(named: art.imageName).flatMap { downsampled($0, longSide: 640) }
            case .photo(let name): return UIImage(contentsOfFile: CoverPhotos.file(name).path).flatMap { downsampled($0, longSide: 640) }
            case .court: return nil
            }
        }.value
        if let image { cache.setObject(image, forKey: key as NSString) }
        return image
    }

    /// Makes a picked photo into a cover file: at most `CoverPhotos.longSide` pixels on its long side, as JPEG.
    static func importPhoto(_ data: Data) async -> String? {
        let jpeg: Data? = await Task.detached(priority: .userInitiated) {
            guard let image = UIImage(data: data) else { return nil }
            return downsampled(image, longSide: CGFloat(CoverPhotos.longSide))?.jpegData(compressionQuality: 0.88)
        }.value
        return jpeg.flatMap(CoverPhotos.save)
    }
}

private func downsampled(_ image: UIImage, longSide: CGFloat) -> UIImage? {
    let size = image.size
    let scale = min(1, longSide / max(size.width, size.height))
    if scale >= 1 { return image.preparingForDisplay() ?? image }
    let target = CGSize(width: (size.width * scale).rounded(), height: (size.height * scale).rounded())
    let format = UIGraphicsImageRendererFormat()
    format.scale = 1
    return UIGraphicsImageRenderer(size: target, format: format).image { _ in image.draw(in: CGRect(origin: .zero, size: target)) }
}

/// Where a cover picture sits in a box of the given size: it fills the box, zoomed and shifted as its art asks.
private func coverFrame(image: CGSize, in box: CGSize, cover: Cover) -> CGRect {
    var zoom: CGFloat = 1
    var bias = (x: CGFloat(0), y: CGFloat(0))
    if case let .art(art) = cover {
        zoom = CGFloat(art.zoom)
        bias = (CGFloat(art.bias.x), CGFloat(art.bias.y))
    }
    let fill = max(box.width / image.width, box.height / image.height) * zoom
    let w = image.width * fill, h = image.height * fill
    // Compose's BiasAlignment: −1 puts the left or top edges together, 1 the right or bottom edges.
    let x = (box.width - w) / 2 * (1 + bias.x)
    let y = (box.height - h) / 2 * (1 + bias.y)
    return CGRect(x: x, y: y, width: w, height: h)
}

/// A training's picture: one from the collection, a photo the user picked, or the court drawing.
struct TrainingCoverImage: View {
    let cover: String?
    let sport: Sport
    @State private var image: UIImage?
    @State private var missing = false
    @Environment(\.palette) private var palette

    var body: some View {
        let shown = coverOf(cover)
        Group {
            if shown.key == nil || missing {
                CourtCover(sport: sport)
            } else if let image = image ?? shown.key.flatMap(CoverImages.cached) {
                GeometryReader { geo in
                    let placed = coverFrame(image: image.size, in: geo.size, cover: shown)
                    Image(uiImage: image).resizable().frame(width: placed.width, height: placed.height)
                        .offset(x: placed.minX, y: placed.minY)
                }
                .clipped()
            } else {
                palette.surfaceContainerHigh
            }
        }
        .accessibilityHidden(true)
        .task(id: cover) {
            missing = false
            image = nil
            guard shown.key != nil else { return }
            image = await CoverImages.load(shown)
            missing = image == nil
        }
    }
}

/// The court drawing that stands in for a picture: hills, then the court in perspective with its net.
struct CourtCover: View {
    let sport: Sport
    @Environment(\.palette) private var palette

    var body: some View {
        let court = palette.shotCourt(sport)
        let scene = palette.coverScene(sport)
        let padel = sport == .Padel
        let pickleball = sport == .Pickleball
        Canvas { context, size in
            let w = size.width, h = size.height
            let anchor = CGPoint(x: w * 0.5, y: h * 0.67)
            let camera: SceneCamera
            if padel || pickleball {
                let scale = pickleball ? CGFloat(PickleballCourt.half / PadelCourt.half) : 1
                camera = SceneCamera(eye: ScenePoint(x: 6.2 * scale, y: -6.5 * scale, z: 4.2 * scale),
                                     target: ScenePoint(x: -0.8 * scale, y: 9.8 * scale), focal: 1.48 * h, anchor: anchor)
            } else {
                camera = SceneCamera(eye: ScenePoint(x: 6.8, y: -7.2, z: 4.6), target: ScenePoint(x: -0.8, y: 11.2),
                                     focal: 1.48 * h, anchor: anchor)
            }
            var farHill = Path()
            farHill.move(to: CGPoint(x: 0, y: h)); farHill.addLine(to: CGPoint(x: 0, y: h * 0.26))
            farHill.addCurve(to: CGPoint(x: w * 0.62, y: h * 0.35), control1: CGPoint(x: w * 0.18, y: h * 0.15), control2: CGPoint(x: w * 0.38, y: h * 0.18))
            farHill.addCurve(to: CGPoint(x: w, y: h * 0.44), control1: CGPoint(x: w * 0.76, y: h * 0.43), control2: CGPoint(x: w * 0.90, y: h * 0.42))
            farHill.addLine(to: CGPoint(x: w, y: h)); farHill.closeSubpath()
            var nearHill = Path()
            nearHill.move(to: CGPoint(x: 0, y: h)); nearHill.addLine(to: CGPoint(x: 0, y: h * 0.35))
            nearHill.addCurve(to: CGPoint(x: w * 0.48, y: h * 0.44), control1: CGPoint(x: w * 0.14, y: h * 0.28), control2: CGPoint(x: w * 0.28, y: h * 0.31))
            nearHill.addCurve(to: CGPoint(x: w, y: h * 0.47), control1: CGPoint(x: w * 0.64, y: h * 0.52), control2: CGPoint(x: w * 0.82, y: h * 0.46))
            nearHill.addLine(to: CGPoint(x: w, y: h)); nearHill.closeSubpath()

            let apron: Path?, surface: Path?, service: Path?
            let lines: [Path], glassWalls: [Path]
            let netY: CGFloat, post: CGFloat, postHeight: CGFloat, centreHeight: CGFloat
            let near: CGFloat = -3.5, lw: CGFloat = 0.16
            if pickleball {
                let half = CGFloat(PickleballCourt.half), length = 2 * half, side = CGFloat(PickleballCourt.halfWidth)
                let kitchen = CGFloat(PickleballCourt.kitchen), near: CGFloat = -2.35, lw: CGFloat = 0.11
                apron = camera.path(sceneRect(-side - 2, -6.7, side + 10.7, length + 2.3))
                surface = camera.path(sceneRect(-side, near, side, length))
                service = camera.path(sceneRect(-side, half - kitchen, side, half + kitchen))
                lines = [sceneRect(-side, length - lw, side, length), sceneRect(-side, near, -side + lw, length),
                         sceneRect(side - lw, near, side, length), sceneRect(-side, half - kitchen, side, half - kitchen + lw),
                         sceneRect(-side, half + kitchen - lw, side, half + kitchen),
                         sceneRect(-lw / 2, near, lw / 2, half - kitchen),
                         sceneRect(-lw / 2, half + kitchen, lw / 2, length)].compactMap(camera.path)
                glassWalls = []
                netY = half; post = CGFloat(PickleballCourt.netReach)
                postHeight = CGFloat(PickleballCourt.netPost); centreHeight = CGFloat(PickleballCourt.netCentre)
            } else if padel {
                let half = CGFloat(PadelCourt.half), length = 2 * half, side = CGFloat(PadelCourt.halfWidth)
                let serv = CGFloat(PadelCourt.service), past = CGFloat(PadelCourt.centreLinePast), glass = CGFloat(PadelCourt.glassHeight)
                apron = camera.path(sceneRect(-side - 3, -10, side + 16, length + 3.5))
                surface = camera.path(sceneRect(-side, near, side, length))
                service = camera.path(sceneRect(-side, half - serv, side, half + serv))
                lines = [sceneRect(-side, length - lw, side, length), sceneRect(-side, near, -side + lw, length),
                         sceneRect(side - lw, near, side, length), sceneRect(-side, half - serv, side, half - serv + lw),
                         sceneRect(-side, half + serv - lw, side, half + serv),
                         sceneRect(-lw / 2, half - serv - past, lw / 2, half + serv + past)].compactMap(camera.path)
                glassWalls = [sceneWall(-side, length, side, length, glass), sceneWall(-side, length, -side, length - 2, glass),
                              sceneWall(-side, length - 2, -side, length - 4, glass), sceneWall(side, length, side, length - 2, glass),
                              sceneWall(side, length - 2, side, length - 4, glass)].compactMap(camera.path)
                netY = half; post = side
                postHeight = CGFloat(PadelCourt.netPost); centreHeight = CGFloat(PadelCourt.netCentre)
            } else {
                let half = CGFloat(TennisCourt.half), length = 2 * half, doubles = CGFloat(TennisCourt.halfWidth)
                let singles = CGFloat(TennisCourt.singlesHalfWidth), serv = CGFloat(TennisCourt.service), bw: CGFloat = 0.21
                apron = camera.path(sceneRect(-doubles - 3.6, -10, doubles + 16, length + 4.5))
                surface = camera.path(sceneRect(-doubles, near, doubles, length))
                service = camera.path(sceneRect(-singles, half - serv, singles, half + serv))
                lines = [sceneRect(-doubles, length - bw, doubles, length), sceneRect(-doubles, near, -doubles + lw, length),
                         sceneRect(doubles - lw, near, doubles, length), sceneRect(-singles, near, -singles + lw, length),
                         sceneRect(singles - lw, near, singles, length), sceneRect(-singles, half - serv, singles, half - serv + lw),
                         sceneRect(-singles, half + serv - lw, singles, half + serv), sceneRect(-lw / 2, half - serv, lw / 2, half + serv),
                         sceneRect(-lw / 2, length - bw - 0.30, lw / 2, length - bw)].compactMap(camera.path)
                glassWalls = []
                netY = half; post = doubles + CGFloat(TennisCourt.postOutside)
                postHeight = CGFloat(TennisCourt.netPost); centreHeight = CGFloat(TennisCourt.netCentre)
            }
            let cord = (0...24).map { i -> ScenePoint in
                let x = -post + 2 * post * CGFloat(i) / 24
                return ScenePoint(x: x, y: netY, z: centreHeight + (postHeight - centreHeight) * abs(x) / post)
            }
            let netMesh = camera.path(cord + [ScenePoint(x: post, y: netY), ScenePoint(x: -post, y: netY)])
            let netTape = camera.path(cord + cord.reversed().map { ScenePoint(x: $0.x, y: $0.y, z: $0.z - 0.12) })
            let stroke = (w / 184) * 1.1

            context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(scene.sky))
            context.fill(farHill, with: .color(scene.farHill))
            context.fill(nearHill, with: .color(scene.nearHill))
            if let apron { context.fill(apron, with: .color(court.deep)) }
            if let surface { context.fill(surface, with: .color(court.surface)) }
            if let service { context.fill(service, with: .color(court.service)) }
            for line in lines { context.fill(line, with: .color(court.line)) }
            for wall in glassWalls {
                context.fill(wall, with: .color(court.glass.opacity(0.32)))
                context.stroke(wall, with: .color(court.glass.opacity(0.92)), lineWidth: stroke)
            }
            if let netMesh { context.fill(netMesh, with: .color(Ink.opacity(0.56))) }
            if let netTape { context.fill(netTape, with: .color(court.line)) }
            if !padel {
                for px in [-post, post] {
                    if let bottom = camera.project(ScenePoint(x: px, y: netY)), let top = camera.project(ScenePoint(x: px, y: netY, z: postHeight)) {
                        var p = Path(); p.move(to: bottom); p.addLine(to: top)
                        context.stroke(p, with: .color(Ink.opacity(0.9)), lineWidth: stroke * 1.15)
                    }
                }
            }
        }
        .clipped()
        .accessibilityHidden(true)
    }
}

/// Picks a training's cover: a photo from the library, one from the collection, or the court.
struct CoverSheet: View {
    let training: Training
    let sport: Sport
    let dismiss: () -> Void
    let choose: (String?) -> Void
    @State private var picked: PhotosPickerItem?
    @State private var importing = false
    @State private var failed = false
    @Environment(\.palette) private var palette

    var body: some View {
        let shown = coverOf(training.cover)
        var options: [Cover] = []
        if case .photo = shown { options.append(shown) }
        options += CoverArt.allCases.filter { $0.sport == sport }.map(Cover.art)
        options.append(.court)
        // A copy: the picker's label is a Sendable closure, which may not read main-actor state.
        let busy = importing
        return ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                Text("Cover").textStyle(Typo.headlineSmall).accessibilityAddTraits(.isHeader)
                Caption(training.name)
                Spacer().frame(height: 16)
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: 3), spacing: 10) {
                    PhotosPicker(selection: $picked, matching: .images, photoLibrary: .shared()) {
                        UploadTile(importing: busy)
                    }
                    .disabled(importing)
                    ForEach(options, id: \.self) { option in
                        CoverTile(cover: option, selected: option == shown, sport: sport) { choose(option.key) }
                    }
                }
                if failed {
                    Text("This photo can't be opened").textStyle(Typo.bodyMedium).foregroundStyle(palette.error).padding(.top, 12)
                }
            }
            .padding(EdgeInsets(top: 24, leading: 20, bottom: 24, trailing: 20))
        }
        .foregroundStyle(palette.onSurface)
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
        .presentationBackground(palette.surfaceContainerLow)
        .onChange(of: picked) { _, item in
            guard let item else { return }
            importing = true
            failed = false
            Task {
                let data = try? await item.loadTransferable(type: Data.self)
                let key = await data.asyncMap(CoverImages.importPhoto) ?? nil
                importing = false
                picked = nil
                if let key { choose(key) } else { failed = true }
            }
        }
    }
}

private extension Optional {
    func asyncMap<T>(_ transform: (Wrapped) async -> T) async -> T? {
        guard let self else { return nil }
        return await transform(self)
    }
}

private struct CoverTile: View {
    let cover: Cover
    let selected: Bool
    let sport: Sport
    let onClick: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        Button(action: onClick) {
            TrainingCoverImage(cover: cover.key, sport: sport)
                .clipShape(RoundedRectangle(cornerRadius: Radius.small))
                .overlay(alignment: .topTrailing) {
                    if selected {
                        Icon(.check, size: 15).foregroundStyle(palette.onPrimary)
                            .frame(width: 22, height: 22).background(Circle().fill(palette.primary)).padding(5)
                    }
                }
                .padding(4)
                .aspectRatio(CoverAspect, contentMode: .fit)
                .overlay {
                    if selected { RoundedRectangle(cornerRadius: Radius.medium).strokeBorder(palette.primary, lineWidth: 2.5) }
                }
        }
        .buttonStyle(.plain)
        .accessibilityLabel(cover.label)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

private struct UploadTile: View {
    let importing: Bool
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(spacing: 4) {
            if importing { ProgressView() } else { Icon(.addPhoto, size: 26) }
            Text("Upload photo").textStyle(Typo.labelMedium)
        }
        .foregroundStyle(palette.onSurface)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(RoundedRectangle(cornerRadius: 12).fill(palette.surface))
        .overlay(RoundedRectangle(cornerRadius: 12).strokeBorder(palette.outline, style: StrokeStyle(lineWidth: 1.5, dash: [6, 4])))
        .padding(4)
        .aspectRatio(CoverAspect, contentMode: .fit)
    }
}
