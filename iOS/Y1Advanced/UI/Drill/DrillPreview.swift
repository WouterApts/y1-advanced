import SwiftUI

/// The round eye button that opens a drill's 3D preview in a sheet, with Back and Start below it.
struct DrillPreviewButton: View {
    let drill: Drill
    var title: String? = nil
    let start: (Int) -> Void
    var preset: Preset? = nil
    @State private var open = false
    @Environment(\.palette) private var palette

    var body: some View {
        let name = title ?? drill.name.ifBlank("Untitled drill")
        Button { open = true } label: {
            Icon(.visibility).frame(width: 40, height: 40)
        }
        .buttonStyle(RaisedButtonStyle(fill: palette.surfaceContainerHighest, content: palette.onSurface, grey: true,
                                       padding: EdgeInsets(), minHeight: 40, circle: true))
        .frame(width: 48, height: 48)
        .disabled(!drill.runnable)
        .accessibilityLabel("Preview \(name)")
        .sheet(isPresented: $open) {
            DrillPreviewSheet(drill: drill, title: name, preset: preset, close: { open = false }) { seed in
                open = false
                start(seed)
            }
        }
    }
}

private struct DrillPreviewSheet: View {
    let drill: Drill
    let title: String
    let preset: Preset?
    let close: () -> Void
    let start: (Int) -> Void
    @State private var endless: EndlessPreview?
    @State private var shots: [PreviewShot] = []
    @State private var loaded = false
    @Environment(\.palette) private var palette

    var body: some View {
        let dynamic = drill.graph != nil
        let targets = dynamic ? cardTargets(drill) : shots.compactMap { $0.visit?.ball == 1 ? $0.visit?.target : nil }
        VStack(spacing: 0) {
            Text(title).textStyle(Typo.headlineSmall).lineLimit(2).accessibilityAddTraits(.isHeader)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 20).padding(.top, 24).padding(.bottom, 12)
            if !loaded {
                Spacer()
            } else if shots.isEmpty {
                Text("No shots to preview").padding(.horizontal, 20).frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            } else {
                PresetFlightCourt(shots: shots, bag: drill.placement, customBag: drill.customBag, next: endless?.next, noteDrill: drill,
                                  fillsHeight: true) { active in
                    if let visit = active.visit { PreviewTargets(targets: targets, active: visit, dynamic: dynamic) }
                }
            }
            HStack(spacing: 10) {
                SecondaryButton(label: "Back", action: close, icon: .arrowBack)
                PrimaryButton(label: "Start", action: { start(Int.random(in: .min ... .max)) }, enabled: !shots.isEmpty, icon: .play)
            }
            .padding(.horizontal, 16).padding(.vertical, 12)
        }
        .frame(height: max(336, screenHeight() * 0.5))
        .presentationDetents([.height(max(336, screenHeight() * 0.5))])
        .presentationDragIndicator(.visible)
        .presentationBackground(palette.surface)
        .onAppear {
            guard !loaded else { return }
            endless = endlessPreview(drill)
            var random = KotlinRandom(seed: Int64.random(in: .min ... .max))
            shots = endless?.shots ?? cardPreviewShots(drill, preset, &random)
            loaded = true
        }
    }
}

/// The session card's sheet: the drill's note, if any, above a 3D court with the bag and the shots, and the exact bag
/// placement below.
struct SessionDrillSheet: View {
    let selection: Selection
    let close: () -> Void
    @State private var endless: EndlessPreview?
    @State private var shots: [PreviewShot] = []
    @State private var loaded = false
    @Environment(\.palette) private var palette

    var body: some View {
        let note = selection.drill.flatMap { $0.note.trimmed.isEmpty ? nil : $0.note }
        ScrollView {
            VStack(spacing: 0) {
                SheetHeader(title: selection.name, lines: 2, close: close).padding(.top, 16).padding(.bottom, 10)
                if let note {
                    HStack(alignment: .top, spacing: 12) {
                        Capsule().fill(palette.primary.opacity(0.55)).frame(width: 3)
                        ScrollView {
                            Text(note).textStyle(Typo.bodyMedium).foregroundStyle(palette.onSurfaceVariant)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(.vertical, 2)
                        }
                        .scrollBounceBehavior(.basedOnSize)
                        .frame(maxHeight: 112)
                        .fixedSize(horizontal: false, vertical: true)
                    }
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 20).padding(.bottom, 14)
                }
                Group {
                    if loaded && !shots.isEmpty {
                        PresetFlightCourt(shots: shots, bag: selection.placement, customBag: selection.customBag,
                                          next: endless?.next, cornerRadius: Radius.medium)
                    } else {
                        CustomBagPreviewCourt(bag: selection.placement, customBag: selection.customBag)
                            .clipShape(RoundedRectangle(cornerRadius: Radius.medium))
                    }
                }
                .padding(.horizontal, 16)
                BagSetupStats(bag: selection.placement, customBag: selection.customBag)
            }
            .padding(.bottom, 8)
        }
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .presentationBackground(palette.surface)
        .onAppear {
            guard !loaded else { return }
            if let source = selection.drill ?? selection.preset?.cardDrill() {
                endless = endlessPreview(source)
                var random = KotlinRandom(seed: Int64.random(in: .min ... .max))
                shots = endless?.shots ?? cardPreviewShots(source, selection.preset, &random)
            }
            loaded = true
        }
    }
}

private struct PreviewTargets: View {
    let targets: [TargetPreview]
    let active: PreviewVisit
    let dynamic: Bool
    @Environment(\.palette) private var palette

    var body: some View {
        let activeIndex = dynamic ? targets.firstIndex { $0.target == active.target.target } ?? -1 : active.stepIndex
        ScrollViewReader { proxy in
            Group {
                if dynamic {
                    HStack(spacing: 6) {
                        Icon(.shuffle).foregroundStyle(palette.secondary).accessibilityLabel("Dynamic, in random order")
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 3) { ForEach(targets.indices, id: \.self) { pill($0, activeIndex).id($0) } }
                        }
                        .fixedSize(horizontal: false, vertical: true)
                    }
                    .padding(EdgeInsets(top: 3, leading: 7, bottom: 3, trailing: 4))
                    .frame(maxWidth: .infinity, alignment: .leading)
                } else {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 3) {
                            ForEach(targets.indices, id: \.self) { i in
                                HStack(spacing: 3) {
                                    if i > 0 { TrailArrow() }
                                    pill(i, activeIndex)
                                }
                                .id(i)
                            }
                        }
                    }
                }
            }
            .padding(.horizontal, 20).padding(.bottom, 12)
            .onChange(of: activeIndex) { _, i in
                if targets.indices.contains(i) { withAnimation { proxy.scrollTo(i) } }
            }
        }
    }

    private func pill(_ index: Int, _ activeIndex: Int) -> some View {
        let target = targets[index]
        let playing = index == activeIndex
        let ball = playing && (!dynamic || active.target.count == target.count) ? active.ball : 0
        return TargetPreviewChip(item: target, ball: ball)
            .padding(2)
            .overlay { if playing { Capsule().strokeBorder(palette.primary, lineWidth: 2) } }
            .accessibilityLabel(dynamic ? "Target \(target.target)" : "Step \(index + 1) of \(targets.count), target \(target.target)")
            .accessibilityValue(playing ? (ball > 0 && target.count > 1 ? "Playing, ball \(ball) of \(target.count)" : "Playing")
                                : target.count > 1 ? "\(target.count) balls" : "")
    }
}
