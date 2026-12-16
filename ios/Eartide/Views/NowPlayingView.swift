import SwiftUI

struct NowPlayingView: View {
    /// Öppnar poddens eller bokens profil (spelaren stängs först)
    var onOpenPodcast: (Podcast) -> Void = { _ in }
    @AppStorage("skipBack") private var skipBack = 15
    @AppStorage("skipForward") private var skipForward = 30
    @EnvironmentObject var player: Player
    @EnvironmentObject var library: Library
    @EnvironmentObject var clock: PlaybackClock
    @EnvironmentObject var catalog: CatalogService
    @ObservedObject private var cast = CastManager.shared
    @Environment(\.dismiss) private var dismiss
    var onOpenQueue: () -> Void = {}
    /// iPad: spelaren ligger i en panel till höger i stället för helskärm. Då stänger pilen panelen.
    var onClose: (() -> Void)? = nil
    @State private var scrub: Double = 0
    @State private var backTaps = 0
    @State private var fwdTaps = 0
    @State private var showSpeed = false
    @State private var showSleep = false
    @State private var showChapters = false
    /// The colors of the cover, for the background
    @State private var tint: Palette?

    var body: some View {
        Group {
            if let e = player.current {
                content(e)
            } else {
                Color.clear.onAppear { close() }
            }
        }
        .task(id: player.current?.artworkURL) { tint = await coverPalette(player.current?.artworkURL) }
        .presentationDragIndicator(.hidden)
        .onDisappear { player.isScrubbing = false }
        .sheet(isPresented: $showSpeed) { SpeedSheet().presentationDetents([.height(500)]) }
        .sheet(isPresented: $showSleep) { SleepSheet().presentationDetents([.height(470)]) }
        .sheet(isPresented: $showChapters) {
            if let e = player.current {
                ChapterSheet(chapters: chapters(for: e), current: e.id)
                    .presentationDetents([.medium, .large])
            }
        }
        .task(id: player.current?.podcastFeed) {
            // Kapitlen behövs för ljudböcker: hämta flödet om det inte redan finns
            guard let e = player.current, library.episodesByFeed[e.podcastFeed] == nil,
                  let p = podcast(for: e) else { return }
            await library.refresh(p)
        }
    }

    private func close() {
        if let onClose { onClose() } else { dismiss() }
    }

    private func podcast(for e: Episode) -> Podcast? {
        library.subscriptions.first { $0.feedURL == e.podcastFeed } ?? catalog.everything.first { $0.feedURL == e.podcastFeed }
    }

    private func openProfile(_ e: Episode) {
        if let p = podcast(for: e) { onOpenPodcast(p) }
    }

    private func isBook(_ e: Episode) -> Bool { podcast(for: e)?.isAudiobook == true }

    /// Ljudbokens kapitel i ordning från början
    private func chapters(for e: Episode) -> [Episode] {
        guard isBook(e), let eps = library.episodesByFeed[e.podcastFeed] else { return [] }
        return Array(eps.reversed())
    }

    /// Det som spelas efter det här: först kön, sedan nästa kapitel i boken
    private func nextUp(_ e: Episode) -> (episode: Episode, label: String)? {
        if let q = library.queue.first { return (q, "Härnäst i kön") }
        let ch = chapters(for: e)
        if let i = ch.firstIndex(where: { $0.id == e.id }), i + 1 < ch.count { return (ch[i + 1], "Nästa kapitel") }
        return nil
    }

    @ViewBuilder
    private func content(_ e: Episode) -> some View {
        let total = max(player.duration, clock.time, 1)
        let shownTime = player.isScrubbing ? scrub : clock.time

        GeometryReader { geo in
            let artSize = min(geo.size.width - 40, geo.size.height * (geo.size.height < 700 ? 0.34 : 0.42), 400)

            // iPad liggande: omslaget till vänster och allt annat till höger
            let wide = geo.size.width > geo.size.height && geo.size.width >= 900
            let wideArt = min(geo.size.height * 0.62, geo.size.width * 0.4, 520)
            VStack(spacing: 0) {
                // Översta raden: stäng, var det spelas från, Chromecast
                HStack {
                    Button { close() } label: {
                        Image(systemName: onClose == nil ? "chevron.down" : "sidebar.trailing")
                            .font(.title2.weight(.semibold))
                            .frame(width: 44, height: 44)
                            .contentShape(Rectangle())
                    }
                    .accessibilityLabel("Stäng spelaren")
                    Spacer()
                    VStack(spacing: 2) {
                        if let device = cast.deviceName {
                            Label(device, systemImage: "tv.and.mediabox")
                                .font(.caption2.weight(.bold))
                                .foregroundStyle(Theme.accent)
                                .lineLimit(1)
                        } else {
                            Text("Playing from")
                                .font(.caption.weight(.medium))
                                .foregroundStyle(.white.opacity(0.6))
                        }
                        Text(e.podcastTitle)
                            .font(.subheadline)
                            .foregroundStyle(.white.opacity(0.9))
                            .lineLimit(1)
                    }
                    .contentShape(Rectangle())
                    .onTapGesture { openProfile(e) }
                    Spacer()
                    Color.clear.frame(width: 44, height: 44)
                }
                .padding(.horizontal, 16)
                .padding(.top, 6)

                if wide {
                    HStack(spacing: 56) {
                        Artwork(url: e.artworkURL, size: wideArt, radius: 34)
                            .shadow(color: .black.opacity(0.45), radius: 28, x: 0, y: 16)
                            .scaleEffect(player.isPlaying ? 1 : 0.9)
                            .animation(.spring(response: 0.45, dampingFraction: 0.72), value: player.isPlaying)
                        VStack(spacing: 0) {
                            Spacer(minLength: 8)
                        VStack(alignment: .leading, spacing: 0) {
                            // Titel och podd till vänster, spara och meny till höger
                            HStack(alignment: .center, spacing: 6) {
                                VStack(alignment: .leading, spacing: 2) {
                                    MarqueeText(text: e.title, font: .title2.weight(.bold), alignment: .leading)
                                    Text(e.podcastTitle)
                                        .font(.title3)
                                        .foregroundStyle(.white.opacity(0.6))
                                        .lineLimit(1)
                                        .contentShape(Rectangle())
                                        .onTapGesture { openProfile(e) }
                                        .accessibilityAddTraits(.isButton)
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                                Button {
                                    library.toggleSaved(e)
                                } label: {
                                    Image(systemName: library.isSaved(e) ? "heart.fill" : "heart")
                                        .contentTransition(.symbolEffect(.replace))
                                        .symbolEffect(.bounce, value: library.isSaved(e))
                                        .font(.title2)
                                        .foregroundStyle(library.isSaved(e) ? Theme.accent : Color.white.opacity(0.85))
                                        .frame(width: 44, height: 44)
                                }
                                .buttonStyle(PressableStyle())
                                .sensoryFeedback(.success, trigger: library.isSaved(e))
                                .accessibilityLabel(library.isSaved(e) ? "Ta bort från sparade" : "Spara avsnitt")
                                EpisodeMenu(episode: e, color: .white.opacity(0.85))
                                    .frame(width: 44, height: 44)
                            }

                            // Kapitel för ljudböcker
                            HStack(spacing: 8) {
                                let ch = chapters(for: e)
                                if let i = ch.firstIndex(where: { $0.id == e.id }) {
                                    Button { showChapters = true } label: {
                                        Chip(icon: "list.number", text: I18n.t("Kapitel \(i + 1) av \(ch.count)"))
                                    }
                                }
                            }
                            .buttonStyle(PressableStyle())
                            .padding(.top, 8)

                            // Rak tidslinje
                            VStack(spacing: 2) {
                                Scrubber(
                                    value: min(shownTime, total),
                                    total: total,
                                    onChanged: { v in
                                        if !player.isScrubbing { player.isScrubbing = true }
                                        scrub = v
                                    },
                                    onEnded: { v in
                                        scrub = v
                                        player.seek(to: v)
                                        player.isScrubbing = false
                                    }
                                )
                                HStack {
                                    Text(shownTime.clock).accessibilityIdentifier("elapsed")
                                    Spacer()
                                    Text("-" + max(0, player.duration - shownTime).clock)
                                }
                                .font(.caption.monospacedDigit())
                                .foregroundStyle(.white.opacity(0.6))
                            }
                            .padding(.top, 14)

                            // Bakåt, spela, framåt – utan ringar
                            HStack {
                                Spacer()
                                Button { player.skip(-Double(skipBack)); backTaps += 1 } label: {
                                    Image(systemName: "gobackward.\(skipBack)").font(.system(size: 30, weight: .medium))
                                        .symbolEffect(.bounce, value: backTaps)
                                        .frame(width: 70, height: 70)
                                        .contentShape(Rectangle())
                                }
                                .accessibilityLabel("Bakåt \(skipBack) sekunder")
                                Spacer()
                                Button { player.toggle() } label: {
                                    Image(systemName: player.isPlaying ? "pause.fill" : "play.fill")
                                        .contentTransition(.symbolEffect(.replace))
                                        .symbolEffect(.bounce, value: player.isPlaying)
                                        .font(.system(size: 32, weight: .bold))
                                        .opacity(player.isBuffering ? 0 : 1)
                                        .overlay { if player.isBuffering { ProgressView().controlSize(.large).tint(.black) } }
                                        .foregroundStyle(.black)
                                        .frame(width: 78, height: 78)
                                        .background(.white, in: Circle())
                                }
                                .sensoryFeedback(.impact(weight: .medium), trigger: player.isPlaying)
                                .accessibilityLabel(player.isPlaying ? "Pausa" : "Spela")
                                Spacer()
                                Button { player.skip(Double(skipForward)); fwdTaps += 1 } label: {
                                    Image(systemName: "goforward.\(skipForward)").font(.system(size: 30, weight: .medium))
                                        .symbolEffect(.bounce, value: fwdTaps)
                                        .frame(width: 70, height: 70)
                                        .contentShape(Rectangle())
                                }
                                .accessibilityLabel("Framåt \(skipForward) sekunder")
                                Spacer()
                            }
                            .buttonStyle(PressableStyle())
                            .padding(.top, 10)

                        }
                        .padding(.horizontal, 28)

                        // Nästa avsnitt i kön eller nästa kapitel
                        if let next = nextUp(e) {
                            Button {
                                if library.queue.first?.id == next.episode.id { onOpenQueue() } else { player.play(next.episode) }
                            } label: {
                                HStack(spacing: 10) {
                                    Artwork(url: next.episode.artworkURL, size: 30, radius: 6)
                                    VStack(alignment: .leading, spacing: 1) {
                                        Tx(next.label)
                                            .font(.caption2.weight(.bold))
                                            .foregroundStyle(Theme.accent)
                                        Text(next.episode.title)
                                            .font(.footnote.weight(.semibold))
                                            .lineLimit(1)
                                    }
                                    Spacer(minLength: 0)
                                    Image(systemName: "chevron.right")
                                        .font(.caption.weight(.bold))
                                        .foregroundStyle(.white.opacity(0.5))
                                }
                                .padding(.horizontal, 10)
                                .padding(.vertical, 6)
                                .glassButton(Color.white.opacity(0.08), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            }
                            .buttonStyle(PressableStyle())
                            .padding(.horizontal, 24)
                            .padding(.top, 8)
                        }

                        // Nedersta raden: bara ikoner
                        HStack {
                            Button { showSpeed = true } label: {
                                Text(rateText(Double(player.rate)))
                                    .font(.title3.weight(.bold))
                                    .foregroundStyle(abs(player.rate - 1) > 0.01 ? Theme.accent : Color.white.opacity(0.85))
                                    .frame(width: 56, height: 44)
                            }
                            .accessibilityLabel("Hastighet")
                            Spacer()
                            Button { showSleep = true } label: {
                                Group {
                                    if player.sleepAtEpisodeEnd {
                                        Image(systemName: "moon.zzz.fill").font(.title2)
                                    } else if let end = player.sleepEnd {
                                        TimelineView(.periodic(from: .now, by: 1)) { ctx in
                                            Text(max(0, end.timeIntervalSince(ctx.date)).clock)
                                                .font(.subheadline.weight(.bold).monospacedDigit())
                                        }
                                    } else {
                                        Image(systemName: "moon.zzz").font(.title2)
                                    }
                                }
                                .foregroundStyle(sleepActive ? Theme.accent : Color.white.opacity(0.85))
                                .frame(width: 56, height: 44)
                            }
                            .accessibilityLabel("Sovtimer")
                            Spacer()
                            OutputButton()
                                .frame(width: 56, height: 44)
                                .accessibilityLabel("Spela på")
                            Spacer()
                            Button { onOpenQueue() } label: {
                                ZStack(alignment: .topTrailing) {
                                    Image(systemName: "list.bullet").font(.title2.weight(.medium))
                                    if !library.queue.isEmpty {
                                        Text("\(library.queue.count)")
                                            .font(.caption2.weight(.heavy))
                                            .foregroundStyle(Theme.onAccent)
                                            .padding(.horizontal, 5)
                                            .padding(.vertical, 1)
                                            .background(Theme.accent, in: Capsule())
                                            .offset(x: 12, y: -8)
                                    }
                                }
                                .foregroundStyle(Color.white.opacity(0.85))
                                .frame(width: 56, height: 44)
                            }
                            .accessibilityLabel("Kö")
                        }
                        .buttonStyle(PressableStyle())
                        .padding(.horizontal, 14)
                        .padding(.vertical, 7)
                        .glassButton(Color.white.opacity(0.1), in: Capsule())
                        .padding(.horizontal, 26)
                        .padding(.top, 12)
                        .padding(.bottom, 8)
                            Spacer(minLength: 8)
                        }
                        .frame(maxWidth: 560)
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .padding(.horizontal, 40)
                } else {
                    // Stort omslag
                    Spacer(minLength: 8)
                    Artwork(url: e.artworkURL, size: artSize, radius: 30)
                        .shadow(color: .black.opacity(0.45), radius: 28, x: 0, y: 16)
                        .scaleEffect(player.isPlaying ? 1 : 0.9)
                        .animation(.spring(response: 0.45, dampingFraction: 0.72), value: player.isPlaying)
                    Spacer(minLength: 8)

    VStack(spacing: 0) {
                    VStack(alignment: .leading, spacing: 0) {
                        // Titel och podd till vänster, spara och meny till höger
                        HStack(alignment: .center, spacing: 6) {
                            VStack(alignment: .leading, spacing: 2) {
                                MarqueeText(text: e.title, font: .title2.weight(.bold), alignment: .leading)
                                Text(e.podcastTitle)
                                    .font(.title3)
                                    .foregroundStyle(.white.opacity(0.6))
                                    .lineLimit(1)
                                    .contentShape(Rectangle())
                                    .onTapGesture { openProfile(e) }
                                    .accessibilityAddTraits(.isButton)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            Button {
                                library.toggleSaved(e)
                            } label: {
                                Image(systemName: library.isSaved(e) ? "heart.fill" : "heart")
                                    .contentTransition(.symbolEffect(.replace))
                                    .symbolEffect(.bounce, value: library.isSaved(e))
                                    .font(.title2)
                                    .foregroundStyle(library.isSaved(e) ? Theme.accent : Color.white.opacity(0.85))
                                    .frame(width: 44, height: 44)
                            }
                            .buttonStyle(PressableStyle())
                            .sensoryFeedback(.success, trigger: library.isSaved(e))
                            .accessibilityLabel(library.isSaved(e) ? "Ta bort från sparade" : "Spara avsnitt")
                            EpisodeMenu(episode: e, color: .white.opacity(0.85))
                                .frame(width: 44, height: 44)
                        }

                        // Kapitel för ljudböcker
                        HStack(spacing: 8) {
                            let ch = chapters(for: e)
                            if let i = ch.firstIndex(where: { $0.id == e.id }) {
                                Button { showChapters = true } label: {
                                    Chip(icon: "list.number", text: I18n.t("Kapitel \(i + 1) av \(ch.count)"))
                                }
                            }
                        }
                        .buttonStyle(PressableStyle())
                        .padding(.top, 8)

                        // Rak tidslinje
                        VStack(spacing: 2) {
                            Scrubber(
                                value: min(shownTime, total),
                                total: total,
                                onChanged: { v in
                                    if !player.isScrubbing { player.isScrubbing = true }
                                    scrub = v
                                },
                                onEnded: { v in
                                    scrub = v
                                    player.seek(to: v)
                                    player.isScrubbing = false
                                }
                            )
                            HStack {
                                Text(shownTime.clock).accessibilityIdentifier("elapsed")
                                Spacer()
                                Text("-" + max(0, player.duration - shownTime).clock)
                            }
                            .font(.caption.monospacedDigit())
                            .foregroundStyle(.white.opacity(0.6))
                        }
                        .padding(.top, 14)

                        // Bakåt, spela, framåt – utan ringar
                        HStack {
                            Spacer()
                            Button { player.skip(-Double(skipBack)); backTaps += 1 } label: {
                                Image(systemName: "gobackward.\(skipBack)").font(.system(size: 30, weight: .medium))
                                    .symbolEffect(.bounce, value: backTaps)
                                    .frame(width: 70, height: 70)
                                    .contentShape(Rectangle())
                            }
                            .accessibilityLabel("Bakåt \(skipBack) sekunder")
                            Spacer()
                            Button { player.toggle() } label: {
                                Image(systemName: player.isPlaying ? "pause.fill" : "play.fill")
                                    .contentTransition(.symbolEffect(.replace))
                                    .symbolEffect(.bounce, value: player.isPlaying)
                                    .font(.system(size: 32, weight: .bold))
                                    .opacity(player.isBuffering ? 0 : 1)
                                    .overlay { if player.isBuffering { ProgressView().controlSize(.large).tint(.black) } }
                                    .foregroundStyle(.black)
                                    .frame(width: 78, height: 78)
                                    .background(.white, in: Circle())
                            }
                            .sensoryFeedback(.impact(weight: .medium), trigger: player.isPlaying)
                            .accessibilityLabel(player.isPlaying ? "Pausa" : "Spela")
                            Spacer()
                            Button { player.skip(Double(skipForward)); fwdTaps += 1 } label: {
                                Image(systemName: "goforward.\(skipForward)").font(.system(size: 30, weight: .medium))
                                    .symbolEffect(.bounce, value: fwdTaps)
                                    .frame(width: 70, height: 70)
                                    .contentShape(Rectangle())
                            }
                            .accessibilityLabel("Framåt \(skipForward) sekunder")
                            Spacer()
                        }
                        .buttonStyle(PressableStyle())
                        .padding(.top, 10)

                    }
                    .padding(.horizontal, 28)

                    // Nästa avsnitt i kön eller nästa kapitel
                    if let next = nextUp(e) {
                        Button {
                            if library.queue.first?.id == next.episode.id { onOpenQueue() } else { player.play(next.episode) }
                        } label: {
                            HStack(spacing: 10) {
                                Artwork(url: next.episode.artworkURL, size: 30, radius: 6)
                                VStack(alignment: .leading, spacing: 1) {
                                    Tx(next.label)
                                        .font(.caption2.weight(.bold))
                                        .foregroundStyle(Theme.accent)
                                    Text(next.episode.title)
                                        .font(.footnote.weight(.semibold))
                                        .lineLimit(1)
                                }
                                Spacer(minLength: 0)
                                Image(systemName: "chevron.right")
                                    .font(.caption.weight(.bold))
                                    .foregroundStyle(.white.opacity(0.5))
                            }
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .glassButton(Color.white.opacity(0.08), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                        }
                        .buttonStyle(PressableStyle())
                        .padding(.horizontal, 24)
                        .padding(.top, 8)
                    }

                    // Nedersta raden: bara ikoner
                    HStack {
                        Button { showSpeed = true } label: {
                            Text(rateText(Double(player.rate)))
                                .font(.title3.weight(.bold))
                                .foregroundStyle(abs(player.rate - 1) > 0.01 ? Theme.accent : Color.white.opacity(0.85))
                                .frame(width: 56, height: 44)
                        }
                        .accessibilityLabel("Hastighet")
                        Spacer()
                        Button { showSleep = true } label: {
                            Group {
                                if player.sleepAtEpisodeEnd {
                                    Image(systemName: "moon.zzz.fill").font(.title2)
                                } else if let end = player.sleepEnd {
                                    TimelineView(.periodic(from: .now, by: 1)) { ctx in
                                        Text(max(0, end.timeIntervalSince(ctx.date)).clock)
                                            .font(.subheadline.weight(.bold).monospacedDigit())
                                    }
                                } else {
                                    Image(systemName: "moon.zzz").font(.title2)
                                }
                            }
                            .foregroundStyle(sleepActive ? Theme.accent : Color.white.opacity(0.85))
                            .frame(width: 56, height: 44)
                        }
                        .accessibilityLabel("Sovtimer")
                        Spacer()
                        OutputButton()
                            .frame(width: 56, height: 44)
                            .accessibilityLabel("Spela på")
                        Spacer()
                        Button { onOpenQueue() } label: {
                            ZStack(alignment: .topTrailing) {
                                Image(systemName: "list.bullet").font(.title2.weight(.medium))
                                if !library.queue.isEmpty {
                                    Text("\(library.queue.count)")
                                        .font(.caption2.weight(.heavy))
                                        .foregroundStyle(Theme.onAccent)
                                        .padding(.horizontal, 5)
                                        .padding(.vertical, 1)
                                        .background(Theme.accent, in: Capsule())
                                        .offset(x: 12, y: -8)
                                }
                            }
                            .foregroundStyle(Color.white.opacity(0.85))
                            .frame(width: 56, height: 44)
                        }
                        .accessibilityLabel("Kö")
                    }
                    .buttonStyle(PressableStyle())
                    .padding(.horizontal, 14)
                    .padding(.vertical, 7)
                    .glassButton(Color.white.opacity(0.1), in: Capsule())
                    .padding(.horizontal, 26)
                    .padding(.top, 12)
                    .padding(.bottom, 8)
                    }
                    // iPad stående: kontrollerna blir inte för breda
                    .frame(maxWidth: 600)
                }
            }
            .frame(width: geo.size.width, height: geo.size.height)
        }
        .foregroundStyle(.white)
        .background {
            ZStack {
                Color.black
                // Omslagets egen färg uppifrån, mörkare nedåt så knapparna syns
                LinearGradient(colors: [(tint?.top ?? Theme.card2).opacity(0.95),
                                        (tint?.top ?? Theme.card2).opacity(0.5),
                                        Color.black],
                               startPoint: .top, endPoint: .bottom)
            }
            .animation(.easeInOut(duration: 0.6), value: tint)
            .ignoresSafeArea()
        }
    }

    private var sleepActive: Bool {
        player.sleepEnd != nil || player.sleepAtEpisodeEnd
    }

    private func rateText(_ r: Double) -> String { Self.rateText(r) }

    static func rateText(_ r: Double) -> String {
        String(format: "%g×", (r * 100).rounded() / 100)
    }
}

/// Liten rundad knapp under titeln (kapitel, om avsnittet)
private struct Chip: View {
    let icon: String
    let text: String

    var body: some View {
        HStack(spacing: 5) {
            Image(systemName: icon).font(.caption.weight(.bold))
            Text(verbatim: text).font(.footnote.weight(.semibold)).lineLimit(1)
        }
        .padding(.horizontal, 11)
        .padding(.vertical, 6)
        .glassButton(Color.white.opacity(0.12), in: Capsule())
    }
}

/// En rad text som sakta rullar i sidled om den inte får plats
struct MarqueeText: View {
    let text: String
    var font: Font = .title3.weight(.heavy)
    var alignment: Alignment = .center
    @State private var textWidth: CGFloat = 0
    @State private var go = false
    private let gap: CGFloat = 48

    var body: some View {
        Text(verbatim: text).font(font).lineLimit(1).hidden()
            .frame(maxWidth: .infinity)
            .overlay {
                GeometryReader { g in
                    let over = textWidth > g.size.width + 1
                    HStack(spacing: gap) {
                        Text(verbatim: text).font(font).fixedSize()
                            .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { textWidth = $0 }
                        if over { Text(verbatim: text).font(font).fixedSize() }
                    }
                    .offset(x: over && go ? -(textWidth + gap) : 0)
                    .animation(over && go ? Animation.linear(duration: Double(textWidth + gap) / 28).delay(2.5).repeatForever(autoreverses: false) : nil,
                               value: go)
                    .frame(width: g.size.width, alignment: over ? .leading : alignment)
                    .mask {
                        if over {
                            LinearGradient(stops: [.init(color: .clear, location: 0), .init(color: .black, location: 0.04),
                                                   .init(color: .black, location: 0.92), .init(color: .clear, location: 1)],
                                           startPoint: .leading, endPoint: .trailing)
                        } else {
                            Color.black
                        }
                    }
                }
            }
            .id(text)
            .task(id: text) {
                go = false
                try? await Task.sleep(for: .milliseconds(400))
                go = true
            }
            .accessibilityLabel(Text(verbatim: text))
    }
}

/// Hastighet: reglage och snabbval
private struct SpeedSheet: View {
    @EnvironmentObject var player: Player
    private let presets: [Double] = [0.8, 1.0, 1.2, 1.5, 1.75, 2.0]

    var body: some View {
        let rate = Double(player.rate)
        VStack(spacing: 18) {
            Tx("Hastighet och ljud").font(.headline)
            Text(NowPlayingView.rateText(rate))
                .font(.system(size: 44, weight: .heavy).monospacedDigit())
                .foregroundStyle(Theme.accent)
                .contentTransition(.numericText())
                .animation(.snappy, value: rate)
            HStack(spacing: 12) {
                Button { change(-0.05) } label: { Image(systemName: "minus").font(.headline).frame(width: 40, height: 40).glassCircle() }
                Slider(value: Binding(get: { rate }, set: { player.setRate(Float(($0 * 20).rounded() / 20)) }), in: 0.5...3.0)
                    .tint(Theme.accent)
                Button { change(0.05) } label: { Image(systemName: "plus").font(.headline).frame(width: 40, height: 40).glassCircle() }
            }
            HStack(spacing: 8) {
                ForEach(presets, id: \.self) { r in
                    let on = abs(rate - r) < 0.01
                    Button { player.setRate(Float(r)) } label: {
                        Text(NowPlayingView.rateText(r))
                            .font(.subheadline.weight(.bold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 10)
                            .foregroundStyle(on ? Theme.onAccent : .white)
                            .glassButton(on ? Theme.accent : Color.white.opacity(0.1), tint: on ? Theme.accent : Optional<Color>.none, in: Capsule())
                    }
                }
            }
            .buttonStyle(PressableStyle())

            // Ljudet: hoppa över tystnad och röstförstärkning
            VStack(spacing: 0) {
                Toggle(isOn: $player.skipSilence) {
                    VStack(alignment: .leading, spacing: 2) {
                        Tx("Hoppa över tystnad").font(.body.weight(.semibold))
                        Group {
                            if player.silenceSaved >= 60 {
                                Text(I18n.t("Har sparat # min").replacingOccurrences(of: "#", with: "\(Int(player.silenceSaved / 60))"))
                            } else {
                                Tx("Pauser spelas snabbare")
                            }
                        }
                        .font(.footnote)
                        .foregroundStyle(Theme.secondary)
                    }
                }
                .padding(.vertical, 12)
                Divider().overlay(Color.white.opacity(0.08))
                Toggle(isOn: $player.voiceBoost) {
                    VStack(alignment: .leading, spacing: 2) {
                        Tx("Röstförstärkning").font(.body.weight(.semibold))
                        Tx("Tydligare röster och jämnare ljud").font(.footnote).foregroundStyle(Theme.secondary)
                    }
                }
                .padding(.vertical, 12)
            }
            .tint(Theme.accent)
            .padding(.horizontal, 16)
            .background(Color.white.opacity(0.06), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        }
        .padding(22)
        .frame(maxHeight: .infinity, alignment: .top)
        .foregroundStyle(.white)
        .presentationBackground(Theme.card)
        .sensoryFeedback(.selection, trigger: player.rate)
    }

    private func change(_ d: Double) {
        let r = min(3, max(0.5, ((Double(player.rate) + d) * 20).rounded() / 20))
        player.setRate(Float(r))
    }
}

/// Sovtimer: tydliga val och nedräkning medan den är på
private struct SleepSheet: View {
    @EnvironmentObject var player: Player
    @Environment(\.dismiss) private var dismiss
    private let minutes = [5, 10, 15, 30, 45, 60, 90]

    var body: some View {
        VStack(spacing: 14) {
            Tx("Sovtimer").font(.headline)
            Group {
                if let end = player.sleepEnd {
                    TimelineView(.periodic(from: .now, by: 1)) { ctx in
                        VStack(spacing: 2) {
                            Text(max(0, end.timeIntervalSince(ctx.date)).clock)
                                .font(.system(size: 40, weight: .heavy).monospacedDigit())
                                .foregroundStyle(Theme.accent)
                            Tx("Ljudet stängs av när tiden är slut").font(.footnote).foregroundStyle(Theme.secondary)
                        }
                    }
                } else if player.sleepAtEpisodeEnd {
                    VStack(spacing: 2) {
                        Image(systemName: "moon.zzz.fill").font(.system(size: 34)).foregroundStyle(Theme.accent)
                        Tx("Stannar när avsnittet tar slut").font(.footnote).foregroundStyle(Theme.secondary)
                    }
                } else {
                    VStack(spacing: 2) {
                        Image(systemName: "moon.zzz").font(.system(size: 34)).foregroundStyle(.white.opacity(0.6))
                        Tx("Välj när ljudet ska stängas av").font(.footnote).foregroundStyle(Theme.secondary)
                    }
                }
            }
            .frame(height: 70)
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 4), spacing: 8) {
                ForEach(minutes, id: \.self) { m in
                    Button { player.setSleep(minutes: m); dismiss() } label: {
                        option(I18n.t("\(m) min"), on: false)
                    }
                }
                Button { player.setSleepAtEpisodeEnd(); dismiss() } label: {
                    option(I18n.t("Avsnittets slut"), on: player.sleepAtEpisodeEnd)
                }
            }
            if player.sleepEnd != nil || player.sleepAtEpisodeEnd {
                Button(role: .destructive) { player.setSleep(minutes: nil) } label: {
                    Tx("Stäng av sovtimern")
                        .font(.subheadline.weight(.bold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                        .glassButton(Color.red.opacity(0.18), tint: Color.red.opacity(0.35), in: Capsule())
                        .foregroundStyle(Color.red)
                }
            }
        }
        .buttonStyle(PressableStyle())
        .padding(22)
        .frame(maxHeight: .infinity, alignment: .top)
        .foregroundStyle(.white)
        .presentationBackground(Theme.card)
    }

    private func option(_ text: String, on: Bool) -> some View {
        Text(verbatim: text)
            .font(.subheadline.weight(.bold))
            .lineLimit(2)
            .minimumScaleFactor(0.8)
            .multilineTextAlignment(.center)
            .frame(maxWidth: .infinity, minHeight: 44)
            .padding(.horizontal, 4)
            .foregroundStyle(on ? Theme.onAccent : .white)
            .glassButton(on ? Theme.accent : Color.white.opacity(0.1), tint: on ? Theme.accent : Optional<Color>.none, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }
}

/// Ljudbokens kapitel: tryck för att hoppa till ett kapitel
private struct ChapterSheet: View {
    @EnvironmentObject var player: Player
    @EnvironmentObject var library: Library
    @Environment(\.dismiss) private var dismiss
    let chapters: [Episode]
    let current: String

    var body: some View {
        NavigationStack {
            ScrollViewReader { proxy in
                List {
                    ForEach(Array(chapters.enumerated()), id: \.element.id) { i, ch in
                        Button {
                            player.play(ch)
                            dismiss()
                        } label: {
                            HStack(spacing: 12) {
                                Text("\(i + 1)")
                                    .font(.subheadline.weight(.bold).monospacedDigit())
                                    .foregroundStyle(ch.id == current ? Theme.accent : Theme.secondary)
                                    .frame(width: 30, alignment: .trailing)
                                Text(Episode.shortTitle(ch.title, podcast: ch.podcastTitle))
                                    .font(.subheadline.weight(ch.id == current ? .bold : .regular))
                                    .foregroundStyle(ch.id == current ? Theme.accent : (library.isPlayed(ch) ? Theme.secondary : .white))
                                    .lineLimit(2)
                                Spacer(minLength: 0)
                                if ch.id == current {
                                    Image(systemName: "waveform").foregroundStyle(Theme.accent)
                                        .symbolEffect(.variableColor.iterative, isActive: player.isPlaying)
                                } else if library.isPlayed(ch) {
                                    Image(systemName: "checkmark").font(.caption.weight(.bold)).foregroundStyle(Theme.secondary)
                                }
                            }
                        }
                        .id(ch.id)
                        .listRowBackground(Color.clear)
                    }
                }
                .listStyle(.plain)
                .scrollContentBackground(.hidden)
                .onAppear { proxy.scrollTo(current, anchor: .center) }
            }
            .navigationTitle(Tx("Kapitel"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button { dismiss() } label: { Tx("Klar") }
                }
            }
        }
        .presentationBackground(Theme.card)
    }
}


/// Egen tidslinje: dra eller tryck var som helst för att hoppa dit
private struct Scrubber: View {
    let value: Double
    let total: Double
    var onChanged: (Double) -> Void
    var onEnded: (Double) -> Void
    @State private var dragging = false

    var body: some View {
        GeometryReader { g in
            let w = max(g.size.width, 1)
            let f = total > 0 ? min(1, max(0, value / total)) : 0
            let h: CGFloat = dragging ? 7 : 4
            let knob: CGFloat = dragging ? 18 : 12
            ZStack(alignment: .leading) {
                Capsule().fill(Color.white.opacity(0.25))
                    .frame(height: h)
                Capsule().fill(Color.white)
                    .frame(width: max(h, w * f), height: h)
                Circle().fill(Color.white)
                    .frame(width: knob, height: knob)
                    .shadow(color: .black.opacity(0.3), radius: 3)
                    .offset(x: min(max(0, w * f - knob / 2), w - knob))
            }
            .frame(maxHeight: .infinity)
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { g in
                        if !dragging { withAnimation(.easeOut(duration: 0.15)) { dragging = true } }
                        onChanged(min(1, max(0, g.location.x / w)) * total)
                    }
                    .onEnded { g in
                        withAnimation(.easeOut(duration: 0.2)) { dragging = false }
                        onEnded(min(1, max(0, g.location.x / w)) * total)
                    }
            )
        }
        .frame(height: 30)
        .accessibilityElement()
        .accessibilityLabel("Tidslinje")
        .accessibilityValue("\(Int(value / 60)) minuter")
        .accessibilityAdjustableAction { dir in
            switch dir {
            case .increment: onEnded(min(total, value + 30))
            case .decrement: onEnded(max(0, value - 15))
            @unknown default: break
            }
        }
    }
}

