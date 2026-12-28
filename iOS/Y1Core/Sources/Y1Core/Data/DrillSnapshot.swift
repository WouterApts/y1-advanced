import Foundation

/// Keep the editable drill and the seed used to play it. The generated loop belongs only to playback.
struct DrillSnapshot: Codable, Hashable, Sendable {
    let drill: Drill
    let seed: Int

    static func played(_ drill: Drill?, _ preset: Preset?, program: Y1Program, seed: Int) -> DrillSnapshot? {
        guard var source = drill ?? preset?.cardDrill(), let first = program.entries.first else { return nil }
        if source.graph != nil {
            source.updatedAt = 0
            return DrillSnapshot(drill: source, seed: seed)
        }
        if source.shot != nil {
            source.shot?.feed = 10 - first.timing
        } else {
            let steps = source.steps
            source.steps = program.entries.enumerated().map { index, visit in
                steps[visit.selectionIndex].with {
                    $0.id = String(index)
                    $0.feed = 10 - visit.timing
                    $0.count = visit.count
                }
            }
        }
        source.updatedAt = 0
        return DrillSnapshot(drill: source, seed: source.shot?.runMode.random == true ? seed : 0)
    }

    // Only the opened drill needs decoding. Keep a plain JSON fallback for platforms without compression.
    func pack() -> Data? {
        let encoder = JSONEncoder()
        encoder.outputFormatting = .sortedKeys
        guard let data = try? encoder.encode(self) else { return nil }
        #if canImport(Darwin)
        if let compressed = try? (data as NSData).compressed(using: .zlib) { return Data([1]) + (compressed as Data) }
        #endif
        return Data([0]) + data
    }

    static func unpack(_ data: Data) -> DrillSnapshot? {
        guard let marker = data.first else { return nil }
        var body = Data(data.dropFirst())
        #if canImport(Darwin)
        if marker == 1 {
            guard let raw = try? (body as NSData).decompressed(using: .zlib) else { return nil }
            body = raw as Data
        }
        #endif
        return try? JSONDecoder().decode(Self.self, from: body)
    }
}

struct PlayedVersion: Codable, Hashable, Sendable {
    let snapshot: Data
    var balls: Int
    var ms: Int
}

struct SessionSpan: Codable, Hashable, Sendable {
    let start: Int
    var end: Int
}
