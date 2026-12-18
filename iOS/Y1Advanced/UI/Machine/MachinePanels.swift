import SwiftUI

let PanelMainHeight: CGFloat = 64
private let PanelSecondaryHeight: CGFloat = 58

// MARK: - Presentation

/// Shows `panel` over everything, sheets included, like Compose's Dialog window: a dimmed scrim, and the panel slides
/// up from the bottom. Taps on the scrim call `dismiss`.
private struct PanelPresenter<Panel: View>: ViewModifier {
    let isPresented: Bool
    let dismiss: () -> Void
    let panel: () -> Panel

    func body(content: Content) -> some View {
        content.background {
            Color.clear
                .fullScreenCover(isPresented: Binding(get: { isPresented }, set: { if !$0 { dismiss() } })) {
                    PanelScrim(dismiss: dismiss, content: panel).presentationBackground(.clear)
                }
                .transaction { $0.disablesAnimations = true }
        }
    }
}

private struct PanelScrim<Content: View>: View {
    let dismiss: () -> Void
    @ViewBuilder let content: () -> Content
    @State private var shown = false

    var body: some View {
        ZStack(alignment: .bottom) {
            Color.black.opacity(shown ? 0.32 : 0).ignoresSafeArea().onTapGesture(perform: dismiss)
            if shown {
                content().transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .onAppear { withAnimation(.easeOut(duration: 0.22)) { shown = true } }
    }
}

extension View {
    /// A bottom panel over the whole app. `dismiss` runs for taps beside the panel.
    func actionPanel<P: View>(isPresented: Bool, dismiss: @escaping () -> Void, @ViewBuilder _ panel: @escaping () -> P) -> some View {
        modifier(PanelPresenter(isPresented: isPresented, dismiss: dismiss, panel: panel))
    }
}

// MARK: - Danger warning

/// The warning shown before a live session uploads its drill. It covers the whole screen.
/// Test shots always show this warning, even when the session reminder is off.
struct DangerWarning: View {
    let onContinue: () -> Void
    let onCancel: () -> Void
    var message = "Keep the launch path clear and stand away from the ball outlet."
    @Environment(\.palette) private var palette

    var body: some View {
        GeometryReader { geo in
            let symbol = min(geo.size.height * 0.32, geo.size.width * 0.78, 320)
            ScrollView {
                VStack(spacing: 0) {
                    Spacer(minLength: 0).layoutPriority(-6)
                    DangerSymbol().frame(width: symbol, height: symbol)
                    Text("Extreme Danger").textStyle(Typo.displaySmall).multilineTextAlignment(.center).padding(.top, 12)
                        .accessibilityAddTraits(.isHeader)
                    Text(message)
                        .textStyle(Typo.bodyLarge).foregroundStyle(palette.onSurfaceVariant).multilineTextAlignment(.center)
                        .frame(maxWidth: 340).padding(.top, 8)
                    Spacer(minLength: 24)
                    PanelMainButton(label: "Continue", action: onContinue)
                    Spacer().frame(height: 10)
                    PanelSecondaryButton(label: "Cancel", action: onCancel)
                }
                .frame(maxWidth: 520)
                .padding(.horizontal, 20).padding(.vertical, 16)
                .frame(minHeight: geo.size.height)
                .frame(maxWidth: .infinity)
            }
        }
        .background(palette.background.ignoresSafeArea())
        .foregroundStyle(palette.onSurface)
    }
}

private struct DangerSymbol: View {
    var body: some View {
        TimelineView(.animation) { timeline in
            let wave = timeline.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 3.6) / 3.6
            GeometryReader { geo in
                let radius = min(geo.size.width, geo.size.height) / 2
                ZStack {
                    Canvas { context, size in
                        let centre = CGPoint(x: size.width / 2, y: size.height / 2)
                        for ring in 0..<3 {
                            let pulse = (1 - cos(2 * .pi * (wave - Double(ring) * 0.12))) / 2
                            let alpha = (0.44 - Double(ring) * 0.13) * (1 - 0.18 * pulse)
                            let r = radius * (0.64 + CGFloat(ring) * 0.155 + 0.035 * pulse)
                            context.stroke(Path(ellipseIn: CGRect(x: centre.x - r, y: centre.y - r, width: 2 * r, height: 2 * r)),
                                           with: .color(AdvancedRed.opacity(alpha)), lineWidth: 1.5)
                        }
                    }
                    Image(systemName: "exclamationmark.triangle.fill")
                        .resizable().scaledToFit()
                        .foregroundStyle(AdvancedRed)
                        .frame(width: geo.size.width * 0.5)
                        .offset(y: -geo.size.height * 0.03)
                }
            }
        }
        .accessibilityHidden(true)
    }
}

// MARK: - Signal rings

/// Three still rings round a Bluetooth symbol; while `pulsing`, ripples run outwards instead.
struct SignalRings: View {
    let icon: AppIcon
    let color: Color
    let pulsing: Bool

    var body: some View {
        ZStack {
            Canvas { context, size in
                guard !pulsing else { return }
                let centre = CGPoint(x: size.width / 2, y: size.height / 2)
                for ring in 0..<3 {
                    let r = min(size.width, size.height) / 2 * (0.64 + CGFloat(ring) * 0.155)
                    context.stroke(Path(ellipseIn: CGRect(x: centre.x - r, y: centre.y - r, width: 2 * r, height: 2 * r)),
                                   with: .color(color.opacity(0.44 - Double(ring) * 0.13)), lineWidth: 1.5)
                }
            }
            if pulsing { Ripples(tint: color).transition(.opacity) }
            GeometryReader { geo in
                Icon(icon, size: min(geo.size.width, geo.size.height) * 0.42)
                    .foregroundStyle(color)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .animation(.easeInOut(duration: 0.4), value: color)
        .animation(.easeInOut(duration: 0.5), value: pulsing)
    }
}

private struct Ripples: View {
    let tint: Color

    var body: some View {
        TimelineView(.animation) { timeline in
            let wave = timeline.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: 3.6) / 3.6
            Canvas { context, size in
                let centre = CGPoint(x: size.width / 2, y: size.height / 2)
                for ring in 0..<3 {
                    let phase = (wave + Double(ring) / 3).truncatingRemainder(dividingBy: 1)
                    let fade = phase < 0.18 ? phase / 0.18 : (1 - phase) / 0.82
                    let r = min(size.width, size.height) / 2 * (0.55 + 0.43 * phase)
                    context.stroke(Path(ellipseIn: CGRect(x: centre.x - r, y: centre.y - r, width: 2 * r, height: 2 * r)),
                                   with: .color(tint.opacity(0.6 * fade)), lineWidth: 1.5)
                }
            }
        }
    }
}

// MARK: - Action panel

/// A rounded card at the foot of the screen with a header, an optional message, content, and buttons below.
struct ActionPanel<Content: View, Actions: View>: View {
    let title: String
    var icon: AppIcon? = nil
    var iconTint: Color? = nil
    var iconContainer: Color? = nil
    var iconRings = false
    var message: String? = nil
    var close: (() -> Void)? = nil
    var symbol: AnyView? = nil
    @ViewBuilder var content: () -> Content
    @ViewBuilder var actions: () -> Actions
    @Environment(\.palette) private var palette

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                header
                if let message {
                    Text(message).textStyle(Typo.bodyLarge).padding(.top, 14).fixedSize(horizontal: false, vertical: true)
                }
                content()
                Spacer().frame(height: 20)
                VStack(spacing: 10) { actions() }
            }
            .padding(EdgeInsets(top: 20, leading: 20, bottom: 16, trailing: 20))
        }
        .scrollBounceBehavior(.basedOnSize)
        .fixedSize(horizontal: false, vertical: true)
        .foregroundStyle(palette.onSurface)
        .background(RoundedRectangle(cornerRadius: Radius.extraLarge, style: .continuous).fill(palette.surface)
            .shadow(color: .black.opacity(0.2), radius: 8, y: 2))
        .frame(maxWidth: 560)
        .padding(.horizontal, 10).padding(.top, 10)
        .animation(.easeInOut(duration: 0.25), value: title)
    }

    @ViewBuilder private var header: some View {
        if let symbol {
            ZStack(alignment: .topTrailing) {
                VStack(spacing: 4) {
                    symbol
                    Text(title).textStyle(Typo.headlineSmall).multilineTextAlignment(.center).accessibilityAddTraits(.isHeader)
                }
                .frame(maxWidth: .infinity)
                if let close { IconButton(.close, "Close", action: close).offset(x: 8, y: -8) }
            }
        } else {
            HStack(spacing: 0) {
                if let icon {
                    if iconRings {
                        SignalRings(icon: icon, color: iconTint ?? palette.primary, pulsing: false).frame(width: 60, height: 60)
                        Spacer().frame(width: 12)
                    } else {
                        Icon(icon, size: 30).foregroundStyle(iconTint ?? palette.primary)
                            .frame(width: 52, height: 52)
                            .background(Circle().fill(iconContainer ?? palette.primaryContainer))
                        Spacer().frame(width: 14)
                    }
                }
                Text(title).textStyle(Typo.headlineSmall).frame(maxWidth: .infinity, alignment: .leading)
                    .accessibilityAddTraits(.isHeader)
                if let close { IconButton(.close, "Close", action: close).offset(x: 8) }
            }
        }
    }
}

extension ActionPanel where Content == EmptyView {
    init(title: String, icon: AppIcon? = nil, iconTint: Color? = nil, iconContainer: Color? = nil, message: String? = nil,
         @ViewBuilder actions: @escaping () -> Actions) {
        self.init(title: title, icon: icon, iconTint: iconTint, iconContainer: iconContainer, message: message,
                  content: { EmptyView() }, actions: actions)
    }
}

struct PanelMainButton: View {
    let label: String
    let action: () -> Void
    var icon: AppIcon? = nil
    var bluetooth = false
    @Environment(\.palette) private var palette

    var body: some View {
        let fill = bluetooth ? palette.bluetooth : palette.primary
        let content = bluetooth ? (fill.luminance > 0.5 ? Ink : .white) : palette.onPrimary
        ColouredButton(action: action, fill: fill, content: content, minHeight: PanelMainHeight, fillWidth: true) {
            if let icon { Icon(icon, size: 26); Spacer().frame(width: 10) }
            Text(label).textStyle(Typo.titleLarge)
        }
        .buttonStyleFillWidth()
    }
}

struct PanelSecondaryButton: View {
    let label: String
    let action: () -> Void
    var icon: AppIcon? = nil
    var minHeight: CGFloat = PanelSecondaryHeight

    var body: some View {
        GreyButton(action: action, minHeight: minHeight, fillWidth: true) {
            if let icon { Icon(icon, size: 24); Spacer().frame(width: 10) }
            Text(label).textStyle(Typo.titleMedium)
        }
        .buttonStyleFillWidth()
    }
}

private extension View {
    /// The coloured buttons size to their label; panel buttons span the panel.
    func buttonStyleFillWidth() -> some View { frame(maxWidth: .infinity).fixedSize(horizontal: false, vertical: true) }
}

struct MachineRow<Trailing: View>: View {
    let name: String
    var detail: String? = nil
    var onClick: (() -> Void)? = nil
    @ViewBuilder let trailing: () -> Trailing
    @Environment(\.palette) private var palette

    var body: some View {
        let row = HStack(spacing: 0) {
            Image("y1_machine").resizable().scaledToFit().frame(width: 50, height: 50)
                .frame(width: 56, height: 56)
                .background(RoundedRectangle(cornerRadius: Radius.small).fill(palette.surfaceContainerLow))
                .accessibilityHidden(true)
            Spacer().frame(width: 14)
            VStack(alignment: .leading, spacing: 0) {
                Text(name).textStyle(Typo.titleLarge)
                if let detail { Caption(detail) }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Spacer().frame(width: 8)
            trailing()
        }
        .padding(EdgeInsets(top: 10, leading: 10, bottom: 10, trailing: 14))
        .frame(minHeight: 76)
        .background(RoundedRectangle(cornerRadius: Radius.medium).fill(palette.surface))
        .overlay(RoundedRectangle(cornerRadius: Radius.medium).strokeBorder(palette.outlineVariant, lineWidth: 1))
        .contentShape(RoundedRectangle(cornerRadius: Radius.medium))
        if let onClick {
            Button(action: onClick) { row }.buttonStyle(.plain)
        } else {
            row
        }
    }
}

// MARK: - Panels

struct NoBallPanel: View {
    let dismiss: () -> Void

    var body: some View {
        ActionPanel(title: "Out of balls", icon: .noBall, message: "Refill, then press Play to resume.") {
            PanelMainButton(label: "OK", action: dismiss)
        }
    }
}

/// Nothing here starts the Y1. It waits for Play.
struct BallLimitPanel: View {
    let limit: Int
    let preview: Bool
    let dismiss: () -> Void
    var next: (() -> Void)? = nil
    var finish: (() -> Void)? = nil
    @Environment(\.palette) private var palette

    var body: some View {
        ActionPanel(title: "\(limit) Balls played", icon: .check, iconTint: .white, iconContainer: palette.success,
                    message: "Ball limit of \(limit) reached. \(preview ? "Preview" : "Y1") paused.") {
            if let next {
                PanelMainButton(label: "Next drill", action: next, icon: .skipNext)
                PanelSecondaryButton(label: "OK", action: dismiss)
            } else if let finish {
                PanelMainButton(label: "Finish training", action: finish, icon: .flag)
                PanelSecondaryButton(label: "OK", action: dismiss)
            } else {
                PanelMainButton(label: "OK", action: dismiss)
            }
        }
    }
}

struct CalibrationPrompt: View {
    let machine: String
    let dismiss: () -> Void
    var estimated = false
    let calibrate: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let message = estimated
            ? "Pickleball trajectories are estimated until calibrated. Match previews to \(machine)’s real bounces."
            : "Match shot trajectory previews to \(machine)’s real bounces."
        ActionPanel(title: "Calibrate trajectories?", icon: .myLocation, iconTint: palette.onPrimaryContainer,
                    iconContainer: palette.primaryContainer, message: message) {
            PanelMainButton(label: "Calibrate now", action: calibrate, icon: .myLocation)
            PanelSecondaryButton(label: "Not now", action: dismiss)
        }
    }
}

/// The connected machine is for another sport. Offers its sports, or staying in `sport`.
struct MachineMismatchDialog: View {
    let machine: String
    let model: MachineModel
    let sport: Sport
    let dismiss: () -> Void
    let switchSport: (Sport) -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let kind = model == .Y1PB ? "pickleball" : "tennis & padel"
        let symbol = Icon(.warning, size: 40).foregroundStyle(palette.onErrorContainer).offset(y: -2)
            .frame(width: 68, height: 68)
            .background(Circle().fill(palette.errorContainer))
            .padding(.bottom, 8)
        ActionPanel(title: "This is a \(model.label)", symbol: AnyView(symbol)) {
            VStack(spacing: 6) {
                Text("\(machine) is a \(kind) machine.").textStyle(Typo.bodyLarge)
                Text("The current mode is incompatible, drills will not load correctly.").textStyle(Typo.bodyLarge)
                Text("Please switch modes.").textStyle(Typo.bodyLarge)
            }
            .multilineTextAlignment(.center)
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity)
            .padding(.top, 14)
        } actions: {
            ForEach(Array(model.sports.enumerated()), id: \.element) { index, choice in
                PoppingSportChoice(sport: choice, index: index) { switchSport(choice) }
            }
            PanelSecondaryButton(label: "Stay in \(sport.label)", action: dismiss)
        }
    }
}

/// A sport choice that pops slightly larger and settles back, one after another, to draw the eye.
private struct PoppingSportChoice: View {
    let sport: Sport
    let index: Int
    let choose: () -> Void
    @State private var scale: CGFloat = 0.92

    var body: some View {
        SportChoice(sport: sport, current: false, choose: choose)
            .scaleEffect(scale)
            .task {
                try? await Task.sleep(for: .milliseconds(140 + index * 80))
                withAnimation(.timingCurve(0.4, 0, 0.2, 1, duration: 0.2)) { scale = 1.035 }
                try? await Task.sleep(for: .milliseconds(200))
                // Android's spring: damping ratio 0.6, stiffness 420.
                withAnimation(.spring(response: 2 * .pi / sqrt(420), dampingFraction: 0.6)) { scale = 1 }
            }
    }
}

/// Finds and connects a Y1. `startLabel` is set when the panel opened from a Start button, which the panel then
/// continues with `start` or, in debug builds only, `offline`.
struct ConnectionPanel: View {
    let link: LinkState
    let startLabel: String?
    let needsSettings: Bool
    let dismiss: () -> Void
    let close: () -> Void
    let search: () -> Void
    let connect: (NearbyY1) -> Void
    let start: () -> Void
    let offline: (() -> Void)?
    let disconnect: () -> Void
    @State private var offerDisconnect: Bool?
    @Environment(\.palette) private var palette

    private var radioMessage: String? {
        switch link.radio {
        case .Missing: "Bluetooth is unavailable on this device."
        case .Off: "Bluetooth is off."
        case .Permission: needsSettings ? "Allow Bluetooth in Settings." : "Bluetooth access needed."
        case .On: nil
        }
    }

    var body: some View {
        let connected = link.connected != nil
        let busy = !connected && (link.pending != nil || link.scanning)
        let linking = link.radio == .On && (connected || busy || !link.nearby.isEmpty)
        let off = link.radio == .Off || link.radio == .Missing
        let title = connected ? "Y1 connected" : link.pending != nil ? "Connecting" : link.scanning ? "Searching" : "Connect to your Y1"
        let message: String? = linking ? nil : radioMessage
        let symbol: AnyView? = linking ? AnyView(linkSymbol(connected: connected, busy: busy)) : nil
        ActionPanel(title: title, icon: linking ? nil : off ? .bluetoothDisabled : .bluetooth,
                    iconTint: off ? palette.onSurfaceVariant : palette.bluetooth, iconRings: true, message: message,
                    close: close, symbol: symbol) {
            if linking { MachineRows(link: link, connect: connect) }
        } actions: {
            if connected, let startLabel {
                PanelMainButton(label: startLabel, action: start, icon: .play)
            } else if connected {
                PanelMainButton(label: "Done", action: dismiss, icon: .check)
            } else if !(busy || linking || link.radio == .Missing) {
                PanelMainButton(label: link.radio == .Off ? "Turn on Bluetooth"
                                : link.radio == .Permission ? (needsSettings ? "Open settings" : "Allow access") : "Search",
                                action: search, icon: .bluetooth, bluetooth: true)
            }
            if startLabel != nil, let offline, !connected && !linking {
                PanelSecondaryButton(label: "Preview offline", action: offline, icon: .play, minHeight: PanelMainHeight)
            }
            // Disconnect shows only for a machine that was connected when the panel opened.
            if connected && offerDisconnect == true {
                PanelSecondaryButton(label: "Disconnect", action: disconnect, icon: .bluetoothDisabled)
            }
        }
        .onAppear { if offerDisconnect == nil { offerDisconnect = connected } }
        .onChange(of: connected) { _, now in if !now { offerDisconnect = false } }
    }

    @ViewBuilder private func linkSymbol(connected: Bool, busy: Bool) -> some View {
        let searchAgain = !connected && !busy
        let rings = SignalRings(icon: connected ? .bluetoothConnected : busy ? .bluetoothSearching : .bluetooth,
                                color: connected ? palette.success : palette.bluetooth, pulsing: busy)
            .frame(width: 128, height: 128)
        if searchAgain {
            Button(action: search) { rings.contentShape(Circle()) }
                .buttonStyle(.plain)
                .accessibilityLabel("Search again")
        } else {
            rings.accessibilityHidden(true)
        }
    }
}

private struct MachineRows: View {
    let link: LinkState
    let connect: (NearbyY1) -> Void
    /// Machines found before the rows first show come in with the panel. Later ones pop in.
    @State private var opening: Set<String>?
    @Environment(\.palette) private var palette

    var body: some View {
        // One row per machine, keyed by name, so a machine keeps its row from found to connected.
        let names = link.connected.map { [$0] } ?? link.pending.map { [$0] } ?? link.nearby.map(\.name)
        if !names.isEmpty {
            VStack(spacing: 8) {
                ForEach(names, id: \.self) { name in
                    let found = link.connected == nil && link.pending == nil
                    MachineRow(name: name, detail: link.connected != nil ? link.firmware : nil,
                               onClick: found ? { if let machine = link.nearby.first(where: { $0.name == name }) { connect(machine) } } : nil) {
                        if link.connected != nil {
                            Icon(.check, size: 19).foregroundStyle(.white)
                                .frame(width: 28, height: 28).background(Circle().fill(palette.success))
                        } else if link.pending != nil {
                            ProgressView().tint(palette.bluetooth)
                        } else {
                            HStack(spacing: 0) {
                                Text("Connect").textStyle(Typo.labelLarge)
                                Icon(.chevronRight)
                            }
                            .foregroundStyle(palette.bluetooth)
                        }
                    }
                    .transition(opening?.contains(name) == true ? .identity : .scale(scale: 0.9).combined(with: .opacity))
                }
            }
            .padding(.top, 16)
            .animation(.spring(response: 0.3, dampingFraction: 0.7), value: names)
            .onAppear { if opening == nil { opening = Set(names) } }
        }
    }
}
