import SwiftUI

/// An editor's working copy of a drill, kept with the screen that is editing it.
@MainActor
@Observable
final class EditorModel {
    private(set) var original: Drill
    private(set) var drill: Drill

    init(original: Drill, working: Drill? = nil) {
        self.original = original
        drill = working ?? original
    }

    var hasChanges: Bool { drill != original }

    func edit(_ next: Drill) { drill = next }

    func acceptSaved(_ saved: Drill) {
        original = saved
        drill = saved
    }
}

/// The Sequence and Dynamic editors for a saved drill, a draft, or a built-in drill being customized.
struct EditorDestination: View {
    let app: AppNavigation
    let route: Route
    @State private var model: EditorModel

    init(app: AppNavigation, route: Route) {
        self.app = app
        self.route = route
        guard case let .editor(drillId, _, dynamic, _, presetId) = route else {
            _model = State(initialValue: EditorModel(original: Drill("New drill")))
            return
        }
        let store = app.store
        let builtIn = presetId.flatMap { store.preset($0)?.drill }
        let original = builtIn.map { $0.duplicate(store.suggestName(Drill($0.name, id: ""))).with { $0.id = drillId } }
            ?? app.drill(drillId)
            ?? Drill(dynamic ? "New dynamic drill" : "New drill", id: drillId, bagPosition: store.sport.newDrillBag,
                     graph: dynamic ? RandomGraph() : nil)
        _model = State(initialValue: app.makeEditor(id: drillId, original: original))
    }

    var body: some View {
        editor.onAppear {
            if let id = route.editorId { app.rememberEditor(id, model: model) }
        }
    }

    @ViewBuilder private var editor: some View {
        if case let .editor(drillId, isDraft, dynamic, _, presetId) = route {
            let store = app.store
            // A draft saves each edit to the store, so the store holds the current copy.
            let current = isDraft ? (app.drill(drillId) ?? model.drill) : model.drill
            let latest = { isDraft ? (app.drill(drillId) ?? model.drill) : model.drill }
            let suggested = store.suggestName(current)
            let draft: (Drill?) -> Void = { value in if dynamic { store.saveRandomDraft(value) } else { store.saveDraft(value) } }
            let change: (Drill) -> Void = { value in if isDraft { draft(value) } else { model.edit(value) } }
            let save: (Drill) -> Void = { value in
                store.save(value)
                if isDraft { draft(nil) }
            }
            let finish = {
                if isDraft || presetId != nil { app.library(focusId: current.id, created: true) } else { app.closeEditor(current.id) }
            }
            let existing = !isDraft && presetId == nil
            let saved = existing && !dynamic ? app.drill(drillId) : nil
            let close = { if isDraft { app.back() } else { app.closeEditor(current.id) } }
            let start: (Int) -> Void = { seed in app.start(app.request(latest(), seed: seed)) }
            let testing = { app.connection.control.testingShot(app.connection.state.feedReport.state) }
            let testingShot = testing()
            let test: (Step) -> Void = { if !testing() && app.dialog == nil { app.dialog = .confirmTestShot($0) } }
            let discard = { if isDraft { draft(nil) } }
            let block: (Bool) -> Void = { app.blockSwipeBack = $0 }
            if dynamic {
                RandomDrillEditor(drill: current, isDraft: isDraft, change: change, save: { save($0); finish() },
                                  suggestedName: suggested, nameTaken: { store.nameTaken($0, exceptId: current.id) },
                                  tagLibrary: store.tagLibrary, showGuideOnOpen: store.showDynamicGuideOnOpen,
                                  onGuidePreferenceChange: store.showDynamicGuideOnEntry, onTestShot: test, testingShot: testingShot,
                                  existing: existing, hasChanges: model.hasChanges, start: start, discard: discard, back: close, blockSwipeBack: block)
            } else {
                SequenceEditor(drill: current, isDraft: isDraft, onChange: change, onSave: save, suggestedName: suggested,
                               nameTaken: { store.nameTaken($0, exceptId: current.id) }, tagLibrary: store.tagLibrary,
                               onTestShot: test, testingShot: testingShot, existing: existing, hasChanges: model.hasChanges,
                               swipeHint: !store.stepSwipeHintSeen,
                               onSwipeHintShown: store.markStepSwipeHintSeen, start: start, discard: discard, back: close,
                               finish: finish, blockSwipeBack: block, latest: latest)
                // A session started from this editor can overwrite the saved sequence.
                .onChange(of: saved, initial: true) { _, saved in
                    if let saved, saved != model.original { model.acceptSaved(saved) }
                }
            }
        }
    }
}

/// Quick Shot: the one on Home, a saved single-shot drill, or a built-in single-shot drill being customized.
struct CustomDestination: View {
    let app: AppNavigation
    let route: Route
    @State private var model: EditorModel

    init(app: AppNavigation, route: Route) {
        self.app = app
        self.route = route
        guard case let .custom(drillId, presetId, _) = route else {
            _model = State(initialValue: EditorModel(original: Drill("Quick Shot", shot: BasicShot())))
            return
        }
        let store = app.store
        let preset = presetId.flatMap(store.preset)
        let original: Drill
        if let preset, let shot = preset.shots.first {
            original = Drill(store.suggestName(Drill(preset.name, id: "")), id: drillId, bagPosition: preset.placement, shot: shot,
                             tags: preset.drill?.tags ?? BuiltInTags.of(preset.id))
        } else {
            original = app.drill(drillId) ?? Drill("Quick Shot", id: drillId, shot: BasicShot())
        }
        _model = State(initialValue: app.makeEditor(id: drillId, original: original))
    }

    var body: some View {
        editor.onAppear {
            if let id = route.editorId { app.rememberEditor(id, model: model) }
        }
    }

    @ViewBuilder private var editor: some View {
        if case let .custom(drillId, presetId, _) = route {
            let store = app.store
            let scratch = drillId == CUSTOM_ID
            let template = presetId != nil
            let current = scratch ? store.custom : model.drill
            CustomShotScreen(
                drill: current, saved: !scratch,
                change: { if scratch { store.saveCustom($0) } else { model.edit($0) } },
                back: { app.closeEditor(current.id) },
                start: {
                    let chosen = template ? current.with { $0.id = CUSTOM_ID; $0.name = "Quick Shot" } : current
                    if template { store.saveCustom(chosen) }
                    store.select(chosen.id)
                    app.start(app.request(chosen))
                },
                suggestedName: store.suggestName(scratch ? current.with { $0.name = "Quick Shot" } : current),
                nameTaken: { store.nameTaken($0, exceptId: current.id) },
                tagLibrary: store.tagLibrary,
                hasChanges: model.hasChanges,
                onSave: { kept in
                    store.save(kept)
                    if template {
                        store.select(kept.id)
                        app.library(focusId: kept.id, created: true)
                    } else {
                        app.closeEditor(current.id)
                    }
                },
                sectionLabel: template ? "Customize built-in" : "Quick Shot",
                showStart: scratch || template,
                blockSwipeBack: { app.blockSwipeBack = $0 },
                save: { chosen in
                    let kept = chosen.with { $0.id = newId() }
                    store.save(kept)
                    store.select(kept.id)
                    app.library(focusId: kept.id, created: true)
                })
        }
    }
}
