import SwiftUI
import UIKit

/// Every icon the app shows. Material icons map to the closest SF Symbol; the app's own icons (the sport icons, the
/// court and the crossed-out ball) and Bluetooth, which SF Symbols lacks, are drawn as paths.
enum AppIcon: Hashable {
    case check, play, close, add, shuffle, flag, flagOutlined, bluetooth, bluetoothConnected, bluetoothDisabled,
         bluetoothSearching, copy, dropDown, workspaces, tennis, padel, pickleball, pause, edit, chevronRight, chevronLeft,
         bookmarkAdd, info, playlistPlay, playlistAdd, warning, tune, search, replay, myLocation, undo, redo,
         arrowBack, arrowForward, ball, ballOutlined, skipNext, skipPrevious, restart, remove, moreVert, share, history,
         numberedList, fileUpload, fileDownload, dragIndicator, checkCircle, tag, description, noteAdd, visibility,
         timer, timerOutlined, timeline, openWith, linkOff, image, gridView, editNote, checklist, adjust, addPhoto,
         addCircle, settings, trash, noBall, court, note, star, folder, save, createFolder, folderOpen, keyboardHide

    var symbol: String? {
        switch self {
        case .check: "checkmark"
        case .play: nil
        case .close: "xmark"
        case .add: "plus"
        case .shuffle: "shuffle"
        case .flag: "flag.fill"
        case .flagOutlined: "flag"
        case .copy: nil
        case .dropDown: nil
        case .pause: nil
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
        case .star: "star.fill"
        case .folder: "folder.fill"
        case .save: "square.and.arrow.down"
        case .createFolder: "folder.badge.plus"
        case .folderOpen: "folder"
        case .keyboardHide: "keyboard.chevron.compact.down"
        case .bluetooth, .bluetoothConnected, .bluetoothDisabled, .bluetoothSearching, .tennis, .padel, .pickleball,
             .noBall, .court, .workspaces, .note: nil
        }
    }

    /// An Image suitable for native iOS menus and swipe actions, where Canvas views are not rendered.
    @MainActor
    var menuImage: Image? {
        if let symbol { return Image(systemName: symbol) }
        switch self {
        case .copy: return Image(uiImage: CopyIcon.templateImage)
        case .play: return Image(systemName: "play.fill")
        case .pause: return Image(systemName: "pause.fill")
        default: return nil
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
                    // The folder and its plus badge need the full icon slot in the long-press menu.
                    .padding(icon == .createFolder ? 0 : size * 0.12)
                    .rotationEffect(icon == .moreVert ? .degrees(90) : .zero)
            } else {
                switch icon {
                case .play: PlayIcon()
                case .pause: PauseIcon()
                case .copy: CopyIcon()
                case .note: NoteIcon()
                case .dropDown: DropDownIcon()
                case .tennis: TennisIcon()
                case .padel: PadelIcon()
                case .pickleball: PickleballIcon()
                case .court: CourtIcon()
                case .workspaces: WorkspacesIcon()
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

/// A rounded play triangle on the 24 point grid, optically centred so its visual mass sits dead-centre inside circles.
struct PlayIcon: View {
    var body: some View {
        Canvas { context, size in
            let s = min(size.width, size.height) / 24
            let fit = CGAffineTransform(scaleX: s, y: s)
                .concatenating(.init(translationX: (size.width - 24 * s) / 2, y: (size.height - 24 * s) / 2))
            let corners = [CGPoint(x: 8.1, y: 4.9), CGPoint(x: 19.7, y: 12), CGPoint(x: 8.1, y: 19.1)]
            let radius: CGFloat = 1.65
            var p = Path()
            for i in 0..<3 {
                let prev = corners[(i + 2) % 3]
                let curr = corners[i]
                let next = corners[(i + 1) % 3]
                let a = pointAlong(from: curr, toward: prev, distance: radius)
                let b = pointAlong(from: curr, toward: next, distance: radius)
                if i == 0 { p.move(to: a) } else { p.addLine(to: a) }
                p.addQuadCurve(to: b, control: curr)
            }
            p.closeSubpath()
            context.fill(p.applying(fit), with: .foreground)
        }
    }

    private func pointAlong(from: CGPoint, toward: CGPoint, distance: CGFloat) -> CGPoint {
        let dx = toward.x - from.x, dy = toward.y - from.y
        let length = hypot(dx, dy)
        return CGPoint(x: from.x + dx / length * distance, y: from.y + dy / length * distance)
    }
}

/// Material's Rounded Pause icon on the 24 point grid: two symmetric pill bars centred on (12, 12).
struct PauseIcon: View {
    var body: some View {
        Canvas { context, size in
            let s = min(size.width, size.height) / 24
            let fit = CGAffineTransform(scaleX: s, y: s)
                .concatenating(.init(translationX: (size.width - 24 * s) / 2, y: (size.height - 24 * s) / 2))
            var p = Path()
            p.addRoundedRect(in: CGRect(x: 6, y: 5, width: 4, height: 14), cornerSize: CGSize(width: 2, height: 2))
            p.addRoundedRect(in: CGRect(x: 14, y: 5, width: 4, height: 14), cornerSize: CGSize(width: 2, height: 2))
            context.fill(p.applying(fit), with: .foreground)
        }
    }
}

/// Material's Rounded ContentCopy icon on its 24 point grid: two overlapping rounded sheets.
struct CopyIcon: View {
    static func path(in size: CGSize) -> Path {
        let s = min(size.width, size.height) / 24
        let fit = CGAffineTransform(scaleX: s, y: s)
            .concatenating(.init(translationX: (size.width - 24 * s) / 2, y: (size.height - 24 * s) / 2))
        var pages = Path(roundedRect: CGRect(x: 8, y: 6, width: 11.5, height: 15), cornerRadius: 2)
        pages.move(to: CGPoint(x: 16, y: 2.5))
        pages.addLine(to: CGPoint(x: 6, y: 2.5))
        pages.addQuadCurve(to: CGPoint(x: 4, y: 4.5), control: CGPoint(x: 4, y: 2.5))
        pages.addLine(to: CGPoint(x: 4, y: 16.5))
        return pages.applying(fit)
    }

    @MainActor
    static let templateImage: UIImage = {
        let size = CGSize(width: 22, height: 22)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 3
        let image = UIGraphicsImageRenderer(size: size, format: format).image { ctx in
            let cg = ctx.cgContext
            cg.setStrokeColor(UIColor.black.cgColor)
            cg.setLineWidth(2 * (size.width / 24))
            cg.setLineCap(.round)
            cg.setLineJoin(.round)
            cg.addPath(path(in: size).cgPath)
            cg.strokePath()
        }
        return image.withRenderingMode(.alwaysTemplate)
    }()

    var body: some View {
        Canvas { context, size in
            let s = min(size.width, size.height) / 24
            context.stroke(Self.path(in: size), with: .foreground,
                           style: StrokeStyle(lineWidth: 2 * s, lineCap: .round, lineJoin: .round))
        }
    }
}

/// The same folded note as AdvancedIcons.Note on Android, on a 24 point grid.
private struct NoteIcon: View {
    private static let outline = svgPath(
        "M6.5,3H17.5Q21,3 21,6.5V14Q21,15 20.25,15.75L15.75,20.25Q15,21 14,21H6.5" +
        "Q3,21 3,17.5V6.5Q3,3 6.5,3ZM14,21V16.5Q14,14 16.5,14H21")

    var body: some View {
        Canvas { context, size in
            let scale = min(size.width, size.height) / 24
            context.scaleBy(x: scale, y: scale)
            context.stroke(Self.outline, with: .foreground, lineWidth: 2)
        }
    }
}

/// Material's Rounded ArrowDropDown icon on its 24 point grid: a petite wide downward triangle.
struct DropDownIcon: View {
    var body: some View {
        Canvas { context, size in
            let s = min(size.width, size.height) / 24
            let fit = CGAffineTransform(scaleX: s, y: s)
                .concatenating(.init(translationX: (size.width - 24 * s) / 2, y: (size.height - 24 * s) / 2))
            var p = Path()
            p.move(to: CGPoint(x: 8.2, y: 10.2))
            p.addLine(to: CGPoint(x: 11.4, y: 13.8))
            p.addQuadCurve(to: CGPoint(x: 12.6, y: 13.8), control: CGPoint(x: 12, y: 14.4))
            p.addLine(to: CGPoint(x: 15.8, y: 10.2))
            p.addQuadCurve(to: CGPoint(x: 15.2, y: 9.2), control: CGPoint(x: 16.2, y: 9.2))
            p.addLine(to: CGPoint(x: 8.8, y: 9.2))
            p.addQuadCurve(to: CGPoint(x: 8.2, y: 10.2), control: CGPoint(x: 7.8, y: 9.2))
            p.closeSubpath()
            context.fill(p.applying(fit), with: .foreground)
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

/// Material's Workspaces icon, which marks a group of shots: three dots in a triangle on the 24 point grid.
struct WorkspacesIcon: View {
    static func path(in size: CGSize) -> Path {
        let s = min(size.width, size.height) / 24
        let offset = CGPoint(x: (size.width - 24 * s) / 2, y: (size.height - 24 * s) / 2)
        var p = Path()
        for (x, y) in [(6.0, 17.0), (12.0, 7.0), (18.0, 17.0)] {
            p.addEllipse(in: CGRect(x: offset.x + (x - 4) * s, y: offset.y + (y - 4) * s, width: 8 * s, height: 8 * s))
        }
        return p
    }

    var body: some View {
        Canvas { context, size in context.fill(Self.path(in: size), with: .foreground) }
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

/// The tennis racket and ball, drawn for the app. The racket is drawn on a large grid and turned and scaled onto the
/// 24 point grid, as on Android.
struct TennisIcon: View {
    private static let racket = svgPath([
        "M-163 2C-163-95-67-174 44-174C114-174 150-160 198-122C254-78 313-27 363-27",
        "C372-27 373-32 384-32H514C528-32 531-37 544-37Q563-37 563-18V22Q563 41 544 41",
        "C531 41 528 36 514 36H384C373 36 372 31 363 31C313 31 254 82 198 126",
        "C150 164 114 178 44 178C-67 178-163 99-163 2Z",
        "M260-26Q260-39 272-32Q298-16 329-5Q341 2 329 9Q298 20 272 36Q260 43 260 30Z",
        "M5-128Q5-141 18-141H34Q43-141 43-132V-114Q43-105 34-105H14Q5-105 5-114Z",
        "M57-132Q57-141 66-141H82Q95-141 95-128V-114Q95-105 86-105H66Q57-105 57-114Z",
        "M-47-114Q-47-122-38-126L-22-132Q-9-136-9-125V-114Q-9-105-18-105H-38Q-47-105-47-114Z",
        "M109-125Q109-136 122-132L138-126Q147-122 147-114Q147-105 138-105H118Q109-105 109-114Z",
        "M-109-70Q-94-91-79-91H-72Q-63-91-63-82V-64Q-63-55-72-55H-101Q-119-55-109-70Z",
        "M161-82Q161-91 170-91H177Q192-91 207-70Q217-55 199-55H170Q161-55 161-64Z",
        "M-130-20Q-127-41-111-41H-72Q-63-41-63-32V-14Q-63-5-72-5H-120Q-132-5-130-20Z",
        "M161-32Q161-41 170-41H209Q225-41 228-20Q230-5 218-5H170Q161-5 161-14Z",
        "M-38 -91h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z",
        "M14 -91h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z",
        "M66 -91h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z",
        "M118 -91h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z",
        "M-38 -41h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z",
        "M14 -41h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z",
        "M66 -41h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z",
        "M118 -41h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z",
        "M-38 9h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z",
        "M14 9h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z",
        "M66 9h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z",
        "M118 9h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z",
        "M-38 59h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z",
        "M14 59h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z",
        "M66 59h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z",
        "M118 59h20q9 0 9 9v18q0 9-9 9h-20q-9 0-9-9v-18q0-9 9-9Z",
        "M5 132Q5 145 18 145H34Q43 145 43 136V118Q43 109 34 109H14Q5 109 5 118Z",
        "M57 136Q57 145 66 145H82Q95 145 95 132V118Q95 109 86 109H66Q57 109 57 118Z",
        "M-47 118Q-47 126-38 130L-22 136Q-9 140-9 129V118Q-9 109-18 109H-38Q-47 109-47 118Z",
        "M109 129Q109 140 122 136L138 130Q147 126 147 118Q147 109 138 109H118Q109 109 109 118Z",
        "M-109 74Q-94 95-79 95H-72Q-63 95-63 86V68Q-63 59-72 59H-101Q-119 59-109 74Z",
        "M161 86Q161 95 170 95H177Q192 95 207 74Q217 59 199 59H170Q161 59 161 68Z",
        "M-130 24Q-127 45-111 45H-72Q-63 45-63 36V18Q-63 9-72 9H-120Q-132 9-130 24Z",
        "M161 36Q161 45 170 45H209Q225 45 228 24Q230 9 218 9H170Q161 9 161 18Z",
    ].joined())

    var body: some View {
        Canvas { context, size in
            let s = min(size.width, size.height) / 24
            let turn = CGAffineTransform(translationX: -200, y: -2)
                .concatenating(CGAffineTransform(scaleX: 0.0394, y: 0.0394))
                .concatenating(CGAffineTransform(rotationAngle: 135 * .pi / 180))
                .concatenating(CGAffineTransform(translationX: 11.4, y: 12.4))
            let fit = CGAffineTransform(scaleX: s, y: s)
                .concatenating(.init(translationX: (size.width - 24 * s) / 2, y: (size.height - 24 * s) / 2))
            let ball = Path(ellipseIn: CGRect(x: 19.4 - 2.4, y: 19.4 - 2.4, width: 4.8, height: 4.8))
            context.fill(Self.racket.applying(turn.concatenating(fit)), with: .foreground, style: FillStyle(eoFill: true))
            context.fill(ball.applying(fit), with: .foreground)
        }
    }
}

/// The pickleball paddle and ball, drawn for the app on the 24 point grid.
struct PickleballIcon: View {
    var body: some View {
        Canvas { context, size in
            let s = min(size.width, size.height) / 24
            let cx: CGFloat = 12, w: CGFloat = 5.7
            func pt(_ x: CGFloat, _ y: CGFloat) -> CGPoint { CGPoint(x: cx + x, y: y) }
            var paddle = Path()
            paddle.move(to: pt(-2.7, 1.6))
            paddle.addLine(to: pt(2.7, 1.6))
            paddle.addCurve(to: pt(w, 4.7), control1: pt(4.55, 1.6), control2: pt(w, 2.95))
            paddle.addLine(to: pt(w, 10.6))
            paddle.addCurve(to: pt(2.65, 15.5), control1: pt(w, 12.6), control2: pt(4.35, 14))
            paddle.addCurve(to: pt(1.05, 18.1), control1: pt(1.58, 16.5), control2: pt(1.05, 17.2))
            paddle.addLine(to: pt(1.05, 21.35))
            paddle.addLine(to: pt(1.32, 21.95))
            paddle.addQuadCurve(to: pt(0.82, 22.5), control: pt(1.42, 22.5))
            paddle.addLine(to: pt(-0.82, 22.5))
            paddle.addQuadCurve(to: pt(-1.32, 21.95), control: pt(-1.42, 22.5))
            paddle.addLine(to: pt(-1.05, 21.35))
            paddle.addLine(to: pt(-1.05, 18.1))
            paddle.addCurve(to: pt(-2.65, 15.5), control1: pt(-1.05, 17.2), control2: pt(-1.58, 16.5))
            paddle.addCurve(to: pt(-w, 10.6), control1: pt(-4.35, 14), control2: pt(-w, 12.6))
            paddle.addLine(to: pt(-w, 4.7))
            paddle.addCurve(to: pt(-2.7, 1.6), control1: pt(-w, 2.95), control2: pt(-4.55, 1.6))
            paddle.closeSubpath()
            // Throat.
            paddle.move(to: pt(-2.15, 13.7))
            paddle.addLine(to: pt(2.15, 13.7))
            paddle.addQuadCurve(to: pt(2.3, 14.2), control: pt(2.75, 13.7))
            paddle.addLine(to: pt(0.44, 16.45))
            paddle.addQuadCurve(to: pt(-0.44, 16.45), control: pt(0, 16.95))
            paddle.addLine(to: pt(-2.3, 14.2))
            paddle.addQuadCurve(to: pt(-2.15, 13.7), control: pt(-2.75, 13.7))
            paddle.closeSubpath()
            let turn = CGAffineTransform(translationX: -12, y: -12)
                .concatenating(CGAffineTransform(rotationAngle: -.pi / 4))
                .concatenating(CGAffineTransform(scaleX: 1.06, y: 1.06))
                .concatenating(CGAffineTransform(translationX: 12.5, y: 12.5))
            let fit = CGAffineTransform(scaleX: s, y: s)
                .concatenating(.init(translationX: (size.width - 24 * s) / 2, y: (size.height - 24 * s) / 2))
            let ball = Path(ellipseIn: CGRect(x: 19.4 - 2.4, y: 4.6 - 2.4, width: 4.8, height: 4.8))
            context.fill(paddle.applying(turn.concatenating(fit)), with: .foreground, style: FillStyle(eoFill: true))
            context.fill(ball.applying(fit), with: .foreground)
        }
    }
}

/// Builds a path from SVG path data. Only the commands the app's own icons use are read: M, L, H, V, C, Q and Z, in
/// absolute and relative form, with numbers separated by spaces, commas or a sign.
func svgPath(_ data: String) -> Path {
    let chars = Array(data.utf8)
    var path = Path()
    var i = 0
    var command: UInt8 = 0
    var current = CGPoint.zero
    var start = CGPoint.zero

    func skipSeparators() {
        while i < chars.count, chars[i] == UInt8(ascii: " ") || chars[i] == UInt8(ascii: ",") || chars[i] == UInt8(ascii: "\n") {
            i += 1
        }
    }
    func number() -> CGFloat {
        skipSeparators()
        let begin = i
        if i < chars.count, chars[i] == UInt8(ascii: "-") || chars[i] == UInt8(ascii: "+") { i += 1 }
        var dot = false
        while i < chars.count {
            let c = chars[i]
            if c >= UInt8(ascii: "0") && c <= UInt8(ascii: "9") { i += 1 }
            else if c == UInt8(ascii: "."), !dot { dot = true; i += 1 }
            else { break }
        }
        return CGFloat(Double(String(decoding: chars[begin..<i], as: UTF8.self)) ?? 0)
    }
    func point(_ base: CGPoint) -> CGPoint {
        let x = number()
        let y = number()
        return CGPoint(x: base.x + x, y: base.y + y)
    }

    while true {
        skipSeparators()
        guard i < chars.count else { break }
        let c = chars[i]
        if (c >= UInt8(ascii: "A") && c <= UInt8(ascii: "Z")) || (c >= UInt8(ascii: "a") && c <= UInt8(ascii: "z")) {
            command = c
            i += 1
        } else if command == 0 {
            break
        }
        let relative = command >= UInt8(ascii: "a")
        let base = relative ? current : .zero
        switch command | 0x20 {
        case UInt8(ascii: "m"):
            current = point(base)
            start = current
            path.move(to: current)
            // Further pairs after a move are lines.
            command = relative ? UInt8(ascii: "l") : UInt8(ascii: "L")
        case UInt8(ascii: "l"):
            current = point(base)
            path.addLine(to: current)
        case UInt8(ascii: "h"):
            current.x = base.x + number()
            path.addLine(to: current)
        case UInt8(ascii: "v"):
            current.y = base.y + number()
            path.addLine(to: current)
        case UInt8(ascii: "c"):
            let control1 = point(base)
            let control2 = point(base)
            current = point(base)
            path.addCurve(to: current, control1: control1, control2: control2)
        case UInt8(ascii: "q"):
            let control = point(base)
            current = point(base)
            path.addQuadCurve(to: current, control: control)
        case UInt8(ascii: "z"):
            path.closeSubpath()
            current = start
            command = 0
        default:
            return path
        }
    }
    return path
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

/// The Y1 mark: a red Y and a numeral in [numeral]'s colour, on an 83.25 by 60 grid.
struct Y1Mark: View {
    var numeral: Color

    var body: some View {
        Canvas { context, size in
            let s = min(size.width / 83.25, size.height / 60)
            let fit = CGAffineTransform(scaleX: s, y: s)
                .concatenating(.init(translationX: (size.width - 83.25 * s) / 2, y: (size.height - 60 * s) / 2))
            var y = Path()
            y.addLines([CGPoint(x: 0.25, y: 0), CGPoint(x: 22.25, y: 0), CGPoint(x: 41, y: 25.5),
                        CGPoint(x: 41, y: 60), CGPoint(x: 23.25, y: 60), CGPoint(x: 23.25, y: 30)])
            y.closeSubpath()
            var one = Path()
            one.addLines([CGPoint(x: 45, y: 0), CGPoint(x: 59, y: 0), CGPoint(x: 83, y: 60), CGPoint(x: 45, y: 60)])
            one.closeSubpath()
            context.fill(y.applying(fit), with: .color(AdvancedRed))
            context.fill(one.applying(fit), with: .color(numeral))
        }
        .aspectRatio(83.25 / 60, contentMode: .fit)
    }
}
