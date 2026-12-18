import SwiftUI

private let ChoiceWidth: CGFloat = 192
private let SketchHeight: CGFloat = 30
private let SketchWidth: CGFloat = 120

/// Settings › Appearance: drill card preview and layout preferences.
struct AppearanceScreen: View {
    let store: AdvancedStore
    let back: () -> Void
    @State private var scrolled = false

    var body: some View {
        let sport = store.sport
        VStack(spacing: 0) {
            PageTitle(title: "Appearance", back: back).headerBand(showDivider: scrolled)
            ScrollView {
                VStack(spacing: 0) {
                    SettingsGroup(title: "Drill cards") {
                        SettingsSwitchRow(title: "3D preview on open", isOn: store.inlineDrillPreview,
                                          change: store.setInlineDrillPreviewEnabled,
                                          detail: "Opening a drill card plays its shots in 3D")
                        SettingsDivider(start: 20)
                        ChoiceRow(title: "Preview speed", options: PreviewSpeed.allCases, selected: store.previewSpeed,
                                  change: store.changePreviewSpeed, label: \.label) {
                            switch $0 {
                            case .Real: Caption("Real-time flight")
                            case .Fast: Caption("Slightly faster flight")
                            case .Faster: Caption("Faster flight")
                            }
                        }
                        SettingsDivider(start: 20)
                        ChoiceRow(title: "Court side", options: CourtSide.allCases, selected: store.courtSide,
                                  change: store.changeCourtSide, label: { $0 == .Left ? "Left" : "Right" }) {
                            CardSketch(side: $0, sport: sport).frame(width: SketchWidth)
                        }
                        SettingsDivider(start: 20)
                        ChoiceRow(title: "Bag position", options: BagStyle.allCases, selected: store.bagStyle,
                                  change: store.changeBagStyle, label: { $0 == .Text ? "Text" : "Graphic" }) {
                            BagPositionLine(position: sport.bagPositions[2], customBag: nil, style: $0)
                        }
                    }
                }
                .padding(.bottom, 24)
            }
            .onScrollGeometryChange(for: Bool.self) { $0.contentOffset.y + $0.contentInsets.top > 0 } action: { _, on in
                scrolled = on
            }
        }
    }
}

/// A setting on one line: its title over a small preview of the current choice, and the choices side by side in a
/// segmented control on the right.
struct ChoiceRow<Option: Hashable, Preview: View>: View {
    let title: String
    let options: [Option]
    let selected: Option
    let change: (Option) -> Void
    let label: (Option) -> String
    @ViewBuilder let preview: (Option) -> Preview
    @Environment(\.palette) private var palette

    var body: some View {
        HStack(spacing: 16) {
            VStack(alignment: .leading, spacing: 6) {
                Text(title).textStyle(Typo.titleMedium).foregroundStyle(palette.onSurface)
                // The control reads out the choice; the preview only shows it.
                preview(selected).accessibilityHidden(true)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            HStack(spacing: 0) {
                ForEach(Array(options.enumerated()), id: \.offset) { index, option in
                    let chosen = option == selected
                    Button { change(option) } label: {
                        Text(label(option)).textStyle(Typo.labelLarge).lineLimit(1).fixedSize()
                            .foregroundStyle(chosen ? palette.onSecondaryContainer : palette.onSurfaceVariant)
                            .frame(maxWidth: .infinity, minHeight: 40)
                            .background(chosen ? palette.secondaryContainer : palette.surface)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(chosen ? .isSelected : [])
                    if index < options.count - 1 { Rectangle().fill(palette.outlineVariant).frame(width: 1) }
                }
            }
            .clipShape(Capsule())
            .overlay(Capsule().strokeBorder(palette.outlineVariant, lineWidth: 1))
            // The chosen segment's border takes the secondary colour, as Material's segmented button.
            .overlay {
                GeometryReader { geo in
                    let width = geo.size.width / CGFloat(options.count)
                    let index = CGFloat(options.firstIndex(of: selected) ?? 0)
                    segmentShape(index: Int(index), count: options.count)
                        .stroke(palette.secondary, lineWidth: 1)
                        .frame(width: width, height: geo.size.height)
                        .offset(x: width * index)
                }
                .allowsHitTesting(false)
            }
            .frame(width: ChoiceWidth)
            .fixedSize(horizontal: false, vertical: true)
        }
        .padding(EdgeInsets(top: 10, leading: 20, bottom: 10, trailing: 16))
        .frame(minHeight: 64)
    }

    private func segmentShape(index: Int, count: Int) -> UnevenRoundedRectangle {
        let r: CGFloat = 20
        return UnevenRoundedRectangle(topLeadingRadius: index == 0 ? r : 0, bottomLeadingRadius: index == 0 ? r : 0,
                                      bottomTrailingRadius: index == count - 1 ? r : 0,
                                      topTrailingRadius: index == count - 1 ? r : 0)
    }
}

/// A closed drill card in miniature: the court on `side`, beside lines for the name and the bag, and two tags.
private struct CardSketch: View {
    let side: CourtSide
    let sport: Sport
    @Environment(\.palette) private var palette

    var body: some View {
        let court = palette.shotCourt(sport)
        let edge = palette.isLight ? court.rim : court.deep
        let padel = sport == .Padel
        let pickleball = sport == .Pickleball
        let half = CGFloat(ShotGeometry.courtHalf(sport))
        let halfWidth = CGFloat(ShotGeometry.courtHalfWidth(sport))
        Canvas { context, size in
            let height = size.height
            let scale = height / half
            let width = 2 * halfWidth * scale
            let gap: CGFloat = 8
            let left = side == .Left
            let x = left ? 0 : size.width - width
            let textX = left ? width + gap : 0
            let textWidth = size.width - width - gap
            // Padel's service boxes span the full width. Tennis leaves a doubles alley on each side.
            let pen: CGFloat = 0.8
            let alley = sport == .Tennis ? (halfWidth - CGFloat(TennisCourt.singlesHalfWidth)) * scale : 0
            let serviceDepth = pickleball ? PickleballCourt.kitchen : (padel ? PadelCourt.service : TennisCourt.service)
            let service = CGFloat(serviceDepth) * scale
            let centreLineEnd = padel ? service + CGFloat(PadelCourt.centreLinePast) * scale : service
            let rect = CGRect(x: x, y: 0, width: width, height: height)
            let rounded = Path(roundedRect: rect, cornerRadius: 3)
            context.fill(rounded, with: .color(court.surface))
            func line(_ a: CGPoint, _ b: CGPoint) {
                var p = Path(); p.move(to: a); p.addLine(to: b)
                context.stroke(p, with: .color(court.line), lineWidth: pen)
            }
            if padel || pickleball {
                context.drawLayer { layer in
                    layer.clip(to: Path(CGRect(x: 0, y: 0, width: size.width, height: service)))
                    layer.fill(rounded, with: .color(court.service))
                }
            } else {
                context.fill(Path(CGRect(x: x + alley, y: 0, width: width - 2 * alley, height: service)), with: .color(court.service))
                for sideline in [x + alley, x + width - alley] {
                    line(CGPoint(x: sideline, y: 0), CGPoint(x: sideline, y: height))
                }
            }
            line(CGPoint(x: x + alley, y: service), CGPoint(x: x + width - alley, y: service))
            line(CGPoint(x: x + width / 2, y: pickleball ? service : 0), CGPoint(x: x + width / 2, y: pickleball ? height : centreLineEnd))
            context.stroke(Path(roundedRect: rect.insetBy(dx: 0.5, dy: 0.5), cornerRadius: 3), with: .color(edge), lineWidth: 1)
            let dot: CGFloat = 2.6, rim: CGFloat = 0.3
            for spot in [CGPoint(x: x + width * 0.34, y: height * 0.3), CGPoint(x: x + width * 0.66, y: height * 0.72)] {
                context.fill(Path(ellipseIn: CGRect(x: spot.x - dot - rim, y: spot.y - dot - rim, width: 2 * (dot + rim),
                                                    height: 2 * (dot + rim))), with: .color(.white))
                context.fill(Path(ellipseIn: CGRect(x: spot.x - dot + rim, y: spot.y - dot + rim, width: 2 * (dot - rim),
                                                    height: 2 * (dot - rim))), with: .color(AdvancedRed))
            }
            // The name, the bag's line and two tags.
            func bar(_ x: CGFloat, _ y: CGFloat, _ w: CGFloat, _ h: CGFloat, _ color: Color) {
                context.fill(Path(roundedRect: CGRect(x: x, y: y, width: w, height: h), cornerRadius: h / 2), with: .color(color))
            }
            bar(textX, 1, textWidth * 0.8, 5, palette.onSurface.opacity(0.7))
            bar(textX, 10, textWidth * 0.5, 4, palette.onSurfaceVariant.opacity(0.4))
            let tagTop = height - 8 - 1
            bar(textX, tagTop, textWidth * 0.36, 8, palette.surfaceContainerHighest)
            bar(textX + textWidth * 0.36 + 4, tagTop, textWidth * 0.3, 8, palette.surfaceContainerHighest)
        }
        .frame(height: SketchHeight)
    }
}

