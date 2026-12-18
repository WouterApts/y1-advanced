import SwiftUI

/// Every icon the app shows. Material icons map to the closest SF Symbol; the app's own icons and Bluetooth, which
/// SF Symbols lacks, are drawn as paths.
enum AppIcon: Hashable {
    case check, play, close, add, shuffle, flag, flagOutlined, bluetooth, bluetoothConnected, bluetoothDisabled,
         bluetoothSearching, copy, dropDown, workspaces, tennis, padel, pickleball, pause, edit, chevronRight, chevronLeft,
         bookmarkAdd, info, playlistPlay, playlistAdd, warning, tune, search, replay, myLocation, undo, redo,
         arrowBack, arrowForward, ball, ballOutlined, skipNext, skipPrevious, restart, remove, moreVert, share, history,
         numberedList, fileUpload, fileDownload, dragIndicator, checkCircle, tag, description, noteAdd, visibility,
         timer, timerOutlined, timeline, openWith, linkOff, image, gridView, editNote, checklist, adjust, addPhoto,
         addCircle, settings, trash, noBall, court, note, star, folder, save, createFolder, folderOpen

    var symbol: String? {
        switch self {
        case .check: "checkmark"
        case .play: "play.fill"
        case .close: "xmark"
        case .add: "plus"
        case .shuffle: "shuffle"
        case .flag: "flag.fill"
        case .flagOutlined: "flag"
        case .copy: "doc.on.doc"
        case .dropDown: "arrowtriangle.down.fill"
        case .workspaces: "circle.grid.2x1.fill"
        case .tennis: "tennis.racket"
        case .pickleball: "figure.pickleball"
        case .pause: "pause.fill"
        case .edit: "pencil"
        case .chevronRight: "chevron.right"
        case .chevronLeft: "chevron.left"
        case .bookmarkAdd: "bookmark"
        case .info: "info.circle"
        case .playlistPlay: "text.line.first.and.arrowtriangle.forward"
        case .playlistAdd: "text.badge.plus"
        case .warning: "exclamationmark.triangle.fill"
        case .tune: "slider.horizontal.3"
        case .search: "magnifyingglass"
        case .replay: "arrow.counterclockwise"
        case .myLocation: "scope"
        case .undo: "arrow.uturn.backward"
        case .redo: "arrow.uturn.forward"
        case .arrowBack: "arrow.left"
        case .arrowForward: "arrow.right"
        case .ball: "tennisball.fill"
        case .ballOutlined: "tennisball"
        case .skipNext: "forward.end.fill"
        case .skipPrevious: "backward.end.fill"
        case .restart: "arrow.clockwise"
        case .remove: "minus"
        case .moreVert: "ellipsis"
        case .share: "square.and.arrow.up"
        case .history: "clock.arrow.circlepath"
        case .numberedList: "list.number"
        case .fileUpload: "arrow.up.doc"
        case .fileDownload: "arrow.down.doc"
        case .dragIndicator: "line.3.horizontal"
        case .checkCircle: "checkmark.circle.fill"
        case .tag: "tag"
        case .description: "doc.text"
        case .noteAdd: "doc.badge.plus"
        case .visibility: "eye"
        case .timer: "timer"
        case .timerOutlined: "timer"
        case .timeline: "chart.xyaxis.line"
        case .openWith: "arrow.up.and.down.and.arrow.left.and.right"
        case .linkOff: "personalhotspot.slash"
        case .image: "photo"
        case .gridView: "square.grid.2x2"
        case .editNote: "square.and.pencil"
        case .checklist: "checklist"
        case .adjust: "smallcircle.filled.circle"
        case .addPhoto: "photo.badge.plus"
        case .addCircle: "plus.circle"
        case .settings: "gearshape"
        case .trash: "trash"
        case .note: "note.text"
        case .star: "star.fill"
        case .folder: "folder.fill"
        case .save: "square.and.arrow.down"
        case .createFolder: "folder.badge.plus"
        case .folderOpen: "folder"
        case .bluetooth, .bluetoothConnected, .bluetoothDisabled, .bluetoothSearching, .padel, .noBall, .court: nil
        }
    }
}

/// An icon at a Material size (24 by default), tinted with the foreground style.
struct Icon: View {
    let icon: AppIcon
    var size: CGFloat = 24

    init(_ icon: AppIcon, size: CGFloat = 24) { self.icon = icon; self.size = size }

    var body: some View {
        Group {
            if let name = icon.symbol {
                Image(systemName: name)
                    .resizable()
                    .scaledToFit()
                    .fontWeight(.medium)
                    .padding(size * 0.12)
                    .rotationEffect(icon == .moreVert ? .degrees(90) : .zero)
            } else {
                switch icon {
                case .padel: PadelIcon()
                case .court: CourtIcon()
                case .noBall: NoBallIcon()
                case .bluetooth: BluetoothRune()
                case .bluetoothConnected:
                    ZStack {
                        BluetoothRune().scaleEffect(0.8)
                        HStack { Circle().frame(width: size * 0.12); Spacer(); Circle().frame(width: size * 0.12) }
                            .padding(.horizontal, size * 0.06)
                    }
                case .bluetoothDisabled:
                    ZStack {
                        BluetoothRune()
                        Capsule().frame(width: size * 0.09, height: size * 0.95).rotationEffect(.degrees(-45))
                    }
                case .bluetoothSearching:
                    HStack(spacing: 0) {
                        BluetoothRune().frame(width: size * 0.7)
                        Image(systemName: "wave.3.right").resizable().scaledToFit().frame(width: size * 0.3)
                    }
                default: EmptyView()
                }
            }
        }
        .frame(width: size, height: size)
        .accessibilityHidden(true)
    }
}

extension Sport {
    var icon: AppIcon {
        switch self {
        case .Tennis: .tennis
        case .Padel: .padel
        case .Pickleball: .pickleball
        }
    }
}

/// Material's Bluetooth rune on its 24 point grid.
struct BluetoothRune: View {
    var body: some View {
        Canvas { context, size in
            let s = min(size.width, size.height) / 24
            var p = Path()
            p.move(to: CGPoint(x: 17.71, y: 7.71)); p.addLine(to: CGPoint(x: 12, y: 2)); p.addLine(to: CGPoint(x: 11, y: 2))
            p.addLine(to: CGPoint(x: 11, y: 9.59)); p.addLine(to: CGPoint(x: 6.41, y: 5)); p.addLine(to: CGPoint(x: 5, y: 6.41))
            p.addLine(to: CGPoint(x: 10.59, y: 12)); p.addLine(to: CGPoint(x: 5, y: 17.59)); p.addLine(to: CGPoint(x: 6.41, y: 19))
            p.addLine(to: CGPoint(x: 11, y: 14.41)); p.addLine(to: CGPoint(x: 11, y: 22)); p.addLine(to: CGPoint(x: 12, y: 22))
            p.addLine(to: CGPoint(x: 17.71, y: 16.29)); p.addLine(to: CGPoint(x: 13.41, y: 12)); p.closeSubpath()
            p.move(to: CGPoint(x: 13, y: 5.83)); p.addLine(to: CGPoint(x: 14.88, y: 7.71)); p.addLine(to: CGPoint(x: 13, y: 9.59))
            p.closeSubpath()
            p.move(to: CGPoint(x: 14.88, y: 16.29)); p.addLine(to: CGPoint(x: 13, y: 18.17)); p.addLine(to: CGPoint(x: 13, y: 14.41))
            p.closeSubpath()
            let offset = CGPoint(x: (size.width - 24 * s) / 2, y: (size.height - 24 * s) / 2)
            context.fill(p.applying(CGAffineTransform(scaleX: s, y: s).concatenating(.init(translationX: offset.x, y: offset.y))),
                         with: .foreground, style: FillStyle(eoFill: true))
        }
    }
}

/// The near half of the court, as shown on a drill card, on the 24 point grid.
struct CourtIcon: View {
    var body: some View {
        Canvas { context, size in
            let s = min(size.width, size.height) / 24
            let fit = CGAffineTransform(scaleX: s, y: s)
                .concatenating(.init(translationX: (size.width - 24 * s) / 2, y: (size.height - 24 * s) / 2))
            let outline = Path(roundedRect: CGRect(x: 3, y: 2.5, width: 18, height: 19), cornerRadius: 3)
            context.stroke(outline.applying(fit), with: .foreground, lineWidth: 2 * s)
            var lines = Path()
            lines.move(to: CGPoint(x: 6.5, y: 2.5)); lines.addLine(to: CGPoint(x: 6.5, y: 21.5))
            lines.move(to: CGPoint(x: 17.5, y: 2.5)); lines.addLine(to: CGPoint(x: 17.5, y: 21.5))
            lines.move(to: CGPoint(x: 6.5, y: 12.5)); lines.addLine(to: CGPoint(x: 17.5, y: 12.5))
            lines.move(to: CGPoint(x: 12, y: 2.5)); lines.addLine(to: CGPoint(x: 12, y: 12.5))
            lines.move(to: CGPoint(x: 12, y: 20)); lines.addLine(to: CGPoint(x: 12, y: 21.5))
            context.stroke(lines.applying(fit), with: .foreground, style: StrokeStyle(lineWidth: 1.7 * s, lineCap: .round))
        }
    }
}

/// The padel racket and ball, drawn for the app on the 24 point grid.
struct PadelIcon: View {
    var body: some View {
        Canvas { context, size in
            let s = min(size.width, size.height) / 24
            func circle(_ p: inout Path, _ cx: CGFloat, _ cy: CGFloat, _ r: CGFloat) {
                p.addEllipse(in: CGRect(x: cx - r, y: cy - r, width: 2 * r, height: 2 * r))
            }
            let cx: CGFloat = 12
            var racket = Path()
            racket.move(to: CGPoint(x: cx, y: 1.5))
            racket.addCurve(to: CGPoint(x: cx + 6.3, y: 7.8), control1: CGPoint(x: cx + 4, y: 1.5), control2: CGPoint(x: cx + 6.3, y: 4.1))
            racket.addCurve(to: CGPoint(x: cx + 2.4, y: 15.9), control1: CGPoint(x: cx + 6.3, y: 11.4), control2: CGPoint(x: cx + 4.4, y: 13.8))
            racket.addCurve(to: CGPoint(x: cx + 1, y: 18.6), control1: CGPoint(x: cx + 1.5, y: 16.9), control2: CGPoint(x: cx + 1, y: 17.7))
            racket.addLine(to: CGPoint(x: cx + 1, y: 21.3))
            racket.addLine(to: CGPoint(x: cx + 1.25, y: 21.95))
            racket.addQuadCurve(to: CGPoint(x: cx + 0.75, y: 22.5), control: CGPoint(x: cx + 1.35, y: 22.5))
            racket.addLine(to: CGPoint(x: cx - 0.75, y: 22.5))
            racket.addQuadCurve(to: CGPoint(x: cx - 1.25, y: 21.95), control: CGPoint(x: cx - 1.35, y: 22.5))
            racket.addLine(to: CGPoint(x: cx - 1, y: 21.3))
            racket.addLine(to: CGPoint(x: cx - 1, y: 18.6))
            racket.addCurve(to: CGPoint(x: cx - 2.4, y: 15.9), control1: CGPoint(x: cx - 1, y: 17.7), control2: CGPoint(x: cx - 1.5, y: 16.9))
            racket.addCurve(to: CGPoint(x: cx - 6.3, y: 7.8), control1: CGPoint(x: cx - 4.4, y: 13.8), control2: CGPoint(x: cx - 6.3, y: 11.4))
            racket.addCurve(to: CGPoint(x: cx, y: 1.5), control1: CGPoint(x: cx - 6.3, y: 4.1), control2: CGPoint(x: cx - 4, y: 1.5))
            racket.closeSubpath()
            // Throat.
            racket.move(to: CGPoint(x: cx, y: 14.15))
            racket.addLine(to: CGPoint(x: cx + 1.15, y: 14.15))
            racket.addQuadCurve(to: CGPoint(x: cx + 1.45, y: 14.75), control: CGPoint(x: cx + 1.75, y: 14.15))
            racket.addLine(to: CGPoint(x: cx + 0.38, y: 16.4))
            racket.addQuadCurve(to: CGPoint(x: cx - 0.38, y: 16.4), control: CGPoint(x: cx, y: 16.95))
            racket.addLine(to: CGPoint(x: cx - 1.45, y: 14.75))
            racket.addQuadCurve(to: CGPoint(x: cx - 1.15, y: 14.15), control: CGPoint(x: cx - 1.75, y: 14.15))
            racket.closeSubpath()
            // Face holes.
            let holes: [(CGFloat, CGFloat)] = [(-0.5, -1.5), (0.5, -1.5), (-1.5, -0.5), (-0.5, -0.5), (0.5, -0.5), (1.5, -0.5),
                                               (-1.5, 0.5), (-0.5, 0.5), (0.5, 0.5), (1.5, 0.5), (-0.5, 1.5), (0.5, 1.5)]
            for (col, row) in holes { circle(&racket, cx + col * 2.15, 7.7 + row * 2.1, 0.65) }
            let turn = CGAffineTransform(translationX: -12, y: -12)
                .concatenating(CGAffineTransform(rotationAngle: -.pi / 4))
                .concatenating(CGAffineTransform(scaleX: 1.1, y: 1.1))
                .concatenating(CGAffineTransform(translationX: 12.5, y: 12.5))
            var ball = Path()
            circle(&ball, 19.4, 4.6, 2.4)
            let fit = CGAffineTransform(scaleX: s, y: s)
                .concatenating(.init(translationX: (size.width - 24 * s) / 2, y: (size.height - 24 * s) / 2))
            context.fill(racket.applying(turn.concatenating(fit)), with: .foreground, style: FillStyle(eoFill: true))
            context.fill(ball.applying(fit), with: .foreground)
        }
    }
}

/// A ball with a slash through it; the gaps beside the slash are cut out, so it tints as one colour.
struct NoBallIcon: View {
    var body: some View {
        Canvas { context, size in
            let s = min(size.width, size.height) / 24
            var p = Path()
            // Two halves of a 9 point disc either side of the diagonal, then the slash with round ends.
            let centre = CGPoint(x: 12, y: 12)
            p.move(to: CGPoint(x: 7.429, y: 4.247))
            p.addArc(center: centre, radius: 9, startAngle: .radians(atan2(4.247 - 12, 7.429 - 12)),
                     endAngle: .radians(atan2(16.571 - 12, 19.753 - 12)), clockwise: false)
            p.closeSubpath()
            p.move(to: CGPoint(x: 16.571, y: 19.753))
            p.addArc(center: centre, radius: 9, startAngle: .radians(atan2(19.753 - 12, 16.571 - 12)),
                     endAngle: .radians(atan2(7.429 - 12, 4.247 - 12)), clockwise: false)
            p.closeSubpath()
            var slash = Path()
            slash.move(to: CGPoint(x: 3.4, y: 3.4))
            slash.addLine(to: CGPoint(x: 20.6, y: 20.6))
            p.addPath(slash.strokedPath(StrokeStyle(lineWidth: 2, lineCap: .round)))
            let fit = CGAffineTransform(scaleX: s, y: s)
                .concatenating(.init(translationX: (size.width - 24 * s) / 2, y: (size.height - 24 * s) / 2))
            context.fill(p.applying(fit), with: .foreground)
        }
    }
}

/// The Y1 mark: a red Y and a numeral in [numeral]'s colour, on an 88 by 60 grid.
struct Y1Mark: View {
    var numeral: Color

    var body: some View {
        Canvas { context, size in
            let s = min(size.width / 88, size.height / 60)
            let fit = CGAffineTransform(scaleX: s, y: s)
                .concatenating(.init(translationX: (size.width - 88 * s) / 2, y: (size.height - 60 * s) / 2))
            var y = Path()
            y.addLines([CGPoint(x: 0.25, y: 0), CGPoint(x: 3.25, y: 0), CGPoint(x: 23.75, y: 15), CGPoint(x: 17.75, y: 30)])
            y.closeSubpath()
            y.addLines([CGPoint(x: 10.25, y: 60), CGPoint(x: 34.25, y: 0), CGPoint(x: 46.25, y: 0), CGPoint(x: 46.25, y: 60)])
            y.closeSubpath()
            var one = Path()
            one.addLines([CGPoint(x: 51.75, y: 0), CGPoint(x: 63.75, y: 0), CGPoint(x: 87.75, y: 60), CGPoint(x: 51.75, y: 60)])
            one.closeSubpath()
            context.fill(y.applying(fit), with: .color(AdvancedRed))
            context.fill(one.applying(fit), with: .color(numeral))
        }
        .aspectRatio(88 / 60, contentMode: .fit)
    }
}
