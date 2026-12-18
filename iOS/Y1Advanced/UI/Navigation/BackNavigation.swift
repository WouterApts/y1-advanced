import SwiftUI
import UIKit

/// Route-scoped registry of back handlers — the iOS counterpart of Android's `BackHandler`.
///
/// One rule governs every screen: swiping back performs the same action as the top-left Back button.
/// When the top route has no enabled handler and permits native pop, UIKit's interactive pop runs normally (including
/// iOS 26+'s mid-screen content swipe outside `.blocksContentSwipeBack()` interactive controls).
/// When the top route has an enabled handler (open overlay, expanded panel, mode exit, unsaved changes, or active
/// session), native pop is refused and the scoped swipe-back interceptor invokes the handler past a cancelable
/// threshold.
@MainActor
final class BackHandlers {
    private var handlers: [Route: () -> Void] = [:]
    private let contentSwipeBlockers = NSHashTable<UIView>.weakObjects()
    private(set) var topRoute: Route?
    private lazy var coordinator = NavigationBackCoordinator(handlers: self)

    func sync(path: [Route]) {
        topRoute = path.last
        let active = Set(path)
        handlers = handlers.filter { active.contains($0.key) }
        coordinator.refresh()
    }

    func attach(to nav: UINavigationController) {
        coordinator.install(on: nav)
    }

    func set(_ route: Route, handler: (() -> Void)?) {
        handlers[route] = handler
        coordinator.refresh()
    }

    func registerContentSwipeBlocker(_ view: UIView) {
        contentSwipeBlockers.add(view)
    }

    func unregisterContentSwipeBlocker(_ view: UIView) {
        contentSwipeBlockers.remove(view)
    }

    var currentHandler: (() -> Void)? {
        topRoute.flatMap { handlers[$0] }
    }

    var allowsNativePop: Bool {
        guard let topRoute else { return false }
        return !topRoute.blocksNativePop && handlers[topRoute] == nil
    }

    var allowsContentPop: Bool {
        guard let topRoute else { return false }
        return topRoute.allowsContentSwipe && !topRoute.blocksNativePop && handlers[topRoute] == nil
    }

    /// Whether an armed back handler may also be triggered by a mid-screen right swipe outside blocked controls
    /// (everything except live playback, which requires an intentional left-edge swipe).
    var allowsInterceptedContentSwipe: Bool {
        topRoute?.allowsContentSwipe ?? false
    }

    func isContentSwipeBlocked(at touch: UITouch, in topView: UIView?) -> Bool {
        // Defer to any horizontally scrollable strip (e.g. overflowing filter bar or chip strip).
        var cursor = touch.view
        while let current = cursor {
            if let sv = current as? UIScrollView, sv.isScrollEnabled, sv.contentSize.width > sv.bounds.width + 2 {
                return true
            }
            if current === topView { break }
            cursor = current.superview
        }
        // Defer to explicit horizontal-drag controls (3D courts, sliders, graph board, chart, calibration, swipe lists).
        let windowPoint = touch.location(in: nil)
        for blocker in contentSwipeBlockers.allObjects {
            guard blocker.window != nil, !blocker.isHidden, blocker.alpha > 0.01 else { continue }
            if let topView, !blocker.isDescendant(of: topView) { continue }
            let local = blocker.convert(windowPoint, from: nil)
            guard blocker.bounds.contains(local) else { continue }
            // Ignore controls scrolled off-screen or clipped behind a container (e.g. header/scroll bounds).
            var clipped = false
            var ancestor = blocker.superview
            while let current = ancestor {
                if current.clipsToBounds {
                    let pt = current.convert(windowPoint, from: nil)
                    if !current.bounds.contains(pt) {
                        clipped = true
                        break
                    }
                }
                if current === topView { break }
                ancestor = current.superview
            }
            if !clipped { return true }
        }
        return false
    }

    func triggerCurrent() {
        currentHandler?()
    }
}

private struct BackHandlersKey: EnvironmentKey {
    static let defaultValue: BackHandlers? = nil
}

private struct CurrentRouteKey: EnvironmentKey {
    static let defaultValue: Route? = nil
}

extension EnvironmentValues {
    var backHandlers: BackHandlers? {
        get { self[BackHandlersKey.self] }
        set { self[BackHandlersKey.self] = newValue }
    }

    var currentRoute: Route? {
        get { self[CurrentRouteKey.self] }
        set { self[CurrentRouteKey.self] = newValue }
    }
}

@MainActor
private final class BackHandlerBox {
    var perform: () -> Void = {}
}

private struct BackHandlerModifier: ViewModifier {
    let enabled: Bool
    let action: () -> Void
    @Environment(\.backHandlers) private var backHandlers
    @Environment(\.currentRoute) private var route
    @State private var box = BackHandlerBox()

    func body(content: Content) -> some View {
        // Keep the latest closure captures without triggering view invalidation.
        box.perform = action
        return content
            .onAppear { sync(enabled) }
            .onChange(of: enabled) { _, now in sync(now) }
            .accessibilityAction(.escape) {
                if enabled { box.perform() }
            }
    }

    private func sync(_ active: Bool) {
        guard let backHandlers, let route else { return }
        if active {
            let holder = box
            backHandlers.set(route, handler: { holder.perform() })
        } else {
            backHandlers.set(route, handler: nil)
        }
    }
}

/// Transparent layout-tracking view marking a region where mid-screen swipe-back must defer to the control's own
/// horizontal drag gesture (3D courts, sliders, graph board, history chart, calibration court, swipe-action lists).
private struct ContentSwipeBlocker: UIViewRepresentable {
    let handlers: BackHandlers?
    let active: Bool

    func makeUIView(context: Context) -> BlockerView {
        let view = BlockerView()
        view.backgroundColor = .clear
        view.isUserInteractionEnabled = false
        view.update(handlers: handlers, active: active)
        return view
    }

    func updateUIView(_ uiView: BlockerView, context: Context) {
        uiView.update(handlers: handlers, active: active)
    }

    static func dismantleUIView(_ uiView: BlockerView, coordinator: ()) {
        uiView.update(handlers: nil, active: false)
    }

    final class BlockerView: UIView {
        private weak var handlers: BackHandlers?
        private var active = false

        func update(handlers: BackHandlers?, active: Bool) {
            if self.handlers !== handlers {
                self.handlers?.unregisterContentSwipeBlocker(self)
                self.handlers = handlers
            }
            self.active = active
            sync()
        }

        override func didMoveToWindow() {
            super.didMoveToWindow()
            sync()
        }

        private func sync() {
            if active, window != nil {
                handlers?.registerContentSwipeBlocker(self)
            } else {
                handlers?.unregisterContentSwipeBlocker(self)
            }
        }
    }
}

private struct ContentSwipeBlockerModifier: ViewModifier {
    let active: Bool
    @Environment(\.backHandlers) private var backHandlers

    func body(content: Content) -> some View {
        content.background(ContentSwipeBlocker(handlers: backHandlers, active: active).allowsHitTesting(false))
    }
}

extension View {
    /// Intercepts the screen's swipe-back gesture and VoiceOver two-finger escape while `enabled` is true.
    /// Does not clear on disappear, so covering this route with another pushed route (e.g. a session) keeps the
    /// handler intact until the route actually leaves the stack.
    func backHandler(enabled: Bool = true, perform action: @escaping () -> Void) -> some View {
        modifier(BackHandlerModifier(enabled: enabled, action: action))
    }

    /// Protects this view's frame from mid-screen swipe-back gestures while `active` is true (left-edge bezel swipes
    /// remain unaffected).
    func blocksContentSwipeBack(_ active: Bool = true) -> some View {
        modifier(ContentSwipeBlockerModifier(active: active))
    }
}

/// A pan recogniser active only while the top route has a `.backHandler`. Accepts touches starting in the left-edge
/// zone (`edgeWidth`) anywhere, plus mid-screen touches outside blocked controls when the route permits content swipe;
/// fails immediately in `touchesBegan` everywhere else so sliders, 3D courts, and the graph board incur zero latency.
private final class SwipeBackPanGestureRecognizer: UIPanGestureRecognizer {
    var edgeWidth: CGFloat = 28
    var allowsContentSwipe: (() -> Bool)?
    var isBlockedAt: ((UITouch) -> Bool)?
    private(set) var startedAtEdge = false

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
        super.touchesBegan(touches, with: event)
        guard let view, let touch = touches.first else {
            state = .failed
            return
        }
        if touch.location(in: view).x <= edgeWidth {
            startedAtEdge = true
            return
        }
        startedAtEdge = false
        if allowsContentSwipe?() == true, isBlockedAt?(touch) != true {
            return
        }
        state = .failed
    }
}

/// Separate delegate for `SwipeBackPanGestureRecognizer` so `NavigationBackCoordinator` only implements
/// `gestureRecognizerShouldBegin` and `shouldReceive touch:` for UIKit's `interactivePopGestureRecognizer` and
/// `interactiveContentPopGestureRecognizer`, preserving UIKit's native scroll-view failure coordination.
@MainActor
private final class EdgeInterceptorDelegate: NSObject, UIGestureRecognizerDelegate {
    private unowned let handlers: BackHandlers
    weak var navigationController: UINavigationController?

    init(handlers: BackHandlers) {
        self.handlers = handlers
    }

    func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
        guard let nav = navigationController, nav.viewControllers.count > 1, nav.transitionCoordinator == nil,
              handlers.currentHandler != nil else { return false }
        if let pan = gestureRecognizer as? SwipeBackPanGestureRecognizer {
            let v = pan.velocity(in: pan.view)
            let ratio: CGFloat = pan.startedAtEdge ? 1.2 : 1.5
            return v.x > 0 && v.x >= abs(v.y) * ratio
        }
        return true
    }

    func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer,
                           shouldBeRequiredToFailBy other: UIGestureRecognizer) -> Bool {
        // When an intercepted back swipe is armed, let rightward back swipes beat vertical scroll pans.
        // Touches on blocked controls (or outside the edge on Session) already failed in `touchesBegan`.
        handlers.currentHandler != nil && other is UIPanGestureRecognizer
    }
}

/// Scoped UIKit coordinator attached to the app's own `UINavigationController` (never touching unrelated navigation
/// controllers such as system photo pickers or share sheets).
@MainActor
private final class NavigationBackCoordinator: NSObject, UIGestureRecognizerDelegate {
    private unowned let handlers: BackHandlers
    private let interceptorDelegate: EdgeInterceptorDelegate
    private weak var navigationController: UINavigationController?
    private weak var edgePop: UIGestureRecognizer?
    private weak var contentPop: UIGestureRecognizer?
    private var swipeInterceptor: SwipeBackPanGestureRecognizer?

    init(handlers: BackHandlers) {
        self.handlers = handlers
        self.interceptorDelegate = EdgeInterceptorDelegate(handlers: handlers)
    }

    func install(on nav: UINavigationController) {
        if navigationController !== nav {
            if let oldNav = navigationController, let oldInterceptor = swipeInterceptor {
                oldNav.view.removeGestureRecognizer(oldInterceptor)
            }
            navigationController = nav
            interceptorDelegate.navigationController = nav
            let interceptor = SwipeBackPanGestureRecognizer(target: self, action: #selector(handleInterceptedSwipe(_:)))
            interceptor.maximumNumberOfTouches = 1
            interceptor.cancelsTouchesInView = true
            interceptor.delegate = interceptorDelegate
            interceptor.allowsContentSwipe = { [weak self] in
                self?.handlers.allowsInterceptedContentSwipe ?? false
            }
            interceptor.isBlockedAt = { [weak self] touch in
                guard let self else { return false }
                return self.handlers.isContentSwipeBlocked(at: touch, in: self.navigationController?.topViewController?.view)
            }
            nav.view.addGestureRecognizer(interceptor)
            swipeInterceptor = interceptor
        }
        refresh()
    }

    func refresh() {
        guard let nav = navigationController else { return }
        if let pop = nav.interactivePopGestureRecognizer {
            if pop.delegate !== self { pop.delegate = self }
            if !pop.isEnabled { pop.isEnabled = true }
            edgePop = pop
        }
        if #available(iOS 26.0, *), let content = nav.interactiveContentPopGestureRecognizer {
            if content.delegate !== self { content.delegate = self }
            if !content.isEnabled { content.isEnabled = true }
            contentPop = content
        }
        let armed = handlers.currentHandler != nil
        if let swipeInterceptor, swipeInterceptor.isEnabled != armed {
            swipeInterceptor.isEnabled = armed
        }
    }

    @objc private func handleInterceptedSwipe(_ pan: SwipeBackPanGestureRecognizer) {
        guard pan.state == .ended else { return }
        let dx = pan.translation(in: pan.view).x
        let vx = pan.velocity(in: pan.view).x
        // Trigger past threshold or on a brisk flick so the user can still slide back left to cancel.
        guard dx >= 60 || (dx > 16 && vx >= 500) else { return }
        tickHaptic()
        handlers.triggerCurrent()
    }

    func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
        if gestureRecognizer === contentPop {
            guard handlers.allowsContentPop else { return false }
            return !handlers.isContentSwipeBlocked(at: touch, in: navigationController?.topViewController?.view)
        }
        return true
    }

    func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
        guard let nav = navigationController, nav.viewControllers.count > 1, nav.transitionCoordinator == nil else {
            return false
        }
        if gestureRecognizer === edgePop {
            return handlers.allowsNativePop
        }
        if gestureRecognizer === contentPop {
            return handlers.allowsContentPop
        }
        return true
    }
}

/// Lightweight UIView anchor placed in `ScreenChrome` so whichever screen is currently visible in the app's
/// `NavigationStack` locates the enclosing `UINavigationController` and attaches `BackHandlers` to it.
struct NavigationBackAnchor: UIViewRepresentable {
    let handlers: BackHandlers?

    func makeUIView(context: Context) -> AnchorView {
        let view = AnchorView()
        view.backgroundColor = .clear
        view.isUserInteractionEnabled = false
        view.handlers = handlers
        return view
    }

    func updateUIView(_ uiView: AnchorView, context: Context) {
        uiView.handlers = handlers
        uiView.attachIfReady()
    }

    final class AnchorView: UIView {
        var handlers: BackHandlers?

        override func didMoveToWindow() {
            super.didMoveToWindow()
            attachIfReady()
        }

        func attachIfReady() {
            guard window != nil, let handlers, let nav = findNavigationController() else { return }
            handlers.attach(to: nav)
        }

        private func findNavigationController() -> UINavigationController? {
            var responder: UIResponder? = self
            while let current = responder {
                if let nav = current as? UINavigationController { return nav }
                if let vc = current as? UIViewController, let nav = vc.navigationController { return nav }
                responder = current.next
            }
            return nil
        }
    }
}
