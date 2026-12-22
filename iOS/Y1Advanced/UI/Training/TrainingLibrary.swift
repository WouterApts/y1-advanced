import SwiftUI

private let CardGap: CGFloat = 12
private let TagRowHeight: CGFloat = 20
private let TagRowGap: CGFloat = 5
private let NameTagGap: CGFloat = 6
private let BookmarkWidth: CGFloat = 38
private let BookmarkHeight: CGFloat = 60

/// The Training screen: the built-in and the user's own trainings as picture cards.
struct TrainingsScreen: View {
    let store: AdvancedStore
    let selected: String
    let arrivingId: String?
    let back: () -> Void
    let open: (Training) -> Void
    let create: (String) -> Void
    let history: () -> Void
    @State private var naming = false
    @State private var copyingId: String?
    @State private var renamingId: String?
    @State private var coveringId: String?
    @State private var deletingId: String?
    @State private var arriving: String?
    @State private var query = ""
    @State private var searchOpen = false
    @State private var barHeight: CGFloat = 0
    @State private var keyboardHeight: CGFloat = 0
    @State private var scrolled = false
    @State private var gridWidth: CGFloat = 0
    @State private var loaded = false
    @Environment(\.palette) private var palette

    var body: some View {
        let needle = query.trimmingCharacters(in: .whitespaces)
        let matches = { (t: Training) in needle.isEmpty || t.name.localizedCaseInsensitiveContains(needle) }
        let own = store.trainings.filter(matches)
        let builtIn = store.builtInTrainings.filter(matches)
        // Card names are measured once from the grid width, so each row has its final height from the first frame.
        let titleWidth = max(1, (gridWidth - 32 - CardGap) / 2 - 24)
        VStack(spacing: 0) {
            PageTitle(title: "Training", back: { dismissKeyboard(); back() }, actionGap: 8, fixedTitle: true) {
                SearchField(text: $query, description: "Search trainings") { searchOpen = $0 }
                HistoryButton(compact: searchOpen, open: history)
            }
            .headerBand(showDivider: scrolled)
            ZStack(alignment: .bottom) {
                ScrollViewReader { proxy in
                    ScrollView {
                        LazyVGrid(columns: [GridItem(.flexible(), spacing: CardGap), GridItem(.flexible(), spacing: CardGap)],
                                  alignment: .leading, spacing: CardGap) {
                            Section { cards(builtIn, titleWidth: titleWidth) }
                            // The user's own trainings follow the built-ins and a line between them.
                            Section {
                                cards(own, titleWidth: titleWidth)
                            } header: {
                                VStack(spacing: 0) {
                                    if !builtIn.isEmpty && (needle.isEmpty || !own.isEmpty) {
                                        Divider().overlay(palette.outlineVariant).padding(.horizontal, 4).padding(.vertical, 2)
                                    }
                                    if !needle.isEmpty && own.isEmpty && builtIn.isEmpty { EmptyLine(text: "No trainings match") }
                                }
                            }
                        }
                        .padding(.top, 8)
                    }
                    // Margins rather than padding in the content, so scrolling to a card stops above the floating button and
                    // does not move the list sideways.
                    .contentMargins(.horizontal, 16, for: .scrollContent)
                    .contentMargins(.bottom, 16 + max(barHeight, keyboardHeight), for: .scrollContent)
                    .scrollDismissesKeyboard(.interactively)
                    .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { gridWidth = $0 }
                    .onScrollGeometryChange(for: Bool.self) { $0.contentOffset.y + $0.contentInsets.top > 0 } action: { _, now in
                        scrolled = now
                    }
                    .onAppear {
                        guard !loaded else { return }
                        loaded = true
                        arriving = arrivingId
                    }
                    .task(id: arriving) {
                        guard let id = arriving else { return }
                        withAnimation { proxy.scrollTo(id) }
                        // Clear it once it has played, so coming back to this screen does not play it again.
                        try? await Task.sleep(for: .milliseconds(DrillArrivalMillis))
                        arriving = nil
                    }
                }
                FloatingBottomAction(onHeight: { barHeight = $0 }) {
                    CreateButton(label: "Create training", action: { naming = true }, large: true, icon: .add)
                }
            }
            .frame(maxHeight: .infinity)
        }
        .modifier(KeyboardHeightObserver(height: $keyboardHeight))
        .materialDialog(isPresented: $naming) {
            TrainingNameDialog(title: "New training", confirmLabel: "Create", suggested: store.suggestTrainingName(),
                               taken: { store.trainingNameTaken($0, exceptId: "") }, close: { naming = false }) { name in
                naming = false
                create(name)
            }
        }
        .materialDialog(item: $renamingId) { id in
            if let training = store.trainings.first(where: { $0.id == id }) {
                TrainingNameDialog(title: "Rename training", confirmLabel: "Save", suggested: training.name,
                                   taken: { store.trainingNameTaken($0, exceptId: training.id) }, close: { renamingId = nil }) { name in
                    renamingId = nil
                    store.saveTraining(training.with { $0.name = name })
                }
            }
        }
        .sheet(item: $coveringId) { id in
            if let training = store.trainings.first(where: { $0.id == id }) {
                CoverSheet(training: training, sport: store.sport, dismiss: { coveringId = nil }) { cover in
                    coveringId = nil
                    store.setTrainingCover(training, cover)
                }
            }
        }
        .materialDialog(item: $copyingId) { id in
            if let source = (store.builtInTrainings + store.trainings).first(where: { $0.id == id }) {
                TrainingNameDialog(title: "Copy training?", confirmLabel: "Copy", suggested: store.suggestTrainingCopyName(source),
                                   taken: { store.trainingNameTaken($0, exceptId: "") }, close: { copyingId = nil }) { name in
                    copyingId = nil
                    arriving = store.copyTraining(source, name).id
                }
            }
        }
        .materialDialog(item: $deletingId) { id in
            if let training = store.trainings.first(where: { $0.id == id }) {
                AlertDialog(title: "Delete this training?", text: { Text(training.name) }) {
                    DialogDismissButton("Keep training") { deletingId = nil }
                    TextButton("Delete") {
                        deletingId = nil
                        if store.outing?.trainingId == training.id { _ = store.endOuting(epochMillis()) }
                        withAnimation(DeleteAnimation) { store.removeTraining(training) }
                    }
                }
            }
        }
    }

    @ViewBuilder private func cards(_ list: [Training], titleWidth: CGFloat) -> some View {
        ForEach(Array(list.enumerated()), id: \.element.id) { i, training in
            let items = store.itemsOf(training)
            let partner = i ^ 1 < list.count ? list[i ^ 1] : nil
            let lines = ([training] + (partner.map { [$0] } ?? [])).map { fitName($0.name, titleWidth).lines }.max() ?? 1
            TrainingCard(training: training, items: items, selected: training.id == selected, sport: store.sport,
                         rowLines: lines, nameStyle: fitName(training.name, titleWidth).style,
                         progress: store.placeIn(training, items), arriving: arriving == training.id,
                         copy: { copyingId = training.id },
                         rename: store.isBuiltInTraining(training.id) ? nil : { renamingId = training.id },
                         cover: store.isBuiltInTraining(training.id) ? nil : { coveringId = training.id },
                         delete: store.isBuiltInTraining(training.id) ? nil : { deletingId = training.id }) { open(training) }
                .id(training.id)
        }
    }

    private func fitName(_ name: String, _ width: CGFloat) -> (style: TextStyle, lines: Int) {
        // Before the grid has a width there is nothing to fit to.
        guard gridWidth > 0 else { return (Typo.drillNames.last!, 2) }
        let style = Typo.drillNames.first { !measureText(name, $0, width: width, maxLines: 2).overflow } ?? Typo.drillNames.last!
        return (style, measureText(name, style, width: width, maxLines: 2).lineCount.clamped(1, 2))
    }
}

private struct HistoryButton: View {
    let compact: Bool
    let open: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        // No fill, like the search icon beside it. The outline keeps it reading as a button.
        Button(action: open) {
            HStack(spacing: 6) {
                Icon(.history, size: 22).foregroundStyle(palette.onSurfaceVariant)
                if !compact { Text("History").textStyle(Typo.labelLarge).lineLimit(1) }
            }
            .foregroundStyle(palette.onSurface)
            .padding(.horizontal, compact ? 10 : 14)
            .frame(height: 44)
            .fixedSize(horizontal: true, vertical: false)
            // The label leaves inside the outline, as Android's does, instead of sliding out over the edge.
            .clipShape(Capsule())
            .overlay(Capsule().strokeBorder(palette.outlineVariant, lineWidth: 1))
            .contentShape(Capsule())
        }
        .buttonStyle(PressScaleStyle())
        .padding(.horizontal, 4)
        // The same movement as the search field beside it.
        .animation(.easeOut(duration: 0.22), value: compact)
        .accessibilityLabel("History")
    }
}

private struct EmptyLine: View {
    let text: String
    @Environment(\.palette) private var palette

    var body: some View {
        Text(text).textStyle(Typo.bodyLarge).foregroundStyle(palette.onSurfaceVariant)
            .frame(maxWidth: .infinity, alignment: .leading).padding(.vertical, 8)
    }
}

/// A card that has just been made washes in the secondary colour, lifts a little and settles.
struct ArrivalEffect<S: InsettableShape>: ViewModifier {
    let arriving: Bool
    let shape: S
    @State private var arrival: Double = 0
    @State private var lift: CGFloat = 0
    @Environment(\.palette) private var palette

    func body(content: Content) -> some View {
        content
            .overlay(shape.strokeBorder(palette.secondary.opacity(arrival), lineWidth: 2))
            .offset(y: lift)
            .modifier(ArrivalTimeline(arriving: arriving, arrival: $arrival, lift: $lift))
    }
}

/// Plays a new card's arrival once: `arrival` holds at 1 and then fades, and `lift` bobs the card. The list may name the
/// new card only after the card has appeared, so this also starts when `arriving` turns true later.
struct ArrivalTimeline: ViewModifier {
    let arriving: Bool
    @Binding var arrival: Double
    @Binding var lift: CGFloat
    @State private var arrived = false

    func body(content: Content) -> some View {
        content.onChange(of: arriving, initial: true) { _, now in
            guard now, !arrived else { return }
            arrived = true
            arrival = 1
            // The fade starts in a later update. In this one, SwiftUI would only see the value end at 0 and draw nothing.
            Task { @MainActor in
                try? await Task.sleep(for: .milliseconds(260))
                withAnimation(.easeOut(duration: 0.17)) { lift = -4 }
                try? await Task.sleep(for: .milliseconds(170))
                withAnimation(.easeIn(duration: 0.27)) { lift = 0 }
                try? await Task.sleep(for: .milliseconds(ArrivalHold - 260 - 170))
                withAnimation(.timingCurve(0, 0, 0.2, 1, duration: Double(ArrivalFade) / 1000)) { arrival = 0 }
            }
        }
    }
}

private struct TrainingCard: View {
    let training: Training
    let items: [TrainingItem]
    let selected: Bool
    let sport: Sport
    var rowLines = 2
    var nameStyle = Typo.drillNames[0]
    var progress: TrainingPlace? = nil
    var arriving = false
    var copy: (() -> Void)? = nil
    var rename: (() -> Void)? = nil
    var cover: (() -> Void)? = nil
    var delete: (() -> Void)? = nil
    let open: () -> Void
    @State private var press = CardPressState()
    @State private var menu = false
    @Environment(\.palette) private var palette

    var body: some View {
        let tags = rankTags(items)
        let active = selected || progress != nil
        // Heights follow the font size, so large text still fits.
        let nameHeight = Typo.drillNames[0].lineHeight * CGFloat(rowLines)
        let tagRow = max(TagRowHeight, Typo.labelSmall.lineHeight + 6)
        let shape = RoundedRectangle(cornerRadius: Radius.large, style: .continuous)
        // Lifting the finger after a long press must not also open the training behind the dialog.
        Button { if !menu { press.performTap(open) } } label: {
            VStack(alignment: .leading, spacing: 0) {
                ZStack(alignment: .topLeading) {
                    TrainingCoverImage(cover: training.cover, sport: sport)
                    DrillCountBookmark(count: items.count).padding(.leading, 12)
                    if let progress {
                        CoverProgressPill(count: items.count, place: progress)
                            .padding(.horizontal, 8).padding(.bottom, 8)
                            .frame(maxHeight: .infinity, alignment: .bottom)
                    }
                }
                .aspectRatio(CoverAspect, contentMode: .fit)
                .clipped()
                VStack(alignment: .leading, spacing: 0) {
                    Text(training.name).textStyle(nameStyle).lineLimit(2).truncationMode(.tail)
                    Spacer().frame(height: NameTagGap)
                    RankedTags(tags: tags, rowHeight: tagRow)
                }
                .frame(height: nameHeight + NameTagGap + tagRow * 3 + TagRowGap * 2, alignment: .top)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(EdgeInsets(top: 10, leading: 12, bottom: 12, trailing: 12))
            }
            .foregroundStyle(palette.onSurface)
            .background(palette.surface)
            .clipShape(shape)
            .overlay(shape.strokeBorder(active ? palette.primary : palette.outlineVariant, lineWidth: active ? 1.5 : 1))
            .contentShape(shape)
        }
        .buttonStyle(CardPressTracker(press: press))
        .geometryGroup()
        .scaleEffect(press.pressed ? 0.97 : 1)
        .animation(.timingCurve(0.4, 0, 0.2, 1, duration: press.pressed ? 0.065 : 0.1), value: press.pressed)
        .modifier(ArrivalEffect(arriving: arriving, shape: shape))
        .gesture(ScrollSafeLongPress {
            press.reset()
            menu = true
        })
        .accessibilityAction(named: "More actions") { menu = true }
        .cardActions(isPresented: $menu, name: training.name, section: "Training", [
            rename.map { CardAction(label: "Rename", icon: .edit, run: $0) },
            cover.map { CardAction(label: "Cover", icon: .image, run: $0) },
            copy.map { CardAction(label: "Copy", icon: .copy, run: $0) },
            delete.map { CardAction(label: "Delete", icon: .trash, destructive: true, run: $0) },
        ].compactMap { $0 })
        .onDisappear { press.reset() }
        .accessibilityValue(progress.map { "In progress, drill \($0.current + 1) of \(items.count)" }
                            ?? (selected ? "Selected for training" : ""))
    }
}

private struct CoverProgressPill: View {
    let count: Int
    let place: TrainingPlace
    @Environment(\.palette) private var palette

    var body: some View {
        let played = place.done.count
        HStack(spacing: 7) {
            TrainingProgressBar(size: count, current: place.current, done: place.done, doneColor: palette.coverProgressDone,
                                currentColor: palette.coverProgressCurrent, trackColor: palette.coverProgressTrack)
                .frame(maxWidth: .infinity)
            Text("\(place.current + 1)/\(count)").textStyle(NumberStyle.badge).foregroundStyle(palette.onCoverBadge).lineLimit(1)
        }
        .padding(.horizontal, 9).padding(.vertical, 4)
        .background(Capsule().fill(palette.coverBadge).shadow(color: .black.opacity(0.2), radius: 2, y: 1))
        .overlay(Capsule().strokeBorder(palette.coverBadgeRim, lineWidth: 1))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Drill \(place.current + 1) of \(count)" + (played > 0 ? ", \(played) played" : ""))
    }
}

private struct DrillCountBookmark: View {
    let count: Int
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(spacing: 0) {
            Text("\(count)").textStyle(NumberStyle.pill).lineLimit(1)
            Text(count == 1 ? "drill" : "drills").textStyle(Typo.bookmarkLabel).lineLimit(1)
        }
        .foregroundStyle(palette.onCoverBadge)
        .padding(EdgeInsets(top: 10, leading: 4, bottom: 16, trailing: 4))
        .frame(minWidth: BookmarkWidth, minHeight: BookmarkHeight, alignment: .top)
        .background {
            GeometryReader { geo in
                let size = geo.size
                let inset: CGFloat = 1.5
                ZStack {
                    BookmarkShape().fill(palette.coverBadge).shadow(color: .black.opacity(0.25), radius: 3, y: 1)
                    Path { p in
                        p.move(to: CGPoint(x: inset, y: 0))
                        p.addLine(to: CGPoint(x: inset, y: size.height - inset * 1.8))
                        p.addLine(to: CGPoint(x: size.width / 2, y: size.height * 0.8 - inset * 1.15))
                        p.addLine(to: CGPoint(x: size.width - inset, y: size.height - inset * 1.8))
                        p.addLine(to: CGPoint(x: size.width - inset, y: 0))
                    }
                    .stroke(palette.coverBadgeRim, lineWidth: 1)
                }
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(count == 1 ? "1 drill" : "\(count) drills")
    }
}

private struct RankedTags: View {
    let tags: [TagCount]
    let rowHeight: CGFloat

    var body: some View {
        VStack(alignment: .leading, spacing: TagRowGap) {
            ForEach(Array(tags.prefix(3).enumerated()), id: \.offset) { _, tag in
                TrainingTagPill(tag: tag.tag).frame(height: rowHeight)
            }
        }
        .frame(height: rowHeight * 3 + TagRowGap * 2, alignment: .top)
    }
}

private struct TrainingTagPill: View {
    let tag: String
    @Environment(\.palette) private var palette

    var body: some View {
        Text(tag).textStyle(Typo.labelSmall).foregroundStyle(palette.onSurfaceVariant).lineLimit(1).truncationMode(.tail)
            .padding(.horizontal, 8)
            .frame(maxHeight: .infinity)
            .background(RoundedRectangle(cornerRadius: Radius.extraSmall).fill(palette.surfaceContainerHigh))
    }
}
