import SwiftUI
import UIKit

enum LibraryRoute: Hashable {
    case downloads, queue, saved, history, stats
}

enum LibrarySegment: Hashable {
    case pods, queue, saved, history
}

struct LibraryView: View {
    @Namespace private var zoomNS
    @EnvironmentObject var library: Library
    @EnvironmentObject var player: Player
    @Binding var segment: LibrarySegment
    @State private var showAdmin = false
    @State private var showQueue = false
    @EnvironmentObject var catalog: CatalogService
    @AppStorage("librarySort") private var sort = "added"
    @State private var filter = ""

    /// Poddarna man följer, sorterade och filtrerade
    private var pods: [Podcast] {
        var list = library.subscriptions
        let q = filter.trimmingCharacters(in: .whitespaces).lowercased()
        if !q.isEmpty { list = list.filter { $0.title.lowercased().contains(q) || $0.author.lowercased().contains(q) } }
        switch sort {
        case "az": list.sort { $0.title.localizedCaseInsensitiveCompare($1.title) == .orderedAscending }
        case "updated":
            let latest = { (p: Podcast) in library.episodesByFeed[p.feedURL]?.first?.pubDate ?? .distantPast }
            list.sort { latest($0) > latest($1) }
        case "new": list.sort { library.newCount($0.feedURL) > library.newCount($1.feedURL) }
        default: break
        }
        return list
    }

    var body: some View {
        ZoomStack(ns: zoomNS) {
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    HStack {
                        Text("Library").font(.system(size: 34, weight: .bold)).tracking(-0.7)
                        Spacer()
                        SettingsButton()
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 12)

                    // Som i Apple Podcasts: en lista med genvägar, sedan poddarna man följer
                    VStack(spacing: 0) {
                        LibraryMenuRow(icon: "list.bullet", title: "Kö", count: library.queue.count, route: .queue)
                        LibraryMenuRow(icon: "heart", title: "Sparade", count: library.saved.count, route: .saved)
                        LibraryMenuRow(icon: "arrow.down.circle", title: "Nedladdat", count: library.downloads.count, route: .downloads)
                        LibraryMenuRow(icon: "clock", title: "Historik", count: nil, route: .history)
                        LibraryMenuRow(icon: "chart.bar.fill", title: "Din lyssning", count: nil, route: .stats, last: true)
                    }
                    .padding(.horizontal, 16)
                    .background(Theme.card, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
                    .overlay { RoundedRectangle(cornerRadius: 24, style: .continuous).strokeBorder(Theme.line, lineWidth: 1) }
                    .padding(.horizontal, 16)
                    .padding(.top, 20)

                    podsGrid
                }
                .padding(.bottom, 20)
            }
            .background(ScreenBackground())
            .toolbar(.hidden, for: .navigationBar)
            .podcastDestinations()
            .navigationDestination(for: LibraryRoute.self) { LibraryPage(route: $0) }
            .navigationDestination(isPresented: $showQueue) { LibraryPage(route: .queue) }
            .onAppear(perform: openQueue)
            .onChange(of: segment) { _, _ in openQueue() }
            .sheet(isPresented: $showAdmin) {
                AdminView().environmentObject(catalog).environmentObject(library).preferredColorScheme(.dark)
            }
        }
    }

    /// The player asks for the queue page through `segment`
    private func openQueue() {
        guard segment == .queue else { return }
        showQueue = true
        segment = .pods
    }

    @ViewBuilder
    private var podsGrid: some View {
        HStack(alignment: .firstTextBaseline) {
            Text("Following").font(.system(size: 21, weight: .bold)).tracking(-0.3)
            Spacer()
            if library.subscriptions.count > 1 {
                Menu {
                    Picker("Sortera", selection: $sort) {
                        Text("Senast följda").tag("added")
                        Text("Senast uppdaterade").tag("updated")
                        Text("Flest nya avsnitt").tag("new")
                        Text("A–Ö").tag("az")
                    }
                } label: {
                    Label(I18n.t("Sortera"), systemImage: "arrow.up.arrow.down")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(Theme.accent)
                }
            }
        }
        .padding(.horizontal, 16)
        .padding(.top, 24)
        .padding(.bottom, 10)
        // Sök bland sina poddar när man följer många
        if library.subscriptions.count >= 8 {
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass").foregroundStyle(Theme.secondary)
                TextField(I18n.t("Sök bland dina poddar"), text: $filter)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                if !filter.isEmpty {
                    Button { filter = "" } label: { Image(systemName: "xmark.circle.fill").foregroundStyle(Theme.secondary) }
                }
            }
            .padding(.horizontal, 12)
            .frame(height: 40)
            .background(Theme.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            .padding(.horizontal, 16)
            .padding(.bottom, 12)
        }
        if library.subscriptions.isEmpty {
            HStack(spacing: 14) {
                Image(systemName: "headphones")
                    .font(.title3)
                    .foregroundStyle(Theme.accent)
                    .frame(width: 44, height: 44)
                    .background(Theme.accent.opacity(0.14), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                VStack(alignment: .leading, spacing: 2) {
                    Text("Du följer inga poddar än").font(.subheadline.weight(.semibold))
                    Text("Tryck på Följ på en podd under Podcast så hamnar den här.")
                        .font(.footnote)
                        .foregroundStyle(Theme.secondary)
                }
                Spacer(minLength: 0)
            }
            .padding(14)
            .background(Theme.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .padding(.horizontal, 16)
        } else {
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 104, maximum: 190), spacing: 12, alignment: .top)], spacing: 18) {
                ForEach(pods) { p in
                    NavigationLink(value: p) { LibraryTile(podcast: p) }
                        .buttonStyle(PressableStyle())
                        .contextMenu {
                            Button(role: .destructive) {
                                library.toggleSubscription(p)
                            } label: {
                                Label("Sluta följa", systemImage: "minus.circle")
                            }
                        }
                }
            }
            .padding(.horizontal, 16)
        }
    }
}

/// Rad i bibliotekets meny: ikon, namn, antal och pil
private struct LibraryMenuRow: View {
    let icon: String
    let title: String
    let count: Int?
    let route: LibraryRoute
    var last = false

    var body: some View {
        NavigationLink(value: route) {
            HStack(spacing: 14) {
                Image(systemName: icon)
                    .font(.system(size: 18, weight: .medium))
                    .foregroundStyle(Theme.accent)
                    .frame(width: 26)
                Tx(title).font(.body).foregroundStyle(.white)
                Spacer()
                if let count, count > 0 {
                    Text("\(count)").font(.subheadline).foregroundStyle(Theme.secondary)
                }
                Image(systemName: "chevron.right")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(Color.white.opacity(0.3))
            }
            .frame(height: 56)
            .contentShape(Rectangle())
            .overlay(alignment: .bottom) {
                if !last { Rectangle().fill(Color.white.opacity(0.08)).frame(height: 0.5).padding(.leading, 40) }
            }
        }
        .buttonStyle(PressableStyle())
        .appearAnimation()
    }
}

/// Podd i bibliotekets rutnät: omslag, namn och hur många nya avsnitt
private struct LibraryTile: View {
    @EnvironmentObject var library: Library
    let podcast: Podcast

    var body: some View {
        let n = library.newCount(podcast.feedURL)
        VStack(alignment: .leading, spacing: 3) {
            Artwork(url: podcast.artworkURL, size: nil, radius: 18)
                .zoomSource(podcast.feedURL)
            Text(podcast.title).font(.subheadline.weight(.semibold)).foregroundStyle(.white).lineLimit(1)
                .padding(.top, 5)
            Text(verbatim: n > 0 ? (n == 1 ? "1 new episode" : "\(n) new episodes") : podcast.author)
                .font(.caption)
                .foregroundStyle(n > 0 ? Theme.accent : Theme.secondary)
                .lineLimit(1)
        }
        .appearAnimation()
    }
}

/// Undersida i Biblioteket: kö, sparade, nedladdat eller historik
struct LibraryPage: View {
    @EnvironmentObject var library: Library
    let route: LibraryRoute

    private var title: String {
        switch route {
        case .queue: "Kö"
        case .saved: "Sparade"
        case .downloads: "Nedladdat"
        case .history: "Historik"
        case .stats: "Din lyssning"
        }
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                HStack(alignment: .firstTextBaseline) {
                    Tx(title).font(.system(size: 28, weight: .heavy))
                    Spacer()
                    if route == .history && !library.history.isEmpty {
                        Button("Rensa") { library.clearHistoryList() }
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(Theme.accent)
                    }
                }
                .padding(.horizontal, 16)
                .padding(.top, 4)

                switch route {
                case .stats:
                    ListeningStats()
                case .queue:
                    QueueList()
                case .saved:
                    if library.saved.isEmpty {
                        EmptyState(icon: "heart", title: "Inga sparade avsnitt",
                                   text: "Tryck på hjärtat i spelaren eller välj ”Spara avsnitt” i •••-menyn.")
                    } else {
                        LazyVStack(spacing: 0) { ForEach(library.saved) { EpisodeRow(episode: $0) } }.padding(.top, 6)
                    }
                case .history:
                    if library.history.isEmpty {
                        EmptyState(icon: "clock", title: "Ingen historik än", text: "Avsnitt du lyssnar på hamnar här.")
                    } else {
                        LazyVStack(spacing: 0) { ForEach(library.history) { EpisodeRow(episode: $0) } }.padding(.top, 6)
                    }
                case .downloads:
                    DownloadsPage()
                }
            }
            .padding(.bottom, 20)
        }
        .background(ScreenBackground())
        .navigationBarTitleDisplayMode(.inline)
    }
}

struct PodcastListRow: View {
    @EnvironmentObject var library: Library
    let podcast: Podcast

    var body: some View {
        let n = library.newCount(podcast.feedURL)
        let count = library.episodesByFeed[podcast.feedURL]?.count ?? 0
        HStack(spacing: 14) {
            Artwork(url: podcast.artworkURL, size: 68, radius: 10)
                .zoomSource(podcast.feedURL)
            VStack(alignment: .leading, spacing: 2) {
                Text(podcast.title).font(.body.weight(.bold)).lineLimit(2)
                Text([podcast.author, count > 0 ? (count == 1 ? "1 episode" : "\(count) episodes") : ""].filter { !$0.isEmpty }.joined(separator: " · "))
                    .font(.footnote)
                    .foregroundStyle(Theme.secondary)
                    .lineLimit(1)
            }
            Spacer(minLength: 6)
            if n > 0 {
                Text(verbatim: "\(n) new")
                    .font(.caption.weight(.heavy))
                    .foregroundStyle(Theme.accent)
                    .padding(.horizontal, 9)
                    .padding(.vertical, 4)
                    .background(Theme.accent.opacity(0.16), in: Capsule())
            }
            Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(Color.white.opacity(0.3))
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 8)
        .contentShape(Rectangle())
        .appearAnimation()
    }
}

/// Kön, visad direkt i Biblioteket
struct QueueList: View {
    @EnvironmentObject var library: Library
    @EnvironmentObject var player: Player

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            if let cur = player.current {
                Text("Spelas nu")
                    .font(.footnote.weight(.bold))
                    .foregroundStyle(Theme.secondary)
                    .padding(.horizontal, 16)
                    .padding(.top, 18)
                    .padding(.bottom, 4)
                HStack(spacing: 12) {
                    CompactEpisodeRow(episode: cur)
                    Spacer()
                    if player.isPlaying {
                        Image(systemName: "waveform")
                            .foregroundStyle(Theme.accent)
                            .symbolEffect(.variableColor.iterative)
                            .accessibilityLabel("Spelas")
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 6)
            }
            Text("Härnäst")
                .font(.footnote.weight(.bold))
                .foregroundStyle(Theme.secondary)
                .padding(.horizontal, 16)
                .padding(.top, 18)
                .padding(.bottom, 4)
            if library.queue.isEmpty {
                EmptyState(icon: "list.bullet", title: "Kön är tom",
                           text: "Tryck på ••• vid ett avsnitt och välj ”Spela härnäst”.")
            } else {
                ForEach(Array(library.queue.enumerated()), id: \.element.id) { i, e in
                    HStack(spacing: 4) {
                        Button {
                            player.play(e)
                        } label: {
                            CompactEpisodeRow(episode: e)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(PressableStyle())
                        if i > 0 {
                            Button {
                                library.moveQueue(from: IndexSet(integer: i), to: i - 1)
                            } label: {
                                Image(systemName: "arrow.up").frame(width: 40, height: 40)
                            }
                            .buttonStyle(PressableStyle())
                            .foregroundStyle(Theme.secondary)
                            .accessibilityLabel("Flytta upp")
                        }
                        Button {
                            library.removeQueue(at: IndexSet(integer: i))
                        } label: {
                            Image(systemName: "xmark").frame(width: 40, height: 40)
                        }
                        .buttonStyle(PressableStyle())
                        .foregroundStyle(Theme.secondary)
                        .accessibilityLabel("Ta bort ur kön")
                    }
                    .padding(.leading, 16)
                    .padding(.trailing, 8)
                    .padding(.vertical, 4)
                }
            }
        }
    }
}


struct QueueView: View {
    @EnvironmentObject var library: Library
    @EnvironmentObject var player: Player

    var body: some View {
        List {
            if let cur = player.current {
                Section("Spelas nu") {
                    CompactEpisodeRow(episode: cur)
                }
            }
            Section("Härnäst") {
                if library.queue.isEmpty {
                    Text("Kön är tom. Lägg till avsnitt via •••-menyn.")
                        .foregroundStyle(.secondary)
                }
                ForEach(library.queue) { e in
                    CompactEpisodeRow(episode: e)
                        .contentShape(Rectangle())
                        .onTapGesture { player.play(e) }
                }
                .onMove { library.moveQueue(from: $0, to: $1) }
                .onDelete { library.removeQueue(at: $0) }
            }
        }
        .scrollContentBackground(.hidden)
        .background(Theme.bg)
        .navigationTitle("Kö")
        .toolbar {
            if !library.queue.isEmpty { EditButton() }
        }
    }
}

struct DownloadsView: View {
    @EnvironmentObject var library: Library
    @EnvironmentObject var player: Player

    var body: some View {
        List {
            if library.downloads.isEmpty {
                Text("Inga nedladdade avsnitt. Tryck på pilen vid ett avsnitt för att lyssna offline.")
                    .foregroundStyle(.secondary)
            }
            ForEach(library.downloads) { e in
                CompactEpisodeRow(episode: e)
                    .contentShape(Rectangle())
                    .onTapGesture { player.play(e) }
                    .swipeActions {
                        Button(role: .destructive) {
                            library.deleteDownload(e)
                        } label: {
                            Label("Ta bort", systemImage: "trash")
                        }
                    }
            }
        }
        .scrollContentBackground(.hidden)
        .background(Theme.bg)
        .navigationTitle("Nedladdat")
    }
}

struct CompactEpisodeRow: View {
    let episode: Episode

    var body: some View {
        HStack(spacing: 12) {
            Artwork(url: episode.artworkURL, size: 48, radius: 9)
            VStack(alignment: .leading, spacing: 2) {
                Text(episode.title).font(.subheadline.weight(.semibold)).lineLimit(2)
                Text(episode.podcastTitle).font(.caption).foregroundStyle(.secondary).lineLimit(1)
            }
        }
        .padding(.vertical, 2)
    }
}

/// Nedladdat: hur mycket plats det tar, det som laddas ner just nu och alla nedladdade avsnitt
private struct DownloadsPage: View {
    @EnvironmentObject var library: Library
    @EnvironmentObject var player: Player
    @AppStorage("downloadSort") private var sort = "new"
    @State private var confirmAll = false

    private var sorted: [Episode] {
        switch sort {
        case "podcast": library.downloads.sorted { ($0.podcastTitle, $1.pubDate ?? .distantPast) < ($1.podcastTitle, $0.pubDate ?? .distantPast) }
        case "size": library.downloads.sorted { library.downloadSize($0) > library.downloadSize($1) }
        default: library.downloads
        }
    }

    var body: some View {
        let played = library.downloads.filter { library.isPlayed($0) }
        VStack(alignment: .leading, spacing: 0) {
            if library.downloads.isEmpty && library.pendingDownloads.isEmpty {
                EmptyState(icon: "arrow.down.circle", title: "Inget nedladdat",
                           text: "Tryck på pilen vid ett avsnitt för att lyssna utan internet.")
            } else {
                // Hur mycket plats nedladdningarna tar
                HStack(spacing: 14) {
                    Image(systemName: "internaldrive.fill")
                        .font(.system(size: 20, weight: .semibold))
                        .foregroundStyle(Theme.accent)
                        .frame(width: 46, height: 46)
                        .background(Theme.accent.opacity(0.14), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    VStack(alignment: .leading, spacing: 2) {
                        Text(ByteCountFormatter.string(fromByteCount: library.downloadsTotalSize, countStyle: .file))
                            .font(.title3.weight(.bold))
                        Text(I18n.t("# avsnitt").replacingOccurrences(of: "#", with: "\(library.downloads.count)")
                             + (library.freeSpace.map { " · " + I18n.t("# ledigt").replacingOccurrences(of: "#", with: ByteCountFormatter.string(fromByteCount: $0, countStyle: .file)) } ?? ""))
                            .font(.footnote)
                            .foregroundStyle(Theme.secondary)
                    }
                    Spacer(minLength: 0)
                }
                .padding(14)
                .background(Theme.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .padding(.horizontal, 16)
                .padding(.top, 10)

                // Städa: ta bort spelade eller allt
                if !library.downloads.isEmpty {
                    HStack(spacing: 10) {
                        if !played.isEmpty {
                            Button { library.deletePlayedDownloads() } label: {
                                Label(I18n.t("Ta bort spelade (#)").replacingOccurrences(of: "#", with: "\(played.count)"), systemImage: "checkmark.circle")
                            }
                        }
                        Button { confirmAll = true } label: { Label(I18n.t("Ta bort alla"), systemImage: "trash") }
                        Spacer(minLength: 0)
                        Menu {
                            Picker("Sortera", selection: $sort) {
                                Text("Senast nedladdat").tag("new")
                                Text("Podd").tag("podcast")
                                Text("Störst först").tag("size")
                            }
                        } label: {
                            Image(systemName: "arrow.up.arrow.down")
                                .font(.system(size: 15, weight: .semibold))
                                .frame(width: 36, height: 36)
                                .glassButton(Theme.card2, in: Circle())
                        }
                    }
                    .font(.subheadline.weight(.semibold))
                    .buttonStyle(.bordered)
                    .tint(.white)
                    .padding(.horizontal, 16)
                    .padding(.top, 12)
                }

                // Laddas ner just nu
                if !library.pendingDownloads.isEmpty {
                    SectionHeader("Laddas ner")
                    VStack(spacing: 0) {
                        ForEach(library.pendingDownloads) { e in
                            HStack(spacing: 12) {
                                Artwork(url: e.artworkURL, size: 48, radius: 9)
                                VStack(alignment: .leading, spacing: 6) {
                                    Text(e.title).font(.subheadline.weight(.semibold)).lineLimit(1)
                                    ProgressView(value: library.downloadProgress[e.id] ?? 0)
                                        .tint(Theme.accent)
                                }
                                Text("\(Int(((library.downloadProgress[e.id] ?? 0) * 100).rounded())) %")
                                    .font(.footnote.monospacedDigit())
                                    .foregroundStyle(Theme.secondary)
                                    .frame(width: 44, alignment: .trailing)
                            }
                            .padding(.horizontal, 16)
                            .padding(.vertical, 8)
                        }
                    }
                }

                if !library.downloads.isEmpty {
                    SectionHeader("Nedladdat")
                    LazyVStack(spacing: 0) {
                        ForEach(sorted) { e in
                            DownloadRow(episode: e)
                        }
                    }
                }
            }
        }
        .confirmationDialog("Ta bort alla nedladdningar?", isPresented: $confirmAll, titleVisibility: .visible) {
            Button("Ta bort alla", role: .destructive) { library.deleteAllDownloads() }
        } message: {
            Text("Avsnitten finns kvar i appen och kan spelas med internet.")
        }
    }
}

/// Ett nedladdat avsnitt: tryck för att spela, papperskorgen tar bort filen
private struct DownloadRow: View {
    @EnvironmentObject var library: Library
    @EnvironmentObject var player: Player
    let episode: Episode

    var body: some View {
        let played = library.isPlayed(episode)
        HStack(spacing: 12) {
            Button { player.playAndOpen(episode) } label: {
                HStack(spacing: 12) {
                    Artwork(url: episode.artworkURL, size: 56, radius: 10)
                    VStack(alignment: .leading, spacing: 3) {
                        Text(episode.title).font(.subheadline.weight(.semibold)).lineLimit(2)
                            .foregroundStyle(played ? Theme.secondary : .white)
                        Text([episode.podcastTitle,
                              ByteCountFormatter.string(fromByteCount: library.downloadSize(episode), countStyle: .file),
                              played ? I18n.t("Spelat") : nil].compactMap { $0 }.joined(separator: " · "))
                            .font(.caption)
                            .foregroundStyle(Theme.secondary)
                            .lineLimit(1)
                    }
                    Spacer(minLength: 0)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(PressableStyle())
            Button { withAnimation(.snappy) { library.deleteDownload(episode) } } label: {
                Image(systemName: "trash")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(Theme.secondary)
                    .frame(width: 38, height: 38)
            }
            .accessibilityLabel("Ta bort nedladdning")
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 8)
    }
}

/// Din lyssning: total tid, dagar i rad, veckans lyssning och dina mest lyssnade poddar
private struct ListeningStats: View {
    @EnvironmentObject var library: Library
    @EnvironmentObject var player: Player
    @EnvironmentObject var catalog: CatalogService

    private func hm(_ seconds: Double) -> String {
        let m = Int(seconds) / 60
        if m < 60 { return I18n.t("# min").replacingOccurrences(of: "#", with: "\(m)") }
        return I18n.t("# h # min").replacingOccurrences(of: "# h", with: "\(m / 60) h").replacingOccurrences(of: "# min", with: "\(m % 60) min")
    }

    /// De senaste sju dagarna, äldst först
    private var week: [(label: String, seconds: Double, today: Bool)] {
        let cal = Calendar.current
        let f = DateFormatter()
        f.locale = Locale(identifier: I18n.lang)
        f.dateFormat = "EEEEE"
        return (0..<7).reversed().map { back in
            let d = cal.date(byAdding: .day, value: -back, to: Date()) ?? Date()
            return (f.string(from: d).uppercased(), library.listenByDay[Library.dayKey(d)] ?? 0, back == 0)
        }
    }

    private var top: [(podcast: Podcast, seconds: Double)] {
        let all = library.subscriptions + catalog.podcasts + catalog.audiobooks
        return library.listenByFeed.sorted { $0.value > $1.value }.prefix(5).compactMap { feed, sec in
            guard sec >= 60, let p = all.first(where: { $0.feedURL == feed }) else { return nil }
            return (p, sec)
        }
    }

    var body: some View {
        let w = week
        let maxDay = max(w.map(\.seconds).max() ?? 0, 60)
        VStack(alignment: .leading, spacing: 16) {
            // Total tid
            VStack(alignment: .leading, spacing: 4) {
                Tx("Totalt lyssnat").font(.subheadline.weight(.semibold)).foregroundStyle(Theme.secondary)
                Text(hm(library.listenedSeconds))
                    .font(.system(size: 40, weight: .heavy, design: .rounded))
                    .foregroundStyle(Theme.accent)
                    .contentTransition(.numericText())
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(18)
            .background(
                LinearGradient(colors: [Theme.accent.opacity(0.22), Theme.card], startPoint: .topLeading, endPoint: .bottomTrailing),
                in: RoundedRectangle(cornerRadius: 20, style: .continuous)
            )

            // Siffror
            LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)], spacing: 12) {
                StatTile(icon: "flame.fill", color: .orange, value: "\(library.listenStreak)", label: "dagar i rad")
                StatTile(icon: "trophy.fill", color: .yellow, value: "\(library.bestStreak)", label: "längsta serien")
                StatTile(icon: "checkmark.circle.fill", color: .green, value: "\(library.finishedCount)", label: "avsnitt klara")
                StatTile(icon: "forward.fill", color: .teal, value: "\(Int(player.silenceSaved / 60))", label: "min sparade med tystnadshopp")
            }

            // Veckan
            VStack(alignment: .leading, spacing: 12) {
                Tx("Senaste veckan").font(.headline)
                HStack(alignment: .bottom, spacing: 10) {
                    ForEach(Array(w.enumerated()), id: \.offset) { _, day in
                        VStack(spacing: 6) {
                            RoundedRectangle(cornerRadius: 6, style: .continuous)
                                .fill(day.today ? Theme.accent : Theme.accent.opacity(0.45))
                                .frame(height: max(4, 110 * day.seconds / maxDay))
                            Text(day.label).font(.caption2.weight(.semibold))
                                .foregroundStyle(day.today ? .white : Theme.secondary)
                        }
                        .frame(maxWidth: .infinity)
                    }
                }
                .frame(height: 132, alignment: .bottom)
                Text(I18n.t("# den här veckan").replacingOccurrences(of: "#", with: hm(w.reduce(0) { $0 + $1.seconds })))
                    .font(.footnote).foregroundStyle(Theme.secondary)
            }
            .padding(16)
            .background(Theme.card, in: RoundedRectangle(cornerRadius: 20, style: .continuous))

            // Mest lyssnat
            VStack(alignment: .leading, spacing: 10) {
                Tx("Mest lyssnat").font(.headline)
                if top.isEmpty {
                    Tx("Lyssna en stund så dyker dina favoriter upp här.").font(.subheadline).foregroundStyle(Theme.secondary)
                } else {
                    ForEach(Array(top.enumerated()), id: \.offset) { i, item in
                        NavigationLink(value: item.podcast) {
                            HStack(spacing: 12) {
                                Text("\(i + 1)").font(.headline.monospacedDigit()).foregroundStyle(i == 0 ? Theme.accent : Theme.secondary)
                                    .frame(width: 20)
                                Artwork(url: item.podcast.artworkURL, size: 48, radius: 9)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(item.podcast.title).font(.subheadline.weight(.semibold)).lineLimit(1).foregroundStyle(.white)
                                    Text(hm(item.seconds)).font(.caption).foregroundStyle(Theme.secondary)
                                }
                                Spacer(minLength: 0)
                            }
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(PressableStyle())
                    }
                }
            }
            .padding(16)
            .background(Theme.card, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        }
        .padding(.horizontal, 16)
        .padding(.top, 12)
        .padding(.bottom, 30)
    }
}

private struct StatTile: View {
    let icon: String
    let color: Color
    let value: String
    let label: String

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Image(systemName: icon).font(.system(size: 18, weight: .semibold)).foregroundStyle(color)
            Text(value).font(.system(size: 26, weight: .heavy, design: .rounded))
            Tx(label).font(.caption).foregroundStyle(Theme.secondary).lineLimit(2)
        }
        .frame(maxWidth: .infinity, minHeight: 112, alignment: .topLeading)
        .padding(14)
        .background(Theme.card, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
    }
}
