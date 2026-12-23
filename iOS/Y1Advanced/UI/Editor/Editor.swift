import SwiftUI

/// The Sequence drill editor: the numbered court and the list of steps.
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

    private var isExisting: Bool { existing ?? !isDraft }

    @Environment(\.palette) private var palette
    @State private var editing: String?
    @State private var naming = false
    @State private var leaving = false
    @State private var renaming = false
    @State private var full = false
    @State private var expanded = false
    @State private var appendedId: String?
    @State private var revealedShot: String?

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
                DrillEditorPane(expanded: $expanded, title: "Sequence", expandLabel: "Expand sequence",
                                aspect: courtAspect(drill.placement.sport)) {
                    Caption(summary)
                } court: {
                    TargetCourt(steps: drill.steps, sport: drill.placement.sport,
                                reachable: ShotGeometry.cachedReachableTargets(drill.placement, drill.customBag)) { target in
                        guard hasRoom() else { return }
                        let step = ShotGeometry.newShot(CourtPosition.all[target - 1], drill.placement,
                                                        previous: drill.steps.last, customBag: drill.customBag)
                        withAnimation(StepAnimation) { onChange(drill.with { $0.steps.append(step) }) }
                        appendedId = step.id
                    }
                } content: { extraHeight in
                    rows(extraHeight)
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
        .backHandler(enabled: needsBackIntercept) {
            if editing != nil { editing = nil } else { leave() }
        }
        .materialDialog(isPresented: $naming) {
            if isExisting {
                SaveDrillDialog(drill: drill, suggested: drill.name, taken: nameTaken, tagLibrary: tagLibrary,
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

    private var needsBackIntercept: Bool {
        editing != nil || expanded || (isDraft && !drill.steps.isEmpty) || (!isDraft && hasChanges)
    }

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
                            StepRow(index: index, step: step, height: rowHeight, width: geo.size.width,
                                    hint: swipeHint && index == 0, onHintDone: onSwipeHintShown,
                                    revealedShot: $revealedShot, remove: { remove(step) }) { editing = step.id }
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
                            revealedShot = nil
                            // List gives the slot before which the row lands; Drill.move wants the row's new index.
                            onChange(drill.move(from: source, to: to > source ? to - 1 : to))
                        }
                    }
                    .listStyle(.plain)
                    .listRowSpacing(gap)
                    .scrollContentBackground(.hidden)
                    .onScrollPhaseChange { _, phase in
                        if phase == .interacting { revealedShot = nil }
                    }
                    .environment(\.defaultMinListRowHeight, 1)
                    .blocksContentSwipeBack(editing == nil && !drill.steps.isEmpty)
                    .onChange(of: appendedId) { _, id in
                        guard let id else { return }
                        // A new step comes in from below; the list scrolls just enough to show it.
                        withAnimation(.fastOutSlowIn(duration: 0.45)) { scroller.scrollTo(id, anchor: .bottom) }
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
        withAnimation(.easeInOut(duration: 0.24)) { onChange(drill.with { $0.steps.removeAll { $0.id == step.id } }) }
        revealedShot = nil
        editing = nil
    }

    private func copyStep(_ step: Step) {
        guard let index = drill.steps.firstIndex(where: { $0.id == step.id }), hasRoom() else { return }
        let copy = drill.steps[index].with { $0.id = newId() }
        withAnimation(StepAnimation) { onChange(drill.with { $0.steps.insert(copy, at: index + 1) }) }
        appendedId = copy.id
    }
}

/// A new step fades in while the steps under it slide down, as Android's list items do.
private let StepAnimation = Animation.spring(response: 0.32, dampingFraction: 1)

/// One step: its number, target and values, and the drag handle. Drag the handle to move it, swipe right to copy
/// it and left to remove it. `hint` peeks the row both ways once, to show the swipes.
private struct StepRow: View {
    let index: Int
    let step: Step
    let height: CGFloat
    let width: CGFloat
    let hint: Bool
    let onHintDone: () -> Void
    @Binding var revealedShot: String?
    let remove: () -> Void
    let open: () -> Void
    @Environment(\.palette) private var palette
    @State private var peek: CGFloat = 0
    @State private var drag: CGFloat = 0

    // Hide the number and the whole target badge when the trash button is open.
    private let reveal: CGFloat = StepRowStart + StepNumberWidth + StepRowGap + 38
    private var revealed: Bool { revealedShot == step.id }
    private var distance: CGFloat { max(0, (revealed ? reveal : 0) - drag) }
    private var willRemove: Bool { drag < 0 && distance >= width * 0.4 }

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: Radius.medium, style: .continuous)
        // Keep the trash button compact even on a full swipe. The extra travel arms deletion instead of stretching it.
        let shift = min(distance, reveal)
        HStack(spacing: 0) {
            Button {
                if revealedShot != nil { revealedShot = nil } else { open() }
            } label: {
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
                .contentShape(Rectangle())
                .gesture(ReorderHandle())
                .accessibilityLabel("Drag shot \(index + 1)")
        }
        .frame(height: height)
        .background(palette.surface)
        .clipShape(shape)
        .offset(x: peek - shift)
        .background(alignment: peek > 0 ? .leading : .trailing) {
            if peek > 0 {
                Icon(.copy).foregroundStyle(palette.onSecondaryContainer)
                    .frame(width: reveal).frame(maxHeight: .infinity)
                    .padding(.trailing, Radius.medium)
                    .background(palette.secondaryContainer)
            } else {
                Button(action: remove) {
                    Icon(.trash).foregroundStyle(palette.onError)
                        .scaleEffect(willRemove ? 1.16 : 1)
                        .animation(.easeOut(duration: 0.12), value: willRemove)
                        .frame(width: reveal).frame(maxHeight: .infinity)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .allowsHitTesting(revealed)
                .accessibilityHidden(true)
                .padding(.leading, Radius.medium)
                .background(palette.error)
            }
        }
        .clipShape(shape)
        // List fades the departing cell. Composite it first so the red does not bleed through the white row.
        .compositingGroup()
        .animation(.easeOut(duration: 0.18), value: revealed)
        .gesture(removeSwipe)
        .sensoryFeedback(.selection, trigger: willRemove) { _, armed in armed }
        .task(id: hint) {
            guard hint else { return }
            defer { peek = 0 }
            try? await Task.sleep(for: .milliseconds(700))
            for side: CGFloat in [-1, 1] {
                if Task.isCancelled { return }
                withAnimation(.fastOutSlowIn(duration: 0.32)) { peek = side * reveal }
                try? await Task.sleep(for: .milliseconds(320 + 420))
                withAnimation(.fastOutSlowIn(duration: 0.24)) { peek = 0 }
                try? await Task.sleep(for: .milliseconds(240 + 160))
            }
            if !Task.isCancelled { onHintDone() }
        }
    }

    private var removeSwipe: HorizontalPanGesture {
        HorizontalPanGesture(allowsRight: revealed, onChanged: { x in
            if hint { onHintDone() }
            if !revealed && revealedShot != nil { revealedShot = nil }
            drag = x
        }, onEnded: {
            if willRemove {
                remove()
            } else {
                withAnimation(.easeOut(duration: 0.18)) {
                    revealedShot = distance >= reveal / 2 ? step.id : nil
                    drag = 0
                }
            }
        }, onCancelled: { withAnimation(.easeOut(duration: 0.18)) { drag = 0 } })
    }
}
