import SwiftUI

struct HomeView: View {
    @Namespace private var zoomNS
    @EnvironmentObject var library: Library
    @EnvironmentObject var player: Player
    @EnvironmentObject var catalog: CatalogService
    @Environment(\.horizontalSizeClass) private var sizeClass
    var selectTab: (AppTab) -> Void
    @AppStorage("dismissedAnnouncement") private var dismissedAnnouncement = ""

    /// One new episode per podcast
    private func fresh(_ latest: [Episode]) -> [Episode] {
        var seen = Set<String>()
        return Array(latest.filter { !library.isPlayed($0) && library.position(for: $0) <= 15 && seen.insert($0.podcastFeed).inserted }.prefix(10))
    }

    var body: some View {
        // Audiobooks have their own row and are kept out of the podcast lists
        let pods = library.subscriptions.filter { !$0.isAudiobook }
        let bookFeeds = Set(library.subscriptions.filter(\.isAudiobook).map(\.feedURL))
        let latest = library.latestEpisodes.filter { !bookFeeds.contains($0.podcastFeed) }
        // The one that plays now is already in the player
        let started = Array(library.inProgress.filter { $0.id != player.current?.id }.prefix(8))
        ZoomStack(ns: zoomNS) {
            ScrollView {
                LazyVStack(alignment: .leading, spacing: 0) {
                    HStack {
                        Text(verbatim: sizeClass == .regular ? "Home" : "Eartide").font(.system(size: 34, weight: .bold)).tracking(-0.7)
                            .accessibilityAddTraits(.isHeader)
                        Spacer()
                        SettingsButton()
                    }
                    .padding(.horizontal, 16).padding(.top, 12)

                    // Message from the admin, until it is closed
                    if let a = catalog.announcement, a.active, !a.message.isEmpty, dismissedAnnouncement != (a.updated_at ?? a.message) {
                        AnnouncementBanner(text: a.message) {
                            withAnimation(.easeInOut(duration: 0.25)) { dismissedAnnouncement = a.updated_at ?? a.message }
                        }
                        .padding(.horizontal, 16).padding(.top, 10)
                    }

                    if pods.isEmpty {
                        if !started.isEmpty { continueRow(started) }
                        welcome
                    } else {
                        if sizeClass != .regular && !started.isEmpty { continueRow(started) }
                        if pods.count > 6 {
                            SectionHeader("Your podcasts", actionTitle: "Visa alla") { selectTab(.library) }
                        } else {
                            SectionHeader("Your podcasts")
                        }
                        YourPodcasts(pods: Array(pods.prefix(6)))

                        if sizeClass == .regular, let first = started.first {
                            HStack(spacing: 20) {
                                PickCard()
                                HeroCard(episode: first)
                            }
                            .fixedSize(horizontal: false, vertical: true)
                            .padding(.horizontal, 16).padding(.top, 28)
                            if started.count > 1 { continueRow(Array(started.dropFirst())) }
                        } else {
                            PickCard().frame(maxWidth: 560).padding(.horizontal, 16).padding(.top, 28)
                        }

                        let new = fresh(latest)
                        if !new.isEmpty {
                            SectionHeader("New for you")
                            row { ForEach(new) { EpisodeTile(episode: $0) } }
                        }

                        booksRow

                        // Podcasts you don't follow yet
                        let other = catalog.podcasts.filter { !library.isSubscribed($0) }.prefix(10)
                        if !other.isEmpty {
                            SectionHeader("New on Eartide", actionTitle: "Visa alla") { selectTab(.search) }
                            tiles(Array(other))
                        }

                        SectionHeader("Latest episodes")
                        if latest.isEmpty {
                            SkeletonRows()
                        } else {
                            let shown = Array(latest.prefix(60))
                            ForEach(Array(shown.enumerated()), id: \.element.id) { i, e in
                                let group = e.pubDate?.dayGroup ?? "Äldre"
                                if i == 0 || (shown[i - 1].pubDate?.dayGroup ?? "Äldre") != group {
                                    Tx(group).font(.system(size: 14, weight: .semibold)).foregroundStyle(Theme.secondary)
                                        .padding(.horizontal, 16).padding(.top, 14).padding(.bottom, 2)
                                }
                                EpisodeRow(episode: e)
                            }
                        }
                    }
                }
                .padding(.bottom, 24)
            }
            .background(ScreenBackground())
            .refreshable { await library.refreshAll(); await catalog.load(syncing: library) }
            .toolbar(.hidden, for: .navigationBar)
            .podcastDestinations()
            .task { await library.refreshAll() }
        }
    }

    /// Home before you follow anything
    @ViewBuilder
    private var welcome: some View {
        let all = catalog.podcasts
        if all.isEmpty {
            TopChartsRow()
            Text("Add a source to get more podcasts here.")
                .font(.system(size: 15)).foregroundStyle(Theme.secondary)
                .frame(maxWidth: .infinity)
                .padding(.top, 28).padding(.bottom, 14)
            AddSourceButton()
            booksRow
        } else {
            SectionHeader("Popular on Eartide", actionTitle: "Visa alla") { selectTab(.search) }
            ChartPager(podcasts: catalog.featured + all.filter { $0.featured != true }, showFollow: true)
            TopChartsRow()
            booksRow
            let cats = Dictionary(grouping: all) { Theme.categoryName($0.category) ?? "" }
                .filter { !$0.key.isEmpty && $0.value.count >= 2 }
                .sorted { $0.value.count > $1.value.count }
            ForEach(Array(cats.prefix(3)), id: \.key) { entry in
                SectionHeader(entry.key, showAll: CategoryRoute(name: entry.key))
                tiles(Array(entry.value.prefix(15)))
            }
        }
    }

    /// Audiobooks: yours first, then the rest
    @ViewBuilder
    private var booksRow: some View {
        let books = catalog.audiobooks
        if !books.isEmpty {
            let mine = library.subscriptions.filter(\.isAudiobook)
            SectionHeader("Audiobooks", actionTitle: "Visa alla") { selectTab(.books) }
            tiles(Array((mine + books.filter { !library.isSubscribed($0) }).prefix(12)))
        }
    }

    private func continueRow(_ list: [Episode]) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 12) {
                ForEach(list) { e in
                    HeroCard(episode: e).containerRelativeFrame(.horizontal) { w, _ in w > 600 ? 380 : (list.count == 1 ? w : w * 0.9) }
                }
            }
            .scrollTargetLayout()
        }
        .contentMargins(.horizontal, 16, for: .scrollContent)
        .scrollTargetBehavior(.viewAligned)
        .padding(.top, 20)
    }

    private func tiles(_ list: [Podcast]) -> some View {
        row { ForEach(list) { p in NavigationLink(value: p) { PodcastTile(podcast: p) }.buttonStyle(PressableStyle()) } }
    }

    private func row<C: View>(@ViewBuilder _ content: () -> C) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            LazyHStack(alignment: .top, spacing: 12) { content() }.padding(.horizontal, 16)
        }
    }
}
