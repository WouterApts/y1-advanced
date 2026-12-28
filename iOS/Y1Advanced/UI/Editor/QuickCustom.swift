import SwiftUI

/// Quick Shot: one repeating shot or a pattern. `saved` is false for the Quick Shot on Home and true for a saved drill.
struct CustomShotScreen: View {
    let drill: Drill
    let saved: Bool
    let change: (Drill) -> Void
    let back: () -> Void
    let start: () -> Void
    let suggestedName: String
    let nameTaken: (String) -> Bool
    var tagLibrary: TagLibrary = FixedTagLibrary([])
    var hasChanges = false
    var onSave: (Drill) -> Void = { _ in }
    var sectionLabel = "Quick Shot"
    var showStart: Bool
    let save: (Drill) -> Void

    @Environment(\.palette) private var palette
    @State private var naming = false
    @State private var leaving = false
    @State private var renaming = false
    @State private var endless: EndlessPreview?
    @State private var fineAim = FineSteps.aim()
    @State private var fineWidth = FineSteps.width()
    @State private var fineAngle = FineSteps.angle()
    @State private var tipShown = false
    @Environment(\.fineTip) private var fineTip

    private struct PreviewKey: Hashable {
        let shot: BasicShot
        let bag: BagPosition
        let customBag: CustomBagPosition?
    }

    var body: some View {
        let shot = drill.shot ?? BasicShot()
        let update: (BasicShot) -> Void = { next in change(drill.with { $0.shot = next }) }
        // Random draws its aims from the usual steps, so its width has no fine mode.
        let randomWidth = shot.runMode == .OSCILLATE
        let tipAim: FineSteps? = shot.runMode == .NORMAL ? fineAim : shot.runMode.symmetric && !randomWidth ? fineWidth : nil
        VStack(spacing: 0) {
            PageTitle(title: saved ? drill.name : "Quick Shot", back: leave, section: saved ? sectionLabel : nil,
                      onTitleClick: saved ? { if showStart { renaming = true } else { naming = true } } : nil) {
                BagPositionButton(bag: drill.placement, select: { b, c in change(drill.with { $0.bagPosition = b; $0.customBag = c }) },
                                  customBag: drill.customBag)
            }
            .headerBand()
            Divider().overlay(palette.outlineVariant)
            if shot.runMode == .NORMAL {
                FlightCourt(speed: shot.speed, angle: shot.angle, aim: shot.aim, spin: shot.spin, bag: drill.placement,
                            customBag: drill.customBag,
                            moveBag: { bag in change(drill.with { $0.bagPosition = bag; $0.customBag = nil }) })
            } else {
                PresetFlightCourt(shots: endless?.shots ?? patternPreviewShots(shot, drill.placement, drill.customBag),
                                  bag: drill.placement, customBag: drill.customBag, compactHeight: true, next: endless?.next)
                    .task(id: PreviewKey(shot: shot.with { $0.feed = 0; $0.recoveryCheck = false }, bag: drill.placement,
                                         customBag: drill.customBag)) {
                        endless = shot.runMode.random ? randomShotPreview(shot, drill.placement, drill.customBag) : nil
                    }
            }
            ZStack(alignment: .bottom) {
                ScrollView {
                    VStack(spacing: 0) {
                        LevelSlider(label: "Speed", value: shot.speed, levels: Array(ProgramLevels.speed)) { v in
                            update(shot.with { $0.speed = v })
                        }
                        if shot.runMode == .NORMAL {
                            LevelSlider(label: "Aim", value: shot.aim, values: ProgramLevels.aim, unit: "°", fine: fineAim,
                                        owner: drill.id) { v in
                                update(shot.with { $0.aim = v })
                            }
                        }
                        if shot.runMode.symmetric {
                            LevelSlider(label: "Aim", value: shot.width, values: RunMode.widths, unit: "°",
                                        fine: randomWidth ? nil : fineWidth, owner: "\(drill.id) \(randomWidth)") { v in
                                update(shot.with { $0.spread = v })
                            }
                        }
                        LevelSlider(label: "Angle", value: shot.angle, levels: ProgramLevels.angle, unit: "°", fine: fineAngle,
                                    owner: drill.id) { v in
                            update(shot.with { $0.angle = v })
                        }
                        LevelSlider(label: "Spin", value: shot.spin, levels: Array(ProgramLevels.spin)) { v in
                            update(shot.with { $0.spin = v })
                        }
                        SectionDivider()
                        LevelSlider(label: "Feed", value: shot.feed, levels: Array(ProgramLevels.feed)) { v in
                            update(shot.with { $0.feed = v })
                        }
                        SectionDivider()
                        HStack {
                            Text("Pattern").textStyle(Typo.titleMedium).foregroundStyle(palette.onSurface)
                                .frame(maxWidth: .infinity, alignment: .leading)
                            Menu {
                                ForEach(RunMode.selectable, id: \.self) { mode in
                                    Button { update(shot.withMode(mode)) } label: {
                                        if mode == shot.runMode { Label(mode.label, systemImage: "checkmark") } else { Text(mode.label) }
                                    }
                                }
                            } label: {
                                MenuValueButton(action: {}) {
                                    Text(shot.runMode.label)
                                    Icon(.dropDown, size: 22)
                                }
                                .allowsHitTesting(false)
                            }
                        }
                        if shot.runMode != .NORMAL || shot.recoveryCheck {
                            Toggle(isOn: Binding(get: { shot.recoveryCheck }, set: { on in update(shot.with { $0.recoveryCheck = on }) })) {
                                Text("Recovery Check").textStyle(Typo.titleMedium).foregroundStyle(palette.onSurface)
                            }
                            .tint(palette.primary)
                            .frame(minHeight: 56)
                        }
                        Spacer().frame(height: 24)
                    }
                    .padding(.horizontal, 20).padding(.vertical, 8)
                }
                .background(palette.surface)
                LinearGradient(easedColors: [palette.surface.opacity(0), palette.background], startPoint: .top, endPoint: .bottom)
                    .frame(height: 28)
                    .allowsHitTesting(false)
            }
            .frame(maxHeight: .infinity)
            if showStart {
                HStack(spacing: 10) {
                    SecondaryButton(label: "Save drill", action: { naming = true }, icon: .bookmarkAdd)
                    PrimaryButton(label: "Start", action: start, icon: .play)
                }
                .padding(16)
            } else {
                HStack(spacing: 10) {
                    SecondaryButton(label: "Details", action: { naming = true }, icon: .edit)
                    PrimaryButton(label: "Save", action: { onSave(drill) }, enabled: hasChanges, icon: .check)
                }
                .padding(16)
            }
        }
        .fineStepsTip(tipAim, fineAngle, shown: $tipShown)
        .backHandler(enabled: tipShown || (saved && hasChanges)) { if tipShown { fineTip.seen() } else { leave() } }
        .materialDialog(isPresented: $naming) {
            if saved && !showStart {
                SaveDrillDialog(drill: drill, suggested: drill.name, taken: nameTaken, tagLibrary: tagLibrary,
                                title: "Drill details", confirmLabel: "Done", close: { naming = false }) { updated in
                    naming = false
                    change(updated)
                }
            } else {
                SaveDrillDialog(drill: drill, suggested: saved ? drill.name : suggestedName, taken: nameTaken, tagLibrary: tagLibrary,
                                close: { naming = false }) { chosen in
                    naming = false
                    if saved { onSave(chosen) } else { save(chosen) }
                }
            }
        }
        .materialDialog(isPresented: $renaming) {
            DrillNameDialog(current: drill.name, taken: nameTaken, close: { renaming = false }) { name in
                renaming = false
                change(drill.with { $0.name = name })
            }
        }
        .materialDialog(isPresented: $leaving) {
            UnsavedChangesDialog(canSave: true,
                                 onSave: { leaving = false; onSave(drill) },
                                 onDiscard: { leaving = false; back() },
                                 onDismiss: { leaving = false })
        }
    }

    private func leave() {
        if saved && hasChanges { leaving = true } else { back() }
    }
}

private struct SectionDivider: View {
    @Environment(\.palette) private var palette

    var body: some View { Divider().overlay(palette.outlineVariant).padding(.vertical, 8) }
}
