import Foundation

/// The licences the About page shows, with the text file each one reads.
enum Licence: String, CaseIterable, Sendable {
    case Gpl3, Apache2

    var label: String {
        switch self {
        case .Gpl3: "GPL-3.0"
        case .Apache2: "Apache-2.0"
        }
    }

    var fileName: String {
        switch self {
        case .Gpl3: "gpl-3.0"
        case .Apache2: "apache-2.0"
        }
    }

    /// The licence text from the bundle's licenses folder.
    func text(bundle: Bundle = CoreResources.bundle) -> String {
        let url = bundle.url(forResource: fileName, withExtension: "txt", subdirectory: "licenses")
            ?? bundle.url(forResource: fileName, withExtension: "txt")
        return url.flatMap { try? String(contentsOf: $0, encoding: .utf8) } ?? ""
    }
}

let Disclaimer = "Independent app. Not made, endorsed or supported by Nisplay. " +
    "Nisplay and Y1 are trademarks of their owner."

let PrivacyText = "No accounts, ads or tracking, and no internet access. Your drills, trainings, " +
    "history and photos stay on this phone. Bluetooth is used only to talk to your Y1."

let RiskText = "A ball machine can injure people. You use this app at your own risk, without warranty."

enum LicenceBlock: Hashable, Sendable {
    case heading(String)
    case paragraph(lead: String?, text: String, item: Bool)
}

/// The licence files break lines at about 72 characters. This joins the lines of each paragraph so the phone wraps the
/// text itself.
func licenceBlocks(_ text: String) -> [LicenceBlock] {
    let sectionTitle = try! NSRegularExpression(pattern: #"^\d+\.\s[A-Z].{0,80}\.$"#)
    let sectionLead = try! NSRegularExpression(pattern: #"^(\d+\.\s[A-Z][^.]{0,60}\.)\s+(.+)$"#)
    let itemStart = try! NSRegularExpression(pattern: #"^\(?[a-z0-9]\)\s"#)
    let chunks = text.replacingOccurrences(of: "\r\n", with: "\n")
        .replacingOccurrences(of: #"\n\s*\n"#, with: "\u{0}", options: .regularExpression)
        .split(separator: "\u{0}", omittingEmptySubsequences: false)
    return chunks.compactMap { chunk in
        let lines = chunk.split(separator: "\n", omittingEmptySubsequences: false).map(String.init)
            .filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }
        if lines.isEmpty { return nil }
        let joined = lines.map { $0.trimmingCharacters(in: .whitespaces) }.joined(separator: " ")
            .replacingOccurrences(of: " {2,}", with: " ", options: .regularExpression)
        let whole = NSRange(joined.startIndex..., in: joined)
        let centred = lines.allSatisfy { line in
            let trimmed = line.trimmingCharacters(in: .whitespaces)
            let indent = line.count - line.drop { $0 == " " || $0 == "\t" }.count
            return indent >= 12 && trimmed.count < 50
        }
        if centred { return .heading(lines.map { $0.trimmingCharacters(in: .whitespaces) }.joined(separator: "\n")) }
        if lines.count == 1, sectionTitle.firstMatch(in: joined, range: whole) != nil { return .heading(joined) }
        let item = itemStart.firstMatch(in: joined, range: whole) != nil
        if let lead = sectionLead.firstMatch(in: joined, range: whole),
           let first = Range(lead.range(at: 1), in: joined), let rest = Range(lead.range(at: 2), in: joined) {
            return .paragraph(lead: String(joined[first]), text: String(joined[rest]), item: item)
        }
        return .paragraph(lead: nil, text: joined, item: item)
    }
}
