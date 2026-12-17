import Foundation
import SwiftUI
import CryptoKit
import UniformTypeIdentifiers

struct LibraryStore: Codable {
    var subscriptions: [Podcast] = []
    var episodesByFeed: [String: [Episode]] = [:]
    var progress: [String: Double] = [:]
    var played: Set<String> = []
    var queue: [Episode] = []
    var downloads: [Episode] = []
    var saved: [Episode]? = nil
    var history: [Episode]? = nil
    var listenedSeconds: Double? = nil
    var finishedCount: Int? = nil
    var introSkip: [String: Int]? = nil
    var listenByDay: [String: Double]? = nil
    var listenByFeed: [String: Double]? = nil
}

@MainActor
final class Library: ObservableObject {
    @Published private(set) var subscriptions: [Podcast] = []
    @Published private(set) var episodesByFeed: [String: [Episode]] = [:]
    /// Inte @Published: tiden sparas ofta under uppspelning och skulle annars rita om alla listor
    private(set) var progress: [String: Double] = [:]
    @Published private(set) var played: Set<String> = []
    @Published private(set) var queue: [Episode] = []
    @Published private(set) var downloads: [Episode] = []
    @Published private(set) var downloading: Set<String> = []
    /// Avsnitt som laddas ner just nu, och hur långt de kommit (0–1)
    @Published private(set) var pendingDownloads: [Episode] = []
    @Published private(set) var downloadProgress: [String: Double] = [:]
    @Published private(set) var isRefreshing = false
    @Published private(set) var saved: [Episode] = []
    @Published private(set) var history: [Episode] = []
    @Published private(set) var finishedCount = 0
    @Published private(set) var introSkip: [String: Int] = [:]
    /// Lyssnad tid i sekunder (publiceras inte varje sekund för att spara batteri)
    private(set) var listenedSeconds: Double = 0
    /// Lyssnad tid per dag ("2026-12-15") och per podd (flödesadress), för sidan Din lyssning
    private(set) var listenByDay: [String: Double] = [:]
    private(set) var listenByFeed: [String: Double] = [:]

    private var saveTask: Task<Void, Never>?

    nonisolated static var documents: URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
    }

    nonisolated static var storeURL: URL {
        documents.appendingPathComponent("library.json")
    }

    nonisolated static var downloadsDir: URL {
        let d = documents.appendingPathComponent("Downloads", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }

    init() {
        if let data = try? Data(contentsOf: Library.storeURL),
           let s = try? JSONDecoder().decode(LibraryStore.self, from: data) {
            subscriptions = s.subscriptions
            episodesByFeed = s.episodesByFeed
            progress = s.progress
            played = s.played
            queue = s.queue
            downloads = s.downloads
            saved = s.saved ?? []
            history = s.history ?? []
            listenedSeconds = s.listenedSeconds ?? 0
            finishedCount = s.finishedCount ?? 0
            introSkip = s.introSkip ?? [:]
            listenByDay = s.listenByDay ?? [:]
            listenByFeed = s.listenByFeed ?? [:]
        }
    }

    func save() {
        saveTask?.cancel()
        let feeds = Set(subscriptions.map { $0.feedURL })
        let store = LibraryStore(
            subscriptions: subscriptions,
            episodesByFeed: episodesByFeed.filter { feeds.contains($0.key) },
            progress: progress,
            played: played,
            queue: queue,
            downloads: downloads,
            saved: saved,
            history: history,
            listenedSeconds: listenedSeconds,
            finishedCount: finishedCount,
            introSkip: introSkip,
            listenByDay: listenByDay,
            listenByFeed: listenByFeed
        )
        let url = Library.storeURL
        saveTask = Task.detached(priority: .utility) {
            try? await Task.sleep(nanoseconds: 300_000_000)
            if Task.isCancelled { return }
            if let data = try? JSONEncoder().encode(store) {
                try? data.write(to: url, options: .atomic)
            }
        }
    }

    // MARK: Prenumerationer

    func isSubscribed(_ p: Podcast) -> Bool {
        subscriptions.contains { $0.feedURL == p.feedURL }
    }

    func toggleSubscription(_ p: Podcast) {
        if isSubscribed(p) {
            subscriptions.removeAll { $0.feedURL == p.feedURL }
        } else {
            subscriptions.insert(p, at: 0)
            Sources.shared.keep(p.feedURL)
            Task { await refresh(p) }
        }
        save()
    }

    /// Follows all podcasts in a list from another app. Returns how many that were new.
    func importOPML(_ data: Data) -> Int {
        var seen = Set(subscriptions.map(\.feedURL))
        let new = OPMLParser.parse(data).map { Podcast(feedURL: FeedParser.normalize($0.1), title: $0.0, author: "") }.filter { seen.insert($0.feedURL).inserted }
        guard !new.isEmpty else { return 0 }
        subscriptions.insert(contentsOf: new, at: 0)
        save()
        Task {
            for start in stride(from: 0, to: new.count, by: 6) {
                await withTaskGroup(of: Void.self) { g in
                    for p in new[start..<min(start + 6, new.count)] { g.addTask { _ = await self.refresh(p, fresh: true) } }
                }
            }
        }
        return new.count
    }

    /// Lägg till ett podcastflöde via RSS-länk. Returnerar podcasten om det lyckades.
    func addFeed(_ input: String) async throws -> Podcast {
        let url = FeedParser.normalize(input)
        let result = try await FeedParser.fetch(feedURL: url)
        episodesByFeed[url] = result.episodes
        if let i = subscriptions.firstIndex(where: { $0.feedURL == url }) {
            subscriptions[i] = result.podcast
        } else {
            subscriptions.insert(result.podcast, at: 0)
        }
        save()
        return result.podcast
    }

    @discardableResult
    func refresh(_ p: Podcast, fresh: Bool = false) async -> FeedParser.Result? {
        do {
            let r = try await FeedParser.fetch(feedURL: p.feedURL)
            episodesByFeed[p.feedURL] = r.episodes
            if UserDefaults.standard.bool(forKey: "autoDownload"), isSubscribed(p),
               let newest = r.episodes.first, isNew(newest), !isDownloaded(newest) {
                download(newest)
            }
            if let i = subscriptions.firstIndex(where: { $0.feedURL == p.feedURL }) {
                var updated = r.podcast
                let old = subscriptions[i]
                if !fresh && !old.title.isEmpty { updated.title = old.title }
                if updated.artworkURL == nil { updated.artworkURL = old.artworkURL }
                if !fresh || updated.category == nil { updated.category = old.category ?? updated.category }
                updated.catalogID = old.catalogID
                if old.isAudiobook { updated.kind = old.kind }
                subscriptions[i] = Sources.shared.dress(updated)
            }
            save()
            return r
        } catch {
            return nil
        }
    }

    /// Puts details from the user's sources on the shows you follow
    func applySources() {
        let new = subscriptions.map { Sources.shared.dress($0) }
        if new != subscriptions { subscriptions = new; save() }
    }

    /// Reads titles and covers from the feeds again, after a metadata file is gone
    func reloadDetails() async {
        for p in subscriptions where p.catalogID == nil { _ = await refresh(p, fresh: true) }
    }

    func refreshAll() async {
        guard !isRefreshing else { return }
        isRefreshing = true
        let pods = subscriptions
        await withTaskGroup(of: Void.self) { group in
            for p in pods {
                group.addTask { _ = await self.refresh(p) }
            }
        }
        isRefreshing = false
    }

    var latestEpisodes: [Episode] {
        subscriptions
            .flatMap { Array((episodesByFeed[$0.feedURL] ?? []).prefix(15)) }
            .sorted { ($0.pubDate ?? .distantPast) > ($1.pubDate ?? .distantPast) }
    }

    var inProgress: [Episode] {
        var seen = Set<String>()
        let all = episodesByFeed.values.flatMap { $0 } + downloads
        return all.filter { e in
            guard (progress[e.id] ?? 0) > 15, !played.contains(e.id), !seen.contains(e.id) else { return false }
            seen.insert(e.id)
            return true
        }
    }

    // MARK: Uppspelning

    func position(for e: Episode) -> Double { progress[e.id] ?? 0 }

    func setProgress(_ t: Double, for e: Episode, persist: Bool = false, notify: Bool = true) {
        if notify { objectWillChange.send() }
        progress[e.id] = t
        if persist { save() }
    }

    func isPlayed(_ e: Episode) -> Bool { played.contains(e.id) }

    func setPlayed(_ e: Episode, _ value: Bool) {
        if value {
            played.insert(e.id)
            progress[e.id] = nil
        } else {
            played.remove(e.id)
        }
        save()
    }

    /// Nytt = publicerat senaste veckan, inte spelat och inte påbörjat
    func isNew(_ e: Episode) -> Bool {
        guard let d = e.pubDate else { return false }
        return Date().timeIntervalSince(d) < 7 * 86400 && !isPlayed(e) && position(for: e) <= 15
    }

    func newCount(_ feed: String) -> Int {
        (episodesByFeed[feed] ?? []).filter { isNew($0) }.count
    }

    // MARK: Kö

    func enqueue(_ e: Episode) {
        queue.removeAll { $0.id == e.id }
        queue.append(e)
        save()
    }

    func playNext(_ e: Episode) {
        queue.removeAll { $0.id == e.id }
        queue.insert(e, at: 0)
        save()
    }

    func dequeue(_ e: Episode) {
        guard queue.contains(where: { $0.id == e.id }) else { return }
        queue.removeAll { $0.id == e.id }
        save()
    }

    func popNext() -> Episode? {
        guard !queue.isEmpty else { return nil }
        let e = queue.removeFirst()
        save()
        return e
    }

    func moveQueue(from: IndexSet, to: Int) {
        queue.move(fromOffsets: from, toOffset: to)
        save()
    }

    func removeQueue(at offsets: IndexSet) {
        queue.remove(atOffsets: offsets)
        save()
    }

    /// Håller följda poddar i takt med katalogen: borttagna poddar försvinner,
    /// namn och kategori uppdateras om admin ändrat dem.
    func syncWithCatalog(_ catalog: [Podcast]) {
        let byFeed = Dictionary(catalog.map { ($0.feedURL, $0) }, uniquingKeysWith: { a, _ in a })
        let updated = subscriptions.compactMap { p -> Podcast? in
            // Shows from sources and charts are not in the catalog and are kept as they are
            guard let c = byFeed[p.feedURL] else { return p }
            var n = p
            n.title = c.title
            if !c.author.isEmpty { n.author = c.author }
            if c.category != nil { n.category = c.category }
            if n.artworkURL == nil { n.artworkURL = c.artworkURL }
            n.catalogID = c.catalogID
            n.kind = c.kind ?? n.kind
            return n
        }
        if updated != subscriptions {
            subscriptions = updated
            save()
        }
    }

    // MARK: Sparade, historik och statistik

    func isSaved(_ e: Episode) -> Bool { saved.contains { $0.id == e.id } }

    func toggleSaved(_ e: Episode) {
        if isSaved(e) { saved.removeAll { $0.id == e.id } } else { saved.insert(e, at: 0) }
        save()
    }

    func addToHistory(_ e: Episode) {
        history.removeAll { $0.id == e.id }
        history.insert(e, at: 0)
        if history.count > 100 { history.removeLast(history.count - 100) }
        save()
    }

    func clearHistoryList() {
        history = []
        save()
    }

    func addListened(_ seconds: Double, feed: String? = nil) {
        listenedSeconds += seconds
        listenByDay[Library.dayKey(Date()), default: 0] += seconds
        if let feed { listenByFeed[feed, default: 0] += seconds }
    }

    nonisolated static func dayKey(_ d: Date) -> String {
        let c = Calendar.current.dateComponents([.year, .month, .day], from: d)
        return String(format: "%04d-%02d-%02d", c.year ?? 0, c.month ?? 0, c.day ?? 0)
    }

    /// Hur många dagar i rad man har lyssnat minst en minut (till och med i dag eller i går)
    var listenStreak: Int {
        var day = Date()
        if (listenByDay[Library.dayKey(day)] ?? 0) < 60 { day = Calendar.current.date(byAdding: .day, value: -1, to: day) ?? day }
        var n = 0
        while (listenByDay[Library.dayKey(day)] ?? 0) >= 60 {
            n += 1
            day = Calendar.current.date(byAdding: .day, value: -1, to: day) ?? day
        }
        return n
    }

    /// Längsta serien någonsin
    var bestStreak: Int {
        let days = listenByDay.filter { $0.value >= 60 }.keys.sorted()
        var best = 0, cur = 0
        var prev: Date?
        let f = DateFormatter(); f.dateFormat = "yyyy-MM-dd"
        for k in days {
            guard let d = f.date(from: k) else { continue }
            if let p = prev, Calendar.current.dateComponents([.day], from: p, to: d).day == 1 { cur += 1 } else { cur = 1 }
            best = max(best, cur); prev = d
        }
        return best
    }

    func markFinished(_ e: Episode) {
        if !played.contains(e.id) { finishedCount += 1 }
        setPlayed(e, true)
    }

    func markAll(_ feed: String, played value: Bool) {
        for e in episodesByFeed[feed] ?? [] {
            if value { played.insert(e.id); progress[e.id] = nil } else { played.remove(e.id) }
        }
        save()
    }

    func setIntroSkip(_ feed: String, seconds: Int) {
        introSkip[feed] = seconds > 0 ? seconds : nil
        save()
    }

    var listenedLabel: String {
        let m = Int(listenedSeconds) / 60
        return m < 60 ? "\(m) min" : "\(m / 60) h \(m % 60) min"
    }

    // MARK: Inställningar och data

    func clearHistory() {
        progress = [:]
        played = []
        save()
    }

    func resetAll() {
        for e in downloads { try? FileManager.default.removeItem(at: Library.fileURL(for: e)) }
        subscriptions = []
        episodesByFeed = [:]
        progress = [:]
        played = []
        queue = []
        downloads = []
        saved = []
        history = []
        listenedSeconds = 0
        finishedCount = 0
        introSkip = [:]
        save()
    }

    /// OPML-text med alla poddar man följer (för att flytta till en annan app)
    func opmlString() -> String {
        func x(_ s: String) -> String {
            s.replacingOccurrences(of: "&", with: "&amp;").replacingOccurrences(of: "<", with: "&lt;")
                .replacingOccurrences(of: ">", with: "&gt;").replacingOccurrences(of: "\"", with: "&quot;")
        }
        let body = subscriptions.map { "    <outline type=\"rss\" text=\"\(x($0.title))\" title=\"\(x($0.title))\" xmlUrl=\"\(x($0.feedURL))\"/>" }
            .joined(separator: "\n")
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<opml version=\"2.0\">\n  <head><title>Eartide – my podcasts</title></head>\n  <body>\n\(body)\n  </body>\n</opml>\n"
    }

    // MARK: Nedladdningar

    nonisolated static func fileURL(for e: Episode) -> URL {
        let hash = SHA256.hash(data: Data(e.id.utf8)).map { String(format: "%02x", $0) }.joined()
        let ext = (URL(string: e.audioURL)?.pathExtension ?? "").lowercased()
        let safeExt = ["mp3", "m4a", "aac", "mp4", "wav"].contains(ext) ? ext : "mp3"
        return downloadsDir.appendingPathComponent(hash + "." + safeExt)
    }

    func isDownloaded(_ e: Episode) -> Bool {
        downloads.contains { $0.id == e.id }
    }

    func localURL(for e: Episode) -> URL? {
        guard isDownloaded(e) else { return nil }
        let u = Library.fileURL(for: e)
        return FileManager.default.fileExists(atPath: u.path) ? u : nil
    }

    func download(_ e: Episode) {
        guard !downloading.contains(e.id), !isDownloaded(e), let url = URL(string: e.audioURL) else { return }
        downloading.insert(e.id)
        pendingDownloads.append(e)
        downloadProgress[e.id] = 0
        let dest = Library.fileURL(for: e)
        let id = e.id
        let progress = DownloadProgressDelegate { [weak self] f in
            Task { @MainActor in
                guard let self, self.downloading.contains(id) else { return }
                if f - (self.downloadProgress[id] ?? 0) >= 0.02 || f >= 1 { self.downloadProgress[id] = f }
            }
        }
        Task {
            defer {
                pendingDownloads.removeAll { $0.id == id }
                downloadProgress[id] = nil
            }
            do {
                let (tmp, _) = try await URLSession.shared.download(from: url, delegate: progress)
                try? FileManager.default.removeItem(at: dest)
                try FileManager.default.moveItem(at: tmp, to: dest)
                downloads.removeAll { $0.id == e.id }
                downloads.insert(e, at: 0)
            } catch {
                // misslyckades – användaren kan försöka igen
            }
            downloading.remove(e.id)
            save()
        }
    }

    func deleteDownload(_ e: Episode) {
        try? FileManager.default.removeItem(at: Library.fileURL(for: e))
        downloads.removeAll { $0.id == e.id }
        save()
    }

    /// Hur stor den nedladdade filen är (byte)
    func downloadSize(_ e: Episode) -> Int64 {
        let attrs = try? FileManager.default.attributesOfItem(atPath: Library.fileURL(for: e).path)
        return (attrs?[.size] as? NSNumber)?.int64Value ?? 0
    }

    /// Allt nedladdat tillsammans (byte)
    var downloadsTotalSize: Int64 { downloads.reduce(0) { $0 + downloadSize($1) } }

    /// Ledigt utrymme på telefonen (byte)
    var freeSpace: Int64? {
        let v = try? URL(fileURLWithPath: NSHomeDirectory()).resourceValues(forKeys: [.volumeAvailableCapacityForImportantUsageKey])
        return v?.volumeAvailableCapacityForImportantUsage
    }

    func deleteAllDownloads() {
        for e in downloads { try? FileManager.default.removeItem(at: Library.fileURL(for: e)) }
        downloads = []
        save()
    }

    /// Tar bort nedladdningar av avsnitt man redan lyssnat klart på
    func deletePlayedDownloads() {
        for e in downloads where isPlayed(e) { try? FileManager.default.removeItem(at: Library.fileURL(for: e)) }
        downloads.removeAll { isPlayed($0) }
        save()
    }
}

/// En OPML-fil som kan delas (Dela-menyn: spara i Filer, skicka osv.)
struct OPMLDocument: Transferable {
    let xml: String

    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(exportedContentType: .xml) { doc in
            let url = FileManager.default.temporaryDirectory.appendingPathComponent("Eartide-podcasts.opml")
            try Data(doc.xml.utf8).write(to: url, options: .atomic)
            return SentTransferredFile(url)
        }
    }
}

/// Enkel läsare för OPML-filer (poddlistor från andra appar)
final class OPMLParser: NSObject, XMLParserDelegate {
    private var items: [(String, String)] = []

    static func parse(_ data: Data) -> [(String, String)] {
        let delegate = OPMLParser()
        let parser = XMLParser(data: data)
        parser.delegate = delegate
        parser.parse()
        return delegate.items
    }

    func parser(_ parser: XMLParser, didStartElement elementName: String, namespaceURI: String?,
                qualifiedName qName: String?, attributes attributeDict: [String: String] = [:]) {
        guard elementName.lowercased() == "outline" else { return }
        let feed = attributeDict["xmlUrl"] ?? attributeDict["xmlurl"] ?? attributeDict["XMLURL"]
        guard let feed, !feed.isEmpty else { return }
        let title = attributeDict["title"] ?? attributeDict["text"] ?? "Podcast"
        items.append((title, feed))
    }
}

/// Följer hur långt en nedladdning har kommit
final class DownloadProgressDelegate: NSObject, URLSessionTaskDelegate, @unchecked Sendable {
    private let onProgress: (Double) -> Void
    private var observation: NSKeyValueObservation?

    init(onProgress: @escaping (Double) -> Void) {
        self.onProgress = onProgress
    }

    func urlSession(_ session: URLSession, didCreateTask task: URLSessionTask) {
        observation = task.progress.observe(\.fractionCompleted) { [weak self] p, _ in
            self?.onProgress(p.fractionCompleted)
        }
    }
}
