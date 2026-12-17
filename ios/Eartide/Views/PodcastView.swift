import SwiftUI
import UIKit

struct PodcastView: View {
    @EnvironmentObject var library: Library
    let podcast: Podcast
    @State private var loaded: Podcast?
    @State private var loading = false
    @State private var failed = false
    @State private var shown = 40
    /// nil = standard: ljudböcker från början (kapitel 1 först), poddar nyast först
    @State private var orderChoice: Bool?
    private var oldestFirst: Bool { orderChoice ?? isBook }
    /// Katalogens val (Podcast/Ljudbok) gäller; bara om det saknas används appens gissning från flödet
    private var isBook: Bool {
        if let k = catalog.everything.first(where: { $0.feedURL == podcast.feedURL })?.kind ?? podcast.kind { return k == "audiobook" }
        return info.isAudiobook
    }
    @State private var onlyUnplayed = false
    @State private var episodeQuery = ""
    @State private var confirmRemove = false
    @EnvironmentObject var catalog: CatalogService
    @Environment(\.dismiss) private var dismiss
    @Environment(\.horizontalSizeClass) private var sizeClass
    @State private var cover: Palette?
    @EnvironmentObject var player: Player

    private var listed: [Episode] {
        var l = oldestFirst ? Array(episodes.reversed()) : episodes
        if onlyUnplayed { l = l.filter { !library.isPlayed($0) } }
        let toks = EpisodeSearch.tokens(episodeQuery)
        if !toks.isEmpty {
            // Träffar i titeln först, sedan träffar i beskrivningen (ordningen behålls inom varje grupp)
            let scored = l.map { ($0, EpisodeSearch.score($0, toks)) }.filter { $0.1 > 0 }
            l = scored.filter { $0.1 == 2 }.map(\.0) + scored.filter { $0.1 == 1 }.map(\.0)
        }
        return l
    }

    private var info: Podcast { loaded ?? library.subscriptions.first { $0.feedURL == podcast.feedURL } ?? podcast }
    private var episodes: [Episode] { library.episodesByFeed[podcast.feedURL] ?? [] }
    private var subscribed: Bool { library.isSubscribed(podcast) }

    /// Avsnitt eller Om
    @State private var tab = 0
    @State private var scrolled = false
    @State private var scrollPos = ScrollPosition(edge: .top)

    /// Kapitelnummer i bokens ordning (kapitel 1 = första i boken)
    private var chapterNumbers: [String: Int] {
        var d: [String: Int] = [:]
        for (i, e) in episodes.reversed().enumerated() { d[e.id] = i + 1 }
        return d
    }

    /// Avsnittet som "Spela"-knappen startar: det man har börjat på, annars nästa ospelade
    private var nextUp: Episode? {
        let ordered = isBook ? Array(episodes.reversed()) : episodes
        if let started = ordered.first(where: { library.position(for: $0) > 10 && !library.isPlayed($0) }) { return started }
        return isBook ? ordered.first(where: { !library.isPlayed($0) }) ?? ordered.first
                      : ordered.first(where: { !library.isPlayed($0) }) ?? ordered.first
    }

    private var playLabel: String {
        guard let e = nextUp else { return "Spela" }
        if Sources.shared.isSample(podcast.feedURL) { return "Play sample" }
        if library.position(for: e) > 10 { return "Fortsätt" }
        if isBook { return episodes.allSatisfy({ !library.isPlayed($0) }) ? "Börja lyssna" : "Spela nästa kapitel" }
        return e.id == episodes.first?.id ? "Spela senaste" : "Spela nästa"
    }

    /// Hur ofta podden kommer med nya avsnitt, räknat från de senaste avsnitten
    private var frequency: String? {
        let dates = episodes.prefix(10).compactMap(\.pubDate)
        guard dates.count >= 3, let first = dates.first, let last = dates.last else { return nil }
        let days = first.timeIntervalSince(last) / 86400 / Double(dates.count - 1)
        switch days {
        case ..<2: return "Varje dag"
        case ..<10: return "Varje vecka"
        case ..<20: return "Varannan vecka"
        case ..<45: return "Varje månad"
        default: return "Ibland"
        }
    }

    /// A title that a search source knows about, perhaps without the whole sound
    private var isItem: Bool { podcast.feedURL.hasPrefix("item:") }

    private var itemInfo: some View {
        VStack(spacing: 16) {
            if episodes.isEmpty || Sources.shared.isSample(podcast.feedURL) {
                Text(episodes.isEmpty ? "This source has information about the title, but no audio." : "This source only has a short sample.")
                    .font(.system(size: 15)).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
            } else if let e = episodes.first {
                EpisodeRow(episode: e)
            }
            if let page = Sources.shared.page(podcast.feedURL) {
                Link(destination: page) {
                    Text(verbatim: "Open on " + (page.host()?.replacingOccurrences(of: "www.", with: "") ?? "the web"))
                        .font(.system(size: 15, weight: .semibold)).foregroundStyle(.white)
                        .padding(.horizontal, 18).frame(height: 44).background(Theme.card2, in: Capsule())
                }
            }
        }
        .padding(.horizontal, 28).padding(.vertical, 24)
        .frame(maxWidth: .infinity)
    }

    private var bookProgress: Double {
        guard isBook, !episodes.isEmpty else { return 0 }
        return Double(episodes.filter { library.isPlayed($0) }.count) / Double(episodes.count)
    }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                header

                // Avsnitt eller Om
                Picker("", selection: $tab) {
                    Text(isBook ? "Kapitel" : "Avsnitt").tag(0)
                    Text("Om").tag(1)
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, 16)
                .padding(.top, 18)
                .padding(.bottom, 4)

                if tab == 1 {
                    aboutSection
                } else {
                if isItem && !loading {
                    itemInfo
                } else if episodes.isEmpty {
                    if loading {
                        SkeletonRows(count: 5).padding(.top, 12)
                    } else if failed {
                        EmptyState(icon: "exclamationmark.triangle", title: "Kunde inte ladda",
                                   text: "Flödet svarade inte. Dra nedåt för att försöka igen.")
                    }
                } else {
                    Color.clear.frame(height: 10)
                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass").foregroundStyle(Theme.secondary)
                        TextField(isBook ? "Sök bland kapitlen" : "Sök titel, ämne eller nummer", text: $episodeQuery)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                        if !episodeQuery.isEmpty {
                            Button { episodeQuery = "" } label: {
                                Image(systemName: "xmark.circle.fill").foregroundStyle(Theme.secondary)
                            }
                            .buttonStyle(PressableStyle())
                            .accessibilityLabel("Rensa")
                        }
                    }
                    .padding(.horizontal, 14)
                    .frame(height: 46)
                    .background(Theme.card2, in: Capsule())
                    .padding(.horizontal, 16)
                    .padding(.bottom, 10)
                    if let intro = library.introSkip[podcast.feedURL] {
                        Text("Hoppar över de första \(intro) sekunderna")
                            .font(.caption)
                            .foregroundStyle(Theme.accent)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.horizontal, 16)
                            .padding(.bottom, 6)
                    }
                    ScrollView(.horizontal, showsIndicators: false) {
                        LazyHStack(spacing: 8) {
                            FilterChip(title: isBook ? "Senaste först" : "Nyast först", on: !oldestFirst) { orderChoice = false }
                            FilterChip(title: isBook ? "Från början" : "Äldst först", on: oldestFirst) { orderChoice = true }
                            FilterChip(title: "Ospelade", on: onlyUnplayed) { onlyUnplayed.toggle() }
                        }
                        .padding(.horizontal, 16)
                    }
                    .padding(.bottom, 6)
                    let list = listed
                    if !EpisodeSearch.tokens(episodeQuery).isEmpty && !list.isEmpty {
                        Text(isBook ? "\(list.count) kapitel hittades" : "\(list.count) avsnitt hittades")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(Theme.secondary)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(.horizontal, 16)
                            .padding(.bottom, 4)
                    }
                    if list.isEmpty {
                        Text(episodeQuery.isEmpty ? "Inga ospelade avsnitt." : "Inga avsnitt matchar sökningen.")
                            .foregroundStyle(Theme.secondary)
                            .padding(24)
                    }
                    let numbers = chapterNumbers
                    LazyVStack(spacing: 0) {
                        ForEach(Array(list.prefix(shown))) { e in
                            EpisodeRow(episode: e, showArtwork: false, chapter: isBook ? numbers[e.id] : nil,
                                       highlight: EpisodeSearch.tokens(episodeQuery))
                        }
                    }
                    if list.count > shown {
                        Button("Visa fler") { shown += 40 }
                            .font(.subheadline.weight(.semibold))
                            .padding(.horizontal, 20)
                            .frame(height: 44)
                            .glassButton(Theme.card2, in: Capsule())
                            .buttonStyle(PressableStyle())
                            .padding(.vertical, 16)
                    }
                }
                }
            }
            .padding(.bottom, 20)
        }
        .background(ScreenBackground())
        .ignoresSafeArea(edges: .top)
        .scrollPosition($scrollPos)
        // När man har bläddrat förbi omslaget får knapparna en bakgrund och poddens namn,
        // så listan inte syns rakt under knapparna
        .onScrollGeometryChange(for: Bool.self) { $0.contentOffset.y + $0.contentInsets.top > 380 } action: { _, v in
            withAnimation(.easeOut(duration: 0.2)) { scrolled = v }
        }
        .navigationTitle(scrolled ? info.title : "")
        .navigationBarTitleDisplayMode(.inline)
        .toolbarBackground(Theme.bg, for: .navigationBar)
        .toolbarBackground(scrolled ? .visible : .hidden, for: .navigationBar)
        .refreshable { await load() }
        .task { await load() }
        .sensoryFeedback(.success, trigger: subscribed)
        .confirmationDialog("Ta bort \(info.title) från Eartide?", isPresented: $confirmRemove, titleVisibility: .visible) {
            Button("Ta bort", role: .destructive) {
                Task {
                    if let p = catalog.all.first(where: { $0.feedURL == podcast.feedURL }) {
                        try? await catalog.remove(p, library: library)
                        dismiss()
                    }
                }
            }
        } message: {
            Text("Den flyttas till papperskorgen i adminpanelen och kan återställas därifrån.")
        }
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    Button {
                        library.markAll(podcast.feedURL, played: true)
                    } label: {
                        Label("Markera alla som spelade", systemImage: "checkmark.circle")
                    }
                    Button {
                        library.markAll(podcast.feedURL, played: false)
                    } label: {
                        Label("Markera alla som ospelade", systemImage: "circle")
                    }
                    Picker(selection: Binding(
                        get: { library.introSkip[podcast.feedURL] ?? 0 },
                        set: { library.setIntroSkip(podcast.feedURL, seconds: $0) }
                    )) {
                        Text("Av").tag(0)
                        Text("15 sekunder").tag(15)
                        Text("30 sekunder").tag(30)
                        Text("60 sekunder").tag(60)
                    } label: {
                        Label("Hoppa över intro", systemImage: "forward.end")
                    }
                    .pickerStyle(.menu)
                    if subscribed {
                        Button {
                            library.toggleSubscription(info)
                        } label: {
                            Label("Sluta följa", systemImage: "minus.circle")
                        }
                    }
                    if catalog.isAdmin && catalog.contains(podcast.feedURL) {
                        Button(role: .destructive) {
                            confirmRemove = true
                        } label: {
                            Label("Ta bort från Eartide (admin)", systemImage: "trash")
                        }
                    }
                } label: {
                    Image(systemName: "ellipsis")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(.white)
                        .frame(width: 36, height: 36)
                        .glassButton(Color.black.opacity(0.35), in: Circle())
                }
                .accessibilityLabel("Fler val för podden")
            }
        }
    }

    /// Cover, name, description and buttons, on a background in the cover's colors.
    /// On iPad the cover sits to the left of the text.
    @ViewBuilder
    private var header: some View {
        let wide = sizeClass == .regular
        let layout = wide ? AnyLayout(HStackLayout(alignment: .center, spacing: 24)) : AnyLayout(VStackLayout(spacing: 18))
        VStack(spacing: 20) {
            layout {
                Artwork(url: info.artworkURL, size: wide ? 190 : 196, radius: 28)
                    .shadow(color: .black.opacity(0.45), radius: 26, x: 0, y: 14)
                VStack(alignment: wide ? .leading : .center, spacing: 7) {
                    Text(info.title)
                        .font(.system(size: wide ? 36 : 30, weight: .bold))
                        .tracking(-0.7)
                        .multilineTextAlignment(wide ? .leading : .center)
                        .lineLimit(3)
                        .accessibilityAddTraits(.isHeader)
                    if !info.author.isEmpty && info.author.lowercased() != info.title.lowercased() {
                        Text(info.author)
                            .font(.system(size: 17, weight: .semibold))
                            .foregroundStyle(.white.opacity(0.85))
                            .multilineTextAlignment(wide ? .leading : .center)
                    }
                    Text([I18n.t(Theme.categoryName(info.category) ?? ""),
                          episodes.isEmpty || isItem ? "" : I18n.t("\(episodes.count) \(isBook ? "kapitel" : "avsnitt")"),
                          isBook ? "" : I18n.t(frequency ?? "")]
                            .filter { !$0.isEmpty }.joined(separator: ", "))
                        .font(.system(size: 14, weight: .medium))
                        .foregroundStyle(.white.opacity(0.7))
                    if wide {
                        // One row when there is room, otherwise smaller buttons
                        ViewThatFits(in: .horizontal) {
                            buttons(compact: false)
                            buttons(compact: true)
                        }
                        .padding(.top, 10)
                    }
                }
                .frame(maxWidth: .infinity, alignment: wide ? .leading : .center)
            }
            if isBook && bookProgress > 0 {
                VStack(spacing: 6) {
                    PlayedBar(fraction: bookProgress)
                    Text("\(Int((bookProgress * 100).rounded())) % lyssnat")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(Theme.secondary)
                }
                .frame(maxWidth: 260)
            }
            if !wide { buttons(compact: false) }
        }
        .padding(.horizontal, wide ? 28 : 18)
        .padding(.top, wide ? 96 : 104)
        .padding(.bottom, 22)
        .frame(maxWidth: .infinity)
        .background {
            LinearGradient(colors: [cover?.top ?? Theme.card2, (cover?.top ?? Theme.card2).opacity(0)], startPoint: .top, endPoint: .bottom)
        }
        .task(id: info.artworkURL) { cover = await coverPalette(info.artworkURL) }

        if let s = info.summary, !s.isEmpty {
            ExpandableText(text: s)
                .padding(.horizontal, wide ? 28 : 18)
                .padding(.bottom, 4)
        }
    }

    private func buttons(compact: Bool) -> some View {
        HStack(spacing: 10) {
            Button {
                if let e = nextUp { player.play(e) }
            } label: {
                Label(LocalizedStringKey(playLabel), systemImage: "play.fill")
                    .font(.system(size: 17, weight: .bold))
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
                    .fixedSize(horizontal: sizeClass == .regular, vertical: false)
                    .foregroundStyle(.black)
                    .padding(.horizontal, 20)
                    .frame(maxWidth: sizeClass == .regular ? nil : .infinity)
                    .frame(height: 50)
                    .background(.white, in: Capsule())
            }
            .buttonStyle(PressableStyle())
            .disabled(episodes.isEmpty)
            .opacity(episodes.isEmpty ? 0.5 : 1)
            .accessibilityIdentifier("play-show")

            Button {
                withAnimation(.spring(response: 0.35, dampingFraction: 0.6)) { library.toggleSubscription(info) }
            } label: {
                Group {
                    if compact { Image(systemName: subscribed ? "checkmark" : "plus") }
                    else { Label(LocalizedStringKey(subscribed ? "Följer" : "Följ"), systemImage: subscribed ? "checkmark" : "plus") }
                }
                    .font(.system(size: 17, weight: .semibold))
                    .lineLimit(1)
                    .fixedSize()
                    .contentTransition(.symbolEffect(.replace))
                    .foregroundStyle(subscribed ? Theme.accent : .white)
                    .padding(.horizontal, 18)
                    .frame(height: 50)
                    .background(Theme.card2, in: Capsule())
            }
            .buttonStyle(PressableStyle())
            .accessibilityLabel(subscribed ? "Följer" : "Följ")
            .accessibilityIdentifier("follow-show")

            if let url = URL(string: info.feedURL), info.feedURL.hasPrefix("http") {
                ShareLink(item: url, subject: Text(info.title), message: Text(info.title)) {
                    Image(systemName: "square.and.arrow.up")
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundStyle(.white)
                        .frame(width: 50, height: 50)
                        .background(Theme.card2, in: Circle())
                }
                .accessibilityLabel("Dela")
            }
        }
    }


    /// Fliken Om: fakta om podden eller ljudboken
    @ViewBuilder
    private var aboutSection: some View {
        let dates = episodes.compactMap(\.pubDate)
        let total = episodes.compactMap(\.duration).reduce(0, +)
        VStack(spacing: 0) {
            infoRow("Typ", isBook ? "Ljudbok" : "Podcast")
            if !info.author.isEmpty { infoRow("Upphovsman", info.author, translate: false) }
            if let c = Theme.categoryName(info.category) { infoRow("Kategori", c) }
            if !episodes.isEmpty { infoRow(isBook ? "Kapitel" : "Avsnitt", "\(episodes.count)", translate: false) }
            if total > 0 { infoRow("Total längd", total.shortDuration, translate: false) }
            if !isBook, let f = frequency { infoRow("Nya avsnitt", f) }
            if let newest = dates.max() { infoRow("Senaste", newest.episodeLabel, translate: false) }
            if let oldest = dates.min() { infoRow("Första", oldest.episodeLabel, translate: false) }
            if let intro = library.introSkip[podcast.feedURL], intro > 0 { infoRow("Hoppa över intro", "\(intro) s", translate: false) }
        }
        .background(Theme.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .padding(.horizontal, 16)
        .padding(.top, 10)

        VStack(alignment: .leading, spacing: 6) {
            Text("Flöde (RSS)").font(.caption.weight(.semibold)).foregroundStyle(Theme.secondary)
            Text(verbatim: info.feedURL).font(.footnote).foregroundStyle(.white.opacity(0.8)).textSelection(.enabled).lineLimit(2)
            Button {
                UIPasteboard.general.string = info.feedURL
            } label: {
                Label("Kopiera adressen", systemImage: "doc.on.doc").font(.footnote.weight(.semibold))
            }
            .padding(.top, 2)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .background(Theme.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .padding(.horizontal, 16)
        .padding(.top, 12)
    }

    private func infoRow(_ label: String, _ value: String, translate: Bool = true) -> some View {
        HStack {
            Tx(label).foregroundStyle(Theme.secondary)
            Spacer()
            Text(verbatim: translate ? I18n.t(value) : value).fontWeight(.semibold).multilineTextAlignment(.trailing)
        }
        .font(.subheadline)
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .overlay(alignment: .bottom) { Divider().overlay(Color.white.opacity(0.06)).padding(.leading, 14) }
    }

    private func load() async {
        loading = true
        failed = false
        if let r = await library.refresh(podcast) {
            var p = r.podcast
            p.catalogID = podcast.catalogID
            loaded = Sources.shared.dress(p)
        } else if episodes.isEmpty {
            failed = true
        }
        loading = false
    }
}

struct EpisodeView: View {
    @EnvironmentObject var library: Library
    @EnvironmentObject var player: Player
    let episode: Episode

    private var playing: Bool { player.current?.id == episode.id && player.isPlaying }

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                Group {
                    VStack(spacing: 10) {
                        Artwork(url: episode.artworkURL, size: 186, radius: 26)
                            .shadow(color: .black.opacity(0.45), radius: 24, x: 0, y: 14)
                        Text(episode.podcastTitle)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(.white.opacity(0.8))
                        Text(episode.title)
                            .font(.title2.weight(.heavy))
                            .multilineTextAlignment(.center)
                        Text([episode.pubDate?.episodeLabel ?? "", episode.duration?.shortDuration ?? ""]
                                .filter { !$0.isEmpty }.joined(separator: " · "))
                            .font(.footnote)
                            .foregroundStyle(Theme.secondary)
                        HStack(spacing: 12) {
                            Button {
                                if player.current?.id == episode.id { player.toggle() } else { player.play(episode) }
                            } label: {
                                Label(playing ? "Pausa" : (library.position(for: episode) > 10 ? "Fortsätt" : "Spela"),
                                      systemImage: playing ? "pause.fill" : "play.fill")
                                    .font(.headline)
                                    .foregroundStyle(.black)
                                    .frame(minWidth: 170)
                                    .frame(height: 50)
                                    .background(.white, in: Capsule())
                            }
                            .buttonStyle(PressableStyle())
                            EpisodeMenu(episode: episode, color: .white)
                                .glassButton(Theme.card2, in: Circle())
                        }
                        .padding(.top, 6)
                    }
                    .padding(.horizontal, 20)
                    .padding(.top, 60)
                    .padding(.bottom, 16)
                }
                .frame(maxWidth: .infinity)
                .background {
                    ZStack {
                        BlurredArtwork(url: episode.artworkURL, blur: 50, brightness: -0.42)
                        LinearGradient(colors: [.clear, Theme.bg], startPoint: .center, endPoint: .bottom)
                    }
                }

                Text(linkified((episode.summary ?? "").isEmpty ? "No description." : (episode.summary ?? "")))
                    .font(.body)
                    .foregroundStyle(Color(white: 0.8))
                    .textSelection(.enabled)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 16)
                    .padding(.top, 8)
            }
            .padding(.bottom, 20)
        }
        .background(Theme.bg)
        .ignoresSafeArea(edges: .top)
        .navigationBarTitleDisplayMode(.inline)
        .toolbarBackground(.hidden, for: .navigationBar)
    }
}

struct FilterChip: View {
    let title: String
    let on: Bool
    let action: () -> Void

    var body: some View {
        Button(action: { withAnimation(.easeInOut(duration: 0.2)) { action() } }) {
            Tx(title)
                .font(.subheadline.weight(.semibold))
                .padding(.horizontal, 15)
                .frame(height: 36)
                .foregroundStyle(on ? Theme.bg : Color.white.opacity(0.85))
                .glassButton(on ? Color.white : Theme.card2, tint: on ? Color.white : Optional<Color>.none, in: Capsule())
        }
        .buttonStyle(PressableStyle())
    }
}

/// Gör webbadresser i en text klickbara
func linkified(_ text: String) -> AttributedString {
    var attributed = AttributedString(text)
    guard let detector = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.link.rawValue) else { return attributed }
    let ns = text as NSString
    for match in detector.matches(in: text, range: NSRange(location: 0, length: ns.length)) {
        guard let url = match.url,
              let range = Range(match.range, in: text),
              let lower = AttributedString.Index(range.lowerBound, within: attributed),
              let upper = AttributedString.Index(range.upperBound, within: attributed) else { continue }
        attributed[lower..<upper].link = url
    }
    return attributed
}
