import SwiftUI

/// The Sequence drill editor: the numbered court and the list of steps.
///
/// `blockSwipeBack` gets whether leaving needs a question (a draft, changes, or an open panel), so the screen's swipe
/// back stays off and Back runs `leave` instead.
struct SequenceEditor: View {
    let drill: Drill
    let isDraft: Bool
    let onChange: (Drill) -> Void
    let onSave: (Drill) -> Void
    let suggestedName: String
    let nameTaken: (String) -> Bool
    var tagLibrary: TagLibrary = FixedTagLibrary([])
    var onTestShot: (Step) -> Void = { _ in }
    var testingShot = false
    /// A saved drill: Details and Save replace Save drill.
    var existing: Bool? = nil
    var hasChanges = false
    var swipeHint = false
    var onSwipeHintShown: () -> Void = {}
    let start: (Int) -> Void
    let discard: () -> Void
    let back: () -> Void
    let finish: () -> Void
    var blockSwipeBack: (Bool) -> Void = { _ in }
    /// The drill as it is now. An undo runs seconds after its row went, when this view's `drill` may be old.
    var latest: (() -> Drill)? = nil

    private var isExisting: Bool { existing ?? !isDraft }

    @Environment(\.palette) private var palette
    @State private var editing: String?
    @State private var naming = false
    @State private var leaving = false
    @State private var renaming = false
    @State private var full = false
    @State private var expanded = false
    @State private var appendedId: String?
    @State private var messages = SnackbarHost()

    var body: some View {
        let title = isDraft ? suggestedName : drill.name.ifBlank(suggestedName)
        let stepCount = drill.steps.count
        let balls = drill.balls
        let summary = "\(stepCount) \(stepCount == 1 ? "step" : "steps")  ·  \(balls) \(balls == 1 ? "ball" : "balls")"
        let editingStep = drill.steps.first { $0.id == editing }
        ZStack {
            VStack(spacing: 0) {
                PageTitle(title: title, back: leave, section: "Sequence drill", onTitleClick: { if isExisting { naming = true } else { renaming = true } },
                          titleScale: EditorTitleScale, actionGap: EditorTitleGap) {
                    HStack(spacing: 0) {
                        DrillPreviewButton(drill: drill, title: title, start: start)
                        BagPositionButton(bag: drill.placement, select: { b, c in onChange(drill.withBag(b, c)) },
                                          customBag: drill.customBag)
                    }
                }
                .headerBand()
                ZStack(alignment: .bottom) {
                    DrillEditorPane(expanded: $expanded, title: "Sequence", expandLabel: "Expand sequence",
                                    aspect: courtAspect(drill.placement.sport)) {
                        Caption(summary)
                    } court: {
                        TargetCourt(steps: drill.steps, sport: drill.placement.sport,
                                    reachable: ShotGeometry.reachableTargets(drill.placement, drill.customBag)) { target in
                            guard hasRoom() else { return }
                            let step = ShotGeometry.newShot(CourtPosition.all[target - 1], drill.placement,
                                                            previous: drill.steps.last, customBag: drill.customBag)
                            onChange(drill.with { $0.steps.append(step) })
                            appendedId = step.id
                        }
                    } content: { extraHeight in
                        rows(extraHeight)
                    }
                    SnackbarView(host: messages)
                }
                .frame(maxHeight: .infinity)
                Group {
                    if isExisting {
                        HStack(spacing: 10) {
                            SecondaryButton(label: "Details", action: { naming = true }, icon: .edit)
                            PrimaryButton(label: "Save", action: { onSave(drill); finish() },
                                          enabled: hasChanges && !drill.steps.isEmpty, icon: .check)
                        }
                    } else {
                        PrimaryButton(label: "Save drill", action: { naming = true }, enabled: !drill.steps.isEmpty, icon: .bookmarkAdd)
                    }
                }
                .padding(.horizontal, 16).padding(.vertical, 10)
                .background(palette.sequencePanel.ignoresSafeArea(edges: .bottom))
            }
            SlideUpOverlay(item: editingStep) { step, active in
                let position = drill.steps.firstIndex { $0.id == step.id }
                EditStep(step: step, index: (position ?? 0) + 1,
                         change: { replacement in
                             guard active else { return }
                             onChange(drill.with { d in d.steps = d.steps.map { $0.id == replacement.id ? replacement : $0 } })
                         },
                         close: { editing = nil },
                         remove: { if active { remove(step) } },
                         bag: drill.placement, customBag: drill.customBag,
                         onBag: { b, c in if active { onChange(drill.withBag(b, c)) } },
                         onTestShot: onTestShot,
                         testingShot: testingShot,
                         copy: { if active { editing = nil; copyStep(step) } },
                         shots: drill.steps.count,
                         goTo: position == nil ? nil : { i in
                             if active, drill.steps.indices.contains(i) { editing = drill.steps[i].id }
                         })
                    .background(palette.background)
            }
        }
        .onChange(of: needsQuestion, initial: true) { _, block in blockSwipeBack(block) }
        .onDisappear { blockSwipeBack(false) }
        .materialDialog(isPresented: $naming) {
            if isExisting {
                SaveDrillDialog(drill: drill, suggested: drill.name, taken: nameTaken, showPosition: false, tagLibrary: tagLibrary,
                                title: "Drill details", confirmLabel: "Done", close: { naming = false }) { updated in
                    onChange(updated)
                    naming = false
                }
            } else {
                SaveDrillDialog(drill: drill, suggested: isDraft ? suggestedName : drill.name, taken: nameTaken,
                                tagLibrary: tagLibrary, close: { naming = false }) { saved in
                    onSave(saved)
                    naming = false
                    finish()
                }
            }
        }
        .materialDialog(isPresented: $full) {
            AlertDialog(title: "\(MaxSequenceSteps) targets at most", container: palette.surface, text: {
                Text("The Y1 holds up to \(MaxSequenceSteps) targets in one sequence.")
            }) {
                TextButton("OK") { full = false }
            }
        }
        .materialDialog(isPresented: $renaming) {
            DrillNameDialog(current: isDraft ? suggestedName : drill.name, taken: nameTaken, close: { renaming = false }) { name in
                renaming = false
                onChange(drill.with { $0.name = name })
            }
        }
        .materialDialog(isPresented: $leaving) {
            if isDraft {
                AlertDialog(title: "Keep this draft?") {
                    DialogDismissButton("Discard") { leaving = false; discard(); back() }
                    TextButton("Keep draft") { leaving = false; back() }
                }
            } else {
                UnsavedChangesDialog(canSave: !drill.steps.isEmpty,
                                     onSave: { leaving = false; onSave(drill); finish() },
                                     onDiscard: { leaving = false; back() },
                                     onDismiss: { leaving = false })
            }
        }
    }

    private var needsQuestion: Bool { expanded || isDraft || hasChanges }

    private func leave() {
        if expanded {
            withAnimation(.easeInOut(duration: 0.22)) { expanded = false }
        } else if !isDraft {
            if hasChanges { leaving = true } else { back() }
        } else if drill.steps.isEmpty {
            discard()
            back()
        } else {
            leaving = true
        }
    }

    @ViewBuilder private func rows(_ extraHeight: CGFloat) -> some View {
        VStack(spacing: 0) {
            if drill.steps.isEmpty {
                Caption(expanded ? "No steps yet" : "Tap a court target to add your first step.")
                    .padding(.vertical, 9)
                    .frame(maxWidth: .infinity, alignment: .leading)
            } else {
                StepHeader()
            }
            GeometryReader { geo in
                let gap: CGFloat = 6
                let rowHeight = max((geo.size.height - extraHeight - 4 * gap) / 5, 48)
                ScrollViewReader { scroller in
                    List {
                        ForEach(Array(drill.steps.enumerated()), id: \.element.id) { index, step in
                            StepRow(index: index, step: step, height: rowHeight,
                                    hint: swipeHint && index == 0, onHintDone: onSwipeHintShown) { editing = step.id }
                                .id(step.id)
                                .listRowInsets(EdgeInsets())
                                .listRowSeparator(.hidden)
                                .listRowBackground(Color.clear)
                                .swipeActions(edge: .leading, allowsFullSwipe: true) {
                                    Button { copyStep(step) } label: {
                                        Label { Text("Copy shot") } icon: { AppIcon.copy.menuImage }
                                    }
                                        .tint(palette.secondary)
                                }
                                .swipeActions(edge: .trailing, allowsFullSwipe: true) {
                                    Button(role: .destructive) { remove(step) } label: { Label("Remove shot", systemImage: "trash") }
                                }
                                .accessibilityActions {
                                    if index > 0 {
                                        Button("Move up") { onChange(drill.move(from: index, to: index - 1)) }
                                    }
                                    if index < drill.steps.count - 1 {
                                        Button("Move down") { onChange(drill.move(from: index, to: index + 1)) }
                                    }
                                    Button("Copy shot") { copyStep(step) }
                                    Button("Remove shot") { remove(step) }
                                }
                        }
                        .onMove { from, to in
                            guard let source = from.first else { return }
                            // List gives the slot before which the row lands; Drill.move wants the row's new index.
                            onChange(drill.move(from: source, to: to > source ? to - 1 : to))
                        }
                    }
                    .listStyle(.plain)
                    .listRowSpacing(gap)
                    .scrollContentBackground(.hidden)
                    .environment(\.defaultMinListRowHeight, 1)
                    .onChange(of: appendedId) { _, id in
                        guard let id else { return }
                        // A new step comes in from below; the list scrolls just enough to show it.
                        withAnimation(.timingCurve(0.4, 0, 0.2, 1, duration: 0.45)) { scroller.scrollTo(id, anchor: .bottom) }
                        appendedId = nil
                    }
                }
            }
        }
    }

    private func hasRoom() -> Bool {
        let room = drill.steps.count < MaxSequenceSteps
        if !room { full = true }
        return room
    }

    private func remove(_ step: Step) {
        guard let index = drill.steps.firstIndex(where: { $0.id == step.id }) else { return }
        let nextId = drill.steps.indices.contains(index + 1) ? drill.steps[index + 1].id : nil
        let previousId = index > 0 ? drill.steps[index - 1].id : nil
        onChange(drill.with { $0.steps.removeAll { $0.id == step.id } })
        editing = nil
        Task {
            guard await messages.showBrief("Step removed", action: "Undo", millis: 2200) else { return }
            restore(step, at: index, nextId: nextId, previousId: previousId)
        }
    }

    private func restore(_ step: Step, at index: Int, nextId: String?, previousId: String?) {
        let updated = latest?() ?? drill
        guard !updated.steps.contains(where: { $0.id == step.id }) else { return }
        guard updated.steps.count < MaxSequenceSteps else { full = true; return }
        let at = nextId.flatMap { id in updated.steps.firstIndex { $0.id == id } }
            ?? previousId.flatMap { id in updated.steps.firstIndex { $0.id == id }.map { $0 + 1 } }
            ?? min(index, updated.steps.count)
        onChange(updated.with { $0.steps.insert(step, at: at) })
    }

    private func copyStep(_ step: Step) {
        guard let index = drill.steps.firstIndex(where: { $0.id == step.id }), hasRoom() else { return }
        let copy = drill.steps[index].with { $0.id = newId() }
        onChange(drill.with { $0.steps.insert(copy, at: index + 1) })
        appendedId = copy.id
        Task {
            guard await messages.showBrief("Step copied", action: "Undo", millis: 1800) else { return }
            let updated = latest?() ?? drill
            if updated.steps.contains(where: { $0.id == copy.id }) {
                onChange(updated.with { $0.steps.removeAll { $0.id == copy.id } })
            }
        }
    }
}

/// One step: its number, target and values, and the drag handle. Press and hold a row to move it; swipe right to copy
/// it and left to remove it. `hint` peeks the row both ways once, to show the swipes.
private struct StepRow: View {
    let index: Int
    let step: Step
    let height: CGFloat
    let hint: Bool
    let onHintDone: () -> Void
    let open: () -> Void
    @Environment(\.palette) private var palette
    @State private var peek: CGFloat = 0

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Radius.medium, style: .continuous)
        HStack(spacing: 0) {
            Button(action: open) {
                HStack(spacing: StepRowGap) {
                    Text("\(index + 1)").textStyle(NumberStyle.small).foregroundStyle(palette.onSurfaceVariant)
                        .frame(width: StepNumberWidth)
                    TargetBadge(number: step.target)
                    StepStats(step: step)
                }
                .padding(.leading, StepRowStart).padding(.trailing, StepRowEnd)
                .frame(maxHeight: .infinity)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Edit shot \(index + 1), target \(step.target)")
            Icon(.dragIndicator).foregroundStyle(palette.onSurface)
                .frame(width: StepHandleWidth)
                .frame(maxHeight: .infinity)
                .background(palette.sequenceRowHandle)
                .accessibilityLabel("Drag shot \(index + 1)")
        }
        .frame(height: height)
        .background(palette.surface)
        .clipShape(shape)
        .offset(x: peek)
        .background {
            // What a swipe would do, shown while the hint peeks.
            if peek != 0 {
                let copying = peek > 0
                Icon(copying ? .copy : .trash)
                    .foregroundStyle(copying ? palette.onSecondaryContainer : palette.onErrorContainer)
                    .padding(.horizontal, 18)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: copying ? .leading : .trailing)
                    .background(shape.fill(copying ? palette.secondaryContainer : palette.errorContainer))
            }
        }
        .task(id: hint) {
            guard hint else { return }
            defer { peek = 0 }
            try? await Task.sleep(for: .milliseconds(700))
            for side: CGFloat in [-1, 1] {
                if Task.isCancelled { return }
                withAnimation(.timingCurve(0.4, 0, 0.2, 1, duration: 0.32)) { peek = side * 64 }
                try? await Task.sleep(for: .milliseconds(320 + 420))
                withAnimation(.timingCurve(0.4, 0, 0.2, 1, duration: 0.24)) { peek = 0 }
                try? await Task.sleep(for: .milliseconds(240 + 160))
            }
            if !Task.isCancelled { onHintDone() }
        }
    }
}
