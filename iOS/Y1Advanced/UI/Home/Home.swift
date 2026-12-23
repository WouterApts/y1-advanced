import SwiftUI

private let TileGap: CGFloat = 10
private let TileLedge: CGFloat = 4
private let PageSide: CGFloat = 18
private let HeroTopGap: CGFloat = 4
private let SelectionLift: CGFloat = 14
private let SelectionPad: CGFloat = 6
/// How far a tap presses the selection in, as a share of its size.
private let SelectionPress: CGFloat = 0.03
/// The tap's wash reaches a little past the selection's sides.
private let SelectionWashBleed: CGFloat = 6
/// The wash reaches this far above and below, so content in a corner stays inside its rounding.
private let SelectionWashEnds: CGFloat = 4
private let LineGap: CGFloat = 18
/// The most white space under the selected drill.
private let LineGapMost: CGFloat = 23
private let TightGaps: CGFloat = 16
private let BagLift: CGFloat = 26
// The image is 568 × 600 px. BagCentre is the centre of the bag body as a share of the width. The straps are to its
// right.
private let HomeBagAspect: CGFloat = 568 / 600
private let BagCentre: CGFloat = 0.42
// The middle of the bag's base, as a share of the image height.
private let BagFootShare: CGFloat = 0.93

private func heroBagWidth(_ width: CGFloat, _ height: CGFloat) -> CGFloat {
    min(width * 0.62, 275, max(0, height - 16 + BagLift) * HomeBagAspect)
}

private func heroFullHeight(_ width: CGFloat) -> CGFloat { heroBagWidth(width, .infinity) / HomeBagAspect - BagLift + 16 }

/// The home screen: the machine on its court, the selection, the four tiles and Start.
struct HomeScreen: View {
    let link: LinkState
    let selection: Selection?
    let drillCount: Int
    let trainingCount: Int
    let hasDraft: Bool
    let onConnect: () -> Void
    let onSettings: () -> Void
    let onSelection: () -> Void
    let onTrainings: () -> Void
    let onDrills: () -> Void
    let onProgram: () -> Void
    let onQuick: () -> Void
    let onStart: () -> Void
    var sport: Sport = .Tennis
    var onSport: (Sport) -> Void = { _ in }
    var welcome: Welcome = .Done
    var onWelcome: (Welcome) -> Void = { _ in }
    @State private var sportMenu = false
    /// Where the logo and sport name are, for the first start's tip.
    @State private var switcher: CGRect?
    @Environment(\.palette) private var palette

    var body: some View {
        ZStack(alignment: .topLeading) {
            // While the tip shows, VoiceOver reads only the tip.
            page.accessibilityHidden(welcome == .SportTip)
            if welcome == .SportTip, let switcher {
                FeatureTip(target: switcher, title: "Switch sports any time",
                           message: "Tap here to change between tennis, padel and pickleball.", action: "Change sport",
                           open: { onWelcome(.Done); sportMenu = true }, done: { onWelcome(.Done) })
            }
        }
        .coordinateSpace(.named("home"))
        .materialDialog(isPresented: $sportMenu) {
            SportDialog(current: sport) { chosen in
                sportMenu = false
                onSport(chosen)
            }
        }
        .materialDialog(isPresented: Binding(get: { welcome == .ChooseSport }, set: { _ in }), dismissOnScrim: false) {
            WelcomeDialog { chosen in
                onSport(chosen)
                onWelcome(.SportTip)
            }
        }
    }

    private var page: some View {
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                SportSwitcher(sport: sport, onFrame: { switcher = $0.insetBy(dx: -8, dy: -8) }) { sportMenu = true }
                    .frame(maxWidth: .infinity, alignment: .leading)
                IconButton(.settings, "Settings", tint: palette.onSurfaceVariant, action: onSettings)
            }
            .padding(.trailing, 6).padding(.top, 4)
            .frame(minHeight: 58)
            .headerBand()
            // Drawn over the Start area, so the tiles' shadows can reach into it.
            VStack(spacing: 0) {
                HeroLayout {
                    MachineHero(link: link, onConnect: onConnect, sport: sport)
                    HomeSelection(selection: selection, onClick: selection != nil ? onSelection : onTrainings)
                    // Behind the hero and the selection, as Android places it with zIndex -1.
                    SelectionBand().zIndex(-1)
                }
                .frame(maxHeight: .infinity)
                HStack(spacing: TileGap) {
                    LibraryTile(title: "Training", description: trainingLine, click: onTrainings) {
                        TileWide { TileArtwork(ground: .court, sport: sport) }
                    }
                    LibraryTile(title: "My Drills", description: drillLine, click: onDrills) {
                        TileWide { TileArtwork(ground: .bounce, sport: sport) }
                    }
                }
                Spacer().frame(height: 10)
                HStack(spacing: TileGap) {
                    LibraryTile(title: "New Drill", description: newDrillLine, click: onProgram, artworkBottomPadding: 8) {
                        TileImage(name: "tile_sequence")
                    }
                    LibraryTile(title: "Quick Shot", description: brief ? "Set feed" : "Set up a feed", click: onQuick,
                                artworkBottomPadding: 8) {
                        TileImage(name: "tile_sliders")
                    }
                }
            }
            .frame(maxWidth: 600)
            .padding(.horizontal, PageSide)
            .padding(.top, HeroTopGap)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
            .zIndex(1)
            BottomAction {
                let label = selection?.training?.size == 0 ? "Open training"
                    : selection?.training?.current != nil ? "Continue training"
                    : selection == nil || selection?.training != nil ? "Start training"
                    : selection?.drill?.id == CUSTOM_ID ? "Start Quick Shot" : "Start drill"
                PrimaryButton(label: label, action: onStart, large: true, icon: .play)
            }
            .background(LinearGradient(easedColors: [palette.background, palette.washFoot], startPoint: .top, endPoint: .bottom)
                .ignoresSafeArea(edges: .bottom))
        }
    }

    /// Shorter tile descriptions on a narrow screen, so each stays on one line above its drawing.
    private var brief: Bool { screenWidth() - 2 * PageSide < 300 }

    private var trainingLine: String {
        if trainingCount == 0 { return brief ? "Built-in drills" : "Ready-to-play drills" }
        if brief { return "\(trainingCount) saved" }
        return trainingCount == 1 ? "1 saved training" : "\(trainingCount) saved trainings"
    }

    private var drillLine: String {
        if brief { return "\(drillCount) saved" }
        return drillCount == 1 ? "1 saved drill" : "\(drillCount) saved drills"
    }

    private var newDrillLine: String {
        if hasDraft { return brief ? "Resume" : "Continue draft" }
        return brief ? "Pick targets" : "Pick your targets"
    }
}

/// Lays out the hero, the selection that overlaps its foot, and the band behind the selection. The selection gets the
/// room it needs first; the hero shrinks to what is left.
private struct HeroLayout: Layout {
    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        proposal.replacingUnspecifiedDimensions()
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let width = bounds.width, maxHeight = bounds.height
        let fullGaps = 2 * LineGap - SelectionPad
        let fullHero = heroFullHeight(width)
        let room = maxHeight - fullHero + SelectionLift - fullGaps
        let need = subviews[1].sizeThatFits(ProposedViewSize(width: width, height: nil)).height
        let gaps = max(TightGaps, fullGaps - max(0, need - room))
        let selectionHeight = min(maxHeight, max(0, max(room, need)))
        let selection = subviews[1].sizeThatFits(ProposedViewSize(width: width, height: selectionHeight))
        let heroRoom = max(0, maxHeight - selection.height + SelectionLift - gaps)
        let heroHeight = min(heroRoom, heroBagWidth(width, heroRoom) / HomeBagAspect - BagLift + 16)
        let top = max(0, heroHeight - SelectionLift)
        let content = top + selection.height - SelectionPad
        // Halfway between the drill and the tiles, but never far below the drill, so one without tags has no empty space
        // under it. The tiles stay in place.
        let line = min((content + maxHeight) / 2, content + LineGapMost)
        let bandTop = max(0, heroHeight - HeroFadeDepth)
        subviews[2].place(at: CGPoint(x: bounds.minX, y: bounds.minY + bandTop), anchor: .topLeading,
                          proposal: ProposedViewSize(width: width, height: max(0, line - bandTop)))
        subviews[0].place(at: bounds.origin, anchor: .topLeading, proposal: ProposedViewSize(width: width, height: heroRoom))
        subviews[1].place(at: CGPoint(x: bounds.minX, y: bounds.minY + top), anchor: .topLeading,
                          proposal: ProposedViewSize(width: width, height: selection.height))
    }
}

private struct SportSwitcher: View {
    let sport: Sport
    let onFrame: (CGRect) -> Void
    let open: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        Button(action: open) {
            HStack(spacing: 10) {
                Y1Mark(numeral: palette.onSurface).frame(width: 47, height: 34)
                VStack(alignment: .leading, spacing: 0) {
                    Text("Y1 Advanced").textStyle(Typo.brandTitle).foregroundStyle(palette.onSurface).lineLimit(1)
                    HStack(spacing: 0) {
                        Text(sport.label).textStyle(Typo.sportBadge).lineLimit(1)
                        Icon(.dropDown, size: 20)
                    }
                    .foregroundStyle(palette.secondary)
                }
            }
            .onGeometryChange(for: CGRect.self) { $0.frame(in: .named("home")) } action: { onFrame($0) }
            .padding(EdgeInsets(top: 6, leading: PageSide, bottom: 6, trailing: 12))
            .frame(minHeight: 54)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Y1 Advanced, sport: \(sport.label)")
        .accessibilityHint("Change sport")
        .accessibilityAddTraits(.isButton)
    }
}

/// The surface band behind the selection, reaching past the page padding to the screen edges. It ends in a plain line:
/// only the tiles below, which are separate buttons, stand up from the page.
private struct SelectionBand: View {
    @Environment(\.palette) private var palette

    var body: some View {
        palette.surface
            .overlay(alignment: .bottom) { palette.outlineVariant.frame(height: 1) }
            .padding(.horizontal, -PageSide)
    }
}

/// A tap on the selection presses it in and lights it up, then it springs back and the next screen slides in.
/// The short wait lets the tap be seen before the screen changes.
private struct HomeSelection: View {
    let selection: Selection?
    let onClick: () -> Void
    @Environment(\.palette) private var palette
    @State private var picked = false
    @State private var glow = false
    @State private var opening = false

    var body: some View {
        Button(action: pick) {
            Group {
                if let selection {
                    SelectionSummary(selection: selection)
                } else {
                    Text("Choose a drill").textStyle(Typo.titleLarge)
                }
            }
            .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
            .padding(.horizontal, 2)
            .contentShape(RoundedRectangle(cornerRadius: Radius.small))
        }
        .buttonStyle(SelectionPressStyle(picked: picked, glow: glow, wash: palette.secondaryContainer))
        .padding(.vertical, SelectionPad)
    }

    private func pick() {
        guard !opening else { return }
        opening = true
        withAnimation(.easeOut(duration: 0.08)) { picked = true; glow = true }
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(80))
            withAnimation(.spring(response: 0.22, dampingFraction: 0.5)) { picked = false }
            try? await Task.sleep(for: .milliseconds(110))
            onClick()
            withAnimation(.easeOut(duration: 0.35)) { glow = false }
            opening = false
        }
    }
}

private struct SelectionPressStyle: ButtonStyle {
    let picked: Bool
    let glow: Bool
    let wash: Color

    func makeBody(configuration: Configuration) -> some View {
        let light = glow ? 0.9 : configuration.isPressed ? 0.45 : 0
        configuration.label
            .background(RoundedRectangle(cornerRadius: Radius.small).fill(wash.opacity(light))
                .padding(.horizontal, -SelectionWashBleed).padding(.vertical, -SelectionWashEnds))
            .scaleEffect(configuration.isPressed || picked ? 1 - SelectionPress : 1)
            .animation(.easeOut(duration: configuration.isPressed ? 0.055 : 0.11), value: configuration.isPressed)
    }
}

/// The space the hero keeps for the link pill with the gaps around it, and for the Y1's name.
private let HeroPillHeight: CGFloat = 42
private let HeroNameHeight: CGFloat = 20
/// The least height for the battery reading beside the name.
private let HeroLeastReading: CGFloat = 44

private struct MachineHero: View {
    let link: LinkState
    let onConnect: () -> Void
    let sport: Sport
    @Environment(\.palette) private var palette

    var body: some View {
        GeometryReader { geo in
            let width = geo.size.width
            let connected = link.connected != nil
            let column = (width - TileGap) / 2
            let bagWidth = heroBagWidth(width, geo.size.height)
            let bagHeight = bagWidth / HomeBagAspect
            let bagCentre = width - column / 2
            let bagLeft = bagCentre - bagWidth * BagCentre
            let readingWidth = (column - 12).clamped(120, 168)
            // On a short screen the reading gets smaller, and where that is not enough the Y1's name goes, so the pill
            // never runs over the selected drill.
            let showsName = geo.size.height - HeroNameHeight - HeroPillHeight >= HeroLeastReading
            let readingHeight = max(24, geo.size.height - HeroPillHeight - (showsName ? HeroNameHeight : 0))
            ZStack(alignment: .topLeading) {
                // The court runs past the page padding to the screen edges, and up under the header.
                HomeCourt(sport: sport,
                          foot: CGPoint(x: bagCentre + PageSide, y: HeroTopGap - BagLift + bagHeight * BagFootShare),
                          bagHeight: bagHeight)
                    .frame(width: width + 2 * PageSide, height: geo.size.height + HeroTopGap)
                    .offset(x: -PageSide, y: -HeroTopGap)
                // Drawn BagLift higher than its space, so the bag rises into the header band.
                Image("y1_machine").resizable().scaledToFit()
                    .frame(width: bagWidth, height: bagHeight)
                    .saturation(connected ? 1 : 0)
                    .opacity(connected ? 1 : 0.55)
                    .offset(x: bagLeft, y: -BagLift)
                    .accessibilityHidden(true)
                // Only the part below the header takes taps, so the settings button stays reachable.
                Button(action: onConnect) { Color.clear.contentShape(Rectangle()) }
                    .buttonStyle(.plain)
                    .frame(width: bagWidth, height: max(0, bagHeight - BagLift))
                    .offset(x: bagLeft)
                    .accessibilityLabel(connected ? "View Y1 connection" : "Connect to your Y1")
                VStack(spacing: 0) {
                    Spacer().frame(height: 4)
                    if connected {
                        BatteryReading(link: link, width: readingWidth, maxHeight: readingHeight, sport: sport)
                        Button(action: onConnect) {
                            VStack(spacing: 0) {
                                // Grey text on the court measured under 3.5:1 contrast.
                                if showsName {
                                    Text(link.connected ?? "").textStyle(Typo.titleSmall).foregroundStyle(palette.onSurface)
                                        .lineLimit(1).truncationMode(.tail)
                                }
                                LinkPill(link: link, sport: sport).padding(.top, 3)
                            }
                            .padding(.horizontal, 8).padding(.vertical, 2)
                            .contentShape(RoundedRectangle(cornerRadius: Radius.small))
                        }
                        .buttonStyle(.plain)
                        .offset(y: -4)
                        .accessibilityHint("View Y1 connection")
                    } else {
                        // An invisible copy of the reading and the name holds their space, so the card stands where the
                        // reading does once connected. Without Bluetooth there is nothing to connect with, so only the
                        // Disconnected pill shows, where the Connected pill would.
                        ZStack {
                            VStack(spacing: 0) {
                                BatteryReading(link: link, width: readingWidth, maxHeight: readingHeight, sport: sport)
                                Text(" ").textStyle(Typo.titleSmall).padding(.top, 2)
                            }
                            .hidden()
                            .accessibilityHidden(true)
                            // As wide as the tiles below, so both its edges line up with them.
                            if link.radio != .Missing { ConnectCard(link: link, onConnect: onConnect, width: column) }
                        }
                        .frame(maxWidth: .infinity)
                        if link.radio == .Missing {
                            LinkPill(link: link, sport: sport).padding(.top, 3).padding(.bottom, 2).offset(y: -4)
                        }
                    }
                }
                .frame(width: column)
                .frame(minHeight: bagHeight - BagLift)
            }
        }
        .frame(maxHeight: heroFullHeight(screenWidth()))
    }
}

private struct BatteryReading: View {
    let link: LinkState
    let width: CGFloat
    let maxHeight: CGFloat
    let sport: Sport
    @Environment(\.palette) private var palette

    var body: some View {
        let percent = link.connected != nil ? link.batteryPercent : nil
        let loading = percent == nil && link.connected != nil && !link.batteryMissing
        let base = NumberStyle.battery
        let iconSlot = base.size * 0.76
        // Room for a two-digit percentage until the first reading arrives, and below 10 %.
        let digits = percent.flatMap { $0 >= 10 ? String($0) : nil } ?? "00"
        let textWidth = textWidth(digits, base) + textWidth("%", NumberStyle.batteryPercent(base))
        let scale = min(width / (iconSlot + textWidth), maxHeight / base.uiFont.lineHeight)
        let style = base.with { $0.size *= scale; $0.lineHeight *= scale; $0.tracking *= scale }
        // The gauge's cap and base line up with the painted digits, which reach a little past the baseline.
        let ink = inkBounds(digits, style)
        HStack(alignment: .firstTextBaseline, spacing: 0) {
            BatteryGauge(percent: percent, sport: sport)
                .frame(width: base.size * scale * 0.43, height: ink.height)
                .frame(width: iconSlot * scale)
                .alignmentGuide(.firstTextBaseline) { $0.height + ink.minY }
            if let percent {
                (Text("\(percent)").textStyle(style) + Text("%").textStyle(NumberStyle.batteryPercent(style)))
                    .foregroundStyle(palette.onSurface).lineLimit(1)
            } else {
                Text("—").textStyle(style).foregroundStyle(palette.onSurfaceVariant).lineLimit(1)
            }
        }
        .opacity(loading ? 0 : 1)
        .accessibilityElement(children: .combine)
        .accessibilityLabel(percent.map { "Battery \($0) percent" } ?? "Battery unknown")
        .accessibilityHidden(loading)
        .overlay {
            if loading {
                ProgressView().tint(palette.sportStatus(sport))
                    .frame(width: ink.height * 0.8, height: ink.height * 0.8)
                    .accessibilityLabel("Reading battery")
            }
        }
    }
}

struct BatteryGauge: View {
    let percent: Int?
    let sport: Sport
    @Environment(\.palette) private var palette

    var body: some View {
        let frame = palette.onSurface
        let charge = percent.map { $0 < 20 } == true ? palette.error : palette.sportStatus(sport)
        Canvas { context, size in
            let w = size.width, h = size.height
            let top = h * 0.09, line = w * 0.07, halfLine = line / 2
            let body = Path(roundedRect: CGRect(x: halfLine, y: top + halfLine, width: w - line, height: h - top - line),
                              cornerRadius: w * 0.16 - halfLine)
            let terminal = Path(roundedRect: CGRect(x: w * 0.33, y: halfLine, width: w * 0.34, height: top + 2 * line - halfLine),
                                cornerRadius: line)
            // One outline around both. Two shapes in one path would keep the lines where they overlap.
            let outline = body.union(terminal)
            context.fill(outline, with: .color(palette.surface))
            context.stroke(outline, with: .color(frame), style: StrokeStyle(lineWidth: line, lineJoin: .round))
            if let percent {
                let inset = 2 * line
                let fillHeight = (h - top - 2 * inset) * CGFloat(percent.clamped(0, 100)) / 100
                context.fill(Path(roundedRect: CGRect(x: inset, y: h - inset - fillHeight, width: w - 2 * inset, height: fillHeight),
                                  cornerRadius: line), with: .color(charge))
            } else {
                let mid = (top + h) / 2
                var dash = Path()
                dash.move(to: CGPoint(x: w * 0.35, y: mid)); dash.addLine(to: CGPoint(x: w * 0.65, y: mid))
                context.stroke(dash, with: .color(frame), style: StrokeStyle(lineWidth: line, lineCap: .round))
            }
        }
        .accessibilityLabel("Battery")
    }
}

private struct LinkPill: View {
    let link: LinkState
    let sport: Sport
    @Environment(\.palette) private var palette

    var body: some View {
        let connected = link.connected != nil
        let (label, content): (String, Color) = connected ? ("Connected", palette.onSurface)
            : link.pending != nil ? ("Connecting…", palette.bluetooth) : ("Disconnected", palette.onSurfaceVariant)
        let iconTint = palette.sportStatus(sport)
        FrostedPill {
            // An invisible copy of the Connected content sets the size, so the pill is the same size in every state.
            ZStack {
                HStack(spacing: 6) {
                    Color.clear.frame(width: 18, height: 18)
                    Text("Connected").textStyle(Typo.titleSmall).lineLimit(1)
                }
                .hidden()
                HStack(spacing: 6) {
                    if connected {
                        Icon(.bluetoothConnected, size: 18).foregroundStyle(iconTint)
                    } else if link.pending != nil {
                        ProgressView().controlSize(.mini).tint(content)
                    }
                    Text(label).textStyle(Typo.titleSmall).foregroundStyle(content).lineLimit(1)
                }
            }
        }
    }
}

/// The Connect button and the connection state in one frosted card, `width` wide. On a narrow screen the icon and the
/// space around it get smaller before any text is cut off.
private struct ConnectCard: View {
    let link: LinkState
    let onConnect: () -> Void
    let width: CGFloat
    @Environment(\.palette) private var palette

    var body: some View {
        let pending = link.pending != nil
        let title = Typo.labelLarge.with { $0.size = 17; $0.lineHeight = 21 }
        let detail = Typo.labelMedium.with { $0.size = 14; $0.lineHeight = 17; $0.tracking = 0 }
        // The same for both states, so the card does not change while it connects.
        let roomy = fits("Connecting…", title, least: TitleLeast, beside: .roomy, end: 0)
            && fits("Disconnected", detail, least: DetailLeast, beside: .roomy, end: CardSpacing.roomy.end)
        let spacing: CardSpacing = roomy ? .roomy : .tight
        let searching = fits("Looking for your Y1", detail, least: DetailLeast, beside: spacing, end: 0)
            ? "Looking for your Y1" : "Searching…"
        let shape = RoundedRectangle(cornerRadius: Radius.medium, style: .continuous)
        Button(action: onConnect) {
            FrostedPill(minHeight: 66, horizontalPadding: spacing.side, shape: shape) {
                ZStack {
                    Circle().fill(LinearGradient(easedColors: [palette.homeConnectSheen, palette.homeConnect],
                                                 startPoint: .top, endPoint: .bottom))
                    if pending {
                        ProgressView().tint(palette.onHomeConnect)
                    } else {
                        Icon(.bluetooth, size: spacing.glyph).foregroundStyle(palette.onHomeConnect)
                    }
                }
                .frame(width: spacing.icon, height: spacing.icon)
                Spacer().frame(width: spacing.gap)
                VStack(alignment: .leading, spacing: 0) {
                    Text(pending ? "Connecting…" : "Connect")
                        .textStyle(title)
                        .foregroundStyle(palette.onSurface)
                        .lineLimit(1).minimumScaleFactor(roomy ? TitleLeast : DetailLeast)
                    Text(pending ? searching : "Disconnected")
                        .textStyle(detail)
                        .foregroundStyle(palette.onSurfaceVariant)
                        // San Francisco is wider than Roboto, so this line shrinks a little further than a button's.
                        .lineLimit(1).minimumScaleFactor(DetailLeast)
                }
                .padding(.trailing, pending ? 0 : spacing.end)
                Spacer(minLength: 0)
            }
            .contentShape(shape)
        }
        .buttonStyle(PressScaleStyle())
        .disabled(pending)
        .accessibilityElement(children: .combine)
        .accessibilityLabel(pending ? "Connecting" : "Connect")
        .accessibilityValue(pending ? "Looking for your Y1" : "Disconnected")
    }

    /// Whether `text`, shrunk to `least` of its size, fits next to the icon with `spacing`.
    private func fits(_ text: String, _ style: TextStyle, least: CGFloat, beside spacing: CardSpacing, end: CGFloat) -> Bool {
        let room = width - spacing.side * 2 - spacing.icon - spacing.gap - end
        return textWidth(text, style) * least <= room
    }
}

/// The sizes around the connect card's text, as Android's `RoomyCard` and `TightCard`.
private struct CardSpacing {
    let side: CGFloat, icon: CGFloat, glyph: CGFloat, gap: CGFloat, end: CGFloat

    static let roomy = CardSpacing(side: 12, icon: 42, glyph: 24, gap: 11, end: 6)
    static let tight = CardSpacing(side: 9, icon: 32, glyph: 20, gap: 7, end: 0)
}

/// How far the card's first line may shrink where there is room, as any button's text.
private let TitleLeast: CGFloat = 0.8

/// How far the card's second line may shrink, and on a narrow screen its first line too.
private let DetailLeast: CGFloat = 0.7

private struct TileImage: View {
    let name: String

    var body: some View {
        Color.clear
            .aspectRatio(2.25, contentMode: .fit)
            .overlay { Image(name).resizable().scaledToFill() }
            .clipped()
            .accessibilityHidden(true)
    }
}

/// A tile that sits on a ledge and sinks onto it when pressed.
private struct LibraryTile<Artwork: View>: View {
    let title: String
    let description: String
    let click: () -> Void
    var artworkBottomPadding: CGFloat = 0
    @ViewBuilder let artwork: () -> Artwork
    @Environment(\.palette) private var palette

    var body: some View {
        Button(action: click) {
            VStack(alignment: .leading, spacing: 0) {
                VStack(alignment: .leading, spacing: 0) {
                    Text(title).textStyle(Typo.titleLarge).lineLimit(1).truncationMode(.tail)
                    Text(description).textStyle(Typo.bodyMedium).foregroundStyle(palette.onSurfaceVariant).offset(y: -3)
                }
                .padding(.leading, 14).padding(.trailing, 12).padding(.top, 12)
                artwork()
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
                    .padding(.top, 3).padding(.bottom, artworkBottomPadding)
            }
            .foregroundStyle(palette.onSurface)
        }
        .buttonStyle(TileStyle())
        .aspectRatio(5 / 4, contentMode: .fit)
        .frame(maxWidth: .infinity)
    }
}

private struct TileStyle: ButtonStyle {
    @Environment(\.palette) private var palette

    func makeBody(configuration: Configuration) -> some View {
        let shape = RoundedRectangle(cornerRadius: Radius.large, style: .continuous)
        let press: CGFloat = configuration.isPressed ? 1 : 0
        ZStack {
            // The shadow falls from the lower part of the tile only.
            GeometryReader { geo in
                shape.fill(palette.tileShadow)
                    .frame(width: geo.size.width - 6, height: geo.size.height * 0.6)
                    .blur(radius: 9 / 2)
                    .offset(x: 3, y: geo.size.height * 0.4 + 4)
            }
            shape.fill(LinearGradient(easedColors: [palette.tileLedge, palette.tileLedgeFoot], startPoint: .top, endPoint: .bottom))
                .padding(.top, TileLedge)
            configuration.label
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(shape.fill(palette.surface))
                .overlay(shape.strokeBorder(palette.outlineVariant, lineWidth: 1))
                .clipShape(shape)
                .padding(.bottom, TileLedge)
                .offset(y: TileLedge * press)
        }
        .contentShape(shape)
        .animation(.easeOut(duration: configuration.isPressed ? 0.06 : 0.12), value: configuration.isPressed)
    }
}
