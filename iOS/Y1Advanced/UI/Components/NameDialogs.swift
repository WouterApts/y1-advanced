import SwiftUI

struct DrillNameDialog: View {
    let current: String
    let taken: (String) -> Bool
    let close: () -> Void
    let save: (String) -> Void
    @State private var name: String

    init(current: String, taken: @escaping (String) -> Bool, close: @escaping () -> Void, save: @escaping (String) -> Void) {
        self.current = current; self.taken = taken; self.close = close; self.save = save
        _name = State(initialValue: current)
    }

    @Environment(\.palette) private var palette

    var body: some View {
        let trimmed = name.trimmingCharacters(in: .whitespaces)
        let duplicate = !trimmed.isEmpty && taken(trimmed)
        AlertDialog(title: "Rename drill", container: palette.surface, text: {
            OutlinedTextField(label: "Drill name", text: $name, isError: duplicate,
                              supporting: duplicate ? "You already have a drill with this name." : nil,
                              autofocus: true, selectAllOnFocus: true, maxLength: DrillNameMaxLength, showsCount: true)
        }) {
            DialogDismissButton("Cancel", action: close)
            FilledButton("Save", enabled: !trimmed.isEmpty && !duplicate) { save(trimmed) }
        }
    }
}

private let NoteId = "note"

/// Names a drill before it is saved, with its bag position and tags. The dialog hides while the tag sheet is open,
/// as Android's does, and comes back measured for the new tags.
struct SaveDrillDialog: View {
    let drill: Drill
    let suggested: String
    let taken: (String) -> Bool
    var showPosition = true
    var tagLibrary: TagLibrary = FixedTagLibrary([])
    var title = "Save drill"
    var confirmLabel = "Save drill"
    var askTags = true
    let close: () -> Void
    let save: (Drill) -> Void
    @State private var name: String?
    @State private var selectedTags: [String]?
    @State private var pickingTags = false
    @State private var note: String?
    @State private var addingNote = false
    @State private var noteFocused = false
    @Environment(\.palette) private var palette

    var body: some View {
        let text = name ?? suggested
        let tags = selectedTags ?? cleanTags(drill.tags)
        let trimmed = text.trimmingCharacters(in: .whitespaces)
        let duplicate = !trimmed.isEmpty && taken(text)
        AlertDialog(title: title, container: palette.surface, text: {
            ScrollViewReader { proxy in
                DialogScroll {
                    VStack(alignment: .leading, spacing: 10) {
                        OutlinedTextField(label: "Drill name", text: Binding(get: { text }, set: { name = $0 }), isError: duplicate,
                                          supporting: duplicate ? "You already have a drill with this name." : nil,
                                          autofocus: true, selectAllOnFocus: true, maxLength: DrillNameMaxLength,
                                          showsCount: true)
                        if showPosition {
                            HStack {
                                Text("Bag position").textStyle(Typo.titleSmall).foregroundStyle(palette.onSurface)
                                Spacer()
                                Text(drill.placementLabel).textStyle(Typo.bodyMedium)
                            }
                            let tall = drill.customBag != nil || drill.placement.x != 0
                            BagCourt(position: drill.placement, customBag: drill.customBag)
                                .frame(height: tall ? SideViewHeight : SideViewHeight + 16)
                        }
                        if askTags { TagsField(tags: tags) { pickingTags = true } }
                        if addingNote || !drill.note.trimmed.isEmpty {
                            DrillNoteField(note: Binding(get: { note ?? drill.note }, set: { note = $0 }), focus: addingNote,
                                           focusChanged: { noteFocused = $0; revealNote(proxy) })
                                .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { _ in revealNote(proxy) }
                                .id(NoteId)
                        } else {
                            OutlinedActionField(label: "Note", icon: .note, action: { addingNote = true }) {
                                Text("Add note").textStyle(Typo.bodyLarge).foregroundStyle(palette.onSurfaceVariant)
                            }
                        }
                    }
                }
                // The keyboard makes the fields' space smaller only after the note has it.
                .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { _ in revealNote(proxy) }
            }
        }) {
            DialogDismissButton("Cancel", action: close)
            FilledButton(confirmLabel, enabled: !trimmed.isEmpty && !duplicate) {
                save(drill.with { $0.name = trimmed; $0.tags = cleanTags(tags); $0.note = (note ?? drill.note).trimmed })
            }
        }
        .padding(.vertical, 8)
        .opacity(pickingTags ? 0 : 1)
        .sheet(isPresented: $pickingTags) {
            TagSheet(library: tagLibrary, initial: tags) { selectedTags = $0 }
        }
    }

    /// Keeps the whole note in view while it is typed, on a small screen too.
    private func revealNote(_ proxy: ScrollViewProxy) {
        guard noteFocused else { return }
        Task { @MainActor in withAnimation(.easeOut(duration: 0.2)) { proxy.scrollTo(NoteId, anchor: .bottom) } }
    }
}

struct UnsavedChangesDialog: View {
    let canSave: Bool
    let onSave: () -> Void
    let onDiscard: () -> Void
    let onDismiss: () -> Void

    var body: some View {
        AlertDialog(title: canSave ? "Save changes?" : "Discard changes?") {
            if canSave {
                DialogDismissButton("Discard", action: onDiscard)
                TextButton("Save", action: onSave)
            } else {
                DialogDismissButton("Keep editing", action: onDismiss)
                TextButton("Discard", action: onDiscard)
            }
        }
    }
}

struct TrainingNameDialog: View {
    let title: String
    let confirmLabel: String
    let suggested: String
    let taken: (String) -> Bool
    let close: () -> Void
    let save: (String) -> Void
    @State private var name: String

    init(title: String, confirmLabel: String, suggested: String, taken: @escaping (String) -> Bool,
         close: @escaping () -> Void, save: @escaping (String) -> Void) {
        self.title = title; self.confirmLabel = confirmLabel; self.suggested = suggested; self.taken = taken
        self.close = close; self.save = save
        _name = State(initialValue: suggested)
    }

    @Environment(\.palette) private var palette

    var body: some View {
        let trimmed = name.trimmingCharacters(in: .whitespaces)
        let duplicate = !trimmed.isEmpty && taken(name)
        AlertDialog(title: title, container: palette.surface, text: {
            OutlinedTextField(label: "Training name", text: $name, isError: duplicate,
                              supporting: duplicate ? "You already have a training with this name." : nil,
                              autofocus: true, selectAllOnFocus: true)
        }) {
            DialogDismissButton("Cancel", action: close)
            FilledButton(confirmLabel, enabled: !trimmed.isEmpty && !duplicate) { save(trimmed) }
        }
    }
}
