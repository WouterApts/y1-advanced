import SwiftUI

/// Edits one shot of the session's sequence while the session is paused. Cancel keeps the shot as it was; Done hands the
/// edited shot to `done`.
struct QuickEdit: View {
    let drill: Drill
    let index: Int
    let close: () -> Void
    let done: (Step) -> Void
    @State private var step: Step
    @State private var fineAim = FineSteps.aim()
    @State private var fineAngle = FineSteps.angle()

    init(drill: Drill, index: Int, close: @escaping () -> Void, done: @escaping (Step) -> Void) {
        self.drill = drill; self.index = index; self.close = close; self.done = done
        _step = State(initialValue: drill.steps[index])
    }

    var body: some View {
        ShotEditor(step: step, bag: drill.placement, customBag: drill.customBag, fineAim: fineAim, fineAngle: fineAngle,
                   change: { step = $0 }) {
            HStack(spacing: 10) {
                Text("Quick Edit Shot \(index + 1)").textStyle(Typo.headlineSmall)
                    .accessibilityAddTraits(.isHeader)
                    .frame(maxWidth: .infinity, alignment: .leading)
                LiveTargetBadge(target: step.target)
            }
            .padding(.horizontal, 20)
            .frame(minHeight: 58)
        } actions: {
            HStack(spacing: 10) {
                SecondaryButton(label: "Cancel", action: close, minHeight: 56)
                PrimaryButton(label: "Done", action: {
                    done(step)
                    close()
                }, minHeight: 56)
            }
            .padding(14)
        }
    }
}

/// Leaving a session whose sequence was changed: save it as a new drill, overwrite the drill, or discard the changes.
struct SaveSessionChanges: View {
    let drill: Drill
    let canOverwrite: Bool
    let suggested: String
    let taken: (String) -> Bool
    let tagLibrary: TagLibrary
    let cancel: () -> Void
    let discard: () -> Void
    let save: (Drill) -> Void
    @State private var naming = false
    @Environment(\.palette) private var palette

    var body: some View {
        if naming {
            SaveDrillDialog(drill: drill, suggested: suggested, taken: taken, tagLibrary: tagLibrary,
                            title: "Save as new drill", close: { naming = false }, save: { save($0.duplicate($0.name)) })
        } else {
            VStack(alignment: .leading, spacing: 0) {
                Text("Save changes?").textStyle(Typo.headlineSmall).foregroundStyle(palette.onSurface)
                    .accessibilityAddTraits(.isHeader)
                    .padding(EdgeInsets(top: 6, leading: 24, bottom: 2, trailing: 24))
                Text(drill.name).textStyle(Typo.bodyLarge).foregroundStyle(palette.onSurfaceVariant).lineLimit(2)
                    .padding(EdgeInsets(top: 0, leading: 24, bottom: 12, trailing: 24))
                SaveChoice(label: "Save as new drill", icon: .copy) { naming = true }
                if canOverwrite { SaveChoice(label: "Overwrite drill", icon: .save) { save(drill) } }
                SaveChoice(label: "Discard", icon: .trash, destructive: true, action: discard)
                HStack {
                    Spacer()
                    DialogDismissButton("Cancel", action: cancel)
                }
                .padding(.trailing, 16).padding(.top, 8)
            }
            .padding(.vertical, 16)
            .frame(minWidth: 280, maxWidth: 560)
            .background(RoundedRectangle(cornerRadius: Radius.extraLarge, style: .continuous).fill(palette.surface))
            .padding(.horizontal, 24)
        }
    }
}

private struct SaveChoice: View {
    let label: String
    let icon: AppIcon
    var destructive = false
    let action: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        Button(action: action) {
            HStack(spacing: 16) {
                Icon(icon).foregroundStyle(destructive ? palette.primary : palette.onSurfaceVariant)
                Text(label).textStyle(Typo.titleMedium).oneLineButtonText()
                    .foregroundStyle(destructive ? palette.primary : palette.onSurface)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 24).padding(.vertical, 8)
            .frame(minHeight: 56)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}
