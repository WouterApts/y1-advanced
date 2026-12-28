import SwiftUI

struct SelectedBadge: View {
    var body: some View { RedBadge(text: "SELECTED") }
}

/// White capitals on red, as SelectedBadge.
struct RedBadge: View {
    let text: String

    var body: some View {
        Text(text).textStyle(Typo.selectedBadge).foregroundStyle(.white).lineLimit(1)
            .padding(.horizontal, 8).padding(.vertical, 3)
            .background(RoundedRectangle(cornerRadius: Radius.extraSmall).fill(AdvancedRed))
    }
}

struct TagPill: View {
    let tag: String
    var large = false
    @Environment(\.palette) private var palette

    var body: some View {
        Text(tag).textStyle(large ? Typo.labelMedium : Typo.labelSmall).foregroundStyle(palette.onSurfaceVariant)
            .lineLimit(1)
            .padding(.horizontal, large ? 10 : 8).padding(.vertical, large ? 4 : 3)
            .background(RoundedRectangle(cornerRadius: Radius.extraSmall).fill(palette.surfaceContainerHigh))
    }

    static func width(_ tag: String, large: Bool = false) -> CGFloat {
        textWidth(tag, large ? Typo.labelMedium : Typo.labelSmall) + (large ? 20 : 16)
    }
}

/// Between the tags, and between the lines of tags.
let TagLineGap: CGFloat = 6
private let MorePadding: CGFloat = 7

/// Folded, the tags fill up to `lines` lines and a +N pill on the last one counts the rest. Expanded, they wrap onto as
/// many lines as they need. `leadingWidth` is the width of `leading`, which comes first on the first line.
struct TagLine<Leading: View>: View {
    let tags: [String]
    let expanded: Bool
    var lines = 1
    var large = false
    var alignment: HorizontalAlignment = .leading
    var onExpand: (() -> Void)? = nil
    var leadingWidth: CGFloat = 0
    @ViewBuilder var leading: () -> Leading
    @State private var room: CGFloat = 0
    @Environment(\.palette) private var palette

    var body: some View {
        let sorted = sortedTags(tags)
        let shown = expanded ? sorted.count : foldedCount(sorted)
        let hidden = sorted.count - shown
        let flow = FlowLayout(spacing: TagLineGap, lineSpacing: TagLineGap, alignment: alignment) {
            leading()
            ForEach(sorted.prefix(shown), id: \.self) { TagPill(tag: $0, large: large) }
            if hidden > 0 {
                Text("+\(hidden)").textStyle(NumberStyle.badge).foregroundStyle(palette.onSurface)
                    .padding(.horizontal, MorePadding).padding(.vertical, large ? 4 : 3)
                    .background(RoundedRectangle(cornerRadius: Radius.extraSmall).fill(palette.surfaceContainerHigh))
            }
        }
        .frame(maxWidth: .infinity, alignment: Alignment(horizontal: alignment, vertical: .center))
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { room = $0 }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(sorted.joined(separator: ", "))
        if let onExpand, !expanded, hidden > 0 {
            Button(action: onExpand) { flow }.buttonStyle(.plain)
                .accessibilityHint("Show all tags")
        } else {
            flow
        }
    }

    /// How many tags fit on `lines` lines with room for the +N pill on the last.
    private func foldedCount(_ sorted: [String]) -> Int {
        guard room > 0 else { return sorted.count }
        func moreWidth(_ count: Int) -> CGFloat { textWidth("+\(count)", NumberStyle.badge) + 2 * MorePadding }
        var x = leadingWidth > 0 ? leadingWidth + TagLineGap : 0
        var line = 0
        for (i, tag) in sorted.enumerated() {
            let w = TagPill.width(tag, large: large)
            let rest = sorted.count - i - 1
            func fits() -> Bool {
                x + w + (line >= lines - 1 && rest > 0 ? TagLineGap + moreWidth(rest) : 0) <= room
            }
            // The leading pills always show. When they fill the row, wrap before clipping the count.
            if x > 0 && !fits() && (line < lines - 1 || x + moreWidth(rest + 1) > room) {
                line += 1
                x = 0
            }
            if line >= lines - 1 && !fits() { return i }
            x += w + TagLineGap
        }
        return sorted.count
    }
}

extension TagLine where Leading == EmptyView {
    init(tags: [String], expanded: Bool, lines: Int = 1, large: Bool = false,
         alignment: HorizontalAlignment = .leading, onExpand: (() -> Void)? = nil) {
        self.init(tags: tags, expanded: expanded, lines: lines, large: large, alignment: alignment,
                  onExpand: onExpand, leading: { EmptyView() })
    }
}

private let TagChipHeight: CGFloat = 32
private let TagMarkSize: CGFloat = 14

/// `count` is centred in at least `countWidth`, so a changing count does not move the chips after it.
/// A chip whose `count` is 0 fades out but can still be chosen.
struct TagChip: View {
    let tag: String
    let selected: Bool
    let onClick: () -> Void
    var onLongClick: (() -> Void)? = nil
    var count: Int? = nil
    var countWidth: CGFloat = 0
    @State private var held = false
    @Environment(\.palette) private var palette

    var body: some View {
        let ink = selected ? palette.onSecondaryContainer : palette.onSurface
        Button { if !held { onClick() } } label: {
            HStack(spacing: 7) {
                TagMark(selected: selected, size: TagMarkSize)
                Text(tag).textStyle(Typo.tagChip).foregroundStyle(ink).lineLimit(1)
                if let count {
                    Text("\(count)").textStyle(NumberStyle.tagCount)
                        .foregroundStyle(selected ? palette.secondary : palette.onSurfaceVariant)
                        .frame(minWidth: countWidth)
                        .lineLimit(1)
                }
            }
            .padding(.leading, 9)
            .padding(.trailing, count != nil ? 11 : 13)
            .frame(height: TagChipHeight)
            .background(Capsule().fill(selected ? palette.secondaryContainer : palette.surface))
            .overlay(Capsule().strokeBorder(selected ? palette.secondary : palette.outlineVariant, lineWidth: selected ? 1.5 : 1))
            .compositingGroup()
            .opacity(count == 0 && !selected ? EmptyTagOpacity : 1)
            .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .gesture(ScrollSafeLongPress(enabled: onLongClick != nil, held: $held) { onLongClick?() })
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(selected ? [.isButton, .isSelected] : .isButton)
        .accessibilityAction(named: "Edit tag") { onLongClick?() }
    }
}

/// A filter tag that would match no drills.
private let EmptyTagOpacity: Double = 0.4

private struct TagMark: View {
    let selected: Bool
    let size: CGFloat
    @Environment(\.palette) private var palette

    var body: some View {
        if selected {
            Circle().fill(palette.secondary).frame(width: size, height: size)
                .overlay(Icon(.check, size: size * 0.75).foregroundStyle(palette.onSecondary))
        } else {
            Circle().strokeBorder(palette.outline, lineWidth: 1.5).frame(width: size, height: size)
        }
    }
}

private struct AddTagChip: View {
    let name: String
    let onClick: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        ColouredButton(action: onClick, fill: palette.secondary, content: palette.onSecondary,
                       padding: EdgeInsets(top: 0, leading: 8, bottom: 0, trailing: 14), minHeight: TagChipHeight, circle: true) {
            Icon(.add, size: 16).accessibilityLabel("Add tag")
            Spacer().frame(width: 5)
            Text(name).textStyle(Typo.tagChip).lineLimit(1)
        }
        .frame(height: TagChipHeight)
    }
}

struct ChosenCount: View {
    let count: Int
    @Environment(\.palette) private var palette

    var body: some View {
        Text("\(count)").textStyle(NumberStyle.tagCount).foregroundStyle(palette.onSecondaryContainer).lineLimit(1)
            .padding(.horizontal, 7)
            .frame(minWidth: 22, minHeight: 22)
            .background(Capsule().fill(palette.secondaryContainer))
            .accessibilityLabel("\(count) chosen")
    }
}

struct TagSearchField: View {
    @Binding var query: String
    let placeholder: String
    var onDone: () -> Void = {}
    @Environment(\.palette) private var palette

    var body: some View {
        OutlinedTextField(label: "", text: $query, placeholder: placeholder, leading: .search, onSubmit: onDone, maxLength: 24)
            .background(RoundedRectangle(cornerRadius: Radius.medium).fill(palette.surfaceContainerLow).padding(.top, 8))
    }
}

/// The sheet for choosing a drill's tags and adding new ones. Present it with `.sheet`. `changed` gets the chosen tags at
/// each change, not when the sheet closes, because SwiftUI only reports a sheet as gone once it has slid away.
struct TagSheet: View {
    let library: TagLibrary
    let changed: ([String]) -> Void
    @State private var chosen: [String]
    @State private var added: [String] = []
    @State private var query = ""
    @State private var editing: String?
    @Environment(\.palette) private var palette
    @Environment(\.dismiss) private var dismiss

    init(library: TagLibrary, initial: [String], changed: @escaping ([String]) -> Void) {
        self.library = library
        self.changed = changed
        _chosen = State(initialValue: cleanTags(initial))
    }

    var body: some View {
        let all = cleanTags(library.tags + added + chosen)
        let typed = normalizeTag(query)
        let shown = typed.isEmpty ? all : all.filter { $0.localizedCaseInsensitiveContains(typed) }
        let canAdd = !typed.isEmpty && !all.contains { $0.equalsIgnoringCase(typed) }
        VStack(spacing: 0) {
            HStack(spacing: 10) {
                Text("Tags").textStyle(Typo.headlineSmall).accessibilityAddTraits(.isHeader)
                if !chosen.isEmpty { ChosenCount(count: chosen.count).transition(.opacity) }
                Spacer()
            }
            .animation(.easeOut(duration: 0.15), value: chosen.count)
            .padding(.horizontal, 24)
            .padding(.top, 24)
            TagSearchField(query: $query, placeholder: "Search or add") { add(typed, canAdd) }
                .padding(EdgeInsets(top: 14, leading: 16, bottom: 8, trailing: 16))
            ScrollView {
                FlowLayout(spacing: 6, lineSpacing: 8) {
                    if canAdd { AddTagChip(name: typed) { add(typed, canAdd) } }
                    ForEach(shown, id: \.self) { tag in
                        TagChip(tag: tag, selected: has(tag), onClick: { toggle(tag) }, onLongClick: { editing = tag })
                    }
                }
                .animation(.easeOut(duration: 0.15), value: chosen)
                .padding(.horizontal, 16)
                .padding(.vertical, 4)
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            Divider().overlay(palette.outlineVariant.opacity(0.7)).padding(.top, 8)
            BottomAction { PrimaryButton(label: "Done", action: { dismiss() }) }
            Spacer().frame(height: 16)
        }
        .background(palette.surface)
        .contentHeightSheet(holdsHeight: true)
        .presentationDragIndicator(.visible)
        .presentationBackground(palette.surface)
        .onChange(of: chosen) { _, now in changed(cleanTags(now)) }
        .materialDialog(item: $editing) { tag in
            TagEditDialog(tag: tag, tags: all, uses: library.uses(tag), close: { editing = nil }, save: { name in
                library.rename(tag, name)
                chosen = renamedTags(chosen, from: tag, to: name)
                added = renamedTags(added, from: tag, to: name)
                editing = nil
            }, delete: {
                library.delete(tag)
                chosen = renamedTags(chosen, from: tag, to: "")
                added = renamedTags(added, from: tag, to: "")
                editing = nil
            })
        }
    }

    private func has(_ tag: String) -> Bool { chosen.contains { $0.equalsIgnoringCase(tag) } }

    private func toggle(_ tag: String) {
        chosen = has(tag) ? chosen.filter { !$0.equalsIgnoringCase(tag) } : chosen + [tag]
    }

    private func add(_ typed: String, _ canAdd: Bool) {
        guard canAdd else { return }
        added.append(typed)
        chosen.append(typed)
        query = ""
    }
}

/// A field that shows a drill's tags as pills and opens the tag sheet when tapped.
struct TagsField: View {
    let tags: [String]
    let onClick: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        let sorted = sortedTags(tags)
        OutlinedActionField(label: "Tags", icon: sorted.isEmpty ? .add : .chevronRight, action: onClick,
                            hint: sorted.isEmpty ? "Add tags" : "Edit tags",
                            description: sorted.isEmpty ? "Tags, none" : "Tags: \(sorted.joined(separator: ", "))") {
            if sorted.isEmpty {
                Text("Add tags").textStyle(Typo.bodyLarge).foregroundStyle(palette.onSurfaceVariant).lineLimit(1)
            } else {
                FlowLayout(spacing: 6, lineSpacing: 6) { ForEach(sorted, id: \.self) { TagPill(tag: $0, large: true) } }
            }
        }
    }
}

struct TagEditDialog: View {
    let tag: String
    let tags: [String]
    let uses: Int
    let close: () -> Void
    let save: (String) -> Void
    let delete: () -> Void
    @State private var name: String
    @State private var confirming = false
    @Environment(\.palette) private var palette

    init(tag: String, tags: [String], uses: Int, close: @escaping () -> Void, save: @escaping (String) -> Void,
         delete: @escaping () -> Void) {
        self.tag = tag; self.tags = tags; self.uses = uses; self.close = close; self.save = save; self.delete = delete
        _name = State(initialValue: tag)
    }

    var body: some View {
        let clean = normalizeTag(name)
        let other = tags.first { $0.equalsIgnoringCase(clean) && !$0.equalsIgnoringCase(tag) }
        if confirming {
            AlertDialog(title: "Delete “\(tag)”?") {
                DialogDismissButton("Cancel") { confirming = false }
                TextButton("Delete from \(drillCountText(uses))", action: delete)
            }
        } else {
            VStack(alignment: .leading, spacing: 0) {
                Text("Edit tag").textStyle(Typo.headlineSmall).padding(.bottom, 10)
                OutlinedTextField(label: "Name", text: $name, autofocus: true, selectAllOnFocus: true)
                HStack(spacing: 0) {
                    Button { if uses > 0 { confirming = true } else { delete() } } label: {
                        HStack(spacing: 6) {
                            Icon(.trash, size: 18)
                            Text("Delete").textStyle(Typo.materialLabel)
                        }
                        .padding(EdgeInsets(top: 8, leading: 4, bottom: 8, trailing: 12))
                    }
                    .buttonStyle(.plain)
                    .foregroundStyle(palette.onSurfaceVariant)
                    Spacer()
                    DialogDismissButton("Cancel", action: close)
                    TextButton(other != nil ? "Merge" : "Save", enabled: !clean.isEmpty) { save(other ?? clean) }
                }
                .padding(.top, 18)
            }
            .padding(EdgeInsets(top: 24, leading: 24, bottom: 18, trailing: 24))
            .frame(maxWidth: 560)
            .background(RoundedRectangle(cornerRadius: Radius.extraLarge, style: .continuous).fill(palette.surface))
            .padding(.horizontal, 24)
        }
    }
}
