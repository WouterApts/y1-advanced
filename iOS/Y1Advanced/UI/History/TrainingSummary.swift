import SwiftUI

private let TrainingPictureHeight: CGFloat = 250
private let DrillPictureHeight: CGFloat = 215
private let SummaryPreviewHeight: CGFloat = 220
private let StatusSize: CGFloat = 60

/// The summary after a training or a drill, also opened from the history.
struct TrainingSummaryScreen: View {
    let record: SessionRecord
    let sport: Sport
    let fresh: Bool
    let done: () -> Void
    let delete: () -> Void
    var trainings: [SessionRecord] = []
    var addTo: (SessionRecord) -> Void = { _ in }
    var drill: Drill? = nil
    var preset: Preset? = nil
    var inlinePreview = true
    var history: (() -> Void)? = nil

    @Environment(\.palette) private var palette
    @State private var deleting = false
    @State private var adding = false
    @State private var scrolled = false

    var body: some View {
        let showsDrillPreview = !record.training && drill != nil
        let pictureHeight = showsDrillPreview ? DrillPictureHeight : TrainingPictureHeight
        VStack(spacing: 0) {
            GeometryReader { outer in
                let statusHeight = outer.safeAreaInsets.top
                let pageHeight = outer.size.height + statusHeight
                ZStack(alignment: .top) {
                    ScrollView {
                        VStack(spacing: 0) {
                            SummaryPicture(record: record, sport: sport)
                                .frame(height: pictureHeight + statusHeight)
                            if showsDrillPreview {
                                Spacer(minLength: 24)
                            }
                            VStack(spacing: 0) {
                                HStack(alignment: .top, spacing: 8) {
                                    SummaryStat(value: Text(record.balls.formatted()), label: "Balls")
                                    SummaryStat(value: timeValue(record.ms, NumberStyle.largeLong), label: "Play time")
                                    SummaryStat(value: timeValue(record.totalMs, NumberStyle.largeLong), label: "Total time")
                                }
                                .padding(.horizontal, 24).padding(.top, showsDrillPreview ? 0 : 22)
                                Text(dayText(record.startedAt))
                                    .textStyle(Typo.bodyMedium).foregroundStyle(palette.onSurfaceVariant)
                                    .multilineTextAlignment(.center)
                                    .frame(maxWidth: .infinity)
                                    .padding(.horizontal, 24).padding(.top, 12)
                                if !record.tags.isEmpty {
                                    FlowLayout(spacing: 6, lineSpacing: 6, alignment: .center) {
                                        ForEach(sortedTags(record.tags), id: \.self) { TagPill(tag: $0, large: true) }
                                    }
                                    .frame(maxWidth: .infinity)
                                    .padding(.horizontal, 24).padding(.top, 18)
                                }
                            }
                            if showsDrillPreview, let drill {
                                Spacer(minLength: 24)
                                DrillPreviewPanel(drill: drill, preset: preset, inlinePreview: inlinePreview,
                                                  previewHeight: SummaryPreviewHeight, alignment: .center)
                                    .frame(maxWidth: .infinity)
                                    .padding(.horizontal, 16)
                                Spacer().frame(height: 20)
                            } else {
                                if !record.drills.isEmpty { DrillsPlayed(record: record) }
                                Spacer().frame(height: 24)
                            }
                        }
                        .frame(minHeight: showsDrillPreview ? pageHeight : 0, alignment: .top)
                        .padding(.top, -statusHeight)
                    }
                    .onScrollGeometryChange(for: Bool.self) { $0.contentOffset.y + $0.contentInsets.top > 0 } action: { _, value in
                        scrolled = value
                    }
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
            } else if !record.training && !trainings.isEmpty {
                BottomAction {
                    SecondaryButton(label: "Add to completed training", action: { adding = true }, minHeight: 64, icon: .playlistAdd)
                }
                Spacer().frame(height: 14)
            }
        }
        .materialDialog(isPresented: $deleting) {
            AlertDialog(title: "Delete from history?", text: { Text(record.name) }) {
                DialogDismissButton("Keep it") { deleting = false }
                TextButton("Delete") { deleting = false; delete() }
            }
        }
        .sheet(isPresented: $adding) {
            CompletedTrainingSheet(trainings: trainings, sport: sport, close: { adding = false }) {
                adding = false
                addTo($0)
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
        ZStack(alignment: .bottom) {
            RecordCover(cover: record.cover, sport: sport)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .clipped()
            LinearGradient(easedStops: [.init(color: palette.background.opacity(0.5), location: 0),
                                   .init(color: palette.background.opacity(0.2), location: 0.34),
                                   .init(color: palette.background.opacity(0.3), location: 0.6),
                                   .init(color: palette.background.opacity(0.86), location: 0.84),
                                   .init(color: palette.background, location: 1)],
                           startPoint: .top, endPoint: .bottom)
            VStack(spacing: 0) {
                if record.complete || !record.training {
                    Icon(.check, size: 32).foregroundStyle(.white)
                        .frame(width: StatusSize, height: StatusSize)
                        .background(Circle().fill(palette.success))
                } else {
                    FrostedDisc(size: StatusSize) {
                        Icon(.flag, size: 30).foregroundStyle(palette.onSurface)
                    }
                }
                Spacer().frame(height: 12)
                Text(record.status).textStyle(Typo.headlineSmall).foregroundStyle(palette.onSurface)
                    .multilineTextAlignment(.center)
                    .accessibilityAddTraits(.isHeader)
                Text(record.name).textStyle(Typo.titleMedium).foregroundStyle(palette.onSurfaceVariant)
                    .multilineTextAlignment(.center).lineLimit(2)
            }
            .padding(.horizontal, 24)
        }
    }
}

private struct DrillsPlayed: View {
    let record: SessionRecord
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
                    HStack(spacing: 12) {
                        Text("\(i + 1)").textStyle(NumberStyle.small).foregroundStyle(palette.onSurfaceVariant)
                            .frame(width: 22)
                        VStack(alignment: .leading, spacing: 4) {
                            Text(drill.name).textStyle(Typo.titleSmall).foregroundStyle(palette.onSurface).lineLimit(2)
                            DrillOriginTag(added: drill.added)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        BallCount(balls: drill.balls)
                        PlayTime(ms: drill.ms).frame(width: 64, alignment: .trailing)
                    }
                    .padding(.horizontal, 16).padding(.vertical, 9)
                    .frame(minHeight: 64)
                    .accessibilityElement(children: .combine)
                }
                Divider().overlay(palette.outlineVariant)
            }
            .background(palette.surface)
        }
    }
}

private struct DrillOriginTag: View {
    let added: Bool
    @Environment(\.palette) private var palette

    var body: some View {
        let ink = added ? palette.onSurfaceVariant : palette.secondary
        let shape = RoundedRectangle(cornerRadius: Radius.extraSmall, style: .continuous)
        HStack(spacing: 4) {
            Icon(added ? .add : .playlistPlay, size: 14)
            Text(added ? "Added drill" : "Training").textStyle(Typo.labelSmall).lineLimit(1)
        }
        .foregroundStyle(ink)
        .padding(EdgeInsets(top: 2, leading: 5, bottom: 2, trailing: 8))
        .background(shape.fill(added ? palette.surface : palette.secondaryContainer))
        .overlay(shape.strokeBorder(added ? palette.outline : palette.secondary, lineWidth: 1))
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
                            Text(selected == 1 ? "1 drill selected" : "\(selected) drills selected")
                                .textStyle(Typo.bodyMedium).foregroundStyle(palette.onSurfaceVariant)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    IconButton(.close, "Close", action: close)
                }
                .padding(.leading, 24).padding(.trailing, 8).padding(.top, 20)
                ForEach(trainingsByDay, id: \.0) { day, list in
                    Text(dayHeading(day, today: today, withMonth: true))
                        .textStyle(Typo.titleSmall).foregroundStyle(palette.onSurfaceVariant)
                        .accessibilityAddTraits(.isHeader)
                        .padding(EdgeInsets(top: 12, leading: 24, bottom: 4, trailing: 24))
                    ForEach(list) { training in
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
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .presentationBackground(palette.surface)
    }

    private var trainingsByDay: [(Day, [SessionRecord])] {
        var order: [Day] = []
        var groups: [Day: [SessionRecord]] = [:]
        for training in trainings {
            let day = training.day()
            if groups[day] == nil { order.append(day) }
            groups[day, default: []].append(training)
        }
        return order.map { ($0, groups[$0]!) }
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
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(spacing: 0) {
            value.textStyle(NumberStyle.largeLong).foregroundColor(palette.onSurface).lineLimit(1)
            Text(label).textStyle(Typo.labelMedium).foregroundStyle(palette.onSurfaceVariant)
        }
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .combine)
    }
}
