import SwiftUI

private let TrainingPictureWidth: CGFloat = 72

struct AddToTrainingSheet: View {
    let trainings: [Training]
    let sport: Sport
    let drillId: String
    let dismiss: () -> Void
    let newTraining: () -> Void
    let pick: (Training) -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("Add to training").textStyle(Typo.headlineSmall).accessibilityAddTraits(.isHeader)
                .padding(.horizontal, 24).padding(.top, 24).padding(.bottom, 8)
            ScrollView {
                LazyVStack(spacing: 0) {
                    Button(action: newTraining) {
                        HStack(spacing: 16) {
                            Icon(.add).foregroundStyle(palette.secondary)
                                .frame(width: 36, height: 36).background(Circle().fill(palette.secondaryContainer))
                                .frame(width: TrainingPictureWidth)
                            Text("New training").textStyle(Typo.titleMedium)
                            Spacer()
                        }
                        .padding(.horizontal, 24).frame(minHeight: 64).contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    ForEach(trainings) { training in
                        Divider().overlay(palette.outlineVariant).padding(.leading, 24 + TrainingPictureWidth + 16).padding(.trailing, 24)
                        Button { pick(training) } label: {
                            HStack(spacing: 16) {
                                TrainingCoverImage(cover: training.cover, sport: sport)
                                    .frame(width: TrainingPictureWidth, height: 56)
                                    .clipShape(RoundedRectangle(cornerRadius: Radius.small))
                                VStack(alignment: .leading, spacing: 0) {
                                    Text(training.name).textStyle(Typo.titleMedium).lineLimit(1)
                                    Caption(training.entries.count == 1 ? "1 drill" : "\(training.entries.count) drills")
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                                let times = training.entries.filter { $0.drillId == drillId }.count
                                if times > 0 { TimesPill(times: times) }
                            }
                            .padding(.horizontal, 24).frame(minHeight: 80).contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.bottom, 16)
            }
        }
        .foregroundStyle(palette.onSurface)
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
        .presentationBackground(palette.surface)
    }
}

struct TimesPill: View {
    let times: Int
    @Environment(\.palette) private var palette

    var body: some View {
        Text("×\(times)").textStyle(NumberStyle.badge).foregroundStyle(palette.onSurfaceVariant)
            .padding(.horizontal, 7).padding(.vertical, 2)
            .background(RoundedRectangle(cornerRadius: Radius.extraSmall).fill(palette.surfaceContainerHigh))
            .accessibilityLabel("In this training \(times) times")
    }
}
