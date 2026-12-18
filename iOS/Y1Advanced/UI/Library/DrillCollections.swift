import SwiftUI

/// The collections tip waits until there are enough saved drills to be worth organising.
private let collectionTipDrills = 3

private func collectionIcon(_ name: String) -> AppIcon {
    switch name {
    case AllDrills: .gridView
    case Favourites: .star
    default: .folder
    }
}

/// My Drills with its collections: the title opens a menu of All drills, Favourites and the user's collections. The
/// first visit with at least three saved drills explains it with a tip. `content` gets a way to edit the chosen collection.
struct CollectionLibrary<Actions: View, Content: View>: View {
    let store: AdvancedStore
    let selected: String
    let back: () -> Void
    let divider: Bool
    let choose: (String) -> Void
    @ViewBuilder let actions: () -> Actions
    @ViewBuilder let content: (_ edit: @escaping () -> Void) -> Content
    @State private var menu = false
    @State private var adding = false
    @State private var editing = false
    @State private var target: CGRect?
    @State private var titleBottom: CGFloat = 58

    var body: some View {
        let groups = [AllDrills] + store.collectionNames
        ZStack(alignment: .topLeading) {
            VStack(spacing: 0) {
                CollectionTitle(current: selected, back: back, open: open, onFrame: { target = $0.insetBy(dx: -6, dy: -6) },
                                actions: actions)
                    .onGeometryChange(for: CGRect.self) { $0.frame(in: .named("collections")) } action: { bounds in
                        titleBottom = bounds.maxY
                    }
                    .headerBand(showDivider: divider)
                content { editing = true }
            }
            .accessibilityHidden(showsTip)
            if menu {
                Color.black.opacity(0.001).ignoresSafeArea()
                    .onTapGesture { menu = false }
                    .accessibilityAction(named: "Close") { menu = false }
                CollectionMenu(groups: groups, current: selected, choose: { name in
                    menu = false
                    choose(name)
                }, add: { menu = false; adding = true }, edit: { menu = false; editing = true })
                .padding(.leading, 48)
                .offset(y: titleBottom - 6)
                .transition(.opacity.combined(with: .scale(scale: 0.92, anchor: .topLeading)))
            }
            if showsTip, let target {
                FeatureTip(target: target, title: "Organise drills into collections",
                           message: "Tap My Drills, then New collection. Long-press any drill to add it to a collection.",
                           action: "Open collections", open: open, done: store.markCollectionTipSeen)
            }
        }
        .coordinateSpace(.named("collections"))
        .animation(.easeOut(duration: 0.15), value: menu)
        .backHandler(enabled: menu || showsTip) {
            if menu { menu = false } else { store.markCollectionTipSeen() }
        }
        .materialDialog(isPresented: Binding(get: { adding || editing }, set: { if !$0 { adding = false; editing = false } })) {
            CollectionEditor(store: store, original: editing ? selected : nil, close: { adding = false; editing = false },
                             selected: choose)
        }
    }

    private var showsTip: Bool { !store.collectionTipSeen && store.drills.count >= collectionTipDrills }

    private func open() {
        if !store.collectionTipSeen { store.markCollectionTipSeen() }
        menu = true
    }
}

/// The page title, whose name is the menu's button: My Drills, or My Drills over the chosen collection.
private struct CollectionTitle<Actions: View>: View {
    let current: String
    let back: () -> Void
    let open: () -> Void
    /// Where the menu's button is, for the first visit's tip.
    let onFrame: (CGRect) -> Void
    @ViewBuilder let actions: () -> Actions
    @Environment(\.palette) private var palette

    var body: some View {
        HStack(spacing: 0) {
            IconButton(.arrowBack, "Back", action: back)
            ViewThatFits(in: .horizontal) {
                label(compact: false)
                label(compact: true)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            actions()
        }
        .padding(.trailing, 12)
        .frame(minHeight: 58)
    }

    private func label(compact: Bool) -> some View {
        Button(action: open) {
            VStack(alignment: .leading, spacing: 0) {
                if current != AllDrills {
                    Text("My Drills").textStyle(Typo.labelSmall).foregroundStyle(palette.onSurfaceVariant)
                }
                HStack(spacing: 0) {
                    if current != AllDrills {
                        Icon(collectionIcon(current), size: compact ? 15 : 20).foregroundStyle(palette.secondary)
                        Spacer().frame(width: compact ? 3 : 5)
                    }
                    Text(current == AllDrills ? "My Drills" : current)
                        .textStyle(compact ? Typo.labelMedium : Typo.headlineSmall)
                        .foregroundStyle(palette.onSurface)
                        .lineLimit(1)
                        .minimumScaleFactor(compact ? 0.75 : 1)
                        .truncationMode(.tail)
                    Icon(.dropDown, size: 20).foregroundStyle(palette.secondary)
                }
            }
            .padding(.vertical, 4)
            .contentShape(RoundedRectangle(cornerRadius: Radius.small))
        }
        .buttonStyle(.plain)
        .onGeometryChange(for: CGRect.self) { $0.frame(in: .named("collections")) } action: { onFrame($0) }
        .accessibilityLabel(current == AllDrills ? "My Drills" : "My Drills, \(current)")
        .accessibilityHint("Choose collection")
    }
}

/// The menu under the title: every collection, then Edit collection and New collection.
private struct CollectionMenu: View {
    let groups: [String]
    let current: String
    let choose: (String) -> Void
    let add: () -> Void
    let edit: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(groups, id: \.self) { name in
                let selected = current == name
                let ink = selected ? palette.secondary : palette.onSurfaceVariant
                row(action: { choose(name) }) {
                    Icon(collectionIcon(name)).foregroundStyle(ink)
                    Text(name).textStyle(Typo.titleMedium).foregroundStyle(ink).lineLimit(1)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    if selected { Icon(.check).foregroundStyle(ink) }
                }
                .accessibilityAddTraits(selected ? .isSelected : [])
            }
            Divider().overlay(palette.outlineVariant).padding(.vertical, 4)
            if current != AllDrills {
                row(action: edit) {
                    Icon(.edit).foregroundStyle(palette.onSurfaceVariant)
                    Text("Edit collection").textStyle(Typo.bodyLarge).foregroundStyle(palette.onSurface)
                    Spacer(minLength: 0)
                }
            }
            row(action: add) {
                Icon(.add).foregroundStyle(palette.secondary)
                Text("New collection").textStyle(Typo.bodyLarge).foregroundStyle(palette.secondary)
                Spacer(minLength: 0)
            }
        }
        .padding(.vertical, 8)
        .frame(width: 235)
        .background(RoundedRectangle(cornerRadius: Radius.medium).fill(palette.surface)
            .shadow(color: .black.opacity(0.18), radius: 8, y: 3))
    }

    private func row<Label: View>(action: @escaping () -> Void, @ViewBuilder label: () -> Label) -> some View {
        Button(action: action) {
            HStack(spacing: 12) { label() }
                .padding(.horizontal, 12)
                .frame(minHeight: 48)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// Creates or edits a collection: its name and its drills. Favourites keeps its name. With `initialDrill` it creates a
/// collection holding that drill.
struct CollectionEditor: View {
    let store: AdvancedStore
    var original: String? = nil
    let close: () -> Void
    let selected: (String) -> Void
    var initialDrill: Drill? = nil
    @State private var name: String
    @State private var ids: Set<String>
    @State private var deleting = false
    @Environment(\.palette) private var palette

    init(store: AdvancedStore, original: String? = nil, close: @escaping () -> Void, selected: @escaping (String) -> Void,
         initialDrill: Drill? = nil) {
        self.store = store; self.original = original; self.close = close; self.selected = selected
        self.initialDrill = initialDrill
        _name = State(initialValue: original ?? "")
        _ids = State(initialValue: original.flatMap { store.collection($0) } ?? Set([initialDrill?.id].compactMap { $0 }))
    }

    var body: some View {
        let clean = name.trimmingCharacters(in: .whitespaces)
        let taken = store.collectionNameTaken(clean, except: original)
        let favourite = original == Favourites
        if deleting, let original {
            AlertDialog(title: "Delete “\(original)”?", container: palette.surface, text: { Text("Your drills will stay in My Drills.") }) {
                DialogDismissButton("Keep collection") { deleting = false }
                TextButton("Delete") {
                    store.removeCollection(original)
                    close()
                    selected(AllDrills)
                }
            }
        } else {
            VStack(alignment: .leading, spacing: 0) {
                HStack {
                    Text(original == nil ? "New collection" : favourite ? Favourites : "Edit collection")
                        .textStyle(Typo.headlineSmall).foregroundStyle(palette.onSurface)
                        .accessibilityAddTraits(.isHeader)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    if original != nil && !favourite {
                        IconButton(.trash, "Delete collection", tint: palette.onSurfaceVariant) { deleting = true }
                    }
                }
                .padding(.bottom, 16)
                if !favourite {
                    OutlinedTextField(label: "Collection name", text: $name, isError: taken,
                                      supporting: taken ? "This name is already in use." : nil, autofocus: original == nil)
                }
                if let initialDrill {
                    Text(initialDrill.name).textStyle(Typo.bodyMedium).foregroundStyle(palette.onSurfaceVariant).padding(.top, 12)
                } else if !store.drills.isEmpty {
                    Text("Drills · \(ids.count)").textStyle(Typo.titleMedium).foregroundStyle(palette.onSurface)
                        .padding(.top, 14).padding(.bottom, 4)
                    ScrollView {
                        LazyVStack(spacing: 0) {
                            ForEach(store.drills) { drill in
                                CheckRow(label: drill.name.ifBlank("Untitled drill"), checked: ids.contains(drill.id)) { on in
                                    if on { ids.insert(drill.id) } else { ids.remove(drill.id) }
                                }
                            }
                        }
                    }
                    .frame(maxHeight: 320)
                    .fixedSize(horizontal: false, vertical: true)
                }
                HStack(spacing: 8) {
                    Spacer(minLength: 0)
                    DialogDismissButton("Cancel", action: close)
                    FilledButton(original == nil ? "Create" : "Save", enabled: !clean.isEmpty && !taken) {
                        store.saveCollection(clean, ids, original: original)
                        close()
                        selected(clean)
                    }
                }
                .padding(.top, 24)
            }
            .padding(24)
            .frame(minWidth: 280, maxWidth: 560)
            .background(RoundedRectangle(cornerRadius: Radius.extraLarge, style: .continuous).fill(palette.surface))
            .padding(.horizontal, 24)
        }
    }
}

/// A checkbox row in the secondary colour.
private struct CheckRow<Leading: View>: View {
    let label: String
    let checked: Bool
    var minHeight: CGFloat = 48
    var trailingBox = false
    @ViewBuilder var leading: () -> Leading
    let toggle: (Bool) -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        Button { toggle(!checked) } label: {
            HStack(spacing: 12) {
                if !trailingBox { box }
                leading()
                Text(label).textStyle(trailingBox ? Typo.titleMedium : Typo.bodyLarge).foregroundStyle(palette.onSurface)
                    .multilineTextAlignment(.leading)
                    .padding(.vertical, 6)
                    .frame(maxWidth: .infinity, alignment: .leading)
                if trailingBox { box }
            }
            .frame(minHeight: minHeight)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(label)
        .accessibilityValue(checked ? "Checked" : "Not checked")
        .accessibilityAddTraits(.isButton)
    }

    private var box: some View {
        Image(systemName: checked ? "checkmark.square.fill" : "square")
            .font(.system(size: 22))
            .foregroundStyle(checked ? palette.secondary : palette.onSurfaceVariant)
    }
}

private extension CheckRow where Leading == EmptyView {
    init(label: String, checked: Bool, toggle: @escaping (Bool) -> Void) {
        self.init(label: label, checked: checked, leading: { EmptyView() }, toggle: toggle)
    }
}

/// The collections one drill is in, to add it to or take it out of each, or to start a new one with it.
struct DrillCollectionsSheet: View {
    let store: AdvancedStore
    let drill: Drill
    let close: () -> Void
    @State private var creating = false
    @Environment(\.palette) private var palette

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                Text("Collections").textStyle(Typo.headlineSmall).foregroundStyle(palette.onSurface)
                    .accessibilityAddTraits(.isHeader)
                    .padding(.horizontal, 24)
                Text(drill.name).textStyle(Typo.bodyMedium).foregroundStyle(palette.onSurfaceVariant).lineLimit(2)
                    .padding(.horizontal, 24).padding(.top, 2)
                Button { creating = true } label: {
                    HStack(spacing: 16) {
                        Icon(.add).foregroundStyle(palette.secondary)
                        Text("New collection").textStyle(Typo.titleMedium).foregroundStyle(palette.secondary)
                        Spacer(minLength: 0)
                    }
                    .padding(.horizontal, 24)
                    .frame(minHeight: 56)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .padding(.top, 8)
                ForEach(store.collectionNames, id: \.self) { name in
                    let checked = store.collection(name)?.contains(drill.id) ?? false
                    CheckRow(label: name, checked: checked, minHeight: 56, trailingBox: true, leading: {
                        Icon(collectionIcon(name)).foregroundStyle(checked ? palette.secondary : palette.onSurfaceVariant)
                            .padding(.trailing, 4)
                    }) { store.setMembership(name, drill.id, $0) }
                    .padding(.horizontal, 24)
                }
            }
            .padding(.top, 24).padding(.bottom, 16)
        }
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
        .presentationBackground(palette.surface)
        .materialDialog(isPresented: $creating) {
            CollectionEditor(store: store, close: { creating = false }, selected: { _ in }, initialDrill: drill)
        }
    }
}
