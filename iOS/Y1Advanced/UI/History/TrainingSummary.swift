import SwiftUI

private let TrainingPictureHeight: CGFloat = 250
private let DrillPictureHeight: CGFloat = 200
private let SummaryPreviewHeight: CGFloat = 230
private let StatusSize: CGFloat = 60
private let DrillStatusSize: CGFloat = 52

/// The summary after a training or a drill, also opened from the history.
struct TrainingSummaryScreen: View {
    let record: SessionRecord
    let sport: Sport
    let fresh: Bool
    let done: () -> Void
    let delete: () -> Void
    var trainings: [SessionRecord] = []
    var addTo: (SessionRecord) -> Void = { _ in }
    var inlinePreview = true
    let replay: (DrillSnapshot) -> Void
    let save: (Drill) -> Void
    var history: (() -> Void)? = nil

    @Environment(\.palette) private var palette
    @State private var timing = false
    @State private var deleting = false
    @State private var scrolled = false
    @State private var tagsExpanded = false

    var body: some View {
        let isDrill = !record.training
        let pictureHeight = isDrill ? DrillPictureHeight : TrainingPictureHeight
        VStack(spacing: 0) {
            GeometryReader { outer in
                let statusHeight = outer.safeAreaInsets.top
                let viewportHeight = outer.size.height + statusHeight
                ZStack(alignment: .top) {
                    ScrollView {
                        VStack(spacing: 0) {
                            let header = VStack(spacing: 0) {
                                SummaryPicture(record: record, sport: sport)
                                    .frame(height: pictureHeight + statusHeight)
                                HStack(alignment: .top, spacing: 8) {
                                    SummaryStat(value: Text(record.balls.formatted()), label: "Balls")
                                    SummaryStat(value: timeValue(record.ms, NumberStyle.largeLong), label: "Play time")
                                    Button { timing = true } label: {
                                        SummaryStat(value: timeValue(record.totalMs, NumberStyle.largeLong), label: "Session time", info: true)
                                    }.buttonStyle(.plain)
                                }
                                .padding(.horizontal, 24).padding(.top, isDrill ? 18 : 22)
                                Text(dayText(record.startedAt))
                                    .textStyle(Typo.bodyMedium).foregroundStyle(palette.onSurfaceVariant)
                                    .multilineTextAlignment(.center)
                                    .frame(maxWidth: .infinity)
                                    .padding(.horizontal, 24).padding(.top, 10)
                            }
                            if !record.training {
                                SoloDrillContent(versions: record.versions, inlinePreview: inlinePreview,
                                                 viewportHeight: viewportHeight, hasTags: !record.tags.isEmpty,
                                                 hasBottomBanner: fresh,
                                                 replay: replay, save: save) {
                                    header
                                } tags: {
                                    if !record.tags.isEmpty {
                                        TagLine(tags: record.tags, expanded: tagsExpanded, lines: 2, large: true,
                                                alignment: .center, onExpand: {
                                                    withAnimation(.easeOut(duration: 0.2)) { tagsExpanded = true }
                                                })
                                            .padding(.horizontal, 24)
                                    } else {
                                        Color.clear.frame(height: 0)
                                    }
                                }
                            } else {
                                header
                                if !record.tags.isEmpty {
                                    TagLine(tags: record.tags, expanded: tagsExpanded, lines: 2, large: true,
                                            alignment: .center, onExpand: {
                                                withAnimation(.easeOut(duration: 0.2)) { tagsExpanded = true }
                                            })
                                        .padding(.horizontal, 24).padding(.top, 20)
                                }
                            }
                            if !record.drills.isEmpty {
                                DrillsPlayed(record: record, inlinePreview: inlinePreview, replay: replay, save: save)
                            }
                            Spacer().frame(height: 24)
                        }
                        .padding(.top, -statusHeight)
                    }
                    .marksScrolled($scrolled)
                    .ignoresSafeArea(edges: .top)
                    // Content scrolled up meets the page colour behind the status bar, not the bar's icons.
                    if scrolled {
                        palette.background.frame(height: statusHeight).ignoresSafeArea(edges: .top)
                            .frame(maxHeight: .infinity, alignment: .top)
                            .offset(y: -statusHeight)
                    }
                    if !fresh {
                        HStack {
                            OverPicture(icon: .arrowBack, label: "Back", action: done)
                            Spacer()
                            OverPicture(icon: .trash, label: "Delete from history") { deleting = true }
                        }
                        .padding(.horizontal, 8).padding(.top, 8)
                    }
                }
            }
            if fresh, let history {
                HStack(spacing: 10) {
                    SecondaryButton(label: "History", action: history, minHeight: 64, icon: .history, fillWidth: false)
                    PrimaryButton(label: "Done", action: done, large: true, icon: .check)
                }
                .padding(EdgeInsets(top: 18, leading: 18, bottom: 10, trailing: 18))
            } else if fresh {
                BottomAction { PrimaryButton(label: "Done", action: done, large: true, icon: .check) }
                Spacer().frame(height: 8)
            }
        }
        .materialDialog(isPresented: $timing) {
            AlertDialog(title: "Play time and session time", text: {
                Text("Play time is when the machine is actively feeding balls.\n\nSession time includes breaks to pick up balls or switch drills.")
            }) {
                TextButton("Got it") { timing = false }
            }
        }
        .materialDialog(isPresented: $deleting) {
            AlertDialog(title: "Delete from history?", text: { Text(record.name) }) {
                DialogDismissButton("Keep it") { deleting = false }
                TextButton("Delete") { deleting = false; delete() }
            }
        }
    }
}

/// The cover under a wash that fades into the page, with the result and the name at its foot.
private struct SummaryPicture: View {
    let record: SessionRecord
    let sport: Sport
    @Environment(\.palette) private var palette

    var body: some View {
        let drill = !record.training
        let iconSize = drill ? DrillStatusSize : StatusSize
        ZStack(alignment: .bottom) {
            RecordCover(cover: record.cover, sport: sport)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .clipped()
            LinearGradient(easedStops: drill
                           ? [.init(color: palette.background.opacity(0.45), location: 0),
                              .init(color: palette.background.opacity(0.18), location: 0.28),
                              .init(color: palette.background.opacity(0.36), location: 0.52),
                              .init(color: palette.background.opacity(0.88), location: 0.76),
                              .init(color: palette.background, location: 1)]
                           : [.init(color: palette.background.opacity(0.5), location: 0),
                              .init(color: palette.background.opacity(0.2), location: 0.34),
                              .init(color: palette.background.opacity(0.3), location: 0.6),
                              .init(color: palette.background.opacity(0.86), location: 0.84),
                              .init(color: palette.background, location: 1)],
                           startPoint: .top, endPoint: .bottom)
            VStack(spacing: 0) {
                FrostedDisc(size: iconSize) {
                    if record.complete || drill {
                        Icon(.check, size: drill ? 28 : 32).foregroundStyle(palette.onSurface)
                    } else {
                        Icon(.flag, size: 30).foregroundStyle(palette.onSurface)
                    }
                }
                Spacer().frame(height: drill ? 8 : 12)
                Text(record.status).textStyle(Typo.titleSmall).foregroundStyle(palette.onSurfaceVariant)
                    .multilineTextAlignment(.center)
                Text(record.name).textStyle(Typo.headlineSmall).foregroundStyle(palette.onSurface)
                    .multilineTextAlignment(.center).lineLimit(2)
                    .accessibilityAddTraits(.isHeader)
            }
            .padding(.horizontal, 24)
        }
    }
}

private struct DrillsPlayed: View {
    let record: SessionRecord
    let inlinePreview: Bool
    let replay: (DrillSnapshot) -> Void
    let save: (Drill) -> Void
    @State private var open: Int?
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Text("Drills Played").accessibilityAddTraits(.isHeader)
                    .frame(maxWidth: .infinity, alignment: .leading)
                if record.training && record.drillCount > 0 {
                    Text("\(record.drillsPlayed) of \(record.drillCount)")
                }
            }
            .textStyle(Typo.titleSmall).foregroundStyle(palette.onSurfaceVariant)
            .padding(EdgeInsets(top: 24, leading: 16, bottom: 6, trailing: 16))
            VStack(spacing: 0) {
                Divider().overlay(palette.outlineVariant)
                ForEach(Array(record.drills.enumerated()), id: \.offset) { i, drill in
                    if i > 0 { Divider().overlay(palette.outlineVariant).padding(.leading, 50) }
                    Button { open = open == i ? nil : i } label: {
                        HStack(spacing: 12) {
                            Text("\(i + 1)").textStyle(NumberStyle.small).foregroundStyle(palette.onSurfaceVariant)
                                .frame(width: 22)
                            VStack(alignment: .leading, spacing: 4) {
                                Text(drill.name).textStyle(Typo.titleSmall).foregroundStyle(palette.onSurface).lineLimit(2)
                                if drill.added { AddedDrillTag() }
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            VStack(alignment: .trailing, spacing: 2) {
                                BallCount(balls: drill.balls)
                                PlayTime(ms: drill.ms)
                            }
                            if !drill.versions.isEmpty {
                                Icon(.chevronRight, size: 20).rotationEffect(.degrees(open == i ? 90 : 0))
                                    .foregroundStyle(palette.onSurfaceVariant)
                            }
                        }
                        .padding(.horizontal, 16).padding(.vertical, 9)
                        .frame(minHeight: 64)
                        .accessibilityElement(children: .combine)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain).disabled(drill.versions.isEmpty)
                    if open == i {
                        SnapshotDetails(versions: drill.versions, inlinePreview: inlinePreview, replay: replay, save: save)
                    }
                }
                Divider().overlay(palette.outlineVariant)
            }
            .background(palette.surface)
        }
    }
}

private struct VersionBadge: View {
    let number: Int
    let selected: Bool
    @Environment(\.palette) private var palette

    var body: some View {
        Text("\(number)")
            .textStyle(NumberStyle.tagCount)
            .foregroundStyle(selected ? palette.onSecondary : palette.onSurface)
            .frame(width: 22, height: 22)
            .background(Circle().fill(selected ? palette.secondary : palette.surfaceContainerHighest))
            .accessibilityLabel("Version \(number)")
    }
}

/// Positions the solo-drill preview dynamically so the preview (and footer when there is no bottom banner) balances the screen.
private struct DynamicDrillAboveFold: Layout {
    let viewportHeight: CGFloat
    let active: Bool
    let hasTags: Bool
    let bottomReserve: CGFloat

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let width = proposal.width ?? 0
        let sizes = measure(width: width, subviews: subviews)
        return CGSize(width: width, height: sizes.total)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let sizes = measure(width: bounds.width, subviews: subviews)
        let childProposal = ProposedViewSize(width: bounds.width, height: nil)
        var y = bounds.minY
        subviews[0].place(at: CGPoint(x: bounds.minX, y: y), anchor: .topLeading, proposal: childProposal)
        y += sizes.top + sizes.aboveTags
        subviews[1].place(at: CGPoint(x: bounds.minX, y: y), anchor: .topLeading, proposal: childProposal)
        y += sizes.tag + sizes.belowTags
        subviews[2].place(at: CGPoint(x: bounds.minX, y: y), anchor: .topLeading, proposal: childProposal)
    }

    private func measure(width: CGFloat, subviews: Subviews) -> (top: CGFloat, tag: CGFloat, aboveTags: CGFloat, belowTags: CGFloat, total: CGFloat) {
        let childProposal = ProposedViewSize(width: width, height: nil)
        let top = subviews[0].sizeThatFits(childProposal).height
        let tag = subviews[1].sizeThatFits(childProposal).height
        let bot = subviews[2].sizeThatFits(childProposal).height
        let minAbove: CGFloat = hasTags ? 16 : 0
        let maxAbove: CGFloat = hasTags ? 20 : 0
        let minBelow: CGFloat = 32
        let maxBelow: CGFloat = 180
        let slack = active ? max(0, viewportHeight - top - minAbove - tag - minBelow - bot - bottomReserve) : 0
        let extraAbove = hasTags ? min(maxAbove - minAbove, (slack * 0.06).rounded()) : 0
        let extraBelow = min(maxBelow - minBelow, slack - extraAbove)
        let aboveTags = minAbove + extraAbove
        let belowTags = minBelow + extraBelow
        return (top, tag, aboveTags, belowTags, top + aboveTags + tag + belowTags + bot)
    }
}

private struct SoloDrillContent<Header: View, Tags: View>: View {
    let versions: [PlayedVersion]
    let inlinePreview: Bool
    let viewportHeight: CGFloat
    let hasTags: Bool
    let hasBottomBanner: Bool
    let replay: (DrillSnapshot) -> Void
    let save: (Drill) -> Void
    @ViewBuilder let header: () -> Header
    @ViewBuilder let tags: () -> Tags
    @State private var selected = 0
    @State private var showCourt = false
    @State private var expanded = false
    @Environment(\.palette) private var palette

    var body: some View {
        let snapshot = versions.indices.contains(selected) ? DrillSnapshot.unpack(versions[selected].snapshot) : nil
        let drill = snapshot?.drill
        let courtVisible = (inlinePreview || showCourt) && (drill?.runnable ?? false)
        let hasShotSettings = !(drill?.graph?.playableTargets ?? drill?.steps ?? []).isEmpty
        let bottomReserve: CGFloat = hasBottomBanner ? 16 : (hasShotSettings ? 160 : 98)
        VStack(spacing: 0) {
            DynamicDrillAboveFold(viewportHeight: viewportHeight, active: courtVisible, hasTags: hasTags,
                                  bottomReserve: bottomReserve) {
                header()
                tags()
                VStack(spacing: 12) {
                    if versions.count > 1 {
                        Text("Settings during play").textStyle(Typo.titleSmall)
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 8) {
                                ForEach(Array(versions.enumerated()), id: \.offset) { index, version in
                                    Button {
                                        selected = index
                                    } label: {
                                        HStack(spacing: 7) {
                                            VersionBadge(number: index + 1, selected: selected == index)
                                            Text("\(version.balls) balls · \(durationText(version.ms))")
                                                .textStyle(Typo.labelLarge).lineLimit(1)
                                        }
                                        .padding(.leading, 7).padding(.trailing, 12).padding(.vertical, 9)
                                        .background(Capsule().fill(selected == index ? palette.secondaryContainer : palette.surfaceContainerLow))
                                    }
                                    .accessibilityAddTraits(selected == index ? .isSelected : [])
                                    .buttonStyle(.plain)
                                }
                            }
                        }
                    }
                    if let snapshot, let drill {
                        if drill.graph != nil || drill.shot?.recoveryCheck == true {
                            HStack(spacing: 6) {
                                if drill.graph != nil { DynamicTag() }
                                if drill.shot?.recoveryCheck == true { TagPill(tag: "Recovery check") }
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                        }
                        DrillPreviewPanel(drill: drill, preset: nil, inlinePreview: inlinePreview || showCourt,
                                          previewHeight: SummaryPreviewHeight, alignment: .leading, patternSeed: snapshot.seed,
                                          showNote: true, showBag: true)
                            .id(selected)
                        if !inlinePreview && !showCourt {
                            TextButton("Show court preview") { showCourt = true }
                        }
                    } else {
                        Text("Drill settings unavailable for this session")
                            .textStyle(Typo.bodySmall).foregroundStyle(palette.onSurfaceVariant)
                    }
                }
                .padding(.horizontal, 16)
            }
            if let snapshot, let drill {
                VStack(spacing: 12) {
                    let steps = drill.graph?.playableTargets ?? drill.steps
                    if !steps.isEmpty {
                        ShotSettingsDisclosure(steps: steps, expanded: $expanded)
                    }
                    HStack(spacing: 10) {
                        SecondaryButton(label: "Save as new drill", action: { save(drill) },
                                        padding: EdgeInsets(top: 10, leading: 8, bottom: 10, trailing: 8), icon: .save)
                        PrimaryButton(label: "Play again", action: { replay(snapshot) }, icon: .play)
                    }
                }
                .padding(.horizontal, 16).padding(.top, 16)
            }
        }
    }
}

private struct ShotSettingsDisclosure: View {
    let steps: [Step]
    @Binding var expanded: Bool
    @Environment(\.palette) private var palette

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: DrillCardRadius, style: .continuous)
        VStack(spacing: 0) {
            Button {
                withAnimation(.easeInOut(duration: 0.24)) { expanded.toggle() }
            } label: {
                HStack {
                    Text("Shot settings").textStyle(Typo.titleSmall).foregroundStyle(palette.onSurface)
                    Spacer()
                    Icon(.chevronRight, size: 18).foregroundStyle(palette.onSurfaceVariant)
                        .rotationEffect(.degrees(expanded ? 270 : 90))
                }
                .padding(.horizontal, 14)
                .frame(minHeight: 50)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(expanded ? "Collapse shot settings" : "Expand shot settings")
            if expanded {
                VStack(spacing: 0) {
                    Divider().overlay(palette.outlineVariant)
                    VStack(spacing: 0) {
                        StepHeader(showAim: true)
                        VStack(spacing: 6) {
                            ForEach(Array(steps.enumerated()), id: \.offset) { index, step in
                                StepRowContent(index: index, step: step, showAim: true)
                                    .frame(minHeight: 48)
                                    .background(RoundedRectangle(cornerRadius: Radius.small, style: .continuous).fill(palette.surface))
                                    .accessibilityElement(children: .combine)
                            }
                        }
                    }
                    .padding(8)
                    .background(palette.sequencePanel)
                }
                .transition(.opacity.combined(with: .move(edge: .top)))
            }
        }
        .background(palette.surface)
        .clipShape(shape)
        .overlay(shape.strokeBorder(palette.outlineVariant, lineWidth: 1))
    }
}

private struct SnapshotDetails: View {
    let versions: [PlayedVersion]
    let inlinePreview: Bool
    let replay: (DrillSnapshot) -> Void
    let save: (Drill) -> Void
    var topPadding: CGFloat = 16
    @State private var selected = 0
    @State private var showCourt = false
    @State private var expanded = false
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(spacing: 12) {
            if versions.count > 1 {
                Text("Settings during play").textStyle(Typo.titleSmall)
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(Array(versions.enumerated()), id: \.offset) { index, version in
                            Button {
                                selected = index
                            } label: {
                                HStack(spacing: 7) {
                                    VersionBadge(number: index + 1, selected: selected == index)
                                    Text("\(version.balls) balls · \(durationText(version.ms))")
                                        .textStyle(Typo.labelLarge).lineLimit(1)
                                }
                                .padding(.leading, 7).padding(.trailing, 12).padding(.vertical, 9)
                                .background(Capsule().fill(selected == index ? palette.secondaryContainer : palette.surfaceContainerLow))
                            }
                            .accessibilityAddTraits(selected == index ? .isSelected : [])
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
            if versions.indices.contains(selected), let snapshot = DrillSnapshot.unpack(versions[selected].snapshot) {
                let drill = snapshot.drill
                if drill.graph != nil || drill.shot?.recoveryCheck == true {
                    HStack(spacing: 6) {
                        if drill.graph != nil { DynamicTag() }
                        if drill.shot?.recoveryCheck == true { TagPill(tag: "Recovery check") }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                DrillPreviewPanel(drill: drill, preset: nil, inlinePreview: inlinePreview || showCourt,
                                  previewHeight: SummaryPreviewHeight, alignment: .leading, patternSeed: snapshot.seed,
                                  showNote: true, showBag: true)
                    .id(selected)
                if !inlinePreview && !showCourt {
                    TextButton("Show court preview") { showCourt = true }
                }
                let steps = drill.graph?.playableTargets ?? drill.steps
                if !steps.isEmpty { ShotSettingsDisclosure(steps: steps, expanded: $expanded) }
                HStack(spacing: 10) {
                    SecondaryButton(label: "Save as new drill", action: { save(drill) },
                                    padding: EdgeInsets(top: 10, leading: 8, bottom: 10, trailing: 8), icon: .save)
                    PrimaryButton(label: "Play again", action: { replay(snapshot) }, icon: .play)
                }
            } else {
                Text("Drill settings unavailable for this session")
                    .textStyle(Typo.bodySmall).foregroundStyle(palette.onSurfaceVariant)
            }
        }
        .padding(.horizontal, 16).padding(.top, topPadding).padding(.bottom, 16)
    }
}

private struct AddedDrillTag: View {
    @Environment(\.palette) private var palette

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Radius.extraSmall)
        HStack(spacing: 4) {
            Icon(.add, size: 14).foregroundStyle(palette.onSurfaceVariant)
            Text("Added drill").textStyle(Typo.labelSmall).lineLimit(1)
                .foregroundStyle(palette.onSurfaceVariant)
        }
        .padding(EdgeInsets(top: 2, leading: 5, bottom: 2, trailing: 8))
        .background(shape.fill(palette.surface))
        .overlay(shape.strokeBorder(palette.outline, lineWidth: 1))
    }
}

/// The sheet that adds drills to a training played the same day or the day before.
struct CompletedTrainingSheet: View {
    let trainings: [SessionRecord]
    let sport: Sport
    let close: () -> Void
    var selected: Int? = nil
    let choose: (SessionRecord) -> Void
    @Environment(\.palette) private var palette

    init(trainings: [SessionRecord], sport: Sport, close: @escaping () -> Void, selected: Int? = nil,
         choose: @escaping (SessionRecord) -> Void) {
        self.trainings = trainings; self.sport = sport; self.close = close; self.selected = selected; self.choose = choose
    }

    var body: some View {
        let today = Day.today()
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 0) {
                    VStack(alignment: .leading, spacing: 0) {
                        Text("Add to completed training").textStyle(Typo.headlineSmall).foregroundStyle(palette.onSurface)
                            .accessibilityAddTraits(.isHeader)
                        if let selected {
                            Text("\(drillCountText(selected)) selected")
                                .textStyle(Typo.bodyMedium).foregroundStyle(palette.onSurfaceVariant)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    IconButton(.close, "Close", action: close)
                }
                .padding(.leading, 24).padding(.trailing, 8).padding(.top, 20)
                ForEach(groupedByDay(trainings), id: \.day) { group in
                    Text(dayHeading(group.day, today: today, withMonth: true))
                        .textStyle(Typo.titleSmall).foregroundStyle(palette.onSurfaceVariant)
                        .accessibilityAddTraits(.isHeader)
                        .padding(EdgeInsets(top: 12, leading: 24, bottom: 4, trailing: 24))
                    ForEach(group.records) { training in
                        Button { choose(training) } label: {
                            HStack(spacing: 14) {
                                RecordThumb(record: training, sport: sport)
                                VStack(alignment: .leading, spacing: 0) {
                                    Text(training.name).textStyle(Typo.titleMedium).foregroundStyle(palette.onSurface).lineLimit(1)
                                    Caption("\(startTime(training)) · \(training.balls) balls")
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                                Icon(.add).foregroundStyle(palette.onSurfaceVariant)
                            }
                            .padding(.horizontal, 24).padding(.vertical, 10)
                            .frame(minHeight: 72)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityHint("Add to this training")
                    }
                }
            }
            .padding(.bottom, 20)
        }
        .contentHeightSheet()
        .presentationDragIndicator(.visible)
        .presentationBackground(palette.surface)
    }
}

private struct OverPicture: View {
    let icon: AppIcon
    let label: String
    let action: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        IconButton(icon, label, tint: palette.onSurface, action: action)
            .background(Circle().fill(palette.surface.opacity(0.82)).frame(width: 40, height: 40))
    }
}

private struct SummaryStat: View {
    let value: Text
    let label: String
    var info = false
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(spacing: 0) {
            value.textStyle(NumberStyle.largeLong).foregroundColor(palette.onSurface).lineLimit(1).minimumScaleFactor(0.55)
            HStack(spacing: 4) {
                Text(label).textStyle(Typo.labelMedium)
                if info { Icon(.info, size: 14) }
            }.foregroundStyle(palette.onSurfaceVariant)
        }
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .combine)
    }
}
