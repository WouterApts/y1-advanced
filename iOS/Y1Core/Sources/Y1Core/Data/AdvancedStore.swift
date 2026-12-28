import Foundation
import Observation

/// The first-start steps: pick a sport, then learn where to change it.
enum Welcome: String, CaseIterable, Sendable { case ChooseSport, SportTip, Done }

let Favourites = "Favourites"
let AllDrills = "All drills"

/// A named group of the user's drills, such as Favourites.
struct DrillCollection: Codable, Hashable, Sendable, Copyable {
    var name: String
    var ids: Set<String>
}

/// How drill cards show where the bag stands: written out, or as a small side view.
enum BagStyle: String, CaseIterable, Sendable { case Graphic, Text }

/// Playback speed of the flying ball in 3D previews.
enum PreviewSpeed: String, CaseIterable, Sendable {
    case Real, Fast, Faster

    var multiplier: Double {
        switch self {
        case .Real: 1.0
        case .Fast: 1.25
        case .Faster: 1.5
        }
    }

    var label: String {
        switch self {
        case .Real: "1×"
        case .Fast: "1.25×"
        case .Faster: "1.5×"
        }
    }
}

/// Which side of a drill card the small court with the landing dots takes.
enum CourtSide: String, CaseIterable, Sendable { case Left, Right }

/// Where saved values live. UserDefaults in the app, a dictionary in tests. Values are strings and booleans, as in
/// Android's SharedPreferences, and the keys are the same.
protocol KeyValueStore: AnyObject {
    func string(_ key: String) -> String?
    func bool(_ key: String) -> Bool?
    func set(_ key: String, _ value: String?)
    func set(_ key: String, _ value: Bool)
    var isEmpty: Bool { get }
}

final class DefaultsStore: KeyValueStore {
    private let defaults: UserDefaults
    private let prefix = "advanced."

    init(_ defaults: UserDefaults = .standard) { self.defaults = defaults }

    func string(_ key: String) -> String? { defaults.string(forKey: prefix + key) }
    func bool(_ key: String) -> Bool? { defaults.object(forKey: prefix + key) as? Bool }
    func set(_ key: String, _ value: String?) { defaults.set(value, forKey: prefix + key) }
    func set(_ key: String, _ value: Bool) { defaults.set(value, forKey: prefix + key) }
    var isEmpty: Bool { !defaults.dictionaryRepresentation().keys.contains { $0.hasPrefix(prefix) } }
}

final class MemoryStore: KeyValueStore {
    var values: [String: Any] = [:]
    init() {}
    func string(_ key: String) -> String? { values[key] as? String }
    func bool(_ key: String) -> Bool? { values[key] as? Bool }
    func set(_ key: String, _ value: String?) { values[key] = value }
    func set(_ key: String, _ value: Bool) { values[key] = value }
    var isEmpty: Bool { values.isEmpty }
}

/// Photo covers live as JPEG files in Application Support/covers. The app imports them; the store only copies and
/// deletes them.
enum CoverPhotos {
    static let longSide = 1600

    static var folder: URL {
        let base = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first!
        return base.appendingPathComponent("covers", isDirectory: true)
    }

    static func file(_ name: String) -> URL { folder.appendingPathComponent(name) }

    /// Keeps `jpeg` as a new cover and returns its key.
    static func save(_ jpeg: Data) -> String? {
        let name = "\(newId()).jpg"
        do {
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            try jpeg.write(to: file(name), options: .atomic)
            return Cover.photo(name).key
        } catch {
            return nil
        }
    }

    static func duplicate(_ key: String?) -> String? {
        guard case .photo(let name) = coverOf(key) else { return key }
        let copy = "\(newId()).jpg"
        do {
            try FileManager.default.copyItem(at: file(name), to: file(copy))
            return Cover.photo(copy).key
        } catch {
            return nil
        }
    }

    /// Called after a photo is deleted, so caches can drop it.
    nonisolated(unsafe) static var forget: (String) -> Void = { _ in }

    static func delete(_ key: String?) {
        guard case .photo(let name) = coverOf(key) else { return }
        try? FileManager.default.removeItem(at: file(name))
        forget(Cover.photo(name).key!)
    }
}

/// Saved drills, trainings, history, drafts and settings, kept as JSON strings, one set per sport.
@MainActor
@Observable
final class AdvancedStore {
    @ObservationIgnored private let prefs: KeyValueStore
    @ObservationIgnored private let encoder = JSONEncoder()
    @ObservationIgnored private let decoder = JSONDecoder()
    @ObservationIgnored private let tennisPresets: [Preset]
    @ObservationIgnored private let padelPresets = (try? loadPadelPresets()) ?? []
    @ObservationIgnored private let pickleballPresets = (try? loadPickleballPresets()) ?? []
    @ObservationIgnored private let legacyTennisPresets = (try? loadAdvancedPresets("y1_legacy_drills")) ?? []

    private(set) var welcome: Welcome
    private(set) var sport: Sport
    private(set) var drills: [Drill] = [] { didSet { knownTags = nil } }
    /// `allTags` until the drills change.
    @ObservationIgnored private var knownTags: [String]?
    /// Favourites first, then the user's collections in the order they were made.
    private(set) var drillCollections: [DrillCollection] = []
    private(set) var collectionTipSeen: Bool
    private var fineTipSeen: Bool
    /// Waits for the first saved drill or finished session, so it does not interrupt someone's first try at the editor.
    var fineTipDue: Bool { !fineTipSeen && (!drills.isEmpty || !history.isEmpty) }
    private(set) var draft: Drill?
    private(set) var randomDraft: Drill?
    private(set) var custom: Drill
    private(set) var customPositions: [CustomBagPosition] = []
    private(set) var selected: String
    private(set) var trainings: [Training] = []
    private(set) var outing: Outing?
    private(set) var activeSession: ActiveSession?
    private(set) var history: [SessionRecord] = []
    private(set) var warning: Bool
    private(set) var drillSort: DrillSort
    private(set) var seenMachines: Set<String>
    private(set) var calibrations: [String: CalibrationProfile] = [:]
    private(set) var calibrationGuideSeen: Bool
    private(set) var showDynamicGuideOnOpen: Bool
    private(set) var stepSwipeHintSeen: Bool
    private(set) var inlineDrillPreview: Bool
    private(set) var bagStyle: BagStyle
    private(set) var previewSpeed: PreviewSpeed
    private(set) var courtSide: CourtSide
    private(set) var feedSeconds: Bool
    private(set) var kitchenStyle: KitchenStyle
    /// Invented sessions shown instead of the history, from Settings › Developer. They are never saved.
    private(set) var sampleHistory: [SessionRecord]? = nil
    private var drillFilters: [Sport: DrillFilter] = [:]

    init(prefs: KeyValueStore = DefaultsStore(), presets: [Preset]? = nil) {
        self.prefs = prefs
        // Read before anything else here writes. Saved data means the app was used before this setting existed, so only
        // a fresh install sees the welcome.
        welcome = prefs.string("welcome").flatMap(Welcome.init(rawValue:)) ?? (prefs.isEmpty ? .ChooseSport : .Done)
        tennisPresets = presets ?? ((try? loadTennisPresets()) ?? [])
        let sport = prefs.string("sport").flatMap(Sport.init(rawValue:)) ?? .Tennis
        self.sport = sport
        custom = firstQuickShot(sport)
        selected = CUSTOM_ID
        warning = prefs.bool("warning") ?? true
        drillSort = prefs.string("drillSort").flatMap(DrillSort.init(rawValue:)) ?? .Type
        seenMachines = []
        calibrationGuideSeen = prefs.bool("calibrationGuideSeen") ?? false
        collectionTipSeen = prefs.bool("collectionTipSeen") ?? false
        fineTipSeen = prefs.bool("fineTipSeen") ?? false
        showDynamicGuideOnOpen = prefs.bool("showDynamicGuideOnOpen") ?? true
        stepSwipeHintSeen = prefs.bool("stepSwipeHintSeen") ?? false
        inlineDrillPreview = prefs.bool("inlineDrillPreview") ?? true
        bagStyle = prefs.string("bagStyle").flatMap(BagStyle.init(rawValue:)) ?? .Graphic
        previewSpeed = prefs.string("previewSpeed").flatMap(PreviewSpeed.init(rawValue:)) ?? .Real
        courtSide = prefs.string("courtSide").flatMap(CourtSide.init(rawValue:)) ?? .Left
        feedSeconds = prefs.bool("feedSeconds") ?? false
        kitchenStyle = prefs.string("kitchenStyle").flatMap(KitchenStyle.init(rawValue:)) ?? .Light
        seenMachines = Set(read([String].self, "seenMachines") ?? [])
        calibrations = loadCalibrations()
        activeSession = read(ActiveSession.self, "activeSession")
        loadSport(sport)
        #if DEBUG
        // Debug builds keep the sample sessions switch, as Android's debuggable builds do.
        if prefs.bool("sampleSessions") == true { sampleHistory = sampleSessions(self.presets, BuiltInTrainings.forSport(sport)) }
        #endif
    }

    var presets: [Preset] {
        switch sport {
        case .Tennis: tennisPresets
        case .Padel: padelPresets
        case .Pickleball: pickleballPresets
        }
    }

    // Older iOS trainings can still refer to retired tennis drills.
    func preset(_ id: String) -> Preset? {
        presets.first { $0.id == id } ?? (sport == .Tennis ? legacyTennisPresets.first { $0.id == id } : nil)
    }
    var builtInTrainings: [Training] { BuiltInTrainings.forSport(sport) }

    // MARK: Reading and writing

    /// The saved value, or nil when there is none or it no longer decodes.
    private func read<T: Decodable>(_ type: T.Type, _ key: String) -> T? {
        guard let raw = prefs.string(key)?.data(using: .utf8) else { return nil }
        return try? decoder.decode(T.self, from: raw)
    }

    /// Saves `value` as JSON, or removes the key when it is nil.
    private func write<T: Encodable>(_ key: String, _ value: T?) {
        guard let value else { prefs.set(key, nil as String?); return }
        if let data = try? encoder.encode(value) { prefs.set(key, String(decoding: data, as: UTF8.self)) }
    }

    private func loadSport(_ s: Sport) {
        drills = read([Drill].self, s.key("drills")) ?? []
        let stored = read([DrillCollection].self, s.key("drillCollections")) ?? []
        drillCollections = stored.contains { $0.name == Favourites } ? stored
            : [DrillCollection(name: Favourites, ids: [])] + stored
        draft = read(Drill.self, s.key("draft"))
        randomDraft = read(Drill.self, s.key("randomDraft"))
        // The Quick Shot never has tags: it has no place to show or change them, and a drill saved from it would get them.
        custom = read(Drill.self, s.key("custom"))?.with { $0.tags = [] } ?? firstQuickShot(s)
        customPositions = read([CustomBagPosition].self, s.key("customPositions")) ?? []
        selected = prefs.string(s.key("selected")) ?? CUSTOM_ID
        trainings = read([Training].self, s.key("trainings")) ?? []
        outing = read(Outing.self, s.key("outing"))
        history = read([SessionRecord].self, s.key("history")) ?? []
    }

    func chooseSport(_ next: Sport) {
        if next == sport { return }
        prefs.set("sport", next.rawValue)
        sport = next
        loadSport(next)
        if sampleHistory != nil { sampleHistory = sampleSessions(presets, BuiltInTrainings.forSport(next)) }
    }

    private func loadCalibrations() -> [String: CalibrationProfile] {
        let stored = read([String: CalibrationProfile].self, "calibrations") ?? [:]
        let current = stored.mapValues { ShotGeometry.current($0) }
        if current != stored { write("calibrations", current) }
        return current
    }

    // MARK: Tags

    var allTags: [String] {
        // Read before the kept tags, so a view that uses the tags still updates when the drills change.
        let drills = drills
        if let knownTags { return knownTags }
        let tags = cleanTags(drills.flatMap(\.tags))
        knownTags = tags
        return tags
    }

    var tagLibrary: TagLibrary { StoreTagLibrary(store: self) }

    /// An empty `to` removes the tag. A name that another tag has merges the two. Drills keep their saved time.
    func renameTag(_ from: String, _ to: String) {
        let clean = normalizeTag(to)
        let target = clean.isEmpty ? ""
            : allTags.first { $0.equalsIgnoringCase(clean) && !$0.equalsIgnoringCase(from) } ?? clean
        drills = drills.map { drill in drill.with { $0.tags = renamedTags(drill.tags, from: from, to: target) } }
        write(sport.key("drills"), drills)
        // Past sessions keep a deleted tag, because they record what was played at the time.
        if !target.isEmpty {
            history = history.map { record in
                if !record.versions.isEmpty || record.drills.contains(where: { !$0.versions.isEmpty }) { return record }
                return record.with { $0.tags = renamedTags(record.tags, from: from, to: target) }
            }
            write(sport.key("history"), history)
        }
        drillFilter = drillFilter.with { $0.tags = renamedTags(drillFilter.tags, from: from, to: target) }
    }

    // MARK: Drills

    func save(_ drill: Drill) {
        let cleaned = drill.with { $0.tags = cleanTags(drill.tags); $0.updatedAt = epochMillis() }
        drills = drills.contains { $0.id == cleaned.id } ? drills.map { $0.id == cleaned.id ? cleaned : $0 } : drills + [cleaned]
        write(sport.key("drills"), drills)
    }

    func remove(_ drill: Drill) {
        drills = drills.filter { $0.id != drill.id }
        if selected == drill.id { select(sport.firstPreset) }
        write(sport.key("drills"), drills)
        if drillCollections.contains(where: { $0.ids.contains(drill.id) }) {
            putCollections(drillCollections.map { group in group.with { $0.ids.remove(drill.id) } })
        }
        if trainingsUsing(drill.id) > 0 {
            trainings = trainings.map { t in t.with { $0.entries = t.entries.filter { $0.drillId != drill.id } } }
            write(sport.key("trainings"), trainings)
        }
    }

    // MARK: Collections

    var collectionNames: [String] { drillCollections.map(\.name) }

    func collection(_ name: String) -> Set<String>? { drillCollections.first { $0.name == name }?.ids }

    func markFineTipSeen() {
        fineTipSeen = true
        prefs.set("fineTipSeen", true)
    }

    func markCollectionTipSeen() {
        collectionTipSeen = true
        prefs.set("collectionTipSeen", true)
    }

    func collectionNameTaken(_ name: String, except: String? = nil) -> Bool {
        let clean = name.trimmed
        return [AllDrills, "All", "My Drills"].contains { $0.equalsIgnoringCase(clean) } ||
            drillCollections.contains { $0.name != except && $0.name.equalsIgnoringCase(clean) }
    }

    private func putCollections(_ next: [DrillCollection]) {
        drillCollections = next
        write(sport.key("drillCollections"), next)
    }

    func saveCollection(_ name: String, _ ids: Set<String>, original: String? = nil) {
        let clean = name.trimmed
        guard !clean.isEmpty, !collectionNameTaken(clean, except: original),
              original == nil || collection(original!) != nil, original != Favourites || clean == Favourites else { return }
        let members = ids.intersection(drills.map(\.id))
        if let original {
            putCollections(drillCollections.map { $0.name == original ? DrillCollection(name: clean, ids: members) : $0 })
        } else {
            putCollections(drillCollections + [DrillCollection(name: clean, ids: members)])
        }
    }

    func removeCollection(_ name: String) {
        if name == Favourites { return }
        putCollections(drillCollections.filter { $0.name != name })
    }

    func setMembership(_ name: String, _ drillId: String, _ included: Bool) {
        guard let ids = collection(name), included != ids.contains(drillId), drills.contains(where: { $0.id == drillId })
        else { return }
        putCollections(drillCollections.map { group in
            group.name != name ? group : group.with { if included { $0.ids.insert(drillId) } else { $0.ids.remove(drillId) } }
        })
    }

    // MARK: Trainings and outings

    func training(_ id: String?) -> Training? {
        guard let id else { return nil }
        return trainings.first { $0.id == id } ?? builtInTrainings.first { $0.id == id }
    }

    func isBuiltInTraining(_ id: String) -> Bool { builtInTrainings.contains { $0.id == id } }

    private func putOuting(_ next: Outing?) {
        outing = next
        write(sport.key("outing"), next)
    }

    func playOuting(_ trainingId: String, entryId: String?, now: Int, resume: Bool = false) {
        if let current = outing, current.trainingId == trainingId {
            putOuting(current.with { $0.entryId = entryId; $0.newSpan = resume || current.newSpan })
        } else {
            putOuting(Outing(trainingId: trainingId, entryId: entryId, startedAt: now))
        }
    }

    func addOutingProgress(_ trainingId: String, entryId: String, balls: Int, ms: Int, now: Int, snapshot: Data? = nil) {
        guard let current = outing, current.trainingId == trainingId else { return }
        let next = current.add(entryId, balls: balls, ms: ms, now: now, snapshot: snapshot)
        if next != current { putOuting(next) }
    }

    @discardableResult
    func endOuting(_ endedAt: Int) -> SessionRecord? {
        guard let current = outing else { return nil }
        putOuting(nil)
        let training = training(current.trainingId)
        let record = current.record(training, training.map(itemsOf) ?? [], endedAt: endedAt)
        if let record { addRecord(record) }
        return record
    }

    func lapseOuting(_ now: Int) {
        if let current = outing, current.lapsed(now) { endOuting(current.updatedAt) }
    }

    func rememberActiveSession(_ session: ActiveSession) {
        if activeSession == session { return }
        activeSession = session
        write("activeSession", session)
    }

    func clearActiveSession() {
        if activeSession == nil { return }
        activeSession = nil
        write("activeSession", nil as ActiveSession?)
    }

    func expireActiveSession(_ now: Int) {
        if let saved = activeSession, saved.expired(now) { clearActiveSession() }
    }

    func placeIn(_ training: Training, _ items: [TrainingItem]? = nil) -> TrainingPlace? {
        guard let current = outing, current.trainingId == training.id else { return nil }
        return current.placeIn(items ?? itemsOf(training))
    }

    var shownHistory: [SessionRecord] { sampleHistory ?? history }

    func showSampleHistory(_ on: Bool) {
        sampleHistory = on ? sampleSessions(presets, BuiltInTrainings.forSport(sport)) : nil
        #if DEBUG
        prefs.set("sampleSessions", on)
        #endif
    }

    func addRecord(_ record: SessionRecord) { putHistory([record] + history) }

    private(set) var supportPromptPending = false

    /// Switched off for now; Settings › Support still opens the sheet.
    static let automaticSupportPrompt = false

    /// Asks for support once five sessions are saved, across both sports, on a day after the fifth one.
    func queueSupportPrompt(today: Date = Date(), enabled: Bool = AdvancedStore.automaticSupportPrompt) {
        guard enabled, prefs.bool("supportPromptShown") != true else { return }
        let total = Sport.allCases.reduce(0) { count, sport in
            let records = sport == self.sport ? history : read([SessionRecord].self, sport.key("history")) ?? []
            return count + records.count
        }
        guard total >= 5 else { return }
        let day = localEpochDay(today)
        guard let milestone = prefs.string("supportMilestoneDay").flatMap(Int.init) else {
            prefs.set("supportMilestoneDay", String(day))
            return
        }
        if day > milestone { supportPromptPending = true }
    }

    func markSupportPromptShown() {
        prefs.set("supportPromptShown", true)
        supportPromptPending = false
    }

    func removeRecord(_ id: String) { changeShownHistory { $0.filter { $0.id != id } } }
    func restoreHistory(_ previous: [SessionRecord]) { changeShownHistory { _ in previous } }
    func removeRecords(_ ids: Set<String>) { changeShownHistory { $0.filter { !ids.contains($0.id) } } }
    func addDrillsToTraining(_ drillIds: [String], _ trainingId: String) {
        changeShownHistory { $0.addingDrills(drillIds, trainingId: trainingId) }
    }

    private func changeShownHistory(_ change: ([SessionRecord]) -> [SessionRecord]) {
        if let sample = sampleHistory { sampleHistory = change(sample); return }
        putHistory(change(history))
    }

    private func putHistory(_ next: [SessionRecord]) {
        history = next
        write(sport.key("history"), history)
    }

    func saveTraining(_ training: Training) {
        let clean = training.with { $0.name = training.name.trimmed.ifBlank("Untitled training") }
        trainings = trainings.contains { $0.id == clean.id } ? trainings.map { $0.id == clean.id ? clean : $0 } : trainings + [clean]
        write(sport.key("trainings"), trainings)
    }

    func removeTraining(_ training: Training) {
        let cover = trainings.first { $0.id == training.id }?.cover ?? training.cover
        trainings = trainings.filter { $0.id != training.id }
        if selected == training.id { select(sport.firstPreset) }
        write(sport.key("trainings"), trainings)
        CoverPhotos.delete(cover)
    }

    /// Deletes the photo the training showed before. No other training uses it.
    func setTrainingCover(_ training: Training, _ cover: String?) {
        let current = trainings.first { $0.id == training.id } ?? training
        if current.cover == cover { return }
        saveTraining(current.with { $0.cover = cover })
        CoverPhotos.delete(current.cover)
    }

    @discardableResult
    func copyTraining(_ training: Training, _ name: String) -> Training {
        let made = training.with {
            $0.name = name
            $0.id = newId()
            $0.entries = training.entries.map { TrainingEntry(drillId: $0.drillId, balls: $0.balls) }
            $0.cover = CoverPhotos.duplicate(training.cover)
        }
        saveTraining(made)
        return made
    }

    func trainingsUsing(_ drillId: String) -> Int { trainings.filter { $0.entries.contains { $0.drillId == drillId } }.count }

    func itemsOf(_ training: Training) -> [TrainingItem] {
        training.entries.compactMap { entry in
            if let drill = drills.first(where: { $0.id == entry.drillId }) { return TrainingItem(entry: entry, drill: drill, preset: nil) }
            if let preset = preset(entry.drillId) { return TrainingItem(entry: entry, drill: nil, preset: preset) }
            return nil
        }
    }

    func trainingNameTaken(_ name: String, exceptId: String) -> Bool {
        trainings.contains { $0.id != exceptId && $0.name.trimmed.equalsIgnoringCase(name.trimmed) }
    }
    func suggestTrainingName(_ base: String = "My training") -> String { uniqueName(base, trainings.map(\.name)) }
    func suggestTrainingCopyName(_ training: Training) -> String { copyName(training.name, trainings.map(\.name)) }

    // MARK: Drafts, quick shot and bag positions

    func saveDraft(_ drill: Drill?) {
        draft = drill
        write(sport.key("draft"), drill)
    }

    func saveRandomDraft(_ drill: Drill?) {
        randomDraft = drill
        write(sport.key("randomDraft"), drill)
    }

    func saveCustom(_ drill: Drill) {
        custom = drill.with { $0.tags = [] }
        write(sport.key("custom"), custom)
    }

    func saveCustomPosition(_ position: CustomBagPosition) {
        let clean = position.with { $0.name = position.name.trimmed.ifBlank("Custom position"); $0.sport = sport }
        customPositions = customPositions.contains { $0.id == clean.id }
            ? customPositions.map { $0.id == clean.id ? clean : $0 } : customPositions + [clean]
        write(sport.key("customPositions"), customPositions)
        let updatedDrills = drills.map { $0.syncCustomBag(clean) }
        if updatedDrills != drills {
            drills = updatedDrills
            write(sport.key("drills"), drills)
        }
        if let synced = draft?.syncCustomBag(clean), synced != draft {
            draft = synced
            write(sport.key("draft"), synced)
        }
        if let synced = randomDraft?.syncCustomBag(clean), synced != randomDraft {
            randomDraft = synced
            write(sport.key("randomDraft"), synced)
        }
        let updatedCustom = custom.syncCustomBag(clean)
        if updatedCustom != custom {
            custom = updatedCustom
            write(sport.key("custom"), custom)
        }
    }

    func drillsUsingCustomPosition(_ id: String) -> Int { drills.filter { $0.customBag?.id == id }.count }

    func removeCustomPosition(_ id: String) {
        customPositions = customPositions.filter { $0.id != id }
        write(sport.key("customPositions"), customPositions)
    }

    func nameTaken(_ name: String, exceptId: String) -> Bool {
        drills.contains { $0.id != exceptId && $0.name.trimmed.equalsIgnoringCase(name.trimmed) }
    }
    func suggestName(_ drill: Drill) -> String { uniqueName(drill.name, drills.filter { $0.id != drill.id }.map(\.name)) }
    func suggestCopyName(_ drill: Drill) -> String { copyName(drill.name, drills.map(\.name)) }

    func select(_ id: String) {
        selected = id
        prefs.set(sport.key("selected"), id)
    }

    // MARK: Settings

    func setWarningEnabled(_ value: Bool) { warning = value; prefs.set("warning", value) }

    var drillFilter: DrillFilter {
        get { drillFilters[sport] ?? DrillFilter() }
        set { drillFilters[sport] = newValue }
    }

    /// Loosens the filter so a drill just saved or copied shows.
    func revealDrill(_ id: String) {
        if let drill = drills.first(where: { $0.id == id }) { drillFilter = drillFilter.showing(drill) }
    }

    func chooseDrillSort(_ value: DrillSort) { drillSort = value; prefs.set("drillSort", value.rawValue) }

    func markMachineSeen(_ machine: String) {
        if seenMachines.contains(machine) { return }
        seenMachines.insert(machine)
        write("seenMachines", seenMachines.sorted())
    }

    func changeFeedSeconds(_ value: Bool) {
        feedSeconds = value
        prefs.set("feedSeconds", value)
    }

    func changeKitchenStyle(_ value: KitchenStyle) {
        kitchenStyle = value
        prefs.set("kitchenStyle", value.rawValue)
    }

    /// The profile calibrated on `sport`'s court. Tennis profiles keep the machine's name as their key.
    func calibrationFor(_ machine: String?, _ sport: Sport = .Tennis) -> CalibrationProfile? {
        machine.flatMap { calibrations[sport.key($0)] } ?? calibrations[sport.key("default")]
    }

    /// The profile that shot predictions use: on padel, the tennis one until the machine is calibrated on padel.
    func predictionCalibration(_ machine: String?, _ sport: Sport) -> CalibrationProfile? {
        calibrationFor(machine, sport) ?? (sport == .Padel ? calibrationFor(machine, .Tennis) : nil)
    }

    func saveCalibration(_ profile: CalibrationProfile) {
        calibrations[profile.sport.key(profile.machineId)] = profile
        write("calibrations", calibrations)
        if profile.machineId != "default" { markMachineSeen(profile.machineId) }
    }

    func clearCalibration(_ machine: String, _ sport: Sport = .Tennis) {
        var next = calibrations
        next[sport.key(machine)] = nil
        next[sport.key("default")] = nil
        if next == calibrations { return }
        calibrations = next
        write("calibrations", calibrations)
    }

    func markCalibrationGuideSeen() {
        if calibrationGuideSeen { return }
        calibrationGuideSeen = true
        prefs.set("calibrationGuideSeen", true)
    }

    func showDynamicGuideOnEntry(_ show: Bool) {
        showDynamicGuideOnOpen = show
        prefs.set("showDynamicGuideOnOpen", show)
    }

    func advanceWelcome(_ next: Welcome) {
        welcome = next
        prefs.set("welcome", next.rawValue)
    }

    func markStepSwipeHintSeen() {
        if stepSwipeHintSeen { return }
        stepSwipeHintSeen = true
        prefs.set("stepSwipeHintSeen", true)
    }

    func setInlineDrillPreviewEnabled(_ value: Bool) { inlineDrillPreview = value; prefs.set("inlineDrillPreview", value) }
    func changeBagStyle(_ value: BagStyle) { bagStyle = value; prefs.set("bagStyle", value.rawValue) }
    func changePreviewSpeed(_ value: PreviewSpeed) { previewSpeed = value; prefs.set("previewSpeed", value.rawValue) }
    func changeCourtSide(_ value: CourtSide) { courtSide = value; prefs.set("courtSide", value.rawValue) }

    // MARK: Backup

    func exportBackup(_ trainingIds: Set<String>, _ drillIds: Set<String>) -> LibraryBackup {
        buildBackup(sport, trainings, drills, customPositions, trainingIds, drillIds)
    }

    func importBackup(_ backup: LibraryBackup, _ trainingIds: Set<String>, _ drillIds: Set<String>) -> ImportResult {
        let target = backup.sport
        let currentDrills = target == sport ? drills : (read([Drill].self, target.key("drills")) ?? [])
        let currentTrainings = target == sport ? trainings : (read([Training].self, target.key("trainings")) ?? [])
        let currentPositions = target == sport ? customPositions : (read([CustomBagPosition].self, target.key("customPositions")) ?? [])
        let merged = mergeBackup(currentDrills, currentTrainings, currentPositions, backup, trainingIds, drillIds)
        write(target.key("drills"), merged.drills)
        write(target.key("trainings"), merged.trainings)
        write(target.key("customPositions"), merged.customPositions)
        if target == sport {
            drills = merged.drills
            trainings = merged.trainings
            customPositions = merged.customPositions
        }
        return ImportResult(trainingsAdded: merged.trainingsAdded, drillsAdded: merged.drillsAdded, sport: target)
    }
}

private struct StoreTagLibrary: TagLibrary {
    let store: AdvancedStore
    var tags: [String] { MainActor.assumeIsolated { store.allTags } }
    func uses(_ tag: String) -> Int {
        MainActor.assumeIsolated { store.drills.filter { drill in drill.tags.contains { $0.equalsIgnoringCase(tag) } }.count }
    }
    func rename(_ from: String, _ to: String) { MainActor.assumeIsolated { store.renameTag(from, to) } }
    func delete(_ tag: String) { MainActor.assumeIsolated { store.renameTag(tag, "") } }
}

/// Days since 1 January 1970 of `date`'s calendar day where the user is, as Java's LocalDate.toEpochDay.
func localEpochDay(_ date: Date, calendar: Calendar = .current) -> Int {
    var utc = Calendar(identifier: .gregorian)
    utc.timeZone = TimeZone(identifier: "UTC")!
    let day = utc.date(from: calendar.dateComponents([.year, .month, .day], from: date)) ?? date
    return Int((day.timeIntervalSince1970 / 86_400).rounded(.down))
}

enum KitchenStyle: String, CaseIterable, Sendable { case Dark, Light }
