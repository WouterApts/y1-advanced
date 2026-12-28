import Foundation

struct LibraryBackup: Codable, Hashable, Sendable, Copyable {
    /// Version 2 has aims or angles between the usual steps, which older apps cannot play.
    static let CurrentVersion = 2

    var version: Int = CurrentVersion
    var sport: Sport = .Tennis
    var exportedAt: Int = 0
    var trainings: [Training] = []
    var drills: [Drill] = []
    var customPositions: [CustomBagPosition] = []

    init(version: Int = CurrentVersion, sport: Sport = .Tennis, exportedAt: Int = 0, trainings: [Training] = [],
         drills: [Drill] = [], customPositions: [CustomBagPosition] = []) {
        self.version = version; self.sport = sport; self.exportedAt = exportedAt; self.trainings = trainings
        self.drills = drills; self.customPositions = customPositions
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        version = try c.value(.version, or: Self.CurrentVersion)
        sport = try c.value(.sport, or: .Tennis)
        exportedAt = try c.value(.exportedAt, or: 0)
        trainings = try c.value(.trainings, or: [])
        drills = try c.value(.drills, or: [])
        customPositions = try c.value(.customPositions, or: [])
    }
}

struct MergedLibrary: Sendable {
    let drills: [Drill]
    let trainings: [Training]
    let customPositions: [CustomBagPosition]
    let drillsAdded: Int
    let trainingsAdded: Int
}

struct ImportResult: Hashable, Sendable {
    let trainingsAdded: Int
    let drillsAdded: Int
    let sport: Sport
}

struct BackupError: LocalizedError {
    let message: String
    var errorDescription: String? { message }
}

func backupFileName(_ sport: Sport, now: Int = epochMillis()) -> String {
    let format = DateFormatter()
    format.locale = Locale(identifier: "en_US_POSIX")
    format.dateFormat = "yyyy-MM-dd"
    return "y1-\(sport.rawValue.lowercased())-\(format.string(from: Date(timeIntervalSince1970: Double(now) / 1000))).json"
}

func encodeBackup(_ backup: LibraryBackup) throws -> Data {
    let encoder = JSONEncoder()
    encoder.outputFormatting = [.prettyPrinted, .withoutEscapingSlashes]
    return try encoder.encode(backup)
}

func decodeBackup(_ raw: Data) -> Result<LibraryBackup, Error> {
    Result {
        let parsed = try JSONDecoder().decode(LibraryBackup.self, from: raw)
        guard (1...LibraryBackup.CurrentVersion).contains(parsed.version) else {
            throw BackupError(message: "Unsupported backup version (\(parsed.version)).")
        }
        guard !parsed.trainings.isEmpty || !parsed.drills.isEmpty else {
            throw BackupError(message: "This file has no trainings or drills.")
        }
        return parsed.with {
            // Photo covers cannot travel inside the JSON file.
            $0.trainings = parsed.trainings.map { t in t.with { $0.cover = portableCover(t.cover) } }
            $0.drills = parsed.drills.map { d in d.with { $0.tags = cleanTags(d.tags) } }
        }
    }
}

private func portableCover(_ cover: String?) -> String? {
    if case .art(let art) = coverOf(cover) { return art.key }
    return nil
}

/// Other files stay version 1, so older apps can still open them.
private func versionFor(_ drills: [Drill]) -> Int { drills.contains(where: \.hasFineSteps) ? LibraryBackup.CurrentVersion : 1 }

private extension Drill {
    var hasFineSteps: Bool {
        func fine(_ angle: Int, _ aims: Float?...) -> Bool {
            !ProgramLevels.angle.contains(angle) || aims.contains { $0.map { !ProgramLevels.aim.contains($0) } ?? false }
        }
        return shot.map { fine($0.angle, $0.aim, $0.spread) } ?? false ||
            (steps + (graph?.targets ?? [])).contains { fine($0.angle, $0.aim) }
    }
}

/// Includes every saved drill that a chosen training plays, so imported trainings keep their entries.
func buildBackup(_ sport: Sport, _ allTrainings: [Training], _ allDrills: [Drill], _ allCustomPositions: [CustomBagPosition],
                 _ selectedTrainingIds: Set<String>, _ selectedDrillIds: Set<String>, now: Int = epochMillis()) -> LibraryBackup {
    let chosenTrainings = allTrainings.filter { selectedTrainingIds.contains($0.id) }
        .map { t in t.with { $0.cover = portableCover(t.cover) } }
    let requiredDrillIds = Set(chosenTrainings.flatMap { $0.entries.map(\.drillId) })
    let chosenDrills = allDrills.filter { selectedDrillIds.contains($0.id) || requiredDrillIds.contains($0.id) }
    let usedCustomIds = Set(chosenDrills.compactMap { $0.customBag?.id })
    let customPositions = (allCustomPositions.filter { usedCustomIds.contains($0.id) } + chosenDrills.compactMap(\.customBag))
        .distinct(by: \.id)
    return LibraryBackup(version: versionFor(chosenDrills), sport: sport, exportedAt: now, trainings: chosenTrainings,
                         drills: chosenDrills, customPositions: customPositions)
}

private extension Drill {
    func sameContent(_ other: Drill) -> Bool {
        name.trimmed.equalsIgnoringCase(other.name.trimmed) &&
            placement == other.placement &&
            customBag == other.customBag &&
            shot == other.shot &&
            graph == other.graph &&
            note == other.note &&
            cleanTags(tags) == cleanTags(other.tags) &&
            steps.count == other.steps.count &&
            zip(steps, other.steps).allSatisfy { a, b in a.with { $0.id = "" } == b.with { $0.id = "" } }
    }
}

/// Skips items that are already there, so importing a file twice adds nothing. A clashing name gets a numbered copy.
func mergeBackup(_ existingDrills: [Drill], _ existingTrainings: [Training], _ existingCustomPositions: [CustomBagPosition],
                 _ backup: LibraryBackup, _ selectedTrainingIds: Set<String>, _ selectedDrillIds: Set<String>,
                 now: Int = epochMillis()) -> MergedLibrary {
    let chosenTrainings = backup.trainings.filter { selectedTrainingIds.contains($0.id) }
    var existingDrillIds = Set(existingDrills.map(\.id))
    let neededDrillIds = Set(chosenTrainings.flatMap { $0.entries.map(\.drillId) }.filter { !existingDrillIds.contains($0) })
    let incomingDrills = backup.drills.filter { selectedDrillIds.contains($0.id) || neededDrillIds.contains($0.id) }

    var drills = existingDrills
    var usedDrillNames = drills.map(\.name)
    var drillIdMap: [String: String] = [:]
    var drillsAdded = 0

    for raw in incomingDrills {
        let incoming = raw.with { $0.tags = cleanTags(raw.tags) }
        if let identical = drills.first(where: { $0.sameContent(incoming) }) {
            drillIdMap[incoming.id] = identical.id
            continue
        }
        let newDrillId = existingDrillIds.contains(incoming.id) || incoming.id.trimmed.isEmpty ? newId() : incoming.id
        let newName = uniqueName(incoming.name, usedDrillNames)
        drills.append(incoming.with { $0.id = newDrillId; $0.name = newName; $0.updatedAt = now })
        existingDrillIds.insert(newDrillId)
        usedDrillNames.append(newName)
        drillIdMap[incoming.id] = newDrillId
        drillsAdded += 1
    }

    var customPositions = existingCustomPositions
    var existingCustomIds = Set(customPositions.map(\.id))
    let backupPositions = Dictionary(backup.customPositions.map { ($0.id, $0) }, uniquingKeysWith: { _, last in last })
    for bag in drills.compactMap(\.customBag) where existingCustomIds.insert(bag.id).inserted {
        customPositions.append((backupPositions[bag.id] ?? bag).with { $0.sport = backup.sport })
    }

    var trainings = existingTrainings
    var existingTrainingIds = Set(trainings.map(\.id))
    var usedTrainingNames = trainings.map(\.name)
    var trainingsAdded = 0

    for incoming in chosenTrainings {
        let remapped = incoming.entries.map { TrainingEntry(drillId: drillIdMap[$0.drillId] ?? $0.drillId, balls: $0.balls) }
        let identical = trainings.contains { existing in
            existing.name.trimmed.equalsIgnoringCase(incoming.name.trimmed) &&
                existing.entries.map(\.drillId) == remapped.map(\.drillId)
        }
        if identical { continue }
        let newTrainingId = existingTrainingIds.contains(incoming.id) || incoming.id.trimmed.isEmpty ? newId() : incoming.id
        let newName = uniqueName(incoming.name.ifBlank("Untitled training"), usedTrainingNames)
        trainings.append(incoming.with {
            $0.id = newTrainingId; $0.name = newName; $0.entries = remapped; $0.cover = portableCover(incoming.cover)
        })
        existingTrainingIds.insert(newTrainingId)
        usedTrainingNames.append(newName)
        trainingsAdded += 1
    }

    return MergedLibrary(drills: drills, trainings: trainings, customPositions: customPositions,
                         drillsAdded: drillsAdded, trainingsAdded: trainingsAdded)
}
