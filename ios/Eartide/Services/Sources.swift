import CryptoKit
import Foundation
import Observation

/// One show in a source file. Everything except an identifier can be missing.
struct SourceShow {
    let key: String
    var id: String?
    var feed: String?
    var title: String?
    var author: String?
    var image: String?
    var description: String?
    var category: String?
    var language: String?
    var audiobook: Bool?
    var episodes: [Episode] = []

    func toPodcast() -> Podcast {
        let host = feed.flatMap { URL(string: $0)?.host() }.map { $0.hasPrefix("www.") ? String($0.dropFirst(4)) : $0 }
        return Podcast(feedURL: key, title: title ?? host ?? "Podcast", author: author ?? "", artworkURL: image, summary: description,
                       category: category, kind: audiobook == true ? "audiobook" : "podcast", language: language)
    }

    /// Puts this show's details on top of a podcast. Only fields that exist here are changed.
    func dress(_ p: Podcast) -> Podcast {
        var n = p
        if let title { n.title = title }
        if let author { n.author = author }
        if let image { n.artworkURL = image }
        if let description { n.summary = description }
        if let category { n.category = category }
        if let language { n.language = language }
        if let audiobook { n.kind = audiobook ? "audiobook" : "podcast" }
        return n
    }
}

struct ParsedSource {
    let type: String
    let name: String
    let author: String?
    let shows: [SourceShow]
    let skipped: Int
}

struct Source: Identifiable {
    /// The link, or "file:..." for a file picked on the device
    let url: String
    var enabled: Bool
    var updatedAt: Date
    var raw: String
    var parsed: ParsedSource
    var error: String?
    var id: String { url }
    var isFile: Bool { url.hasPrefix("file:") }
    var isMetadata: Bool { parsed.type == "metadata" }
}

struct SourceError: LocalizedError {
    let message: String
    init(_ message: String) { self.message = message }
    var errorDescription: String? { message }
}

/// Reads provider and metadata files. The format is described in docs/SOURCES.md.
enum SourceFormat {
    private static let maxShows = 5000

    static func hash(_ s: String) -> String {
        String(Insecure.SHA1.hash(data: Data(s.utf8)).map { String(format: "%02x", $0) }.joined().prefix(12))
    }

    private static func text(_ o: [String: Any], _ names: String...) -> String? {
        for n in names {
            var found: String?
            if let s = o[n] as? String { found = s }
            else if let v = o[n] as? NSNumber, CFGetTypeID(v) != CFBooleanGetTypeID() { found = v.stringValue }
            if let t = found?.trimmingCharacters(in: .whitespacesAndNewlines), !t.isEmpty { return t }
        }
        return nil
    }

    /// Web links only. Links can be relative to the source file.
    private static func link(_ value: String?, _ base: String) -> String? {
        guard let value else { return nil }
        var full = value
        if !value.contains("://") {
            guard base.hasPrefix("http"), let b = URL(string: base), let u = URL(string: value, relativeTo: b) else { return nil }
            full = u.absoluteString
        }
        let l = full.lowercased()
        return l.hasPrefix("https://") || l.hasPrefix("http://") ? full : nil
    }

    private static func date(_ s: String?) -> Date? {
        guard let s else { return nil }
        if let d = try? Date(s, strategy: .iso8601) { return d }
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd"
        return f.date(from: String(s.prefix(10))) ?? FeedParser.parseDate(s)
    }

    static func parse(_ raw: String, url: String) throws -> ParsedSource {
        let clean = raw.hasPrefix("\u{FEFF}") ? String(raw.dropFirst()) : raw
        guard let root = try? JSONSerialization.jsonObject(with: Data(clean.utf8)) else { throw SourceError("The file is not valid JSON.") }
        let head = root as? [String: Any]
        // Also accepts a bare list of shows
        guard let list = (root as? [Any]) ?? (head?["shows"] as? [Any]) ?? (head?["podcasts"] as? [Any]) else {
            throw SourceError("The file has no \"shows\" list.")
        }
        let type = (head?["type"] as? String)?.lowercased() ?? ""
        guard ["", "provider", "metadata"].contains(type) else { throw SourceError("\"type\" must be \"provider\" or \"metadata\".") }
        guard list.count <= maxShows else { throw SourceError("The file has more than \(maxShows) shows.") }
        var shows: [SourceShow] = []
        var seen = Set<String>()
        var skipped = 0
        for item in list {
            var found: SourceShow?
            // A plain link to a feed is enough in a provider
            if let s = item as? String {
                found = link(s.trimmingCharacters(in: .whitespacesAndNewlines), url).map { SourceShow(key: $0, feed: $0) }
            } else if let o = item as? [String: Any] {
                found = show(o, metadata: type == "metadata", url: url)
            }
            guard let found else { skipped += 1; continue }
            if seen.insert(found.key).inserted { shows.append(found) }
        }
        guard !shows.isEmpty else { throw SourceError("No usable shows were found in the file.") }
        let host = url.hasPrefix("http") ? URL(string: url)?.host() : nil
        return ParsedSource(type: type == "metadata" ? type : "provider", name: head.flatMap { text($0, "name", "title") } ?? host ?? "My source",
                            author: head.flatMap { text($0, "author") }, shows: shows, skipped: skipped)
    }

    private static func show(_ o: [String: Any], metadata: Bool, url: String) -> SourceShow? {
        let feed = link(text(o, "feed", "rss", "feedUrl"), url)
        let id = text(o, "id"), title = text(o, "title", "name")
        let kind = text(o, "kind")?.lowercased()
        var s: SourceShow
        if metadata {
            guard let key = feed ?? id.map({ "id:" + $0 }) else { return nil }
            s = SourceShow(key: key)
        } else {
            guard let key = feed ?? (id ?? title.map(hash)).map({ "source:" + hash(url) + ":" + $0 }) else { return nil }
            s = SourceShow(key: key)
        }
        s.id = id
        s.feed = feed
        s.title = title
        s.author = text(o, "author")
        s.image = link(text(o, "image", "artwork", "cover"), url)
        s.description = text(o, "description")
        s.category = text(o, "category")
        s.language = text(o, "language")
        s.audiobook = kind == "audiobook" ? true : (kind == "podcast" ? false : nil)
        if !metadata && feed == nil {
            let parsed = episodes(o["episodes"] as? [Any] ?? [], key: s.key, show: title ?? "Podcast", image: s.image, url: url)
            guard !parsed.isEmpty else { return nil }
            // The app wants the newest episode first. Audiobooks are written from chapter one in the file.
            if s.audiobook == true { s.episodes = parsed.reversed() }
            else if parsed.allSatisfy({ $0.pubDate != nil }) { s.episodes = parsed.sorted { $0.pubDate! > $1.pubDate! } }
            else { s.episodes = parsed }
        }
        return s
    }

    private static func episodes(_ list: [Any], key: String, show: String, image: String?, url: String) -> [Episode] {
        var seen = Set<String>()
        return list.enumerated().compactMap { i, item in
            guard let e = item as? [String: Any], let audio = link(text(e, "audio", "url", "audioUrl"), url) else { return nil }
            let id = key + "#" + (text(e, "id") ?? hash(audio))
            guard seen.insert(id).inserted else { return nil }
            return Episode(id: id, podcastFeed: key, podcastTitle: show, title: text(e, "title", "name") ?? "Episode \(i + 1)",
                           summary: text(e, "description")?.strippedHTML, audioURL: audio, pubDate: date(text(e, "date", "published")),
                           duration: FeedParser.parseDuration(text(e, "duration")), artworkURL: link(text(e, "image"), url) ?? image)
        }
    }
}

/// Sources that the user has added: JSON files that bring podcasts into the app.
/// A provider lists shows, with a feed or with direct audio links. A metadata file improves covers, titles and descriptions.
/// They are stored on the device only and are never sent anywhere.
@MainActor
@Observable
final class Sources {
    static let shared = Sources()
    private static let maxBytes = 8 * 1024 * 1024
    private static let maxAge: TimeInterval = 6 * 3600

    private(set) var list: [Source] = []
    private(set) var isBusy = false
    /// All shows from the providers, with metadata applied
    private(set) var podcasts: [Podcast] = []

    private var metadata: [String: SourceShow] = [:]
    private var provided: [String: SourceShow] = [:]
    private var order: [String] = []
    /// Titles and covers read from the feed, for shows that are only a link in the source file
    private var details: [String: Podcast] = [:]
    @ObservationIgnored private var isFilling = false
    @ObservationIgnored weak var library: Library?

    @ObservationIgnored private let dir: URL = {
        let d = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("sources", isDirectory: true)
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }()
    private var detailsFile: URL { dir.appendingPathComponent("details.cache") }

    private struct Stored: Codable {
        let url: String
        let enabled: Bool
        let updatedAt: Date
        let raw: String
    }

    init() {
        if let d = try? Data(contentsOf: detailsFile), let l = try? JSONDecoder().decode([Podcast].self, from: d) {
            details = Dictionary(l.map { ($0.feedURL, $0) }, uniquingKeysWith: { a, _ in a })
        }
        let files = (try? FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: [.creationDateKey])) ?? []
        let dated = files.filter { $0.pathExtension == "json" }.map { ($0, (try? $0.resourceValues(forKeys: [.creationDateKey]))?.creationDate ?? .distantPast) }
        for (f, _) in dated.sorted(by: { $0.1 < $1.1 }) {
            guard let d = try? Data(contentsOf: f), let s = try? JSONDecoder().decode(Stored.self, from: d),
                  let parsed = try? SourceFormat.parse(s.raw, url: s.url) else { continue }
            list.append(Source(url: s.url, enabled: s.enabled, updatedAt: s.updatedAt, raw: s.raw, parsed: parsed))
        }
        rebuild()
    }

    private func rebuild() {
        var meta: [String: SourceShow] = [:], prov: [String: SourceShow] = [:], keys: [String] = []
        for s in list where s.enabled {
            for show in s.parsed.shows {
                if s.isMetadata {
                    if let f = show.feed?.lowercased(), meta[f] == nil { meta[f] = show }
                    if let id = show.id, meta["id:" + id] == nil { meta["id:" + id] = show }
                } else if prov[show.key] == nil {
                    prov[show.key] = show
                    keys.append(show.key)
                }
            }
        }
        metadata = meta
        provided = prov
        order = keys
        podcasts = keys.compactMap { k in
            guard let show = prov[k] else { return nil }
            return withMetadata(details[k].map { show.dress($0) } ?? show.toPodcast())
        }
    }

    private func fillDetails() async {
        guard !isFilling else { return }
        isFilling = true
        defer { isFilling = false }
        let missing = order.filter { k in
            guard let s = provided[k] else { return false }
            return s.title == nil && s.feed != nil && details[k] == nil
        }
        for start in stride(from: 0, to: missing.count, by: 6) {
            await withTaskGroup(of: (String, Podcast?).self) { group in
                for k in missing[start..<min(start + 6, missing.count)] {
                    group.addTask { (k, try? await FeedParser.fetch(feedURL: k).podcast) }
                }
                for await (k, p) in group where p != nil { details[k] = p }
            }
            if let d = try? JSONEncoder().encode(Array(details.values)) { try? d.write(to: detailsFile, options: .atomic) }
            rebuild()
        }
    }

    func withMetadata(_ p: Podcast) -> Podcast {
        if metadata.isEmpty { return p }
        let show = metadata[p.feedURL.lowercased()] ?? provided[p.feedURL]?.id.flatMap { metadata["id:" + $0] }
        return show?.dress(p) ?? p
    }

    /// Used when a feed has been read: the provider's details first, then the metadata files
    func dress(_ p: Podcast) -> Podcast {
        guard p.catalogID == nil, let own = provided[p.feedURL] else { return withMetadata(p) }
        return withMetadata(own.dress(p))
    }

    /// Shows that have their episodes in the source file have no feed to fetch
    func result(_ key: String) throws -> FeedParser.Result? {
        guard key.hasPrefix("source:") else { return nil }
        guard let show = provided[key] else { throw SourceError("The source for this show is turned off or removed.") }
        let p = withMetadata(show.toPodcast())
        return FeedParser.Result(podcast: p, episodes: show.episodes.map { e in
            var n = e
            n.podcastTitle = p.title
            return n
        })
    }

    private func file(_ url: String) -> URL { dir.appendingPathComponent(SourceFormat.hash(url) + ".json") }

    private func store(_ s: Source) throws {
        let d = try JSONEncoder().encode(Stored(url: s.url, enabled: s.enabled, updatedAt: s.updatedAt, raw: s.raw))
        try d.write(to: file(s.url), options: .atomic)
    }

    /// Fixes common links: adds https and turns a GitHub page into the raw file
    nonisolated static func normalize(_ input: String) -> String {
        var s = input.trimmingCharacters(in: .whitespacesAndNewlines)
        if !s.lowercased().hasPrefix("http") { s = "https://" + s }
        if let m = s.wholeMatch(of: /https?:\/\/github\.com\/([^\/]+)\/([^\/]+)\/(?:blob|raw)\/([^?]+).*/) {
            s = "https://raw.githubusercontent.com/\(m.1)/\(m.2)/\(m.3)"
        }
        return s
    }

    private func download(_ link: String) async throws -> String {
        guard let url = URL(string: link) else { throw SourceError("That is not a link.") }
        var req = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 20)
        req.setValue("application/json, text/plain, */*", forHTTPHeaderField: "Accept")
        let data: Data, response: URLResponse
        do { (data, response) = try await URLSession.shared.data(for: req) }
        catch let e as URLError where e.code == .cannotFindHost { throw SourceError("Can't find that address. Check the link and your connection.") }
        catch { throw SourceError("Can't reach the link. Check your connection.") }
        let status = (response as? HTTPURLResponse)?.statusCode ?? 0
        if status == 404 { throw SourceError("The file was not found (404). Check the link.") }
        guard (200..<300).contains(status) else { throw SourceError("The server answered with an error (\(status)).") }
        return try decode(data)
    }

    private func decode(_ data: Data) throws -> String {
        guard data.count <= Self.maxBytes else { throw SourceError("The file is too big (more than 8 MB).") }
        return String(decoding: data, as: UTF8.self)
    }

    @discardableResult
    func addLink(_ input: String) async throws -> Source {
        let url = Self.normalize(input)
        if list.contains(where: { $0.url.lowercased() == url.lowercased() }) { throw SourceError("You have already added this source.") }
        isBusy = true
        defer { isBusy = false }
        return try put(url, try await download(url))
    }

    @discardableResult
    func addFile(_ data: Data) throws -> Source {
        let raw = try decode(data)
        let url = "file:" + SourceFormat.hash(raw)
        if list.contains(where: { $0.url == url }) { throw SourceError("You have already added this source.") }
        return try put(url, raw)
    }

    private func put(_ url: String, _ raw: String) throws -> Source {
        let s = Source(url: url, enabled: true, updatedAt: Date(), raw: raw, parsed: try SourceFormat.parse(raw, url: url))
        try store(s)
        list.append(s)
        rebuild()
        library?.applySources()
        Task { await fillDetails() }
        return s
    }

    func setEnabled(_ s: Source, _ on: Bool) {
        guard let i = list.firstIndex(where: { $0.url == s.url }) else { return }
        list[i].enabled = on
        try? store(list[i])
        changed(s)
    }

    func remove(_ s: Source) {
        list.removeAll { $0.url == s.url }
        try? FileManager.default.removeItem(at: file(s.url))
        changed(s)
    }

    /// Podcasts you follow get their own titles and covers back when a metadata file goes away
    private func changed(_ s: Source) {
        rebuild()
        Task {
            if s.isMetadata { await library?.reloadDetails() }
            library?.applySources()
            await fillDetails()
        }
    }

    /// Fetches the links again. Returns how many that failed.
    @discardableResult
    func refresh(force: Bool = false) async -> Int {
        guard !isBusy else { return 0 }
        let due = list.filter { !$0.isFile && $0.enabled && (force || Date().timeIntervalSince($0.updatedAt) > Self.maxAge) }
        var failed = 0
        if !due.isEmpty {
            isBusy = true
            for s in due {
                do {
                    let raw = try await download(s.url)
                    let parsed = try SourceFormat.parse(raw, url: s.url)
                    // The user may have removed it while it was loading
                    guard let i = list.firstIndex(where: { $0.url == s.url }) else { continue }
                    list[i].raw = raw
                    list[i].parsed = parsed
                    list[i].updatedAt = Date()
                    list[i].error = nil
                    try? store(list[i])
                } catch {
                    failed += 1
                    if let i = list.firstIndex(where: { $0.url == s.url }) { list[i].error = error.localizedDescription }
                }
            }
            isBusy = false
            rebuild()
            library?.applySources()
        }
        await fillDetails()
        return failed
    }
}
