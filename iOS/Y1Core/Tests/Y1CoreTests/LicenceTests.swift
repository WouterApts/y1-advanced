import XCTest
@testable import Y1Core

final class LicenceTests: XCTestCase {
    private func headings(_ blocks: [LicenceBlock]) -> [String] {
        blocks.compactMap { if case let .heading(text) = $0 { text } else { nil } }
    }

    private func paragraphs(_ blocks: [LicenceBlock]) -> [(lead: String?, text: String, item: Bool)] {
        blocks.compactMap { if case let .paragraph(lead, text, item) = $0 { (lead, text, item) } else { nil } }
    }

    func testGplSectionsBecomeHeadingsAndParagraphsJoin() {
        let gpl = licenceBlocks(Licence.Gpl3.text())
        let titles = headings(gpl)
        XCTAssertEqual(titles.first, "GNU GENERAL PUBLIC LICENSE\nVersion 3, 29 June 2007")
        for title in ["Preamble", "TERMS AND CONDITIONS", "0. Definitions.", "17. Interpretation of Sections 15 and 16."] {
            XCTAssertTrue(titles.contains(title), title)
        }
        XCTAssertTrue(paragraphs(gpl).allSatisfy { !$0.text.contains("\n") && !$0.text.contains("  ") })
    }

    func testApacheSectionsLeadTheirParagraph() {
        let apache = licenceBlocks(Licence.Apache2.text())
        let found = paragraphs(apache)
        XCTAssertTrue(found.contains { $0.lead == "2. Grant of Copyright License." })
        XCTAssertTrue(found.contains { $0.item && $0.text.hasPrefix("(a) You must give") })
        XCTAssertTrue(headings(apache).contains("1. Definitions."))
    }
}
