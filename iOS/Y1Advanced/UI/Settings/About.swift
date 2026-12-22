import SwiftUI

/// Settings › About: the app's version, disclaimer, privacy and safety notes, and licences.
///
/// Android lists AndroidX, Compose, Kotlin and Reorderable under Apache-2.0. The iOS app uses only Apple's frameworks,
/// so besides the app's own licence it lists Roboto alone, which draws the battery reading.
struct AboutScreen: View {
    let back: () -> Void
    let openLicence: (String) -> Void
    @Environment(\.palette) private var palette
    @State private var scrolled = false

    private var version: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""
    }

    var body: some View {
        VStack(spacing: 0) {
            PageTitle(title: "About", back: back).headerBand(showDivider: scrolled)
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    HStack(spacing: 16) {
                        Image("about_icon").resizable()
                            .frame(width: 56, height: 56)
                            .clipShape(RoundedRectangle(cornerRadius: Radius.medium, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: Radius.medium, style: .continuous)
                                .strokeBorder(palette.outlineVariant, lineWidth: 1))
                            .accessibilityHidden(true)
                        VStack(alignment: .leading, spacing: 0) {
                            Text("Y1 Advanced").textStyle(Typo.titleLarge).foregroundStyle(palette.onSurface)
                            if !version.isEmpty { Caption("Version \(version)") }
                        }
                    }
                    .padding(.horizontal, 20).padding(.top, 16)
                    Caption(Disclaimer).padding(.horizontal, 20).padding(.top, 16)
                    AboutText(title: "Privacy", text: PrivacyText)
                    AboutText(title: "Safety", text: RiskText)
                    SettingsGroup(title: "Licences") {
                        SettingsRow(icon: .description, tint: palette.onSurfaceVariant, title: "Y1 Advanced",
                                    action: { openLicence(Licence.Gpl3.rawValue) }, value: Licence.Gpl3.label)
                        SettingsDivider()
                        SettingsRow(icon: .description, tint: palette.onSurfaceVariant, title: "Roboto",
                                    action: { openLicence(Licence.Apache2.rawValue) }, detail: "Battery digits",
                                    value: Licence.Apache2.label)
                    }
                }
                .padding(.bottom, 24)
            }
            .onScrollGeometryChange(for: Bool.self) { $0.contentOffset.y + $0.contentInsets.top > 0 } action: { _, on in
                scrolled = on
            }
        }
    }
}

private struct AboutText: View {
    let title: String
    let text: String
    @Environment(\.palette) private var palette

    var body: some View {
        SettingsGroup(title: title) {
            Text(text).textStyle(Typo.bodyMedium).foregroundStyle(palette.onSurface)
                .padding(.horizontal, 20).padding(.vertical, 14)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}

/// A licence's text, its paragraphs joined so they wrap to the screen.
struct LicenceScreen: View {
    let name: String
    let back: () -> Void
    @Environment(\.palette) private var palette
    @State private var blocks: [LicenceBlock] = []
    @State private var scrolled = false

    var body: some View {
        let licence = Licence(rawValue: name) ?? .Gpl3
        VStack(spacing: 0) {
            PageTitle(title: licence.label, back: back).headerBand(showDivider: scrolled)
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 0) {
                    ForEach(Array(blocks.enumerated()), id: \.offset) { _, block in
                        switch block {
                        case let .heading(text):
                            Text(text).textStyle(Typo.titleMedium).foregroundStyle(palette.onSurface)
                                .padding(.top, 24).padding(.bottom, 2)
                        case let .paragraph(lead, text, item):
                            ((lead.map { Text($0 + " ").textStyle(Typo.titleSmall) } ?? Text("")) + Text(text))
                                .foregroundColor(palette.onSurface)
                                .padding(.top, 12)
                                .padding(.leading, item ? 16 : 0)
                        }
                    }
                }
                .textStyle(Typo.bodyMedium)
                .padding(EdgeInsets(top: 4, leading: 20, bottom: 32, trailing: 20))
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .background(palette.surface)
            .onScrollGeometryChange(for: Bool.self) { $0.contentOffset.y + $0.contentInsets.top > 0 } action: { _, on in
                scrolled = on
            }
        }
        .task(id: name) {
            blocks = await Task.detached { licenceBlocks(licence.text()) }.value
        }
    }
}
