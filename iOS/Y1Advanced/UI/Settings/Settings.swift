import SwiftUI
import UniformTypeIdentifiers

/// A backup on its way to the share sheet's file exporter.
struct BackupDocument: FileDocument {
    static let readableContentTypes: [UTType] = [.json]
    let data: Data

    init(data: Data) { self.data = data }
    init(configuration: ReadConfiguration) throws { data = configuration.file.regularFileContents ?? Data() }

    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper { FileWrapper(regularFileWithContents: data) }
}

func backupCountText(_ trainings: Int, _ drills: Int) -> String {
    var parts: [String] = []
    if trainings > 0 { parts.append(trainings == 1 ? "1 training" : "\(trainings) trainings") }
    if drills > 0 { parts.append(drills == 1 ? "1 drill" : "\(drills) drills") }
    return parts.joined(separator: " and ")
}

private let RowTextStart: CGFloat = 60

/// The settings list. Android's developer tools (shot recorder, feed timing) are not part of the iOS app; a debug
/// build keeps the sample sessions switch.
struct SettingsScreen: View {
    let store: AdvancedStore
    let connected: String?
    let onCalibrate: () -> Void
    var onAppearance: () -> Void = {}
    let onTags: () -> Void
    let onAbout: () -> Void
    let back: () -> Void

    @Environment(\.palette) private var palette
    @State private var snackbar = SnackbarHost()
    @State private var scrolled = false
    @State private var confirmReset = false
    @State private var showExportSheet = false
    @State private var exporting: ExportFile?
    @State private var importing = false
    @State private var pendingImport: LibraryBackup?

    private struct ExportFile {
        let document: BackupDocument
        let name: String
        let summary: String
    }

    var body: some View {
        let sport = store.sport
        let calibration = store.calibrationFor(connected, sport)
        let calibrationStatus: String = if let calibration, calibration.machineId != "default" {
            "Calibrated · \(calibration.machineId)"
        } else if calibration != nil {
            "Calibrated"
        } else if store.predictionCalibration(connected, sport) != nil {
            "Using the tennis calibration"
        } else if !ShotGeometry.measured(sport) {
            connected.map { "\($0) · Estimated — calibrate on court" } ?? "Estimated · calibrate on court"
        } else if let connected {
            "\(connected) · Default"
        } else {
            "Default estimates"
        }
        let hasExportable = !store.trainings.isEmpty || !store.drills.isEmpty
        ZStack(alignment: .bottom) {
            VStack(spacing: 0) {
                PageTitle(title: "Settings", back: back) {
                    SupportButton()
                }
                .headerBand(showDivider: scrolled)
                ScrollView {
                    VStack(spacing: 0) {
                        SettingsGroup(title: "Machine") {
                            SettingsSwitchRow(title: "Safety reminder", isOn: store.warning, change: store.setWarningEnabled,
                                              detail: "Show a reminder before the Y1 starts a drill")
                            SettingsDivider(start: 20)
                            SettingsRow(icon: .myLocation, tint: palette.primary, title: TrajectoryCalibration.title,
                                        action: onCalibrate, detail: calibrationStatus) {
                                if calibration != nil {
                                    IconButton(.restart, "Reset calibration", tint: palette.onSurfaceVariant) { confirmReset = true }
                                }
                            }
                        }
                        SettingsGroup(title: "Appearance") {
                            SettingsRow(icon: .court, tint: palette.onSurfaceVariant, title: "Drill cards", action: onAppearance)
                            SettingsDivider(start: 20)
                            SettingsSwitchRow(title: "Feed in seconds", isOn: store.feedSeconds, change: store.changeFeedSeconds,
                                              detail: "Show Feed as the whole seconds between balls")
                            if sport == .Pickleball {
                                SettingsDivider(start: 20)
                                ChoiceRow(title: "Kitchen Color", options: KitchenStyle.allCases, selected: store.kitchenStyle,
                                          change: store.changeKitchenStyle, label: \.rawValue) { _ in EmptyView() }
                            }
                        }
                        SettingsGroup(title: "Library · \(sport.label)") {
                            SettingsRow(icon: .fileUpload, tint: palette.onSurfaceVariant, title: "Export",
                                        action: { showExportSheet = true },
                                        value: hasExportable ? backupCountText(store.trainings.count, store.drills.count) : "None",
                                        enabled: hasExportable)
                            SettingsDivider()
                            SettingsRow(icon: .fileDownload, tint: palette.onSurfaceVariant, title: "Import") { importing = true }
                            SettingsDivider()
                            SettingsRow(icon: .tag, tint: palette.secondary, title: "Tags", action: onTags,
                                        value: "\(store.allTags.count)")
                        }
                        SettingsGroup(title: "About") {
                            SettingsRow(icon: .info, tint: palette.onSurfaceVariant, title: "About Y1 Advanced", action: onAbout)
                        }
                        #if DEBUG
                        SettingsGroup(title: "Developer") {
                            SettingsSwitchRow(title: "Sample sessions", isOn: store.sampleHistory != nil,
                                              change: store.showSampleHistory)
                        }
                        #endif
                    }
                    .padding(.bottom, 24)
                }
                .onScrollGeometryChange(for: Bool.self) { $0.contentOffset.y + $0.contentInsets.top > 0 } action: { _, on in
                    scrolled = on
                }
            }
            SnackbarView(host: snackbar).padding(4)
        }
        .materialDialog(isPresented: $confirmReset) {
            AlertDialog(title: "Reset trajectory calibration?") {
                DialogDismissButton("Cancel") { confirmReset = false }
                TextButton("Reset") {
                    confirmReset = false
                    store.clearCalibration(connected ?? "default", store.sport)
                }
            }
        }
        .sheet(isPresented: $showExportSheet) {
            BackupSelectionSheet(title: "Export", actionVerb: "Export", actionIcon: .fileUpload, sport: sport,
                                 trainings: store.trainings, drills: store.drills,
                                 dismiss: { showExportSheet = false }) { trainingIds, drillIds in
                showExportSheet = false
                let backup = store.exportBackup(trainingIds, drillIds)
                do {
                    exporting = ExportFile(document: BackupDocument(data: try encodeBackup(backup)),
                                           name: backupFileName(sport),
                                           summary: backupCountText(backup.trainings.count, backup.drills.count))
                } catch {
                    show("Couldn't save backup file")
                }
            }
        }
        .fileExporter(isPresented: Binding(get: { exporting != nil }, set: { if !$0 { exporting = nil } }),
                      document: exporting?.document, contentType: .json,
                      defaultFilename: exporting?.name) { result in
            let summary = exporting?.summary ?? ""
            exporting = nil
            switch result {
            case .success: show("Exported \(summary)")
            case let .failure(error):
                // Cancelling is not a failure worth a message.
                if (error as? CocoaError)?.code != .userCancelled { show("Couldn't save backup file") }
            }
        }
        .fileImporter(isPresented: $importing, allowedContentTypes: [.json, .plainText, .data]) { result in
            guard case let .success(url) = result else { return }
            Task { await read(url) }
        }
        .sheet(item: Binding(get: { pendingImport.map(PendingImport.init) }, set: { pendingImport = $0?.backup })) { pending in
            let backup = pending.backup
            BackupSelectionSheet(title: "Import", actionVerb: "Import", actionIcon: .fileDownload, sport: backup.sport,
                                 trainings: backup.trainings, drills: backup.drills,
                                 dismiss: { pendingImport = nil }) { trainingIds, drillIds in
                pendingImport = nil
                let result = store.importBackup(backup, trainingIds, drillIds)
                let added = backupCountText(result.trainingsAdded, result.drillsAdded)
                show(added.isEmpty ? "Already up to date"
                     : result.sport != store.sport ? "Imported \(added) to \(result.sport.label)" : "Imported \(added)")
            }
        }
    }

    private struct PendingImport: Identifiable {
        let backup: LibraryBackup
        var id: Int { backup.hashValue }
    }

    private func show(_ message: String) {
        Task { await snackbar.showBrief(message, millis: 2600) }
    }

    private func read(_ url: URL) async {
        let access = url.startAccessingSecurityScopedResource()
        defer { if access { url.stopAccessingSecurityScopedResource() } }
        let parsed: Result<LibraryBackup, Error> = await Task.detached {
            do { return decodeBackup(try Data(contentsOf: url)) } catch { return .failure(error) }
        }.value
        switch parsed {
        case let .success(backup): pendingImport = backup
        case let .failure(error):
            show((error as? BackupError)?.message ?? "Couldn't read backup file")
        }
    }
}

struct SettingsGroup<Rows: View>: View {
    let title: String?
    @ViewBuilder let rows: () -> Rows
    @Environment(\.palette) private var palette

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            // Without a title, as when the page's own title already says it, only a gap comes first.
            if let title {
                Text(title).textStyle(Typo.titleSmall).foregroundStyle(palette.onSurfaceVariant)
                    .accessibilityAddTraits(.isHeader)
                    .padding(EdgeInsets(top: 20, leading: 20, bottom: 8, trailing: 20))
            } else {
                Spacer().frame(height: 20)
            }
            VStack(spacing: 0) {
                Divider().overlay(palette.outlineVariant)
                rows()
                Divider().overlay(palette.outlineVariant)
            }
            .background(palette.surface)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct SettingsDivider: View {
    var start: CGFloat = RowTextStart
    @Environment(\.palette) private var palette

    var body: some View { Divider().overlay(palette.outlineVariant).padding(.leading, start) }
}

/// A setting that switches on and off. The switch takes the app's primary colour, as Material's switch does on Android.
struct SettingsSwitchRow: View {
    let title: String
    let isOn: Bool
    let change: (Bool) -> Void
    var detail: String? = nil
    @Environment(\.palette) private var palette

    var body: some View {
        Toggle(isOn: Binding(get: { isOn }, set: { change($0) })) {
            VStack(alignment: .leading, spacing: 2) {
                Text(title).textStyle(Typo.titleMedium).foregroundStyle(palette.onSurface)
                if let detail { Caption(detail) }
            }
        }
        .tint(palette.primary)
        .padding(EdgeInsets(top: 10, leading: 20, bottom: 10, trailing: 16))
        .frame(minHeight: 64)
    }
}

struct SettingsRow<Trailing: View>: View {
    let icon: AppIcon
    let tint: Color
    let title: String
    let action: () -> Void
    var detail: String? = nil
    var value: String? = nil
    var enabled = true
    @ViewBuilder var trailing: () -> Trailing
    @Environment(\.palette) private var palette

    var body: some View {
        HStack(spacing: 16) {
            Icon(icon).foregroundStyle(tint)
            VStack(alignment: .leading, spacing: 0) {
                Text(title).textStyle(Typo.titleMedium).foregroundStyle(palette.onSurface)
                if let detail { Caption(detail) }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            if let value {
                // The title would otherwise claim half the row and cut the value off.
                Text(value).textStyle(Typo.bodyMedium).foregroundStyle(palette.onSurfaceVariant).lineLimit(1)
                    .layoutPriority(1)
            }
            trailing()
            Icon(.chevronRight).foregroundStyle(palette.onSurfaceVariant)
        }
        .padding(EdgeInsets(top: 8, leading: 20, bottom: 8, trailing: 12))
        .frame(minHeight: 64)
        .contentShape(Rectangle())
        .onTapGesture { if enabled { action() } }
        .opacity(enabled ? 1 : 0.38)
        .accessibilityElement(children: .contain)
        .accessibilityAddTraits(.isButton)
        .accessibilityAction { if enabled { action() } }
    }
}

extension SettingsRow where Trailing == EmptyView {
    init(icon: AppIcon, tint: Color, title: String, action: @escaping () -> Void, detail: String? = nil,
         value: String? = nil, enabled: Bool = true) {
        self.init(icon: icon, tint: tint, title: title, action: action, detail: detail, value: value, enabled: enabled,
                  trailing: { EmptyView() })
    }
}

/// Settings › Tags: rename, merge and delete tags.
struct ManageTagsScreen: View {
    let library: TagLibrary
    let back: () -> Void
    @Environment(\.palette) private var palette
    @State private var editing: String?
    @State private var scrolled = false

    var body: some View {
        let tags = library.tags
        VStack(spacing: 0) {
            PageTitle(title: "Tags", back: back).headerBand(showDivider: scrolled)
            ScrollView {
                LazyVStack(spacing: 0) {
                    if tags.isEmpty {
                        Text("No tags yet").textStyle(Typo.bodyLarge).foregroundStyle(palette.onSurfaceVariant)
                            .padding(24).frame(maxWidth: .infinity, alignment: .leading)
                    }
                    ForEach(Array(tags.enumerated()), id: \.element) { i, tag in
                        if i > 0 { Divider().overlay(palette.outlineVariant).padding(.horizontal, 24) }
                        let uses = library.uses(tag)
                        Button { editing = tag } label: {
                            HStack(spacing: 12) {
                                Text(tag).textStyle(Typo.titleMedium).foregroundStyle(palette.onSurface).lineLimit(1)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                Caption(uses == 1 ? "1 drill" : "\(uses) drills")
                            }
                            .padding(.horizontal, 24).padding(.vertical, 8)
                            .frame(minHeight: 56)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityHint("Edit tag")
                    }
                }
                .padding(.bottom, 16)
            }
            .onScrollGeometryChange(for: Bool.self) { $0.contentOffset.y + $0.contentInsets.top > 0 } action: { _, on in
                scrolled = on
            }
        }
        .materialDialog(item: $editing) { tag in
            TagEditDialog(tag: tag, tags: tags, uses: library.uses(tag), close: { editing = nil },
                          save: { name in library.rename(tag, name); editing = nil },
                          delete: { library.delete(tag); editing = nil })
        }
    }
}

/// The sheet that picks which trainings and drills to export or import; all start chosen.
struct BackupSelectionSheet: View {
    let title: String
    let actionVerb: String
    let actionIcon: AppIcon
    let sport: Sport
    let trainings: [Training]
    let drills: [Drill]
    let dismiss: () -> Void
    let confirm: (Set<String>, Set<String>) -> Void
    @Environment(\.palette) private var palette
    @State private var selectedTrainings: Set<String>
    @State private var selectedDrills: Set<String>

    init(title: String, actionVerb: String, actionIcon: AppIcon, sport: Sport, trainings: [Training], drills: [Drill],
         dismiss: @escaping () -> Void, confirm: @escaping (Set<String>, Set<String>) -> Void) {
        self.title = title; self.actionVerb = actionVerb; self.actionIcon = actionIcon; self.sport = sport
        self.trainings = trainings; self.drills = drills; self.dismiss = dismiss; self.confirm = confirm
        _selectedTrainings = State(initialValue: Set(trainings.map(\.id)))
        _selectedDrills = State(initialValue: Set(drills.map(\.id)))
    }

    var body: some View {
        let allSelected = selectedTrainings.count == trainings.count && selectedDrills.count == drills.count
        let total = selectedTrainings.count + selectedDrills.count
        VStack(spacing: 0) {
            VStack(alignment: .leading, spacing: 0) {
                Text(title).textStyle(Typo.headlineSmall).foregroundStyle(palette.onSurface).accessibilityAddTraits(.isHeader)
                Caption(sport.label)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 24).padding(.top, 24)
            Spacer().frame(height: 8)
            CheckRow(checked: allSelected, toggle: {
                selectedTrainings = allSelected ? [] : Set(trainings.map(\.id))
                selectedDrills = allSelected ? [] : Set(drills.map(\.id))
            }) {
                Text("Select all").textStyle(Typo.titleMedium).foregroundStyle(palette.onSurface)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Caption(backupCountText(trainings.count, drills.count))
            }
            .frame(minHeight: 52)
            Divider().overlay(palette.outlineVariant).padding(.horizontal, 16)
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 0) {
                    if !trainings.isEmpty {
                        heading("Trainings")
                        ForEach(trainings) { training in
                            let checked = selectedTrainings.contains(training.id)
                            let count = training.entries.count
                            PickRow(name: training.name.ifBlank("Untitled training"),
                                    details: count == 1 ? "1 drill" : "\(count) drills", icon: .playlistPlay, checked: checked) {
                                if checked { selectedTrainings.remove(training.id) } else { selectedTrainings.insert(training.id) }
                            }
                        }
                    }
                    if !drills.isEmpty {
                        heading("Drills")
                        ForEach(drills) { drill in
                            let checked = selectedDrills.contains(drill.id)
                            PickRow(name: drill.name.ifBlank("Untitled drill"),
                                    details: [drill.type.label, drill.placementLabel]
                                        .joined(separator: " · "),
                                    icon: drillTypeIcon(drill.type), checked: checked) {
                                if checked { selectedDrills.remove(drill.id) } else { selectedDrills.insert(drill.id) }
                            }
                        }
                    }
                }
                .padding(.vertical, 6)
            }
            let label = total == 0 ? actionVerb : allSelected ? "\(actionVerb) all"
                : "\(actionVerb) \(backupCountText(selectedTrainings.count, selectedDrills.count))"
            PrimaryButton(label: label, action: { confirm(selectedTrainings, selectedDrills) }, enabled: total > 0, icon: actionIcon)
                .padding(EdgeInsets(top: 8, leading: 18, bottom: 18, trailing: 18))
        }
        .presentationDetents([.large])
        .presentationDragIndicator(.visible)
        .presentationBackground(palette.surface)
    }

    private func heading(_ text: String) -> some View {
        Text(text).textStyle(Typo.titleSmall).foregroundStyle(palette.onSurfaceVariant)
            .accessibilityAddTraits(.isHeader)
            .padding(EdgeInsets(top: 10, leading: 24, bottom: 2, trailing: 24))
    }
}

private struct PickRow: View {
    let name: String
    let details: String
    let icon: AppIcon
    let checked: Bool
    let toggle: () -> Void
    @Environment(\.palette) private var palette

    var body: some View {
        CheckRow(checked: checked, toggle: toggle) {
            VStack(alignment: .leading, spacing: 0) {
                Text(name).textStyle(Typo.titleMedium).foregroundStyle(palette.onSurface).lineLimit(1)
                HStack(spacing: 4) {
                    Icon(icon, size: 14).foregroundStyle(palette.onSurfaceVariant)
                    Caption(details)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .frame(minHeight: 56)
    }
}

/// A row with Material's checkbox at its start; the whole row toggles it.
private struct CheckRow<Content: View>: View {
    let checked: Bool
    let toggle: () -> Void
    @ViewBuilder let content: () -> Content
    @Environment(\.palette) private var palette

    var body: some View {
        Button(action: toggle) {
            HStack(spacing: 0) {
                ZStack {
                    RoundedRectangle(cornerRadius: 2)
                        .strokeBorder(checked ? palette.secondary : palette.onSurfaceVariant, lineWidth: 2)
                        .background(RoundedRectangle(cornerRadius: 2).fill(checked ? palette.secondary : .clear))
                        .frame(width: 18, height: 18)
                    if checked { Icon(.check, size: 14).foregroundStyle(palette.onSecondary) }
                }
                .frame(width: 24, height: 24)
                Spacer().frame(width: 12)
                content()
            }
            .padding(.horizontal, 16)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(checked ? .isSelected : [])
    }
}
