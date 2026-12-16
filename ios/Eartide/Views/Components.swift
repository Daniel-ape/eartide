import SwiftUI
import ImageIO

extension View {
    func podcastDestinations() -> some View {
        self
            .navigationDestination(for: Podcast.self) { PodcastView(podcast: $0).zoomDestination($0.feedURL) }
            .navigationDestination(for: Episode.self) { EpisodeView(episode: $0).zoomDestination($0.id) }
            .navigationDestination(for: CategoryRoute.self) { CategoryView(name: $0.name, books: $0.books, lang: $0.lang, chart: $0.chart) }
    }
}

struct Artwork: View {
    let url: String?
    var size: CGFloat? = nil
    var radius: CGFloat = 10

    var body: some View {
        Color.clear
            .aspectRatio(1, contentMode: .fit)
            .overlay {
                RemoteImage(url: url, maxPixel: max(120, (size ?? 300) * 2.5)) {
                    ZStack {
                        Theme.card2
                        Image(systemName: "waveform")
                            .font(.system(size: 22, weight: .semibold))
                            .foregroundStyle(Theme.secondary.opacity(0.6))
                    }
                }
            }
            .frame(width: size, height: size)
            .clipShape(RoundedRectangle(cornerRadius: radius, style: .continuous))
    }
}

/// Suddig, mörkad bild av omslaget som bakgrund
struct BlurredArtwork: View {
    let url: String?
    var blur: CGFloat = 60
    var brightness: Double = -0.35

    var body: some View {
        GeometryReader { g in
            RemoteImage(url: url, maxPixel: 200) { Theme.card }
                .frame(width: g.size.width, height: g.size.height)
                .clipped()
                .blur(radius: blur)
                .saturation(1.5)
                .brightness(brightness)
                .scaleEffect(1.3)
        }
        .clipped()
    }
}

/// Laddar bilder med cache, så omslagen inte försvinner när man scrollar
struct RemoteImage<Placeholder: View>: View {
    let url: String?
    var maxPixel: CGFloat = 600
    @ViewBuilder var placeholder: () -> Placeholder
    @State private var image: UIImage?

    private var key: String { "\(url ?? "")#\(Int(maxPixel))" }

    var body: some View {
        // Finns bilden redan i minnet visas den direkt i första bildrutan, utan platshållare
        let shown = image ?? url.flatMap { ImageCache.shared.cached($0, maxPixel: maxPixel) ?? ImageCache.shared.anyCached($0) }
        ZStack {
            if let shown {
                Image(uiImage: shown).resizable().scaledToFill()
                    .transition(.opacity)
            } else {
                placeholder()
            }
        }
        .task(id: key) {
            guard let url, !url.isEmpty else { image = nil; return }
            if let cached = ImageCache.shared.cached(url, maxPixel: maxPixel) {
                image = cached
                return
            }
            image = ImageCache.shared.anyCached(url)
            if let loaded = await ImageCache.shared.load(url, maxPixel: maxPixel) {
                withAnimation(.easeOut(duration: 0.2)) { image = loaded }
            }
        }
    }
}

/// Laddar omslag snabbt:
/// 1. minnet, 2. egen diskcache (överlever omstart), 3. en förminskad kopia via bildtjänsten wsrv.nl
/// (ca 30 kB i stället för flera MB), 4. originalbilden om tjänsten inte svarar.
/// Samma bild som efterfrågas av flera vyer samtidigt laddas bara en gång.
final class ImageCache: @unchecked Sendable {
    static let shared = ImageCache()
    private let memory = NSCache<NSString, UIImage>()
    private let session: URLSession
    private let lock = NSLock()
    private var inFlight: [String: Task<UIImage?, Never>] = [:]
    private let diskDir: URL = {
        let d = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent("artwork", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }()

    init() {
        memory.countLimit = 900
        memory.totalCostLimit = 160 << 20
        let config = URLSessionConfiguration.default
        config.urlCache = URLCache(memoryCapacity: 20 << 20, diskCapacity: 200 << 20)
        config.requestCachePolicy = .returnCacheDataElseLoad
        config.timeoutIntervalForRequest = 20
        config.httpMaximumConnectionsPerHost = 8
        session = URLSession(configuration: config)
    }

    /// Storlekarna avrundas till några få steg, så samma bild återanvänds mellan vyer
    static let buckets = [160, 400, 800]
    static func bucket(_ maxPixel: CGFloat) -> Int {
        buckets.first { CGFloat($0) >= maxPixel } ?? 800
    }

    /// Någon storlek av bilden som redan finns i minnet (visas suddigt tills rätt storlek laddats)
    func anyCached(_ url: String) -> UIImage? {
        for b in Self.buckets.reversed() { if let i = memory.object(forKey: "\(url)#\(b)" as NSString) { return i } }
        return nil
    }

    private func key(_ url: String, _ maxPixel: CGFloat) -> String { "\(url)#\(Self.bucket(maxPixel))" }

    func cached(_ url: String, maxPixel: CGFloat) -> UIImage? {
        memory.object(forKey: key(url, maxPixel) as NSString)
    }

    func load(_ urlString: String, maxPixel: CGFloat) async -> UIImage? {
        let k = key(urlString, maxPixel)
        if let img = memory.object(forKey: k as NSString) { return img }
        lock.lock()
        if let running = inFlight[k] { lock.unlock(); return await running.value }
        let task = Task.detached(priority: .userInitiated) { [self] in await fetch(urlString, bucket: Self.bucket(maxPixel), key: k) }
        inFlight[k] = task
        lock.unlock()
        let img = await task.value
        lock.lock(); inFlight[k] = nil; lock.unlock()
        return img
    }

    /// Hämtar små omslag i förväg (t.ex. katalogen), så listorna är klara när man öppnar dem
    static func cost(_ img: UIImage) -> Int {
        guard let cg = img.cgImage else { return 1 }
        return cg.bytesPerRow * cg.height
    }

    /// Hämtar omslag i förväg, flera åt gången.
    /// toMemory: lägg dem i minnet så de syns direkt; annars sparas de bara på disk (snabbt att läsa senare).
    func prefetch(_ urls: [String], maxPixel: CGFloat, toMemory: Bool = true) {
        let bucket = Self.bucket(maxPixel)
        let list = Array(NSOrderedSet(array: urls).array as! [String])
        Task.detached(priority: toMemory ? .userInitiated : .utility) { [self] in
            await withTaskGroup(of: Void.self) { group in
                var running = 0
                for u in list {
                    if toMemory, cached(u, maxPixel: maxPixel) != nil { continue }
                    if !toMemory, FileManager.default.fileExists(atPath: diskFile(key(u, maxPixel)).path) { continue }
                    if running >= 8 { await group.next(); running -= 1 }
                    running += 1
                    group.addTask { [self] in
                        if toMemory { _ = await load(u, maxPixel: maxPixel) }
                        else { await saveToDisk(u, bucket: bucket, key: key(u, maxPixel)) }
                    }
                }
            }
        }
    }

    /// Laddar ner den förminskade kopian och sparar den på disk utan att avkoda den
    private func saveToDisk(_ urlString: String, bucket: Int, key k: String) async {
        var s = urlString.trimmingCharacters(in: .whitespacesAndNewlines)
        if s.hasPrefix("//") { s = "https:" + s }
        guard let enc = s.addingPercentEncoding(withAllowedCharacters: .alphanumerics),
              let url = URL(string: "https://wsrv.nl/?url=\(enc)&w=\(bucket)&h=\(bucket)&fit=cover&output=jpg&q=78"),
              let result = try? await session.data(from: url),
              (result.1 as? HTTPURLResponse).map({ (200..<300).contains($0.statusCode) }) ?? false,
              result.0.count > 200 else { return }
        try? result.0.write(to: diskFile(k), options: .atomic)
    }

    private func diskFile(_ k: String) -> URL {
        let name = k.unicodeScalars.reduce(UInt64(1469598103934665603)) { ($0 ^ UInt64($1.value)) &* 1099511628211 }
        return diskDir.appendingPathComponent(String(name, radix: 36) + ".jpg")
    }

    private func fetch(_ urlString: String, bucket: Int, key k: String) async -> UIImage? {
        let px = CGFloat(bucket)
        // 2. Egen diskcache
        let file = diskFile(k)
        if let data = try? Data(contentsOf: file), let img = Self.downsample(data, maxPixel: px) {
            memory.setObject(img, forKey: k as NSString, cost: Self.cost(img))
            return img
        }
        var s = urlString.trimmingCharacters(in: .whitespacesAndNewlines)
        if s.hasPrefix("//") { s = "https:" + s }
        guard let original = URL(string: s) ?? URL(string: s.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? "") else { return nil }

        // 3. Förminskad kopia, 4. originalet
        var candidates: [URL] = []
        if let enc = s.addingPercentEncoding(withAllowedCharacters: .alphanumerics),
           let small = URL(string: "https://wsrv.nl/?url=\(enc)&w=\(bucket)&h=\(bucket)&fit=cover&output=jpg&q=78") {
            candidates.append(small)
        }
        candidates.append(original)

        for url in candidates {
            for attempt in 0..<2 {
                if Task.isCancelled { return nil }
                do {
                    var req = URLRequest(url: url)
                    req.setValue("Eartide/1.0 (iOS)", forHTTPHeaderField: "User-Agent")
                    let (data, resp) = try await session.data(for: req)
                    if let http = resp as? HTTPURLResponse, !(200..<300).contains(http.statusCode) { break }
                    guard let img = Self.downsample(data, maxPixel: px) else { break }
                    memory.setObject(img, forKey: k as NSString, cost: Self.cost(img))
                    // Spara en liten kopia på disk
                    let small = url == original ? (img.jpegData(compressionQuality: 0.85) ?? data) : data
                    try? small.write(to: file, options: .atomic)
                    return img
                } catch {
                    if attempt == 0 { try? await Task.sleep(nanoseconds: 400_000_000) }
                }
            }
        }
        return nil
    }

    /// Gör stora omslag (ofta 3000 px) mindre, så appen går snabbt och inte drar minne
    static func downsample(_ data: Data, maxPixel: CGFloat) -> UIImage? {
        let opts = [kCGImageSourceShouldCache: false] as CFDictionary
        guard let src = CGImageSourceCreateWithData(data as CFData, opts) else { return UIImage(data: data) }
        let thumbOpts = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceShouldCacheImmediately: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: maxPixel
        ] as CFDictionary
        guard let cg = CGImageSourceCreateThumbnailAtIndex(src, 0, thumbOpts) else { return UIImage(data: data) }
        return UIImage(cgImage: cg)
    }
}

struct SectionHeader: View {
    let title: String
    /// Visar om raden är poddar eller ljudböcker
    var kind: ContentKind? = nil
    var actionTitle: String? = nil
    var action: (() -> Void)? = nil
    /// "Visa alla" som öppnar en sida med hela listan
    var showAll: CategoryRoute? = nil

    init(_ title: String, kind: ContentKind? = nil, actionTitle: String? = nil, showAll: CategoryRoute? = nil, action: (() -> Void)? = nil) {
        self.title = title
        self.kind = kind
        self.actionTitle = actionTitle
        self.showAll = showAll
        self.action = action
    }

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 8) {
            Tx(title).font(.system(size: 21, weight: .bold)).tracking(-0.3).accessibilityAddTraits(.isHeader)
            Spacer()
            if let showAll {
                NavigationLink(value: showAll) { Tx("Visa alla") }
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Theme.accent)
            } else if let actionTitle, let action {
                Button(action: action) { Tx(actionTitle) }
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Theme.accent)
            }
        }
        .padding(.horizontal, 16)
        .padding(.top, 30)
        .padding(.bottom, 12)
    }
}

struct EmptyState: View {
    let icon: String
    let title: String
    let text: String

    var body: some View {
        VStack(spacing: 12) {
            Image(systemName: icon)
                .font(.system(size: 42, weight: .medium))
                .foregroundStyle(Theme.accent)
            Tx(title).font(.title3.weight(.bold))
            Tx(text)
                .font(.subheadline)
                .foregroundStyle(Theme.secondary)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 36)
        .padding(.vertical, 48)
    }
}

/// Rund play-knapp: visar paus när avsnittet spelas, en ring för hur mycket man lyssnat
/// och en bock när avsnittet är spelat
struct RoundPlayButton: View {
    @EnvironmentObject var player: Player
    @EnvironmentObject var library: Library
    let episode: Episode
    var size: CGFloat = 44
    var white = false

    private var isCurrent: Bool { player.current?.id == episode.id }
    private var playing: Bool { isCurrent && player.isPlaying }
    private var played: Bool { library.isPlayed(episode) && !isCurrent }

    private var fraction: Double {
        let pos = isCurrent ? player.currentTime : library.position(for: episode)
        let total = (isCurrent && player.duration > 0) ? player.duration : (episode.duration ?? 0)
        guard total > 0, pos > 15 else { return 0 }
        return min(1, pos / total)
    }

    var body: some View {
        Button {
            if isCurrent { player.toggle() } else { player.play(episode) }
        } label: {
            ZStack {
                if white {
                    Circle().fill(Color.white)
                } else if playing {
                    Circle().fill(Theme.accent)
                } else if played {
                    Circle().stroke(Color.white.opacity(0.18), lineWidth: 1.5)
                } else {
                    Circle().fill(Theme.card2)
                }
                if !white && !playing && fraction > 0 {
                    Circle().stroke(Color.white.opacity(0.14), lineWidth: 3)
                    Circle()
                        .trim(from: 0, to: fraction)
                        .stroke(Theme.accent, style: StrokeStyle(lineWidth: 3, lineCap: .round))
                        .rotationEffect(.degrees(-90))
                }
                Image(systemName: played ? "checkmark" : (playing ? "pause.fill" : "play.fill"))
                    .contentTransition(.symbolEffect(.replace))
                    .symbolEffect(.bounce, value: playing)
                    .font(.system(size: size * 0.36, weight: .bold))
                    .foregroundStyle(white ? Theme.bg : (played ? Theme.secondary : (playing ? Theme.onAccent : Color.white)))
            }
            .frame(width: size, height: size)
        }
        .buttonStyle(PressableStyle())
        .sensoryFeedback(.impact(weight: .light), trigger: playing)
        .accessibilityLabel(playing ? "Pausa" : "Spela")
    }
}

/// Tonar in och glider upp när något visas första gången
/// Raderna visas direkt (ingen intoning), så inget ser tomt ut medan man scrollar
struct AppearAnimation: ViewModifier {
    func body(content: Content) -> some View { content }
}

extension View {
    func appearAnimation() -> some View { modifier(AppearAnimation()) }
    /// Mjuk entré när man byter flik: innehållet tonar in och glider upp lite
    func tabEntrance(active: Bool) -> some View { modifier(TabEntrance(active: active)) }
}

struct TabEntrance: ViewModifier {
    let active: Bool
    @State private var shown = true
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        // Bakgrunden står still i hela skärmen, bara innehållet tonar in.
        // (Förut flyttades och krympte allt, och då syntes svarta ränder upptill och nertill.)
        content
            .opacity(shown ? 1 : 0)
            .background(ScreenBackground().ignoresSafeArea())
            .onChange(of: active) { _, now in
                guard now, !reduceMotion else { return }
                var t = Transaction()
                t.disablesAnimations = true
                withTransaction(t) { shown = false }
                DispatchQueue.main.async {
                    withAnimation(.spring(response: 0.42, dampingFraction: 0.9)) { shown = true }
                }
            }
    }
}

/// Knappstil som krymper lite när man trycker
struct PressableStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.95 : 1)
            .opacity(configuration.isPressed ? 0.85 : 1)
            .animation(.easeOut(duration: 0.12), value: configuration.isPressed)
    }
}

struct EpisodeMenu: View {
    @EnvironmentObject var library: Library
    let episode: Episode
    var color: Color = Theme.secondary

    var body: some View {
        Menu {
            NavigationLink(value: episode) {
                Label("Om avsnittet", systemImage: "info.circle")
            }
            Button {
                library.playNext(episode)
            } label: {
                Label("Spela härnäst", systemImage: "text.line.first.and.arrowtriangle.forward")
            }
            Button {
                library.enqueue(episode)
            } label: {
                Label("Lägg sist i kön", systemImage: "text.line.last.and.arrowtriangle.forward")
            }
            Button {
                library.toggleSaved(episode)
            } label: {
                Label(library.isSaved(episode) ? "Ta bort från sparade" : "Spara avsnitt",
                      systemImage: library.isSaved(episode) ? "heart.slash" : "heart")
            }
            if library.isDownloaded(episode) {
                Button(role: .destructive) {
                    library.deleteDownload(episode)
                } label: {
                    Label("Ta bort nedladdning", systemImage: "trash")
                }
            } else if library.downloading.contains(episode.id) {
                Label("Laddar ner…", systemImage: "arrow.down.circle")
            } else {
                Button {
                    library.download(episode)
                } label: {
                    Label("Ladda ner", systemImage: "arrow.down.circle")
                }
            }
            if let url = URL(string: episode.audioURL) {
                ShareLink(item: url, subject: Text(episode.title), message: Text(episode.podcastTitle + " – " + episode.title)) {
                    Label("Dela", systemImage: "square.and.arrow.up")
                }
            }
            if library.isPlayed(episode) {
                Button {
                    library.setPlayed(episode, false)
                } label: {
                    Label("Markera som ospelad", systemImage: "circle")
                }
            } else {
                Button {
                    library.setPlayed(episode, true)
                } label: {
                    Label("Markera som spelad", systemImage: "checkmark.circle")
                }
            }
        } label: {
            Image(systemName: "ellipsis")
                .font(.body.weight(.semibold))
                .foregroundStyle(color)
                .frame(width: 40, height: 40)
                .contentShape(Rectangle())
        }
        .accessibilityLabel("Fler val")
    }
}

@MainActor
func remainingLabel(_ episode: Episode, library: Library, player: Player) -> String {
    let isCurrent = player.current?.id == episode.id
    if library.isPlayed(episode) && !isCurrent { return I18n.t("Spelad") }
    let pos = isCurrent ? player.currentTime : library.position(for: episode)
    let total = (isCurrent && player.duration > 0) ? player.duration : (episode.duration ?? 0)
    guard total > 0 else { return "" }
    return pos > 10 ? "\(max(0, total - pos).shortDuration) \(I18n.t("kvar"))" : total.shortDuration
}

struct EpisodeRow: View {
    @EnvironmentObject var library: Library
    @EnvironmentObject var player: Player
    let episode: Episode
    var showArtwork = true
    /// Kapitelnummer (ljudböcker): visas till vänster, och raden blir kortare (inget datum eller beskrivning)
    var chapter: Int? = nil
    /// Sökord att markera i titeln (när man söker i en podd)
    var highlight: [String] = []

    var body: some View {
        if let chapter { chapterRow(chapter) } else { episodeRow }
    }

    /// Kompakt rad för ett kapitel: nummer, titel och längd
    private func chapterRow(_ n: Int) -> some View {
        let isCurrent = player.current?.id == episode.id
        let played = library.isPlayed(episode) && !isCurrent
        return HStack(spacing: 14) {
            Button {
                player.playAndOpen(episode)
            } label: {
                HStack(spacing: 14) {
                    Group {
                        if isCurrent {
                            PlayingBars(animating: player.isPlaying)
                        } else {
                            Text("\(n)")
                                .font(.subheadline.weight(.bold).monospacedDigit())
                                .foregroundStyle(Theme.secondary)
                        }
                    }
                    .frame(minWidth: 26, alignment: .trailing)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(EpisodeSearch.highlighted(Episode.shortTitle(episode.title, podcast: episode.podcastTitle), highlight))
                            .font(.body.weight(.semibold))
                            .foregroundStyle(played ? Theme.secondary : (isCurrent ? Theme.accent : Color.primary))
                            .lineLimit(1)
                        let left = remainingLabel(episode, library: library, player: player)
                        if !left.isEmpty {
                            Text(left).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1)
                        }
                    }
                    Spacer(minLength: 0)
                }
                .contentShape(Rectangle())
                .zoomSource(episode.id)
            }
            .buttonStyle(PressableStyle())

            DownloadIndicator(episode: episode)
            EpisodeMenu(episode: episode)
            RoundPlayButton(episode: episode, size: 38)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 8)
        .appearAnimation()
    }

    private var episodeRow: some View {
        HStack(spacing: 12) {
            Button {
                player.playAndOpen(episode)
            } label: {
                HStack(spacing: 12) {
                    if showArtwork {
                        Artwork(url: episode.artworkURL, size: 56, radius: 13)
                            .zoomSource(episode.id)
                    }
                    if !showArtwork {
                        // I en podds lista: bara titeln, och datum och längd under (ingen beskrivning)
                        VStack(alignment: .leading, spacing: 3) {
                            Text(EpisodeSearch.highlighted(Episode.shortTitle(episode.title, podcast: episode.podcastTitle), highlight))
                                .font(.body.weight(.semibold))
                                .foregroundStyle(library.isPlayed(episode) ? Theme.secondary : Color.primary)
                                .lineLimit(2)
                                .multilineTextAlignment(.leading)
                            HStack(spacing: 5) {
                                if player.current?.id == episode.id { PlayingBars(animating: player.isPlaying) }
                                if library.isNew(episode) {
                                    Circle().fill(Theme.accent).frame(width: 7, height: 7)
                                        .accessibilityLabel("Nytt")
                                }
                                Text(meta)
                                    .font(.caption)
                                    .foregroundStyle(Theme.secondary)
                                    .lineLimit(1)
                            }
                        }
                    } else {
                    VStack(alignment: .leading, spacing: 2) {
                        HStack(spacing: 5) {
                            if player.current?.id == episode.id { PlayingBars(animating: player.isPlaying) }
                            Text(meta)
                                .font(.caption)
                                .foregroundStyle(Theme.secondary)
                                .lineLimit(1)
                            if library.isNew(episode) {
                                Circle().fill(Theme.accent).frame(width: 7, height: 7)
                                    .accessibilityLabel("Nytt")
                            }
                        }
                        Text(EpisodeSearch.highlighted(Episode.shortTitle(episode.title, podcast: episode.podcastTitle), highlight))
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(library.isPlayed(episode) ? Theme.secondary : Color.primary)
                            .lineLimit(2)
                            .multilineTextAlignment(.leading)
                        if showArtwork {
                            Text(episode.podcastTitle)
                                .font(.caption)
                                .foregroundStyle(Theme.secondary)
                                .lineLimit(1)
                        }
                    }
                    }
                    Spacer(minLength: 0)
                }
                .contentShape(Rectangle())
                .zoomSource(episode.id, when: !showArtwork)
            }
            .buttonStyle(PressableStyle())

            DownloadIndicator(episode: episode)
            EpisodeMenu(episode: episode)
            RoundPlayButton(episode: episode)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .appearAnimation()
    }

    private var meta: String {
        var parts: [String] = []
        if let d = episode.pubDate { parts.append(d.episodeLabel) }
        let left = remainingLabel(episode, library: library, player: player)
        if !left.isEmpty { parts.append(left) }
        return parts.joined(separator: " · ")
    }
}

struct PodcastTile: View {
    let podcast: Podcast
    var size: CGFloat? = 152
    var showAuthor = true
    var badge: String? = nil
    var rank: Int? = nil

    var body: some View {
        VStack(alignment: .leading, spacing: 3) {
            Artwork(url: podcast.artworkURL, size: size, radius: 18)
                .zoomSource(podcast.feedURL)
                .overlay(alignment: .topLeading) {
                    if podcast.isHidden {
                        // Privat: syns bara för admin
                        Image(systemName: "lock.fill")
                            .font(.caption2.weight(.bold))
                            .foregroundStyle(.white)
                            .padding(6)
                            .background(.black.opacity(0.65), in: Circle())
                            .padding(7)
                    } else if let badge {
                        Tx(badge)
                            .font(.caption2.weight(.heavy))
                            .foregroundStyle(Theme.onAccent)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(Theme.accent, in: Capsule())
                            .padding(8)
                    }
                }
                .overlay(alignment: .bottomLeading) {
                    if let rank {
                        Text("\(rank)")
                            .font(.footnote.weight(.heavy))
                            .foregroundStyle(.white)
                            .frame(minWidth: 26, minHeight: 26)
                            .background(.black.opacity(0.6), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                            .padding(8)
                    }
                }
            Text(podcast.title)
                .font(.system(size: 15, weight: .semibold))
                .lineLimit(1)
                .padding(.top, 5)
            if showAuthor && !podcast.author.isEmpty {
                Text(podcast.author)
                    .font(.caption)
                    .foregroundStyle(Theme.secondary)
                    .lineLimit(1)
            }
        }
        .frame(width: size, alignment: .leading)
        .appearAnimation()
    }
}

/// Skimrande platshållare medan något laddas
struct Skeleton: View {
    var width: CGFloat? = nil
    var height: CGFloat
    var radius: CGFloat = 8
    @State private var phase = false

    var body: some View {
        RoundedRectangle(cornerRadius: radius, style: .continuous)
            .fill(Theme.card)
            .overlay {
                LinearGradient(colors: [.clear, Color.white.opacity(0.06), .clear],
                               startPoint: .leading, endPoint: .trailing)
                    .offset(x: phase ? 220 : -220)
            }
            .clipShape(RoundedRectangle(cornerRadius: radius, style: .continuous))
            .frame(width: width, height: height)
            .onAppear {
                withAnimation(.easeInOut(duration: 1.3).repeatForever(autoreverses: false)) { phase = true }
            }
            .accessibilityHidden(true)
    }
}

struct SkeletonRows: View {
    var count = 4
    var body: some View {
        VStack(spacing: 0) {
            ForEach(0..<count, id: \.self) { _ in
                HStack(spacing: 12) {
                    Skeleton(width: 56, height: 56)
                    VStack(alignment: .leading, spacing: 8) {
                        Skeleton(width: 110, height: 10, radius: 5)
                        Skeleton(height: 14, radius: 7)
                    }
                    Skeleton(width: 44, height: 44, radius: 22)
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
            }
        }
    }
}

struct ExpandableText: View {
    let text: String
    @State private var expanded = false

    var body: some View {
        Tx(text)
            .font(.subheadline)
            .foregroundStyle(Theme.secondary)
            .lineLimit(expanded ? nil : 3)
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            .onTapGesture { withAnimation(.easeInOut(duration: 0.2)) { expanded.toggle() } }
    }
}

/// Kugghjulet uppe i hörnet på Hem, Podcast, Ljudböcker och Bibliotek: öppnar inställningarna i helskärm
struct SettingsButton: View {
    @EnvironmentObject var library: Library
    @EnvironmentObject var player: Player
    @EnvironmentObject var catalog: CatalogService
    @Environment(\.horizontalSizeClass) private var sizeClass
    @State private var show = false

    var body: some View {
        if sizeClass != .regular { button }
    }

    private var button: some View {
        Button { show = true } label: {
            Image(systemName: "gearshape.fill")
                .font(.system(size: 19, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 44, height: 44)
                .glassButton(Theme.card2, in: Circle())
        }
        .buttonStyle(PressableStyle())
        .accessibilityLabel("Inställningar")
        .fullScreenCover(isPresented: $show) {
            SettingsView()
                .environmentObject(library)
                .environmentObject(player)
                .environmentObject(catalog)
                .preferredColorScheme(.dark)
        }
    }
}

enum ContentKind {
    case podcast, audiobook
}

struct KindTag: View {
    let kind: ContentKind

    var body: some View {
        HStack(spacing: 4) {
            Image(systemName: kind == .podcast ? "mic.fill" : "book.fill").font(.system(size: 9, weight: .bold))
            Tx(kind == .podcast ? "Podcast" : "Ljudbok").font(.caption2.weight(.bold))
        }
        .foregroundStyle(kind == .podcast ? Theme.accent : Color(red: 0.55, green: 0.78, blue: 0.95))
        .padding(.horizontal, 7)
        .padding(.vertical, 3)
        .background((kind == .podcast ? Theme.accent : Color(red: 0.55, green: 0.78, blue: 0.95)).opacity(0.15), in: Capsule())
    }
}

/// Tre små staplar som studsar vid avsnittet som spelas just nu (står still när det är pausat)
struct PlayingBars: View {
    var animating: Bool
    var color: Color = Theme.accent

    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 30, paused: !animating)) { ctx in
            let t = ctx.date.timeIntervalSinceReferenceDate
            HStack(alignment: .bottom, spacing: 2) {
                ForEach(0..<3, id: \.self) { i in
                    let k = Double(i)
                    let h = animating ? 0.3 + 0.7 * abs(sin(t * (3.1 + k * 1.3) + k * 1.9)) : [0.45, 0.8, 0.6][i]
                    Capsule().fill(color).frame(width: 3, height: 12 * h)
                }
            }
            .frame(width: 13, height: 12, alignment: .bottom)
        }
        .accessibilityLabel(animating ? "Spelas nu" : "Pausat")
    }
}

/// Visar nedladdningen vid ett avsnitt: en ring som fylls medan det laddas ner, sedan en bock som studsar fram
struct DownloadIndicator: View {
    @EnvironmentObject var library: Library
    let episode: Episode
    @State private var pop = 0

    var body: some View {
        let done = library.isDownloaded(episode)
        ZStack {
            if let f = library.downloadProgress[episode.id] {
                ZStack {
                    Circle().stroke(Color.white.opacity(0.15), lineWidth: 2.5)
                    Circle()
                        .trim(from: 0, to: max(0.04, f))
                        .stroke(Theme.accent, style: StrokeStyle(lineWidth: 2.5, lineCap: .round))
                        .rotationEffect(.degrees(-90))
                        .animation(.linear(duration: 0.25), value: f)
                    Image(systemName: "arrow.down")
                        .font(.system(size: 8, weight: .black))
                        .foregroundStyle(Theme.accent)
                }
                .frame(width: 19, height: 19)
                .transition(.scale.combined(with: .opacity))
                .accessibilityLabel("Laddar ner")
            } else if done {
                Image(systemName: "checkmark.circle.fill")
                    .font(.system(size: 17))
                    .foregroundStyle(Theme.accent)
                    .symbolEffect(.bounce, value: pop)
                    .transition(.scale.combined(with: .opacity))
                    .accessibilityLabel("Nedladdad")
            }
        }
        .animation(.spring(response: 0.35, dampingFraction: 0.6), value: done)
        .animation(.spring(response: 0.35, dampingFraction: 0.6), value: library.downloadProgress[episode.id] == nil)
        .onChange(of: done) { _, now in if now { pop += 1 } }
    }
}
