import CryptoKit
import Foundation
import Observation

/// One show in a source file. Everything except an identifier can be missing.
struct SourceShow: Codable {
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
    /// A web page about the show, from a search source
    var link: String?
    /// The only sound is a short sample
    var isSample = false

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
    /// Set when the source asks another service instead of listing shows
    var service: SourceService?

    /// "3 shows" or "Search and 8 lists"
    var contents: String {
        guard let service else { return shows.count == 1 ? "1 show" : "\(shows.count) shows" }
        if service.search?.sound == true { return "Audio search" }
        let n = service.sections.count
        if service.search == nil { return n == 1 ? "1 list" : "\(n) lists" }
        return n == 0 ? "Search" : "Search and " + (n == 1 ? "1 list" : "\(n) lists")
    }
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
        // The second try allows comments and commas at the end of lists, which people often leave in files they write by hand
        guard let root = (try? JSONSerialization.jsonObject(with: Data(clean.utf8))) ?? (try? JSONSerialization.jsonObject(with: Data(clean.utf8), options: .json5Allowed)) else { throw SourceError("The file is not valid JSON.") }
        let head = root as? [String: Any]
        let host = url.hasPrefix("http") ? URL(string: url)?.host() : nil
        if let head {
            if ["torrent", "magnet", "usenet", "nzb"].contains((head["type"] as? String)?.lowercased() ?? "") {
                throw SourceError(ServiceFormat.noTorrents)
            }
            if !(head["shows"] is [Any]), ServiceFormat.isService(head) {
                return ParsedSource(type: "service", name: text(head, "name", "title") ?? host ?? "My source", author: text(head, "author"),
                                    shows: [], skipped: 0, service: try ServiceFormat.parse(head))
            }
        }
        // Also accepts a bare list of shows
        guard let list = (root as? [Any]) ?? (head?["shows"] as? [Any]) ?? (head?["podcasts"] as? [Any]) else {
            throw SourceError("The file has no \"shows\", \"search\", \"discover\" or \"request\".")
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
/// A search source asks another service, so what you search for is sent there.
/// Sources are stored on the device only.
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

    struct Row: Identifiable {
        let id: String
        let title: String
        let podcasts: [Podcast]
    }
    private struct Loaded: Codable {
        let at: Date
        let keys: [String]
    }
    private struct Saved: Codable {
        let rows: [String: Loaded]
        let items: [SourceShow]
    }
    /// What the services have answered: every list, and the details of every title in them
    private var loaded: [String: Loaded] = [:]
    private var items: [String: SourceShow] = [:]
    @ObservationIgnored private var calls: [String: [Date]] = [:]
    private(set) var isLoadingRows = false
    private var keyChanges = 0
    private var itemsFile: URL { dir.appendingPathComponent("items.cache") }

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
        if let d = try? Data(contentsOf: itemsFile), let saved = try? JSONDecoder().decode(Saved.self, from: d) {
            loaded = saved.rows
            items = Dictionary(saved.items.map { ($0.key, $0) }, uniquingKeysWith: { a, _ in a })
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

    // MARK: Search sources

    var hasSearch: Bool { list.contains { $0.enabled && $0.parsed.service?.search != nil } }

    /// The lists from search sources, with podcasts or audiobooks
    func rows(books: Bool) -> [Row] {
        list.filter(\.enabled).flatMap { s in
            (s.parsed.service?.sections ?? []).compactMap { sec -> Row? in
                let id = s.url + "#" + sec.id
                let pods = (loaded[id]?.keys ?? []).compactMap { items[$0]?.toPodcast() }.filter { $0.isAudiobook == books }.map { withMetadata($0) }
                return pods.isEmpty ? nil : Row(id: id, title: sec.title, podcasts: pods)
            }
        }
    }

    /// The web page for a title that this app can't play in full
    func page(_ key: String) -> URL? { items[key]?.link.flatMap { URL(string: $0) } }
    func isSample(_ key: String) -> Bool { items[key]?.isSample == true }

    /// A title where the source has the whole sound
    struct Copy: Identifiable {
        let podcast: Podcast
        let score: Int
        var id: String { podcast.feedURL }
    }

    func hasWholeSound(_ key: String) -> Bool {
        guard key.hasPrefix("item:") else { return true }
        guard let i = items[key] else { return false }
        return !i.episodes.isEmpty && !i.isSample
    }

    /// The sources that can be asked for the whole sound of a title, except the one it came from
    func copySources(_ key: String) -> [Source] {
        list.filter { s in
            s.enabled && !s.isMetadata && (s.parsed.service == nil || s.parsed.service?.search != nil)
                && !key.hasPrefix("item:" + SourceFormat.hash(s.url) + ":")
        }
    }

    /// The same title in another source, best match first
    func copies(_ s: Source, _ p: Podcast) async throws -> [Copy] {
        var shows = s.parsed.shows
        if let call = s.parsed.service?.search {
            let code = p.feedURL.split(separator: ":").last.map(String.init) ?? ""
            shows = try await ask(s, call, Ask(query: BookMatch.query(p.title), author: p.author,
                                               isbn: code.wholeMatch(of: /(97[89])?[0-9]{9}[0-9Xx]/) != nil ? code : "",
                                               asin: code.wholeMatch(of: /B0[A-Z0-9]{8}/) != nil ? code : ""))
            remember(shows)
        }
        let whole = shows.filter { $0.feed != nil || (!$0.episodes.isEmpty && !$0.isSample) }
        let pods = whole.map { withMetadata($0.toPodcast()) }.filter { $0.isAudiobook == p.isAudiobook }
        let scored = pods.map { Copy(podcast: $0, score: BookMatch.best(p.title, p.author, $0.title, $0.author)) }
        return Array(scored.filter { $0.score > 0 }.sorted { $0.score > $1.score }.prefix(6))
    }

    /// True until the user has added the key that the service wants
    func lacksKey(_ s: Source) -> Bool {
        _ = keyChanges
        guard let v = s.parsed.service, v.needsKey else { return false }
        return v.hosts.contains { SourceKeys.get(s.url, $0) == nil }
    }

    func setKey(_ s: Source, _ key: String) throws {
        let key = key.trimmingCharacters(in: .whitespacesAndNewlines)
        let hosts = s.parsed.service?.hosts ?? []
        SourceKeys.removeAll(s.url)
        defer { keyChanges += 1 }
        for h in hosts { try SourceKeys.set(s.url, h, key) }
        if let i = list.firstIndex(where: { $0.url == s.url }) { list[i].error = nil }
        Task { await loadRows(force: true) }
    }

    /// Keeps to the number of questions per minute that the source asks for
    private func ask(_ s: Source, _ call: ServiceCall, _ ask: Ask) async throws -> [SourceShow] {
        guard let service = s.parsed.service, call.canAsk(ask) else { return [] }
        var key = ""
        if service.needsKey {
            guard let k = SourceKeys.get(s.url, call.host) else { throw SourceError("Needs your own key. Add it in Settings > Sources.") }
            key = k
        }
        while true {
            let recent = (calls[s.url] ?? []).filter { Date().timeIntervalSince($0) < 60 }
            calls[s.url] = recent
            guard recent.count >= service.perMinute, let first = recent.first else { break }
            try await Task.sleep(for: .seconds(max(0.5, 60 - Date().timeIntervalSince(first))))
        }
        calls[s.url, default: []].append(Date())
        guard let url = URL(string: call.address(ask, key: key)) else { throw SourceError("That is not a link.") }
        var req = URLRequest(url: url, timeoutInterval: call.timeout)
        req.httpMethod = call.method
        req.httpBody = call.payload(ask, key: key).map { Data($0.utf8) }
        call.headers(service.auth, key: key, ask: ask).forEach { req.setValue($1, forHTTPHeaderField: $0) }
        var (data, response) = try await URLSession.shared.data(for: req)
        if (response as? HTTPURLResponse)?.statusCode == 429 {
            try await Task.sleep(for: .seconds(service.retry))
            (data, response) = try await URLSession.shared.data(for: req)
        }
        let status = (response as? HTTPURLResponse)?.statusCode ?? 0
        // Some services answer "not found" when a search has no results
        if status == 404 && !ask.query.isEmpty { return [] }
        guard (200..<300).contains(status) else { throw SourceError("error \(status)") }
        guard data.count <= Self.maxBytes else { throw SourceError("The answer is too big.") }
        let answer = data
        return try await Task.detached { try ServiceFormat.shows(answer, call: call, sourceURL: s.url) }.value
    }

    private func remember(_ shows: [SourceShow]) {
        for s in shows where s.feed == nil || items[s.key] == nil { items[s.key] = s }
    }

    /// Loads the lists that are missing or older than twelve hours
    func loadRows(force: Bool = false) async {
        guard !isLoadingRows else { return }
        isLoadingRows = true
        defer { isLoadingRows = false }
        for s in list where s.enabled && !lacksKey(s) {
            let due = (s.parsed.service?.sections ?? []).filter { force || Date().timeIntervalSince(loaded[s.url + "#" + $0.id]?.at ?? .distantPast) > 12 * 3600 }
            guard !due.isEmpty else { continue }
            var failure: String?
            for sec in due {
                do {
                    let shows = try await ask(s, sec.call, Ask(query: ""))
                    remember(shows)
                    loaded[s.url + "#" + sec.id] = Loaded(at: Date(), keys: shows.map(\.key))
                } catch {
                    if Task.isCancelled { return }
                    failure = "Some lists could not be loaded (\((error as? SourceError)?.message ?? "no answer"))."
                }
            }
            let all = s.parsed.service?.sections ?? []
            let empty = all.filter { loaded[s.url + "#" + $0.id]?.keys.isEmpty == true }.count
            if failure == nil && empty > 0 { failure = "The service has no titles for \(empty) of \(all.count) lists." }
            if let i = list.firstIndex(where: { $0.url == s.url }) { list[i].error = failure }
            saveItems()
        }
    }

    /// Asks every search source. A source that does not answer is left out.
    func search(_ query: String, books: Bool) async -> [Row] {
        var out: [Row] = []
        for s in list where s.enabled {
            guard let call = s.parsed.service?.search, let shows = try? await ask(s, call, Ask(query: query)) else { continue }
            remember(shows)
            let pods = shows.map { withMetadata($0.toPodcast()) }.filter { $0.isAudiobook == books }
            if !pods.isEmpty { out.append(Row(id: s.url, title: s.parsed.name, podcasts: pods)) }
        }
        return out
    }

    /// Keeps titles that are in a list or in the library, so they open without internet
    private func saveItems() {
        var keep = Set(loaded.values.flatMap(\.keys))
        library?.subscriptions.forEach { keep.insert($0.feedURL) }
        library?.history.forEach { keep.insert($0.podcastFeed) }
        let saved = Saved(rows: loaded, items: items.values.filter { keep.contains($0.key) })
        let file = itemsFile
        Task.detached(priority: .utility) { if let d = try? JSONEncoder().encode(saved) { try? d.write(to: file, options: .atomic) } }
    }

    /// Followed from a search: saved at once
    func keep(_ key: String) { if items[key] != nil { saveItems() } }

    /// Shows that have their episodes in the source file have no feed to fetch
    func result(_ key: String) throws -> FeedParser.Result? {
        guard key.hasPrefix("source:") || key.hasPrefix("item:") else { return nil }
        guard let show = key.hasPrefix("item:") ? items[key] : provided[key] else { throw SourceError("The source for this show is turned off or removed.") }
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
        // Someone pasted the file itself
        if let c = input.trimmingCharacters(in: .whitespacesAndNewlines).first, c == "{" || c == "[" { return try addFile(Data(input.utf8)) }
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
        Task {
            await fillDetails()
            await loadRows()
        }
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
        loaded = loaded.filter { !$0.key.hasPrefix(s.url + "#") }
        try? FileManager.default.removeItem(at: file(s.url))
        SourceKeys.removeAll(s.url)
        changed(s)
    }

    /// Podcasts you follow get their own titles and covers back when a metadata file goes away
    private func changed(_ s: Source) {
        rebuild()
        Task {
            if s.isMetadata { await library?.reloadDetails() }
            library?.applySources()
            await fillDetails()
            await loadRows()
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
