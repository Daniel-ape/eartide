import SwiftUI

/// Liquid Glass på iOS 26 och senare, vanlig bakgrund på äldre iOS
extension View {
    @ViewBuilder
    func glassCircle(active: Bool = false) -> some View {
        if #available(iOS 26.0, *) {
            self.glassEffect(active ? Glass.regular.tint(Theme.accent.opacity(0.35)).interactive() : Glass.regular.interactive(),
                             in: Circle())
        } else {
            self.background(Color.white.opacity(active ? 0.16 : 0.1), in: Circle())
        }
    }

    @ViewBuilder
    func glassCapsule() -> some View {
        if #available(iOS 26.0, *) {
            self.glassEffect(Glass.regular.interactive(), in: Capsule())
        } else {
            self.background(.ultraThinMaterial, in: Capsule())
        }
    }
}

/// Background of the main pages: black, or the cover's color fading down
struct ScreenBackground: View {
    var body: some View {
        LinearGradient(colors: [Themes.shared.palette.top, Themes.shared.palette.bottom], startPoint: .top, endPoint: .bottom)
            .ignoresSafeArea()
    }
}

// MARK: - Zoom-övergångar (iOS 18+): omslaget växer ut till nästa sida, som i Apple Podcasts

private struct ZoomNamespaceKey: EnvironmentKey {
    static let defaultValue: Namespace.ID? = nil
}

extension EnvironmentValues {
    var zoomNS: Namespace.ID? {
        get { self[ZoomNamespaceKey.self] }
        set { self[ZoomNamespaceKey.self] = newValue }
    }
}

/// Markerar en vy som startpunkt för zoom-övergången
struct ZoomSource: ViewModifier {
    @Environment(\.zoomNS) private var ns
    let id: String

    func body(content: Content) -> some View {
        if let ns {
            content.matchedTransitionSource(id: id, in: ns)
        } else {
            content
        }
    }
}

/// Sidan som zoomar fram från sin startpunkt
struct ZoomDestination: ViewModifier {
    @Environment(\.zoomNS) private var ns
    let id: String

    func body(content: Content) -> some View {
        // Sidor glider in från höger (vanlig iOS-push) i stället för att zooma fram
        content
    }
}

extension View {
    func zoomSource(_ id: String) -> some View { modifier(ZoomSource(id: id)) }
    func zoomDestination(_ id: String) -> some View { modifier(ZoomDestination(id: id)) }
    @ViewBuilder func zoomSource(_ id: String, when on: Bool) -> some View {
        if on { zoomSource(id) } else { self }
    }
}

/// Opens a show on top of the page that is visible right now (from the player or the iPad sidebar)
@MainActor @Observable
final class Navigator {
    static let shared = Navigator()
    var show: Podcast?
}

private struct ActiveTabKey: EnvironmentKey {
    static let defaultValue = true
}

extension EnvironmentValues {
    var isActiveTab: Bool {
        get { self[ActiveTabKey.self] }
        set { self[ActiveTabKey.self] = newValue }
    }
}

/// NavigationStack that shares the zoom namespace with its pages
struct ZoomStack<Content: View>: View {
    let ns: Namespace.ID
    @ViewBuilder var content: () -> Content
    @Environment(\.isActiveTab) private var isActive
    @State private var path = NavigationPath()

    var body: some View {
        NavigationStack(path: $path) { content() }
            .environment(\.zoomNS, ns)
            .onChange(of: Navigator.shared.show) { _, p in
                guard let p, isActive else { return }
                path.append(p)
                Navigator.shared.show = nil
            }
    }
}

// MARK: - Liquid Glass på knappar

extension View {
    /// Knappens bakgrund som Liquid Glass på iOS 26 och senare.
    /// `fallback` är den vanliga bakgrunden på äldre iOS; `tint` färgar glaset (t.ex. guld för huvudknappar).
    @ViewBuilder
    func glassButton<S: Shape>(_ fallback: Color, tint: Color? = nil, in shape: S) -> some View {
        if #available(iOS 26.0, *) {
            self.glassEffect(tint.map { Glass.regular.tint($0).interactive() } ?? Glass.regular.interactive(), in: shape)
        } else {
            self.background(fallback, in: shape)
        }
    }
}

extension View {
    /// Rutor som glider upp: Liquid Glass på iOS 26 och senare (systemets eget), annars appens mörka bakgrund
    @ViewBuilder
    func glassSheetBackground() -> some View {
        if #available(iOS 26.0, *) {
            self
        } else {
            self.presentationBackground(Theme.card)
        }
    }
}
