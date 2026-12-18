enum CoverArt: String, CaseIterable, Sendable {
    case ForehandMan, ForehandWoman, BackhandMan, BackhandWoman, PadelLungeMan, PickleballForehandWoman

    var id: String {
        switch self {
        case .ForehandMan: "forehand-man"
        case .ForehandWoman: "forehand-woman"
        case .BackhandMan: "backhand-man"
        case .BackhandWoman: "backhand-woman"
        case .PadelLungeMan: "padel-lunge-man"
        case .PickleballForehandWoman: "pickleball-forehand-woman"
        }
    }

    /// The image's name in the asset catalogue.
    var imageName: String { "cover_" + id.replacingOccurrences(of: "-", with: "_") }

    var label: String {
        switch self {
        case .ForehandMan: "Forehand, man"
        case .ForehandWoman: "Forehand, woman"
        case .BackhandMan: "Backhand, man"
        case .BackhandWoman: "Backhand, woman"
        case .PadelLungeMan: "Padel lunge, man"
        case .PickleballForehandWoman: "Pickleball forehand, woman"
        }
    }

    /// Scale on top of filling the frame.
    var zoom: Double {
        switch self {
        case .ForehandMan, .ForehandWoman: 1.3
        case .BackhandMan, .PadelLungeMan: 1
        case .PickleballForehandWoman: 1.19
        // Leave room above the raised racket and below both shoes.
        case .BackhandWoman: 1.2
        }
    }

    /// Compose's BiasAlignment: −1 is the left or top edge, 1 the right or bottom edge.
    var bias: (x: Double, y: Double) { self == .BackhandWoman ? (0.35, -0.25) : (0, 0) }

    var sport: Sport {
        switch self {
        case .PadelLungeMan: .Padel
        case .PickleballForehandWoman: .Pickleball
        default: .Tennis
        }
    }

    var key: String { "art:\(id)" }
}

enum Cover: Hashable, Sendable {
    case art(CoverArt)
    case photo(String)
    case court

    var key: String? {
        switch self {
        case .art(let art): art.key
        case .photo(let file): "photo:\(file)"
        case .court: nil
        }
    }

    var label: String {
        switch self {
        case .art(let art): art.label
        case .photo: "Your photo"
        case .court: "Court"
        }
    }
}

func coverOf(_ key: String?) -> Cover {
    guard let key else { return .court }
    if key.hasPrefix("art:") {
        let id = String(key.dropFirst(4))
        return CoverArt.allCases.first { $0.id == id }.map(Cover.art) ?? .court
    }
    // Allow a bare file name only, so a stored key can never point outside the covers folder.
    if key.hasPrefix("photo:") {
        let file = String(key.dropFirst(6))
        return !file.trimmed.isEmpty && !file.contains("/") && file != ".." ? .photo(file) : .court
    }
    return .court
}
