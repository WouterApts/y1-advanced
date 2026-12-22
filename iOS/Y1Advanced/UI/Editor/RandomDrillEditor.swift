import SwiftUI

private enum GraphTool { case edit, group }

private enum EditorDialog: Identifiable {
    case name, details, rename, info, group, leave
    var id: Self { self }
}

private func nearestPoint(_ rect: CGRect, _ point: CGPoint) -> CGPoint {
    CGPoint(x: min(max(point.x, rect.minX), rect.maxX), y: min(max(point.y, rect.minY), rect.maxY))
}

private func copyPosition(_ source: DrillState, _ states: [DrillState], _ visible: CGRect) -> CGPoint {
    // Room for the number badges and the Repeat arrow on each side of a node.
    let horizontal = stateWidth(source) / 2 + 80
    let origin = CGPoint(x: CGFloat(source.x), y: CGFloat(source.y))
    let directions = [CGPoint(x: horizontal, y: 0), CGPoint(x: -horizontal, y: 0), CGPoint(x: 0, y: 88), CGPoint(x: 0, y: -88),
                      CGPoint(x: horizontal, y: 88), CGPoint(x: -horizontal, y: 88), CGPoint(x: horizontal, y: -88),
                      CGPoint(x: -horizontal, y: -88)]
    var distance: CGFloat = 1
    while true {
        let points = directions.map { CGPoint(x: origin.x + $0.x * distance, y: origin.y + $0.y * distance) }.filter { point in
            !states.contains { abs(CGFloat($0.x) - point.x) < stateWidth($0) / 2 + 60 && abs(CGFloat($0.y) - point.y) < 80 }
        }
        // Prefer a spot that is already on screen. A crowded board may need a small pan.
        if let best = points.min(by: { a, b in
            let na = nearestPoint(visible, a), nb = nearestPoint(visible, b)
            return hypot(a.x - na.x, a.y - na.y) < hypot(b.x - nb.x, b.y - nb.y)
        }) { return best }
        distance += 1
    }
}

/// The Dynamic drill editor: the pattern board and the shot editor.
struct RandomDrillEditor: View {
    let drill: Drill
    let isDraft: Bool
    let change: (Drill) -> Void
    let save: (Drill) -> Void
    let suggestedName: String
    let nameTaken: (String) -> Bool
    var tagLibrary: TagLibrary = FixedTagLibrary([])
    let showGuideOnOpen: Bool
    let onGuidePreferenceChange: (Bool) -> Void
    var onTestShot: (Step) -> Void = { _ in }
    var testingShot = false
    /// A saved drill: Details and Save replace Save drill.
    var existing = false
    var hasChanges = false
    let start: (Int) -> Void
    let discard: () -> Void
    let back: () -> Void

    @Environment(\.palette) private var palette
    @State private var tool = GraphTool.edit
    @State private var selected: [String] = []
    @State private var memberId: String?
    @State private var stateId: String?
    @State private var dialog: EditorDialog?
    @State private var pan: CGPoint = .zero
    @State private var centerOnOpen: Bool
    @State private var board: CGRect = .zero
    @State private var dragged: Int?
    @State private var finger: CGPoint = .zero
    @State private var openOnConnections = false
    @State private var past: [Drill] = []
    @State private var future: [Drill] = []
    /// One visit to the shot editor is one undo step, even if a slider crosses many levels.
    @State private var shotOpenedWith: Drill?
    @State private var copiedId: String?
    @State private var expanded = false

    init(drill: Drill, isDraft: Bool, change: @escaping (Drill) -> Void, save: @escaping (Drill) -> Void, suggestedName: String,
         nameTaken: @escaping (String) -> Bool, tagLibrary: TagLibrary = FixedTagLibrary([]), showGuideOnOpen: Bool,
         onGuidePreferenceChange: @escaping (Bool) -> Void, onTestShot: @escaping (Step) -> Void = { _ in },
         testingShot: Bool = false, existing: Bool? = nil, hasChanges: Bool = false, start: @escaping (Int) -> Void, discard: @escaping () -> Void, back: @escaping () -> Void) {
        self.drill = drill; self.isDraft = isDraft; self.change = change; self.save = save; self.suggestedName = suggestedName
        self.nameTaken = nameTaken; self.tagLibrary = tagLibrary; self.showGuideOnOpen = showGuideOnOpen
        self.onGuidePreferenceChange = onGuidePreferenceChange; self.onTestShot = onTestShot
        self.testingShot = testingShot
        self.existing = existing ?? !isDraft; self.hasChanges = hasChanges
        self.start = start; self.discard = discard; self.back = back
        _dialog = State(initialValue: showGuideOnOpen ? .info : nil)
        _centerOnOpen = State(initialValue: !isDraft)
    }

    private var graph: RandomGraph { (drill.graph ?? RandomGraph()).withBadges() }

    var body: some View {
        let graph = graph
        let title = isDraft ? suggestedName : drill.name
        let activeState = graph.states.first { $0.id == stateId }
        let activeEdit = activeState.flatMap { state in state.members.first { $0.id == memberId }.map { ShotEdit(state: state, step: $0) } }
        let panelTitle = tool == .edit ? "Drill pattern" : selected.isEmpty ? "Select shots" : "\(selected.count) selected"
        ZStack {
            VStack(spacing: 0) {
                PageTitle(title: title, back: leave, section: "Dynamic drill", onTitleClick: { dialog = existing ? .details : .rename },
                          titleScale: EditorTitleScale, actionGap: EditorTitleGap) {
                    HStack(spacing: 0) {
                        DrillPreviewButton(drill: drill, title: title, start: start)
                        BagPositionButton(bag: drill.placement, select: { b, c in edit(drill.withBag(b, c)) }, customBag: drill.customBag)
                    }
                }
                .headerBand()
                DrillEditorPane(expanded: $expanded, title: panelTitle, expandLabel: "Expand drill pattern",
                                leading: AnyView(IconButton(.info, "How dynamic drills work", size: 20, tint: palette.onSurfaceVariant) {
                                    dialog = .info
                                }.frame(width: 42, height: 42)),
                                contentInset: 0, aspect: courtAspect(drill.placement.sport)) {
                    panelActions(graph)
                } court: {
                    let reachable = ShotGeometry.cachedReachableTargets(drill.placement, drill.customBag)
                    TargetCourt(steps: graph.targets, sport: drill.placement.sport, reachable: reachable,
                                drag: TargetDrag(moved: { target, at in dragged = target; finger = at },
                                                 dropped: { target in drop(target) },
                                                 cancelled: { dragged = nil })) { tapTarget($0) }
                } content: { _ in
                    RandomGraphBoard(graph: graph, pan: pan, selected: selected, copiedId: copiedId,
                                     centerOnStart: centerOnStart, grouping: tool == .group,
                                     panBy: { pan.x += $0.x; pan.y += $0.y },
                                     move: { state, by in
                                         guard let current = graph.states.first(where: { $0.id == state.id }) else { return }
                                         update(graph.replace(current.with { $0.x += Float(by.x); $0.y += Float(by.y) }))
                                     },
                                     pick: { state, member in pick(state, member) },
                                     openConnections: { state in
                                         guard tool == .edit else { return }
                                         openOnConnections = true
                                         shotOpenedWith = drill
                                         stateId = state.id
                                         memberId = state.members.first?.id
                                     },
                                     connect: { from, to in connect(from, to) })
                        .onGeometryChange(for: CGRect.self) { $0.frame(in: .named(EditorSpace)) } action: { bounds in
                            boardChanged(bounds)
                        }
                        .blocksContentSwipeBack(memberId == nil)
                }
                .frame(maxHeight: .infinity)
                bottomAction(graph)
                    .padding(.horizontal, 16).padding(.vertical, 8)
                    .background(palette.sequencePanel.ignoresSafeArea(edges: .bottom))
            }
            if let dragged {
                TargetBadge(number: dragged).position(finger).allowsHitTesting(false)
            }
            SlideUpOverlay(item: activeEdit) { edit, active in
                RandomShotDialog(graph: graph, source: edit.state, step: edit.step, bag: drill.placement, customBag: drill.customBag,
                                 onBag: { b, c in if active { change(drill.withBag(b, c)) } },
                                 selectMember: { if active { memberId = $0.id } },
                                 update: { next in if active { change(drill.with { $0.graph = next.withBadges() }) } },
                                 remove: {
                                     if active { finishShot(drill, drill.with { $0.graph = graph.removeMember(edit.state, memberId: edit.step.id) }) }
                                 },
                                 copyShot: { source, member in if active { copyShot(source, member) } },
                                 onTestShot: onTestShot, testingShot: testingShot, active: active, showConnections: openOnConnections,
                                 close: { finalGraph in
                                     if active { finishShot(finalGraph == graph ? drill : drill.with { $0.graph = finalGraph }) }
                                 })
            }
        }
        .coordinateSpace(name: EditorSpace)
        .backHandler(enabled: needsBackIntercept) {
            if memberId != nil { finishShot(drill) } else { leave() }
        }
        .materialDialog(item: $dialog) { which in
            dialogView(which, graph)
        }
    }

    private struct ShotEdit {
        let state: DrillState
        let step: Step
    }

    private var needsBackIntercept: Bool {
        memberId != nil || tool != .edit || expanded || (isDraft && !graph.states.isEmpty) || (!isDraft && hasChanges)
    }

    @ViewBuilder private func panelActions(_ graph: RandomGraph) -> some View {
        let grouping = tool == .group
        let groupEnabled = graph.states.count > 1 || graph.states.contains { $0.members.count > 1 }
        HStack(spacing: 0) {
            GroupPill(grouping: grouping, enabled: groupEnabled) { if grouping { resetTool() } else { tool = .group } }
                .frame(maxWidth: .infinity)
                .padding(.horizontal, 2)
            IconButton(.undo, "Undo") { undo() }
                .frame(width: 40, height: 48)
                .disabled(past.isEmpty).opacity(past.isEmpty ? 0.38 : 1)
            IconButton(.redo, "Redo") { redo() }
                .frame(width: 40, height: 48)
                .disabled(future.isEmpty).opacity(future.isEmpty ? 0.38 : 1)
        }
    }

    @ViewBuilder private func bottomAction(_ graph: RandomGraph) -> some View {
        let single = selected.count == 1 ? graph.states.first { $0.id == selected[0] } : nil
        switch tool {
        case .edit:
            if existing {
                HStack(spacing: 10) {
                    SecondaryButton(label: "Details", action: { dialog = .details }, icon: .edit)
                    PrimaryButton(label: "Save", action: { save(drill) }, enabled: hasChanges && !graph.states.isEmpty, icon: .check)
                }
            } else {
                PrimaryButton(label: "Save drill", action: { dialog = .name }, enabled: !graph.states.isEmpty, icon: .bookmarkAdd)
            }
        case .group:
            if let single, single.members.count > 1 {
                PrimaryButton(label: "Ungroup shots", action: { update(graph.ungroup(single)); resetTool() })
            } else {
                PrimaryButton(label: selected.count < 2 ? "Group shots" : "Group \(selected.count) shots", action: {
                    let others = selected.dropFirst().compactMap { id in graph.states.first { $0.id == id } }
                    if others.contains(where: { $0.exitMap != [$0.id: 100] }) { dialog = .group } else { groupSelection() }
                }, enabled: selected.count >= 2)
            }
        }
    }

    @ViewBuilder private func dialogView(_ which: EditorDialog, _ graph: RandomGraph) -> some View {
        switch which {
        case .name:
            SaveDrillDialog(drill: drill, suggested: isDraft ? suggestedName : drill.name, taken: nameTaken, tagLibrary: tagLibrary,
                            close: { dialog = nil }) { saved in
                dialog = nil
                save(saved)
            }
        case .details:
            SaveDrillDialog(drill: drill, suggested: drill.name, taken: nameTaken, showPosition: false, tagLibrary: tagLibrary,
                            title: "Drill details", confirmLabel: "Done", close: { dialog = nil }) { updated in
                dialog = nil
                edit(updated)
            }
        case .rename:
            DrillNameDialog(current: isDraft ? suggestedName : drill.name, taken: nameTaken, close: { dialog = nil }) { name in
                dialog = nil
                edit(drill.with { $0.name = name })
            }
        case .info:
            DynamicHelpDialog(showOnOpen: showGuideOnOpen, onPreferenceChange: onGuidePreferenceChange) { dialog = nil }
        case .group:
            let first = graph.states.first { $0.id == selected.first }
            AlertDialog(title: "Group these shots?", text: {
                Text("The group will use the outgoing connections of \(first.map(graph.shotName) ?? "the first shot").")
            }) {
                DialogDismissButton("Cancel") { dialog = nil }
                TextButton("Group") { groupSelection(); dialog = nil }
            }
        case .leave:
            if isDraft {
                AlertDialog(title: "Keep this draft?") {
                    DialogDismissButton("Discard") { dialog = nil; discard(); back() }
                    TextButton("Keep draft") { dialog = nil; back() }
                }
            } else {
                UnsavedChangesDialog(canSave: !graph.states.isEmpty,
                                     onSave: { dialog = nil; save(drill) },
                                     onDiscard: { dialog = nil; back() },
                                     onDismiss: { dialog = nil })
            }
        }
    }

    // MARK: Editing

    private func record(_ before: Drill, _ after: Drill) {
        if before == after { return }
        past.append(before)
        future.removeAll()
    }

    private func edit(_ next: Drill) {
        record(drill, next)
        change(next)
    }

    private func update(_ next: RandomGraph) { edit(drill.with { $0.graph = next.withBadges() }) }

    private func finishShot(_ edited: Drill, _ result: Drill? = nil) {
        let result = result ?? edited
        record(shotOpenedWith ?? drill, edited)
        record(edited, result)
        if result != drill { change(result) }
        memberId = nil
        shotOpenedWith = nil
    }

    private var boardScale: CGFloat { graphBoardScale(for: board.width) }
    private var logicalBoard: CGSize {
        let s = boardScale
        return CGSize(width: board.width / s, height: board.height / s)
    }

    private func copyShot(_ source: DrillState, _ step: Step) {
        let graph = graph
        let size = logicalBoard
        let marginX = min(50, size.width / 2)
        let marginY = min(48, size.height / 2)
        let visible = CGRect(x: marginX - pan.x, y: marginY - pan.y, width: max(size.width - 2 * marginX, 0),
                             height: max(size.height - 2 * marginY, 0))
        let point = copyPosition(source, graph.states, visible)
        let nearest = nearestPoint(visible, point)
        pan.x += nearest.x - point.x
        pan.y += nearest.y - point.y
        let node = source.copyShot(step, x: Float(point.x), y: Float(point.y))
        let before = graph.replace(source)
        let edited = before == graph ? drill : drill.with { $0.graph = before }
        copiedId = node.id
        finishShot(edited, edited.with { $0.graph = before.with { $0.states.append(node) }.withBadges() })
    }

    private func centerOnStart() {
        guard let start = graph.start else { return }
        let size = logicalBoard
        pan = CGPoint(x: size.width / 2 - CGFloat(start.x), y: size.height / 2 - CGFloat(start.y))
    }

    /// Centres the middle of the box around every shot, so the whole drill is in view when it opens.
    private func centerOnGraph() {
        let states = graph.states
        guard !states.isEmpty else { return }
        let size = logicalBoard
        let left = states.map { CGFloat($0.x) - stateWidth($0) / 2 }.min()!
        let right = states.map { CGFloat($0.x) + stateWidth($0) / 2 }.max()!
        let top = states.map { CGFloat($0.y) - stateHeight($0) / 2 }.min()!
        let bottom = states.map { CGFloat($0.y) + stateHeight($0) / 2 }.max()!
        pan = CGPoint(x: size.width / 2 - (left + right) / 2, y: size.height / 2 - (top + bottom) / 2)
    }

    private func boardChanged(_ bounds: CGRect) {
        guard bounds.width > 0, bounds.height > 0 else { return }
        let previous = board
        let prevScale = graphBoardScale(for: previous.width)
        board = bounds
        let nextScale = graphBoardScale(for: bounds.width)
        if centerOnOpen {
            centerOnGraph()
            centerOnOpen = false
        } else if previous.width > 0 && previous.size != bounds.size {
            pan.x += (bounds.width / nextScale - previous.width / prevScale) / 2
            pan.y += (bounds.height / nextScale - previous.height / prevScale) / 2
        }
    }

    private func resetTool() {
        tool = .edit
        selected = []
    }

    private func undo() {
        guard let previous = past.popLast() else { return }
        future.append(drill)
        change(previous)
        resetTool()
    }

    private func redo() {
        guard let next = future.popLast() else { return }
        past.append(drill)
        change(next)
        resetTool()
    }

    private func leave() {
        if tool != .edit {
            resetTool()
        } else if expanded {
            withAnimation(.easeInOut(duration: 0.22)) { expanded = false }
        } else if !isDraft {
            if hasChanges { dialog = .leave } else { back() }
        } else if graph.states.isEmpty {
            discard()
            back()
        } else {
            dialog = .leave
        }
    }

    private func add(_ target: Int, _ point: CGPoint) {
        let shot = ShotGeometry.newShot(CourtPosition.all[target - 1], drill.placement, customBag: drill.customBag)
        let state = DrillState(members: [shot], x: Float(point.x), y: Float(point.y))
        update(graph.with { $0.states.append(state) })
        resetTool()
    }

    private func groupSelection() {
        let next = graph.group(selected)
        guard let group = next.states.first(where: { $0.id == selected.first }) else { return }
        let halfWidth = stateWidth(group) / 2 + 10
        let room = logicalBoard.width
        if room >= 2 * halfWidth {
            pan.x = min(max(CGFloat(group.x) + pan.x, halfWidth), room - halfWidth) - CGFloat(group.x)
        }
        update(next)
        resetTool()
    }

    private func tapTarget(_ target: Int) {
        let graph = graph
        let size = logicalBoard
        let width = size.width
        let columns = min(max(Int(width / 100), 1), 5)
        var n = 0
        var point = CGPoint.zero
        while true {
            point = CGPoint(x: (CGFloat(n % columns) + 0.5) * width / CGFloat(columns) - pan.x,
                            y: 58 + 96 * CGFloat(n / columns) - pan.y)
            let free = !graph.states.contains {
                abs(CGFloat($0.x) - point.x) < stateWidth($0) / 2 + 64 && abs(CGFloat($0.y) - point.y) < 64
            }
            if free { break }
            n += 1
        }
        if point.y + pan.y + 32 > size.height { pan.y = size.height - 48 - point.y }
        add(target, point)
    }

    private func drop(_ target: Int) {
        if board.contains(finger) {
            let scale = boardScale
            add(target, CGPoint(x: (finger.x - board.minX) / scale - pan.x, y: (finger.y - board.minY) / scale - pan.y))
        }
        dragged = nil
    }

    private func connect(_ source: DrillState, _ destination: DrillState) {
        guard let current = graph.states.first(where: { $0.id == source.id }) else { return }
        let next = current.connect(destination.id)
        if next != current { update(graph.replace(next)) }
    }

    private func pick(_ state: DrillState, _ member: Step?) {
        switch tool {
        case .group:
            if let i = selected.firstIndex(of: state.id) { selected.remove(at: i) } else { selected.append(state.id) }
        case .edit:
            openOnConnections = false
            shotOpenedWith = drill
            stateId = state.id
            memberId = (member ?? state.members.first)?.id
        }
    }
}

/// The Group pill: a filter chip that shows only its icon when the label does not fit.
private struct GroupPill: View {
    let grouping: Bool
    let enabled: Bool
    let action: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let label = grouping ? "Cancel" : "Group"
        let icon: AppIcon = grouping ? .close : .workspaces
        let fill = !enabled ? Color.clear : grouping ? palette.secondaryContainer : palette.surface
        let ink = !enabled ? palette.onSurface.opacity(0.38) : grouping ? palette.onSecondaryContainer : palette.onSurfaceVariant
        let tint = enabled ? palette.secondary : palette.onSurface.opacity(0.38)
        let edge = !enabled ? palette.onSurface.opacity(0.12) : grouping ? Color.clear : palette.outline
        Button(action: action) {
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 4) {
                    Icon(icon, size: 15).foregroundStyle(tint)
                    Text(label).textStyle(Typo.labelMedium).lineLimit(1).fixedSize()
                }
                .padding(.horizontal, 10)
                Icon(icon, size: 15).foregroundStyle(tint).padding(.horizontal, 8)
            }
            .foregroundStyle(ink)
            .frame(height: 30)
            .background(Capsule().fill(fill))
            .overlay(Capsule().strokeBorder(edge, lineWidth: 1))
        }
        .buttonStyle(.plain)
        .disabled(!enabled)
        .accessibilityLabel(label)
        .accessibilityAddTraits(grouping ? .isSelected : [])
    }
}

private struct DynamicHelpDialog: View {
    let showOnOpen: Bool
    let onPreferenceChange: (Bool) -> Void
    let close: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        // Android sets a small copy of the Group pill in the line; here its icon and name stand in for it.
        let groupIcon = Image(size: CGSize(width: 16, height: 16), label: nil) { [secondary = palette.secondary] context in
            context.fill(WorkspacesIcon.path(in: CGSize(width: 16, height: 16)), with: .color(secondary))
        }
        let groupInstruction = Text("Tap ") + Text(groupIcon).baselineOffset(-2) + Text(" Group").bold()
            + Text(" to choose which shots go together. The drill picks a shot at random from the group.")
        AlertDialog(title: "Dynamic Drills", container: palette.surface, text: {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    Text("Connect targets and choose how often each shot follows another.")
                        .textStyle(Typo.bodyLarge).foregroundStyle(palette.onSurface)
                    HelpItem(icon: .addCircle, title: "Add a shot", detail: Text("Tap a target position on court, or drag it into the board."))
                    HelpItem(icon: .flag, title: "Starting shot", detail: Text("The flag marks the shot the drill begins with. " +
                                                                               "To begin somewhere else, tap a shot and then tap its flag."))
                    HelpItem(icon: .openWith, title: "Move & pan",
                             detail: Text("Drag a node to move it. Drag the background to pan. Double-tap the board to center the starting shot."))
                    HelpItem(icon: .timeline, title: "Connect shots", detail: Text("Long-press a node and drag to another node to connect them."))
                    HelpItem(icon: .tune, title: "Edit & chances", detail: Text("Tap a node to edit its settings. Tap a percentage to change its chances."))
                    HelpItem(icon: .timer, title: "Extra time", detail: Text("Under Connections, tap a connection to give its shot more time " +
                        "when it follows this one, such as time to recover after a lob."))
                    HelpItem(icon: .workspaces, title: "Group shots", detail: groupInstruction)
                }
            }
            .frame(maxHeight: 420)
        }) {
            Button { onPreferenceChange(!showOnOpen) } label: {
                HStack(spacing: 8) {
                    let checked = !showOnOpen
                    ZStack {
                        RoundedRectangle(cornerRadius: 2)
                            .strokeBorder(checked ? palette.primary : palette.onSurfaceVariant, lineWidth: 2)
                            .background(RoundedRectangle(cornerRadius: 2).fill(checked ? palette.primary : .clear))
                            .frame(width: 18, height: 18)
                        if checked { Icon(.check, size: 14).foregroundStyle(palette.onPrimary) }
                    }
                    Text("Don’t show this again").textStyle(Typo.bodyLarge).foregroundStyle(palette.onSurface)
                }
                .frame(minHeight: 48)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityAddTraits(!showOnOpen ? .isSelected : [])
            TextButton("Got it", action: close)
        }
    }
}

private struct HelpItem: View {
    let icon: AppIcon
    let title: String
    let detail: Text
    @Environment(\.palette) private var palette

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            Icon(icon, size: 18).foregroundStyle(palette.secondary).padding(.top, 1)
            VStack(alignment: .leading, spacing: 0) {
                Text(title).textStyle(Typo.titleSmall).foregroundStyle(palette.onSurface)
                detail.textStyle(Typo.bodyMedium).foregroundColor(palette.onSurfaceVariant)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}
