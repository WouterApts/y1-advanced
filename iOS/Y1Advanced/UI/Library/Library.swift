import SwiftUI

/// The detail page of a built-in drill.
struct PresetDetail: View {
    let preset: Preset
    let selected: Bool
    let close: () -> Void
    let customize: () -> Void
    let start: () -> Void
    @State private var shots: [PreviewShot] = []
    @Environment(\.palette) private var palette
    @Environment(\.feedSeconds) private var feedSeconds

    var body: some View {
        let advanced = preset.drill
        let stats = preset.details.filter { $0.name != "Position" }
        VStack(spacing: 0) {
            PageTitle(title: preset.name, back: close, section: "Built-in · \(preset.category)") {
                if selected { SelectedBadge() }
            }
            Divider().overlay(palette.outlineVariant)
            PresetFlightCourt(shots: shots, bag: preset.placement, customBag: advanced?.customBag)
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    VStack(alignment: .leading, spacing: 8) {
                        HStack {
                            Text("Bag position").textStyle(Typo.titleMedium)
                            Spacer()
                            Text(advanced?.customBag?.name ?? preset.placement.description).textStyle(Typo.bodyMedium).foregroundStyle(palette.onSurfaceVariant)
                        }
                        BagCourt(position: preset.placement, customBag: advanced?.customBag)
                            .frame(height: advanced?.customBag != nil ? SideViewHeight : SideViewHeight + 22)
                    }
                    if let advanced {
                        Divider().overlay(palette.outlineVariant)
                        VStack(alignment: .leading, spacing: 8) {
                            Text("Targets").textStyle(Typo.titleMedium)
                            TargetTrail(targets: cardTargets(advanced), dynamic: advanced.graph != nil)
                        }
                    }
                    if !stats.isEmpty {
                        Divider().overlay(palette.outlineVariant)
                        ForEach(Array(stride(from: 0, to: stats.count, by: 4)), id: \.self) { start in
                            let group = Array(stats[start..<min(start + 4, stats.count)])
                            HStack(alignment: .top, spacing: 12) {
                                ForEach(group, id: \.self) { detail in
                                    VStack(alignment: .leading, spacing: 0) {
                                        Text(detail.name).textStyle(Typo.labelMedium).foregroundStyle(palette.onSurfaceVariant).lineLimit(1)
                                        Text(detail.showingFeedSeconds(feedSeconds).value).textStyle(NumberStyle.medium).lineLimit(2)
                                    }
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                }
                                ForEach(0..<(4 - group.count), id: \.self) { _ in Spacer().frame(maxWidth: .infinity) }
                            }
                        }
                    }
                }
                .padding(.horizontal, 20).padding(.vertical, 16)
            }
            Divider().overlay(palette.outlineVariant)
            HStack(spacing: 10) {
                if !preset.shots.isEmpty || preset.drill != nil {
                    SecondaryButton(label: "Customize", action: customize, icon: .edit)
                }
                PrimaryButton(label: "Start", action: start, icon: .play)
            }
            .padding(16)
        }
        .background(palette.surface.ignoresSafeArea())
        .onAppear { if shots.isEmpty { shots = presetPreviewShots(preset) } }
    }
}

func drillTypeIcon(_ type: DrillType) -> AppIcon {
    switch type {
    case .Sequence: .numberedList
    case .Dynamic: .shuffle
    case .Custom: .ballOutlined
    }
}

private let ListTop = "list-top"

/// The gap between the header and a card the list opens at, the same as above the first card.
private let ListGap: CGFloat = 12

/// Where the list and its cards are. It is not observed, so scrolling does not redraw the list.
@MainActor
private final class ListPlaces {
    var height: CGFloat = 0
    var offset: CGFloat = 0
    var maxOffset: CGFloat = 0
    /// Set once a finger moves the list, so opening it at a card never works against the user.
    var touched = false
    /// The cards the list has built, in the visible part of the list.
    var cards: [String: CGRect] = [:]

    func shows(_ id: String) -> Bool { cards[id].map { $0.maxY > 0 && $0.minY < height } ?? false }
}

/// My Drills: the saved drills, with collections, search, sort and filters.
struct DrillsScreen: View {
    let store: AdvancedStore
    let selected: String
    let back: () -> Void
    let edit: (Drill) -> Void
    let create: () -> Void
    let start: (Drill, Int) -> Void
    @State private var openId: String?
    @State private var arrivingId: String?
    /// The card the list still has to open at.
    @State private var focusing: String?
    /// False until that card is in place, so the top of the list does not flash by first.
    @State private var placed: Bool
    @State private var deleting: String?
    @State private var duplicating: String?
    @State private var addingToTraining: String?
    @State private var namingTrainingFor: String?
    @State private var sorting = false
    @State private var editingTag: String?
    @State private var query = ""
    @State private var barHeight: CGFloat = 0
    @State private var keyboardHeight: CGFloat = 0
    @State private var scrolled = false
    @State private var messages = SnackbarHost()
    @State private var places = ListPlaces()
    @State private var position = ScrollPosition()
    @State private var collection = AllDrills
    @State private var collecting: String?
    @Environment(\.palette) private var palette

    init(store: AdvancedStore, selected: String, focusId: String?, created: Bool, back: @escaping () -> Void,
         edit: @escaping (Drill) -> Void, create: @escaping () -> Void, start: @escaping (Drill, Int) -> Void) {
        self.store = store
        self.selected = selected
        self.back = back
        self.edit = edit
        self.create = create
        self.start = start
        // The card is open in the first layout, so the list is placed around its full height.
        _openId = State(initialValue: focusId)
        _focusing = State(initialValue: focusId)
        _placed = State(initialValue: focusId == nil)
        _arrivingId = State(initialValue: created ? focusId : nil)
    }

    var body: some View {
        let filter = store.drillFilter
        let selectedType = filter.type
        let selectedTypes: Set<DrillType> = selectedType.map { [$0] } ?? []
        let filterBags = allBagFilterOptions(store.drills, store.customPositions, store.sport)
        let activeBag = filter.bagKey.flatMap { key in filterBags.first { $0.key == key } }
        let activeBagKeys: Set<String> = activeBag.map { [$0.key] } ?? []
        let selectedTags = Set(filter.tags.map { $0.lowercased() })
        let activeTagNames = store.allTags.filter { selectedTags.contains($0.lowercased()) }
        let activeTags = Set(activeTagNames)
        let needle = query.trimmingCharacters(in: .whitespaces)
        let members = collection == AllDrills ? nil : store.collection(collection)
        let candidates = store.drills.filter {
            (members?.contains($0.id) ?? true) && (needle.isEmpty || $0.name.localizedCaseInsensitiveContains(needle))
        }
        let visible = filterAndSortDrills(candidates, store.drillSort, selectedTypes, activeTags, activeBagKeys)
        let hasActiveFilter = selectedType != nil || activeBag != nil || !activeTags.isEmpty
        CollectionLibrary(store: store, selected: collection, back: { dismissKeyboard(); back() }, divider: scrolled && !hasActiveFilter,
                          choose: { name in
                              collection = name
                              openId = nil
                          }) {
            if !store.drills.isEmpty {
                SearchField(text: $query, description: "Search drills")
                let active = store.drillSort != .Type || hasActiveFilter
                IconButton(.tune, "Sort and filter drills", tint: active ? palette.secondary : palette.onSurfaceVariant) {
                    sorting = true
                }
            }
        } content: { editCollection in
            if hasActiveFilter {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        if let selectedType {
                            InputChip(label: selectedType.label, icon: drillTypeIcon(selectedType),
                                      removeLabel: "Remove \(selectedType.label)") { setFilter { $0.type = nil } }
                        }
                        if let activeBag {
                            InputChip(label: activeBag.label, bagIcon: true, removeLabel: "Remove \(activeBag.label)") {
                                setFilter { $0.bagKey = nil }
                            }
                        }
                        ForEach(activeTagNames, id: \.self) { tag in
                            InputChip(label: tag, icon: .tag, removeLabel: "Remove tag \(tag)") {
                                setFilter { $0.tags.removeAll { $0.equalsIgnoringCase(tag) } }
                            }
                            .frame(maxWidth: 240)
                        }
                        TextButton("Clear") { store.drillFilter = DrillFilter() }
                    }
                    .padding(.horizontal, 16)
                }
                Divider().overlay(palette.outlineVariant.opacity(0.7))
            }
            ZStack(alignment: .bottom) {
                ScrollViewReader { proxy in
                    ScrollView {
                        LazyVStack(spacing: 10) {
                            if store.drills.isEmpty {
                                Text("No saved drills yet").textStyle(Typo.bodyLarge).foregroundStyle(palette.onSurfaceVariant)
                                    .frame(maxWidth: .infinity, alignment: .leading).padding(.vertical, 24)
                            } else if let members, members.isEmpty {
                                VStack(spacing: 0) {
                                    Text("No drills in this collection").textStyle(Typo.bodyLarge)
                                        .foregroundStyle(palette.onSurfaceVariant)
                                    TextButton("Add drills", action: editCollection)
                                }
                                .frame(maxWidth: .infinity).padding(.vertical, 24)
                            } else if visible.isEmpty {
                                VStack(spacing: 8) {
                                    Text("No matching drills").textStyle(Typo.bodyLarge).foregroundStyle(palette.onSurfaceVariant)
                                    // A search on its own is cleared from its own pill.
                                    if hasActiveFilter { TextButton("Clear filters") { store.drillFilter = DrillFilter() } }
                                }
                                .frame(maxWidth: .infinity).padding(.vertical, 24)
                            }
                            ForEach(visible) { drill in
                                LibraryDrillCard(drill: drill, selected: selected == drill.id, expanded: openId == drill.id,
                                                 inlinePreview: store.inlineDrillPreview,
                                                 toggle: { toggle(drill, proxy) }, edit: { edit(drill) },
                                                 duplicate: { duplicating = drill.id }, start: { start(drill, $0) },
                                                 delete: { deleting = drill.id }, addToTraining: { addingToTraining = drill.id },
                                                 collections: { collecting = drill.id }, arriving: arrivingId == drill.id)
                                    .onGeometryChange(for: CGRect.self) { $0.frame(in: .scrollView(axis: .vertical)) } action: {
                                        places.cards[drill.id] = $0
                                    }
                                    .onDisappear { places.cards[drill.id] = nil }
                                    .id(drill.id)
                            }
                        }
                        .padding(.top, ListGap)
                        .id(ListTop)
                    }
                    // Margins rather than padding in the content, so scrolling to a card stops above the floating button and
                    // does not move the list sideways.
                    .contentMargins(.horizontal, 16, for: .scrollContent)
                    .contentMargins(.bottom, 16 + max(barHeight, keyboardHeight), for: .scrollContent)
                    .scrollDismissesKeyboard(.interactively)
                    .onScrollGeometryChange(for: Bool.self) { $0.contentOffset.y + $0.contentInsets.top > 0 } action: { _, now in
                        scrolled = now
                    }
                    .scrollPosition($position)
                    .opacity(placed ? 1 : 0)
                    .onScrollGeometryChange(for: ScrollGeometry.self) { $0 } action: { _, now in
                        places.height = now.containerSize.height - now.contentInsets.top - now.contentInsets.bottom
                        places.offset = now.contentOffset.y
                        places.maxOffset = max(0, now.contentSize.height - places.height)
                    }
                    .onScrollPhaseChange { _, phase in if phase == .interacting { places.touched = true } }
                    .task(id: focusing) {
                        guard let id = focusing else { return }
                        await settle(on: id, proxy)
                        placed = true
                        if !Task.isCancelled { focusing = nil }
                    }
                    .onChange(of: collection) { _, _ in proxy.scrollTo(ListTop, anchor: .top) }
                    .task(id: arrivingId) {
                        guard let id = arrivingId else { return }
                        // A copy can sort out of view. Wait until the list has placed it, then bring it to the top, or
                        // only as far as needed when part of it already shows.
                        if focusing != id {
                            try? await Task.sleep(for: .milliseconds(CardMillis))
                            withAnimation { proxy.scrollTo(id, anchor: places.shows(id) ? nil : .top) }
                        }
                        // Clear it once it has played, so coming back to this screen does not play it again.
                        try? await Task.sleep(for: .milliseconds(DrillArrivalMillis))
                        arrivingId = nil
                    }
                }
                FloatingBottomAction(seeThrough: false, onHeight: { barHeight = $0 }) {
                    CreateButton(label: "Create drill", action: create, large: true, icon: .add)
                }
                SnackbarView(host: messages).padding(.bottom, barHeight)
            }
            .frame(maxHeight: .infinity)
            .modifier(KeyboardHeightObserver(height: $keyboardHeight))
        }
        .onChange(of: store.sport) { _, _ in collection = AllDrills }
        .sheet(item: $collecting) { id in
            if let drill = store.drills.first(where: { $0.id == id }) {
                DrillCollectionsSheet(store: store, drill: drill) { collecting = nil }
            }
        }
        .sheet(isPresented: $sorting) {
            DrillSortFilterSheet(store: store,
                                 selectedType: selectedType, presentBags: filterBags, activeBag: activeBag, activeTags: activeTags,
                                 tagCounts: tagMatchCounts(candidates, selectedTypes, activeTags, activeBagKeys, store.allTags),
                                 shownCount: visible.count, dismiss: { sorting = false },
                                 toggleTag: toggleTag,
                                 editTag: { editingTag = $0 })
        }
        .materialDialog(item: $editingTag) { tag in
            TagEditDialog(tag: tag, tags: store.allTags, uses: store.tagLibrary.uses(tag), close: { editingTag = nil },
                          save: { name in store.renameTag(tag, name); editingTag = nil },
                          delete: { store.renameTag(tag, ""); editingTag = nil })
        }
        .materialDialog(item: $duplicating) { id in
            if let source = store.drills.first(where: { $0.id == id }) {
                SaveDrillDialog(drill: source, suggested: store.suggestCopyName(source), taken: { store.nameTaken($0, exceptId: "") },
                                showPosition: false, tagLibrary: store.tagLibrary, title: "Copy drill?", confirmLabel: "Copy",
                                close: { duplicating = nil }) { saved in
                    let copy = saved.duplicate(saved.name)
                    store.save(copy)
                    store.revealDrill(copy.id)
                    collection = AllDrills
                    duplicating = nil
                    openId = copy.id
                    arrivingId = copy.id
                }
            }
        }
        .sheet(item: $addingToTraining) { drillId in
            AddToTrainingSheet(trainings: store.trainings, drillId: drillId, dismiss: { addingToTraining = nil },
                               newTraining: {
                                   addingToTraining = nil
                                   namingTrainingFor = drillId
                               },
                               pick: { training in
                                   addingToTraining = nil
                                   addTo(training, drillId)
                               })
        }
        .materialDialog(item: $namingTrainingFor) { drillId in
            TrainingNameDialog(title: "New training", confirmLabel: "Create", suggested: store.suggestTrainingName(),
                               taken: { store.trainingNameTaken($0, exceptId: "") }, close: { namingTrainingFor = nil }) { name in
                namingTrainingFor = nil
                let made = Training(name)
                store.saveTraining(made)
                addTo(made, drillId)
            }
        }
        .materialDialog(item: $deleting) { id in
            if let drill = store.drills.first(where: { $0.id == id }) {
                let uses = store.trainingsUsing(drill.id)
                AlertDialog(title: "Delete this drill?", text: {
                    VStack(alignment: .leading, spacing: 6) {
                        Text(drill.name.ifBlank("Untitled drill"))
                        if uses > 0 { Text("Used in \(uses) \(uses == 1 ? "training" : "trainings").") }
                    }
                }) {
                    DialogDismissButton("Keep drill") { deleting = nil }
                    TextButton("Delete") {
                        store.remove(drill)
                        deleting = nil
                        if openId == drill.id { openId = nil }
                    }
                }
            }
        }
    }

    private func setFilter(_ change: (inout DrillFilter) -> Void) {
        var next = store.drillFilter
        change(&next)
        store.drillFilter = next
    }

    private func toggleTag(_ tag: String) {
        setFilter { filter in
            if let index = filter.tags.firstIndex(where: { $0.equalsIgnoringCase(tag) }) {
                filter.tags.remove(at: index)
            } else {
                filter.tags.append(tag)
            }
        }
    }

    /// Puts a card at the top of the list. One scroll is not enough: it is ignored until the list has a size, and it lands on
    /// a guess until the cards above have been measured. This repeats it until the card stays where it should be.
    private func settle(on id: String, _ proxy: ScrollViewProxy) async {
        places.touched = false
        let start = ContinuousClock.now
        var last: CGFloat?
        var steady = 0
        // Cards above can still change height for a while on a busy device, so it watches for at least a second.
        while !Task.isCancelled, !places.touched, openId == id, start.duration(to: .now) < .seconds(3),
              steady < 4 || start.duration(to: .now) < .seconds(1) {
            if let card = places.cards[id] {
                let y = min(max(0, places.offset + card.minY - ListGap), places.maxOffset)
                if abs(y - places.offset) >= 0.5 { position.scrollTo(y: y) }
            } else {
                proxy.scrollTo(id, anchor: .top)
            }
            try? await Task.sleep(for: .milliseconds(30))
            let now = places.cards[id]?.minY
            // A card near the end of the list cannot reach the top. It counts as placed once it has stopped moving.
            let there = now.map { abs($0 - ListGap) < 1 || start.duration(to: .now) > .milliseconds(700) } ?? false
            if there { placed = true }
            steady = there && now == last ? steady + 1 : 0
            last = now
        }
    }

    private func toggle(_ drill: Drill, _ proxy: ScrollViewProxy) {
        withAnimation(CardAnimation) { openId = openId == drill.id ? nil : drill.id }
        guard openId != nil else { return }
        // Bring the opening card into view once it has grown.
        Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(CardMillis))
            guard openId == drill.id else { return }
            withAnimation { proxy.scrollTo(drill.id) }
        }
    }

    private func addTo(_ training: Training, _ drillId: String) {
        let entry = TrainingEntry(drillId: drillId)
        store.saveTraining(training.with { $0.entries = training.entries + [entry] })
        Task { @MainActor in
            if await messages.showBrief("Added to \(training.name)", action: "Undo", millis: 1800),
               let now = store.training(training.id) {
                store.saveTraining(now.with { $0.entries = now.entries.filter { $0.id != entry.id } })
            }
        }
    }
}

extension String: @retroactive Identifiable {
    public var id: String { self }
}

/// Material's InputChip, selected: an active filter with a close mark.
private struct InputChip: View {
    let label: String
    var icon: AppIcon? = nil
    var bagIcon = false
    let removeLabel: String
    let remove: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        Button(action: remove) {
            HStack(spacing: 8) {
                if bagIcon { BagIcon(width: 12, height: 15) }
                else if let icon { Icon(icon, size: 16).foregroundStyle(palette.secondary) }
                Text(label).textStyle(Typo.labelLarge.with { $0.size = 14; $0.weight = .medium }).lineLimit(1)
                    .foregroundStyle(palette.onSecondaryContainer)
                Icon(.close, size: 16).foregroundStyle(palette.secondary)
            }
            .padding(.horizontal, 8)
            .frame(height: 32)
            .background(Capsule().fill(palette.secondaryContainer))
            .overlay(Capsule().strokeBorder(palette.secondary, lineWidth: 1.5))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(removeLabel)
    }
}

/// Material's segmented button row, in the app's secondary colours.
struct SegmentedRow<Option: Hashable>: View {
    let options: [Option]
    let selected: Option
    let label: (Option) -> String
    /// Four or more choices: a smaller label that shortens instead of widening the row.
    var compact = false
    let choose: (Option) -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        HStack(spacing: 0) {
            ForEach(Array(options.enumerated()), id: \.offset) { index, option in
                let chosen = option == selected
                Button { choose(option) } label: {
                    HStack(spacing: 4) {
                        if chosen && !compact { Icon(.check, size: 16) }
                        if compact {
                            Text(label(option)).textStyle(Typo.labelMedium).lineLimit(1).truncationMode(.tail)
                                .padding(.horizontal, 4)
                        } else {
                            Text(label(option)).textStyle(Typo.titleSmall).lineLimit(1).fixedSize()
                        }
                    }
                    .foregroundStyle(chosen ? palette.onSecondaryContainer : palette.onSurfaceVariant)
                    .frame(maxWidth: .infinity, minHeight: 40)
                    .background(chosen ? palette.secondaryContainer : palette.surface)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(chosen ? .isSelected : [])
                if index < options.count - 1 { Rectangle().fill(palette.outlineVariant).frame(width: 1) }
            }
        }
        .clipShape(Capsule())
        .overlay(Capsule().strokeBorder(palette.outlineVariant, lineWidth: 1))
        .fixedSize(horizontal: false, vertical: true)
    }
}

private let TagSearchFrom = 12

private struct DrillSortFilterSheet: View {
    let store: AdvancedStore
    let selectedType: DrillType?
    let presentBags: [BagFilterOption]
    let activeBag: BagFilterOption?
    let activeTags: Set<String>
    let tagCounts: [String: Int]
    let shownCount: Int
    let dismiss: () -> Void
    let toggleTag: (String) -> Void
    let editTag: (String) -> Void
    @State private var tagQuery = ""
    @Environment(\.palette) private var palette

    var body: some View {
        let sport = store.sport
        let filtered = selectedType != nil || activeBag != nil || !activeTags.isEmpty
        VStack(spacing: 0) {
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    HStack {
                        Text("Sort & filter").textStyle(Typo.headlineSmall).accessibilityAddTraits(.isHeader)
                        Spacer()
                        if filtered { TextButton("Clear filters") { store.drillFilter = DrillFilter() } }
                    }
                    .frame(minHeight: 48).padding(.horizontal, 24).padding(.top, 16)
                    Spacer().frame(height: 12)
                    heading("Sort")
                    SegmentedRow(options: DrillSort.allCases, selected: store.drillSort, label: \.label, choose: store.chooseDrillSort)
                        .padding(.horizontal, 16)
                    Spacer().frame(height: 16)
                    heading("Type")
                    SegmentedRow(options: [nil] + DrillType.allCases.map(Optional.some), selected: selectedType,
                                 label: { $0?.label ?? "All" }, compact: true) { type in
                        store.drillFilter = store.drillFilter.with { $0.type = type }
                    }
                    .padding(.horizontal, 16)
                    Spacer().frame(height: 16)
                    bagSection(sport)
                    if !store.allTags.isEmpty {
                        Spacer().frame(height: 16)
                        heading("Tags")
                        if store.allTags.count > TagSearchFrom {
                            TagSearchField(query: $tagQuery, placeholder: "Search tags").padding(.horizontal, 16).padding(.top, 2)
                        }
                        let typed = normalizeTag(tagQuery)
                        let countWidth = textWidth("00", NumberStyle.tagCount)
                        FlowLayout(spacing: 6, lineSpacing: 8) {
                            ForEach(store.allTags.filter { typed.isEmpty || $0.localizedCaseInsensitiveContains(typed) }, id: \.self) { tag in
                                let chosen = activeTags.contains(tag)
                                let count = tagCounts[tag] ?? 0
                                TagChip(tag: tag, selected: chosen, onClick: { toggleTag(tag) }, onLongClick: { editTag(tag) },
                                        count: count, countWidth: countWidth)
                            }
                        }
                        .padding(.horizontal, 16).padding(.vertical, 8)
                    }
                    Spacer().frame(height: 14)
                }
            }
            Divider().overlay(palette.outlineVariant.opacity(0.7))
            BottomAction {
                PrimaryButton(label: shownCount == 1 ? "Show 1 drill" : "Show \(shownCount) drills",
                              action: dismiss, enabled: shownCount > 0)
            }
            Spacer().frame(height: 16)
        }
        .foregroundStyle(palette.onSurface)
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .presentationBackground(palette.surface)
    }

    private func heading(_ text: String) -> some View {
        Text(text).textStyle(Typo.titleSmall).foregroundStyle(palette.onSurfaceVariant)
            .padding(.horizontal, 24).padding(.bottom, 8)
    }

    @ViewBuilder private func bagSection(_ sport: Sport) -> some View {
        let centred = Set(centredBagPositions(sport))
        let offCentre = presentBags.filter { $0.builtIn.map { !centred.contains($0) } ?? false }
        let custom = presentBags.filter { $0.customBag != nil }
        let activeCentred = activeBag?.builtIn.flatMap { centred.contains($0) ? $0 : nil }
        let activeCustom = activeBag?.customBag != nil ? activeBag : nil
        let choose: (String?) -> Void = { key in store.drillFilter = store.drillFilter.with { $0.bagKey = key } }
        HStack {
            Text("Bag position").textStyle(Typo.titleSmall).foregroundStyle(palette.onSurfaceVariant)
            Spacer()
            HStack(spacing: 6) {
                BagIcon(width: 12, height: 15)
                Text(activeBag?.label ?? "All").textStyle(Typo.titleSmall)
                    .foregroundStyle(activeBag != nil ? palette.secondary : palette.onSurface)
            }
        }
        .padding(.horizontal, 24)
        Spacer().frame(height: 8)
        SideViewBagPicker(sport: sport, selected: activeCentred) { position in
            let key = "builtin:\(position.name)"
            choose(activeBag?.key == key ? nil : key)
        }
        .frame(height: 68).padding(.horizontal, 24)
        Spacer().frame(height: 6)
        FlowLayout(spacing: 8, lineSpacing: 8) {
            FilterChip(label: "All", selected: activeBag == nil, action: { choose(nil) }) { BagIcon(width: 12, height: 15) }
            ForEach(offCentre, id: \.key) { option in
                let chosen = activeBag?.key == option.key
                FilterChip(label: option.label, selected: chosen, action: { choose(chosen ? nil : option.key) }) {
                    BagIcon(width: 12, height: 15)
                }
            }
            if !custom.isEmpty {
                Menu {
                    ForEach(custom, id: \.key) { option in
                        let chosen = activeBag?.key == option.key
                        Button { choose(chosen ? nil : option.key) } label: {
                            if chosen { Label(option.label, systemImage: "checkmark") } else { Text(option.label) }
                            if let bag = option.customBag { Text(bag.compactSummaryText) }
                        }
                    }
                } label: {
                    HStack(spacing: 6) {
                        BagIcon(width: 12, height: 15)
                        Text(activeCustom?.label ?? "Custom").textStyle(Typo.labelLarge.with { $0.size = 14; $0.weight = .medium })
                        Icon(.dropDown, size: 18)
                    }
                    .foregroundStyle(activeCustom != nil ? palette.onPrimaryContainer : palette.onSurfaceVariant)
                    .padding(.leading, 8).padding(.trailing, 8)
                    .frame(height: 32)
                    .background(RoundedRectangle(cornerRadius: Radius.extraSmall)
                        .fill(activeCustom != nil ? palette.primaryContainer : palette.surface))
                    .overlay(RoundedRectangle(cornerRadius: Radius.extraSmall)
                        .strokeBorder(activeCustom != nil ? palette.primary : palette.outlineVariant, lineWidth: activeCustom != nil ? 1.5 : 1))
                }
            }
        }
        .padding(.horizontal, 24)
    }
}

/// Chooses which kind of drill to create.
struct DrillTypeSheet: View {
    let sequenceDraft: Bool
    let randomDraft: Bool
    let dismiss: () -> Void
    let sequence: () -> Void
    let randomized: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("Create drill").textStyle(Typo.headlineSmall).accessibilityAddTraits(.isHeader)
                .padding(.horizontal, 24).padding(.top, 24)
            Spacer().frame(height: 12)
            row("Sequence", .numberedList, sequenceDraft, sequence)
            Divider().overlay(palette.outlineVariant).padding(.leading, 66).padding(.trailing, 24)
            row("Dynamic", .shuffle, randomDraft, randomized)
            Spacer().frame(height: 12)
        }
        .foregroundStyle(palette.onSurface)
        .presentationDetents([.height(240)])
        .presentationDragIndicator(.visible)
        .presentationBackground(palette.surface)
    }

    private func row(_ label: String, _ icon: AppIcon, _ hasDraft: Bool, _ open: @escaping () -> Void) -> some View {
        Button(action: open) {
            HStack(spacing: 18) {
                Icon(icon).foregroundStyle(palette.secondary)
                VStack(alignment: .leading, spacing: 0) {
                    Text(label).textStyle(Typo.titleMedium)
                    if hasDraft { Caption("Continue draft") }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                Icon(.chevronRight).foregroundStyle(palette.onSurfaceVariant)
            }
            .padding(.horizontal, 24).padding(.vertical, 8)
            .frame(minHeight: 68)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}
