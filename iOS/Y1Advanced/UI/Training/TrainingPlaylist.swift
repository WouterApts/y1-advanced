import SwiftUI

private let Gutter: CGFloat = 44
private let CardGap: CGFloat = 10
private let DiscSize: CGFloat = 28
private let DiscCentre: CGFloat = 28
private let MarkerHeight: CGFloat = 32
/// The room the grabber takes under a disc while editing.
private let GripGap: CGFloat = 28

/// A training's drills in playing order, with editing.
struct PlaylistScreen: View {
    let store: AdvancedStore
    let training: Training
    let current: Int?
    let done: Set<Int>
    let mode: PlaylistMode
    let back: () -> Void
    let start: (Int) -> Void
    let copy: (String) -> Void
    let customize: (Preset) -> Void
    let edit: (Drill) -> Void
    let end: () -> Void
    let delete: () -> Void
    @State private var editing: Bool?
    @State private var adding = false
    @State private var renaming = false
    @State private var copying = false
    @State private var deleting = false
    @State private var covering = false
    @State private var customizing: String?
    @State private var limiting: String?
    @State private var openEntry: String?
    @State private var scrolled = false
    @State private var messages = SnackbarHost()
    @Environment(\.palette) private var palette

    private var editable: Bool { !store.isBuiltInTraining(training.id) }
    /// The training as the store has it now, for edits made after an undo delay.
    private var latest: Training { store.training(training.id) ?? training }

    var body: some View {
        let items = store.itemsOf(training)
        let isEditing = editing ?? (editable && mode != .View)
        // Opening a card keeps the training's place. Start here in the card starts from that drill.
        let marked = (current ?? 0).clamped(0, max(0, items.count - 1))
        let count = drillCountText(items.count)
        let reached = !isEditing ? current.flatMap { items.indices.contains($0) ? $0 : nil } : nil
        VStack(spacing: 0) {
            VStack(spacing: 0) {
                PageTitle(title: training.name, back: { if isEditing && !items.isEmpty { editing = false } else { back() } },
                          section: isEditing ? "Editing · \(count)" : reached.map { "Drill \($0 + 1) of \(items.count)" } ?? count,
                          onTitleClick: editable ? { renaming = true } : nil) {
                    if !editable {
                        IconButton(.copy, "Copy to My Trainings") { copying = true }
                    } else if isEditing {
                        // Keep the width of the Edit and More buttons, so a two-line title does not reflow.
                        Spacer().frame(width: 96)
                    } else {
                        IconButton(.editNote, "Edit training") { editing = true }
                        ActionMenu(label: "More actions", tint: palette.onSurfaceVariant) {
                            ActionMenuItem(label: "Cover", icon: .image) { covering = true }
                            ActionMenuItem(label: "Copy", icon: .copy) { copy(store.suggestTrainingName(training.name)) }
                            Divider()
                            ActionMenuItem(label: "Delete", icon: .trash, destructive: true) { deleting = true }
                        }
                    }
                }
                if let reached {
                    TrainingProgressBar(size: items.count, current: reached, done: done)
                        .padding(.horizontal, 16).padding(.bottom, 10)
                }
            }
            .headerBand(showDivider: scrolled)
            ZStack(alignment: .bottom) {
                if items.isEmpty {
                    Text("No drills yet").textStyle(Typo.bodyLarge).foregroundStyle(palette.onSurfaceVariant)
                        .padding(.horizontal, 20).padding(.vertical, 24)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                }
                if isEditing { editList(items) } else { playList(items, marked: marked) }
                SnackbarView(host: messages)
            }
            .frame(maxHeight: .infinity)
            Divider().overlay(palette.outlineVariant.opacity(0.7))
            bottomBar(items: items, marked: marked, isEditing: isEditing)
        }
        .onAppear { if editing == nil { editing = editable && mode != .View } }
        .backHandler(enabled: isEditing && !items.isEmpty) { editing = false }
        .sheet(isPresented: $adding) {
            AddDrillsSheet(store: store, training: training, dismiss: { adding = false }) { ids in
                adding = false
                store.saveTraining(latest.with { $0.entries = latest.entries + ids.map { TrainingEntry(drillId: $0) } })
            }
        }
        .materialDialog(item: $limiting) { id in
            if let entry = training.entries.first(where: { $0.id == id }) {
                BallLimitDialog(initial: entry.balls, close: { limiting = nil }) { balls in
                    limiting = nil
                    store.saveTraining(latest.with { t in
                        t.entries = latest.entries.map { $0.id == entry.id ? $0.with { $0.balls = balls } : $0 }
                    })
                }
            }
        }
        .materialDialog(isPresented: $renaming) {
            TrainingNameDialog(title: "Rename training", confirmLabel: "Save", suggested: training.name,
                               taken: { store.trainingNameTaken($0, exceptId: training.id) }, close: { renaming = false }) { name in
                renaming = false
                store.saveTraining(latest.with { $0.name = name })
            }
        }
        .materialDialog(isPresented: $copying) {
            TrainingNameDialog(title: "Copy training?", confirmLabel: "Copy", suggested: store.suggestTrainingCopyName(training),
                               taken: { store.trainingNameTaken($0, exceptId: "") }, close: { copying = false }) { name in
                copying = false
                copy(name)
            }
        }
        .sheet(isPresented: $covering) {
            CoverSheet(training: training, sport: store.sport, dismiss: { covering = false }) { cover in
                covering = false
                store.setTrainingCover(latest, cover)
            }
        }
        .materialDialog(item: $customizing) { id in
            if let preset = store.preset(id) {
                AlertDialog(title: "Customize a copy?", text: {
                    Text("Built-in drills can’t be edited directly. This opens an editable copy of “\(preset.name)” that you can save to My Drills.")
                }) {
                    DialogDismissButton("Cancel") { customizing = nil }
                    FilledButton("Copy & edit") {
                        customizing = nil
                        customize(preset)
                    }
                }
            }
        }
        .materialDialog(isPresented: $deleting) {
            AlertDialog(title: "Delete this training?", text: { Text(training.name) }) {
                DialogDismissButton("Keep training") { deleting = false }
                TextButton("Delete") {
                    deleting = false
                    delete()
                }
            }
        }
    }

    // MARK: Lists

    private func playList(_ items: [TrainingItem], marked: Int) -> some View {
        ScrollViewReader { proxy in
            ScrollView {
                LazyVStack(spacing: 0) {
                    ForEach(Array(items.enumerated()), id: \.element.id) { index, item in
                        TrainingStep(first: index == 0, last: index == items.count - 1, moves: movesTo(items, index),
                                     nextMoves: index < items.count - 1 && items[index + 1].bagKey != item.bagKey) {
                            StepDisc(index: index, marked: index == marked, done: done.contains(index))
                        } card: {
                            PlayCard(item: item, marked: index == marked, open: openEntry == item.entry.id,
                                     inlinePreview: store.inlineDrillPreview,
                                     tap: { tap(item, proxy) }, startHere: { start(index) }, edit: edit,
                                     customize: { customizing = $0.id })
                        }
                        .id(item.entry.id)
                    }
                }
                .padding(EdgeInsets(top: 8, leading: 4, bottom: 16, trailing: 16))
            }
            .marksScrolled($scrolled)
        }
    }

    /// Editing uses the system list: drag the grabber to move a drill (the card itself opens a menu), swipe the row to copy
    /// or remove it. The list stays out of edit mode, because UIKit turns swipe actions off in edit mode; `onMove` still
    /// allows dragging rows.
    private func editList(_ items: [TrainingItem]) -> some View {
        List {
            ForEach(Array(items.enumerated()), id: \.element.id) { index, item in
                TrainingStep(first: index == 0, last: index == items.count - 1, moves: movesTo(items, index),
                             nextMoves: index < items.count - 1 && items[index + 1].bagKey != item.bagKey, gap: GripGap) {
                    VStack(spacing: 4) {
                        StepDisc(index: index, marked: false, done: false)
                        Icon(.dragIndicator, size: 20).foregroundStyle(palette.onSurfaceVariant)
                    }
                    .frame(width: Gutter)
                    .contentShape(Rectangle())
                    .gesture(ReorderHandle())
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel("Drag drill \(index + 1), \(item.name)")
                } card: {
                    EditCard(item: item, balls: { limiting = item.entry.id }, copy: { copyEntry(item.entry) },
                             remove: { remove(item.entry) })
                }
                .listRowInsets(EdgeInsets(top: 0, leading: 4, bottom: 0, trailing: 8))
                .listRowSeparator(.hidden)
                .listRowBackground(Color.clear)
                .swipeActions(edge: .trailing, allowsFullSwipe: false) {
                    Button(role: .destructive) { remove(item.entry) } label: { Label("Remove", systemImage: "trash") }
                }
                .swipeActions(edge: .leading, allowsFullSwipe: false) {
                    Button { copyEntry(item.entry) } label: {
                        Label { Text("Copy") } icon: { AppIcon.copy.menuImage }
                    }.tint(palette.secondary)
                }
                .accessibilityAction(named: "Set balls") { limiting = item.entry.id }
            }
            .onMove { from, to in
                guard let source = from.first else { return }
                // List gives the slot before which the row lands; Training.move wants the row's new index.
                let target = to > source ? to - 1 : to
                store.saveTraining(latest.move(from: source, to: target))
            }
        }
        .listStyle(.plain)
        .scrollContentBackground(.hidden)
        .padding(.top, 8)
        .blocksContentSwipeBack()
    }

    private func movesTo(_ items: [TrainingItem], _ index: Int) -> TrainingItem? {
        index > 0 && items[index - 1].bagKey != items[index].bagKey ? items[index] : nil
    }

    @ViewBuilder private func bottomBar(items: [TrainingItem], marked: Int, isEditing: Bool) -> some View {
        if isEditing || (editable && items.isEmpty) {
            HStack(spacing: 10) {
                SecondaryButton(label: "Add drills", action: { adding = true }, minHeight: BarButtonHeight, onWash: true, icon: .add)
                PrimaryButton(label: "Done", action: { editing = false }, enabled: !items.isEmpty, minHeight: BarButtonHeight, icon: .check)
            }
            .padding(EdgeInsets(top: 18, leading: 18, bottom: 2, trailing: 18))
        } else {
            let label = current != nil && marked == current ? "Continue" : marked == 0 ? "Start training" : "Start from drill \(marked + 1)"
            if current != nil {
                HStack(spacing: 10) {
                    SecondaryButton(label: "End training", action: end, minHeight: BarButtonHeight, onWash: true, icon: .flag,
                                    fillWidth: false)
                    PrimaryButton(label: label, action: { start(marked) }, minHeight: BarButtonHeight, icon: .play)
                }
                .padding(EdgeInsets(top: 18, leading: 18, bottom: 2, trailing: 18))
            } else {
                BottomAction {
                    PrimaryButton(label: label, action: { start(marked) }, enabled: !items.isEmpty, large: true, icon: .play)
                }
            }
        }
    }

    // MARK: Changes

    private func tap(_ item: TrainingItem, _ proxy: ScrollViewProxy) {
        withAnimation(CardAnimation) { openEntry = openEntry == item.entry.id ? nil : item.entry.id }
        guard openEntry != nil else { return }
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(CardMillis))
            guard openEntry == item.entry.id else { return }
            withAnimation { proxy.scrollTo(item.entry.id) }
        }
    }

    private func remove(_ entry: TrainingEntry) {
        let now = latest
        guard let index = now.entries.firstIndex(where: { $0.id == entry.id }) else { return }
        store.saveTraining(now.with { $0.entries = now.entries.filter { $0.id != entry.id } })
        Task { @MainActor in
            if await messages.showBrief("Drill removed", action: "Undo", millis: 2200) {
                let updated = latest
                if !updated.entries.contains(where: { $0.id == entry.id }) {
                    var entries = updated.entries
                    entries.insert(entry, at: min(index, entries.count))
                    store.saveTraining(updated.with { $0.entries = entries })
                }
            }
        }
    }

    private func copyEntry(_ entry: TrainingEntry) {
        let now = latest
        guard let index = now.entries.firstIndex(where: { $0.id == entry.id }) else { return }
        let copied = TrainingEntry(drillId: entry.drillId, balls: entry.balls)
        var entries = now.entries
        entries.insert(copied, at: index + 1)
        store.saveTraining(now.with { $0.entries = entries })
        Task { @MainActor in
            if await messages.showBrief("Drill copied", action: "Undo", millis: 1800) {
                let updated = latest
                store.saveTraining(updated.with { $0.entries = updated.entries.filter { $0.id != copied.id } })
            }
        }
    }
}

// MARK: - Steps

/// One drill in the playlist: a disc on the line down the left, and its card. A marker above the card says when the
/// bag has to move.
private struct TrainingStep<Disc: View, Card: View>: View {
    let first: Bool
    let last: Bool
    let moves: TrainingItem?
    let nextMoves: Bool
    /// Room on the line for what stands under the disc.
    var gap: CGFloat = 0
    @ViewBuilder let disc: () -> Disc
    @ViewBuilder let card: () -> Card
    @Environment(\.palette) private var palette

    var body: some View {
        let centre = (moves != nil ? MarkerHeight : 0) + DiscCentre
        HStack(alignment: .top, spacing: 0) {
            VStack(spacing: 4) { disc() }
                .frame(width: Gutter)
                .padding(.top, centre - DiscSize / 2)
            VStack(spacing: 0) {
                if let moves { BagMoveMarker(next: moves) }
                card()
            }
        }
        .padding(.bottom, last || nextMoves ? 0 : CardGap)
        .background(alignment: .topLeading) {
            GeometryReader { geo in
                Path { p in
                    let x = Gutter / 2
                    p.move(to: CGPoint(x: x, y: first ? centre : 0))
                    p.addLine(to: CGPoint(x: x, y: centre))
                    let resume = centre + DiscSize / 2 + gap
                    if !last && resume < geo.size.height {
                        p.move(to: CGPoint(x: x, y: resume))
                        p.addLine(to: CGPoint(x: x, y: geo.size.height))
                    }
                }
                .stroke(palette.outlineVariant, lineWidth: 2)
            }
        }
    }
}

private struct StepDisc: View {
    let index: Int
    let marked: Bool
    let done: Bool
    @Environment(\.palette) private var palette

    var body: some View {
        ZStack {
            Circle().fill(marked ? AdvancedRed : done ? palette.success : palette.background)
            if !marked && !done { Circle().strokeBorder(palette.outlineVariant, lineWidth: 1) }
            if marked {
                Icon(.play, size: 18).foregroundStyle(.white)
            } else if done {
                Icon(.check, size: 18).foregroundStyle(.white)
            } else {
                Text("\(index + 1)").textStyle(NumberStyle.small).foregroundStyle(palette.onSurfaceVariant)
            }
        }
        .frame(width: DiscSize, height: DiscSize)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Drill \(index + 1)" + (done ? ", done" : ""))
    }
}

private struct PlayCard: View {
    let item: TrainingItem
    let marked: Bool
    let open: Bool
    let inlinePreview: Bool
    let tap: () -> Void
    let startHere: () -> Void
    let edit: (Drill) -> Void
    let customize: (Preset) -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let drill = item.cardDrill
        DrillCard(drill: drill, selected: marked, expanded: open, toggle: tap, preset: item.preset, inlinePreview: inlinePreview,
                  selectedLabel: "Start begins here", toggleLabel: open ? "Hide actions" : "Show actions",
                  balls: item.ballLimit) { previewShown in
            if !previewShown { DrillPreviewButton(drill: drill, start: { _ in startHere() }, preset: item.preset) }
            let padding = EdgeInsets(top: 0, leading: previewShown ? 10 : 6, bottom: 0, trailing: previewShown ? 10 : 6)
            if let preset = item.preset {
                SecondaryButton(label: "Customize", action: { customize(preset) }, minHeight: CardActionHeight, padding: padding,
                                icon: previewShown ? .tune : nil)
            } else if let own = item.drill {
                SecondaryButton(label: "Edit", action: { edit(own) }, minHeight: CardActionHeight, padding: padding,
                                icon: previewShown ? .edit : nil)
            }
            Button(action: startHere) {
                HStack(spacing: 4) {
                    Icon(.play, size: 20)
                    Text("Start here").textStyle(Typo.labelLarge).lineLimit(1)
                }
                .frame(maxWidth: .infinity)
            }
            .buttonStyle(RaisedButtonStyle(fill: palette.primary, content: palette.onPrimary, padding: padding, minHeight: CardActionHeight))
            .disabled(!drill.runnable)
        }
    }
}

private struct EditCard: View {
    let item: TrainingItem
    let balls: () -> Void
    let copy: () -> Void
    let remove: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let drill = item.cardDrill
        // A tap opens the drill's menu, as Android's card does while editing.
        DrillCard(drill: drill, selected: false, expanded: false, toggle: {}, preset: item.preset,
                  toggleLabel: "Drill actions", balls: item.ballLimit) { _ in EmptyView() }
            .allowsHitTesting(false)
            .overlay {
                Menu {
                    ActionMenuItem(label: "Balls", icon: .ballOutlined, action: balls)
                    ActionMenuItem(label: "Copy", icon: .copy, action: copy)
                    Divider()
                    ActionMenuItem(label: "Remove", icon: .trash, destructive: true, action: remove)
                } label: {
                    Color.clear.contentShape(Rectangle())
                }
                .tint(palette.onSurface)
                .accessibilityLabel("Drill actions")
            }
    }
}

private struct BagMoveMarker: View {
    let next: TrainingItem
    @Environment(\.palette) private var palette

    var body: some View {
        ZStack {
            Divider().overlay(palette.outlineVariant)
            BagMovePill(place: next.bagName)
        }
        .padding(.vertical, 4)
        .frame(height: MarkerHeight)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Move the bag to \(next.bagName)")
    }
}

struct BagMovePill: View {
    let place: String
    @Environment(\.palette) private var palette

    var body: some View {
        HStack(spacing: 5) {
            BagIcon(width: 10, height: 12)
            Icon(.arrowForward, size: 13).foregroundStyle(palette.onSurfaceVariant)
            Text(place).textStyle(Typo.labelSmall).foregroundStyle(palette.onSurface).lineLimit(1).truncationMode(.tail)
        }
        .padding(.horizontal, 10)
        .frame(height: 24)
        .background(Capsule().fill(palette.surfaceContainerHigh))
        .overlay(Capsule().strokeBorder(palette.outlineVariant, lineWidth: 1))
    }
}

private struct BallLimitDialog: View {
    let initial: Int?
    let close: () -> Void
    let save: (Int?) -> Void
    @State private var balls: Int?
    @State private var loaded = false
    @Environment(\.palette) private var palette

    var body: some View {
        AlertDialog(title: "Balls", text: {
            BallLimitStepper(limit: loaded ? balls : initial, change: { balls = $0; loaded = true }, large: true)
                .frame(maxWidth: .infinity)
        }) {
            DialogDismissButton("Cancel", action: close)
            TextButton("Done") { save(loaded ? balls : initial) }
        }
    }
}

private let PickCourtWidth: CGFloat = 58

private struct AddDrillsSheet: View {
    let store: AdvancedStore
    let training: Training
    let dismiss: () -> Void
    let add: ([String]) -> Void
    @State private var chosen: [String] = []
    @Environment(\.palette) private var palette

    var body: some View {
        let drills = store.drills.filter(\.runnable)
        let builtIns = store.presets.filter { $0.category != "Calibration" }
        VStack(alignment: .leading, spacing: 0) {
            Text("Add drills").textStyle(Typo.headlineSmall).accessibilityAddTraits(.isHeader)
                .padding(.horizontal, 24).padding(.top, 24)
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 0) {
                    if !drills.isEmpty { heading("My Drills") }
                    ForEach(drills) { drill in
                        PickRow(drill: drill, checked: chosen.contains(drill.id),
                                times: training.entries.filter { $0.drillId == drill.id }.count) { toggle(drill.id) }
                    }
                    if !builtIns.isEmpty { heading("Built-in") }
                    ForEach(builtIns) { preset in
                        PickRow(drill: preset.cardDrill(), preset: preset, checked: chosen.contains(preset.id),
                                times: training.entries.filter { $0.drillId == preset.id }.count) { toggle(preset.id) }
                    }
                }
                .padding(.vertical, 8)
            }
            PrimaryButton(label: chosen.isEmpty ? "Add drills" : "Add \(drillCountText(chosen.count))",
                          action: { add(chosen) }, enabled: !chosen.isEmpty, icon: .add)
                .padding(EdgeInsets(top: 8, leading: 18, bottom: 16, trailing: 18))
        }
        .foregroundStyle(palette.onSurface)
        .contentHeightSheet()
        .presentationDragIndicator(.visible)
        .presentationBackground(palette.surface)
    }

    private func toggle(_ id: String) {
        if let i = chosen.firstIndex(of: id) { chosen.remove(at: i) } else { chosen.append(id) }
    }

    private func heading(_ title: String) -> some View {
        Text(title).textStyle(Typo.titleSmall).foregroundStyle(palette.onSurfaceVariant).accessibilityAddTraits(.isHeader)
            .padding(EdgeInsets(top: 12, leading: 24, bottom: 4, trailing: 24))
    }
}

private struct PickRow: View {
    let drill: Drill
    var preset: Preset? = nil
    let checked: Bool
    let times: Int
    let toggle: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let sport = drill.sport
        Button(action: toggle) {
            HStack(spacing: 12) {
                Image(systemName: checked ? "checkmark.square.fill" : "square")
                    .font(.system(size: 22))
                    .foregroundStyle(checked ? palette.secondary : palette.onSurfaceVariant)
                    .frame(width: 24, height: 24)
                VStack(alignment: .leading, spacing: 4) {
                    Text(preset?.name ?? drill.name.ifBlank("Untitled drill")).textStyle(Typo.titleMedium)
                        .lineLimit(2).truncationMode(.tail).multilineTextAlignment(.leading)
                    FlowLayout(spacing: 12, lineSpacing: 4) {
                        HStack(spacing: 4) {
                            Icon(drillTypeIcon(drill.type), size: 14).foregroundStyle(palette.onSurfaceVariant)
                            Caption(drill.type.label)
                        }
                        HStack(spacing: 4) {
                            BagIcon(width: 12, height: 14)
                            Caption(drill.placementLabel)
                        }
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                if times > 0 { TimesPill(times: times) }
                LandingCourt(spots: cardLandingSpots(drill, preset), sport: sport, dotRadius: 3)
                    .frame(width: PickCourtWidth, height: PickCourtWidth / LandingCourt.aspect(sport))
            }
            .padding(.horizontal, 16).padding(.vertical, 8)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(checked ? .isSelected : [])
    }
}
