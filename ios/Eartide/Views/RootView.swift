import SwiftUI

enum AppTab: CaseIterable {
    case home, search, books, library

    var title: String {
        switch self {
        case .home: return "Home"
        case .search: return "Podcasts"
        case .books: return "Audiobooks"
        case .library: return "Library"
        }
    }

    var icon: String {
        switch self {
        case .home: return "house.fill"
        case .search: return "mic.fill"
        case .books: return "book.fill"
        case .library: return "books.vertical.fill"
        }
    }
}

struct RootView: View {
    @EnvironmentObject var library: Library
    @EnvironmentObject var player: Player
    @EnvironmentObject var catalog: CatalogService
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.horizontalSizeClass) private var sizeClass
    @AppStorage("onboarded") private var onboarded = false
    @AppStorage("theme") private var theme = "black"
    @State private var tab: AppTab = .home
    @State private var libSegment: LibrarySegment = .pods
    @State private var splashDone = false
    @State private var lastRefresh = Date()
    /// iPhone: the player covers the screen. iPad: it is a panel to the right.
    @State private var showPlayer = false
    @State private var showPanel = false
    @State private var showSettings = false

    private var isWide: Bool { sizeClass == .regular && UIDevice.current.userInterfaceIdiom == .pad }

    var body: some View {
        Group {
            if isWide { padLayout } else { phoneTabs }
        }
        .tint(Theme.accent)
        .background(Theme.bg.ignoresSafeArea())
        // Dynamic: the app takes its colors from the cover that is playing
        .task(id: theme + (player.current?.artworkURL ?? "")) {
            let target = theme == "dynamic" ? await coverPalette(player.current?.artworkURL) : nil
            if !Task.isCancelled { Themes.shared.change(to: target ?? Themes.black) }
        }
        .onChange(of: player.current?.id) { old, new in
            if isWide && old == nil && new != nil { openPlayer() }
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .background {
                NewEpisodes.rememberLatest(library)
                NewEpisodes.schedule()
            }
            guard phase == .active else { return }
            Task {
                await Sources.shared.refresh()
                await catalog.load(syncing: library)
                if Date().timeIntervalSince(lastRefresh) > 15 * 60 {
                    lastRefresh = Date()
                    await library.refreshAll()
                }
            }
        }
        .task {
            await catalog.load(syncing: library)
            await catalog.checkAdmin()
        }
        // Asks once about notifications, when there is something to be told about
        .task(id: onboarded && !library.subscriptions.isEmpty) {
            if onboarded && !library.subscriptions.isEmpty && NewEpisodes.enabled {
                await NewEpisodes.requestPermission()
                NewEpisodes.schedule()
            }
        }
        .overlay {
            if !onboarded {
                OnboardingView { withAnimation(.easeOut(duration: 0.3)) { onboarded = true } }
                    .transition(.opacity)
            }
        }
        .overlay {
            if !splashDone { SplashView { splashDone = true } }
        }
        .alert(I18n.t(player.errorMessage ?? ""), isPresented: Binding(
            get: { player.errorMessage != nil },
            set: { if !$0 { player.errorMessage = nil } }
        )) {
            Button("OK", role: .cancel) {}
        }
        .onReceive(NotificationCenter.default.publisher(for: Player.openPlayer)) { _ in openPlayer() }
        .fullScreenCover(isPresented: $showPlayer) {
            NowPlayingView(onOpenPodcast: { p in
                showPlayer = false
                Task {
                    try? await Task.sleep(for: .milliseconds(350))
                    Navigator.shared.show = p
                }
            }, onOpenQueue: {
                showPlayer = false
                openQueue()
            })
            .environmentObject(library)
            .environmentObject(player)
            .environmentObject(player.clock)
            .environmentObject(catalog)
            .scrollIndicators(.hidden)
            .tint(Theme.accent)
            .preferredColorScheme(.dark)
        }
        .fullScreenCover(isPresented: $showSettings) {
            SettingsView()
                .environmentObject(library).environmentObject(player).environmentObject(catalog)
                .preferredColorScheme(.dark)
        }
    }

    private func openPlayer(toggle: Bool = false) {
        if isWide {
            withAnimation(.spring(response: 0.4, dampingFraction: 0.9)) { showPanel = toggle ? !showPanel : true }
        } else {
            showPlayer = true
        }
    }

    private func openQueue() {
        libSegment = .queue
        tab = .library
    }

    @ViewBuilder
    private func page(_ t: AppTab) -> some View {
        Group {
            switch t {
            case .home: HomeView(selectTab: { tab = $0 })
            case .search: SearchView()
            case .books: SearchView(books: true)
            case .library: LibraryView(segment: $libSegment)
            }
        }
        .environment(\.isActiveTab, tab == t)
    }

    // MARK: iPhone

    /// The tabs. On iOS 26 and later the bar and the mini player are floating glass.
    @ViewBuilder
    private var phoneTabs: some View {
        let view = TabView(selection: $tab) {
            ForEach(AppTab.allCases, id: \.self) { t in
                Tab(t.title, systemImage: t.icon, value: t) { page(t) }
            }
        }
        .sensoryFeedback(.selection, trigger: tab)

        if #available(iOS 26.1, *) {
            view
                .tabBarMinimizeBehavior(.onScrollDown)
                .tabViewBottomAccessory(isEnabled: player.current != nil) {
                    AccessoryMiniPlayer()
                        .contentShape(Rectangle())
                        .onTapGesture { openPlayer() }
                }
        } else {
            view
                .overlay(alignment: .bottom) {
                    if player.current != nil {
                        MiniPlayer()
                            .padding(.horizontal, 12)
                            .padding(.bottom, 56)
                            .onTapGesture { openPlayer() }
                            .transition(.move(edge: .bottom).combined(with: .opacity))
                    }
                }
                .animation(.spring(response: 0.4, dampingFraction: 0.85), value: player.current?.id)
        }
    }

    // MARK: iPad

    /// Menu to the left, the page in the middle and the player to the right when it is open
    private var padLayout: some View {
        GeometryReader { geo in
            let panelOpen = showPanel && player.current != nil
            // In portrait there is no room for all three: the player then covers the menu's place
            let showMenu = !(panelOpen && geo.size.width < 1000)
            HStack(spacing: 0) {
                if showMenu {
                    Sidebar(tab: $tab, openSettings: { showSettings = true })
                        .frame(width: 236)
                        .padding(.leading, 14).padding(.vertical, 8)
                        .transition(.move(edge: .leading).combined(with: .opacity))
                }
                // The menu to the left is used instead of the system's own tab bar
                TabView(selection: $tab) {
                    ForEach(AppTab.allCases, id: \.self) { t in
                        Tab(t.title, systemImage: t.icon, value: t) {
                            page(t)
                                // Beside the player on a standing iPad there is only room for the phone layout
                                .environment(\.horizontalSizeClass, showMenu ? .regular : .compact)
                                .toolbarVisibility(.hidden, for: .tabBar)
                        }
                    }
                }
                .frame(maxWidth: .infinity)
                .safeAreaInset(edge: .bottom) {
                    if player.current != nil && !panelOpen {
                        MiniPlayer()
                            .frame(maxWidth: 590)
                            .padding(.horizontal, 24)
                            .padding(.bottom, 8)
                            .onTapGesture { openPlayer() }
                            .transition(.move(edge: .bottom).combined(with: .opacity))
                    }
                }
                if panelOpen {
                    NowPlayingView(onOpenPodcast: { Navigator.shared.show = $0 }, onOpenQueue: openQueue, onClose: {
                        withAnimation(.spring(response: 0.4, dampingFraction: 0.9)) { showPanel = false }
                    })
                    .frame(width: 340)
                    .clipShape(RoundedRectangle(cornerRadius: 32, style: .continuous))
                    .overlay { RoundedRectangle(cornerRadius: 32, style: .continuous).strokeBorder(Theme.line, lineWidth: 1) }
                    .padding(.trailing, 14).padding(.vertical, 8)
                    .transition(.move(edge: .trailing).combined(with: .opacity))
                }
            }
        }
        .background(ScreenBackground())
        .animation(.spring(response: 0.4, dampingFraction: 0.9), value: player.current == nil)
    }
}

/// The menu on iPad: the four pages, the shows you follow and the settings
private struct Sidebar: View {
    @EnvironmentObject var library: Library
    @Binding var tab: AppTab
    let openSettings: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: 10) {
                EartideIcon(size: 36)
                Text(verbatim: "Eartide").font(.system(size: 24, weight: .bold)).tracking(-0.6)
            }
            .padding(.horizontal, 10).padding(.bottom, 14)

            item("Search", "magnifyingglass", on: false) {
                tab = .search
                Task {
                    try? await Task.sleep(for: .milliseconds(100))
                    NotificationCenter.default.post(name: SearchView.focusSearch, object: nil)
                }
            }
            ForEach(AppTab.allCases, id: \.self) { t in item(t.title, t.icon, on: tab == t) { tab = t } }

            if !library.subscriptions.isEmpty {
                Text("Following").font(.system(size: 14, weight: .semibold)).foregroundStyle(Theme.secondary)
                    .padding(.horizontal, 12).padding(.top, 18).padding(.bottom, 6)
            }
            ScrollView {
                LazyVStack(spacing: 0) {
                    ForEach(library.subscriptions) { p in
                        Button { Navigator.shared.show = p } label: {
                            HStack(spacing: 12) {
                                Artwork(url: p.artworkURL, size: 34, radius: 8)
                                Text(verbatim: p.title).font(.system(size: 15, weight: .medium)).lineLimit(1)
                                Spacer(minLength: 0)
                            }
                            .frame(height: 46).padding(.horizontal, 10).contentShape(Rectangle())
                        }
                        .buttonStyle(PressableStyle())
                    }
                }
            }
            item("Settings", "gearshape", on: false, action: openSettings)
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 12).padding(.top, 20).padding(.bottom, 14)
        .outlinedCard(Theme.mini, radius: 32)
    }

    private func item(_ title: String, _ icon: String, on: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 13) {
                Image(systemName: icon).font(.system(size: 18, weight: .medium)).frame(width: 25)
                Text(verbatim: title).font(.system(size: 16, weight: .semibold))
                Spacer(minLength: 0)
            }
            .foregroundStyle(on ? Theme.accent : .white)
            .padding(.horizontal, 14)
            .frame(height: 46)
            .background(on ? Color.white.opacity(0.11) : .clear, in: Capsule())
            .contentShape(Capsule())
        }
        .buttonStyle(PressableStyle())
        .accessibilityIdentifier("menu-" + title)
        .accessibilityAddTraits(on ? .isSelected : [])
    }
}

/// The mini player in the glass field above the tabs (iOS 26 and later)
@available(iOS 26.1, *)
struct AccessoryMiniPlayer: View {
    @AppStorage("skipForward") private var skipForward = 30
    @EnvironmentObject var player: Player
    @Environment(\.tabViewBottomAccessoryPlacement) private var placement

    var body: some View {
        if let e = player.current {
            HStack(spacing: 10) {
                Artwork(url: e.artworkURL, size: 32, radius: 9)
                VStack(alignment: .leading, spacing: 0) {
                    Text(verbatim: e.title).font(.subheadline.weight(.semibold)).lineLimit(1)
                    if placement != .inline {
                        Text(verbatim: e.podcastTitle).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                    }
                }
                Spacer(minLength: 4)
                PlayPauseButton(size: 36)
                if placement != .inline {
                    Button { player.skip(Double(skipForward)) } label: {
                        Image(systemName: "goforward.\(skipForward)").font(.title3).frame(width: 36, height: 36).contentShape(Rectangle())
                    }
                    .accessibilityLabel("Framåt \(skipForward) sekunder")
                }
            }
            .buttonStyle(.plain)
            .padding(.leading, 8).padding(.trailing, 6)
        }
    }
}

private struct PlayPauseButton: View {
    @EnvironmentObject var player: Player
    let size: CGFloat
    var filled = false

    var body: some View {
        Button { player.toggle() } label: {
            Image(systemName: player.isPlaying ? "pause.fill" : "play.fill")
                .contentTransition(.symbolEffect(.replace))
                .font(.title3)
                .foregroundStyle(filled ? Color.black : .white)
                .frame(width: size, height: size)
                .background(filled ? Color.white : .clear, in: Circle())
                .contentShape(Circle())
        }
        .accessibilityLabel(player.isPlaying ? "Pausa" : "Spela")
        .accessibilityIdentifier("mini-play")
    }
}

/// The mini player on iPad and on iOS 18
struct MiniPlayer: View {
    @AppStorage("skipBack") private var skipBack = 15
    @AppStorage("skipForward") private var skipForward = 30
    @Environment(\.horizontalSizeClass) private var sizeClass
    @EnvironmentObject var player: Player

    var body: some View {
        if let e = player.current {
            let wide = sizeClass == .regular
            HStack(spacing: 12) {
                Artwork(url: e.artworkURL, size: 44, radius: 12)
                VStack(alignment: .leading, spacing: 1) {
                    Text(verbatim: e.title).font(.system(size: 15, weight: .semibold)).lineLimit(1)
                    Text(verbatim: e.podcastTitle).font(.system(size: 13)).foregroundStyle(.white.opacity(0.7)).lineLimit(1)
                }
                Spacer(minLength: 4)
                if wide {
                    skip(-skipBack, "gobackward.\(skipBack)").accessibilityLabel("Bakåt \(skipBack) sekunder")
                }
                PlayPauseButton(size: wide ? 48 : 42, filled: wide)
                if wide {
                    skip(skipForward, "goforward.\(skipForward)").accessibilityLabel("Framåt \(skipForward) sekunder")
                }
            }
            .buttonStyle(PressableStyle())
            .foregroundStyle(.white)
            .padding(.leading, 10).padding(.trailing, wide ? 18 : 10)
            .frame(height: 64)
            .glassButton(Theme.mini, in: Capsule())
            .contentShape(Capsule())
        }
    }

    private func skip(_ s: Int, _ icon: String) -> some View {
        Button { player.skip(Double(s)) } label: {
            Image(systemName: icon).font(.title3).frame(width: 44, height: 44).contentShape(Rectangle())
        }
    }
}
