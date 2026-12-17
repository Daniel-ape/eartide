import Foundation

/// A source that asks another service for its shows: a recipe with web addresses, and which fields to read in the answers.
/// `search` is used when someone searches, and every `discover` section becomes a row of covers.
struct SourceService {
    let search: ServiceCall?
    let sections: [ServiceSection]
    let perMinute: Int
    let retry: Double
    var auth: ServiceAuth?

    private var all: [ServiceCall] { (search.map { [$0] } ?? []) + sections.map(\.call) }
    /// The user has to add a key of their own
    var needsKey: Bool { auth?.userProvided == true || all.contains { $0.hasKeyHole } }
    /// A key belongs to these addresses, and is never sent to another one
    var hosts: [String] { Array(Set(all.map(\.host))).sorted() }
}

/// How the service wants the key
struct ServiceAuth: Sendable {
    let type: String
    let header: String
    let userProvided: Bool
}

/// What a source is asked for. A normal search only has the words.
struct Ask: Sendable {
    let query: String
    var author = ""
    var isbn = ""
    var asin = ""
}

struct ServiceSection: Identifiable {
    let id: String
    let title: String
    let call: ServiceCall
}

struct ServiceCall: Sendable {
    let url: String
    let method: String
    let headers: [String: String]
    let body: String?
    let timeout: Double
    let resultsPath: String
    let mapping: [String: String]
    /// true = audiobooks, false = podcasts, nil = decided for every result
    let audiobook: Bool?
    /// true = `url` in the mapping is the sound itself, not a web page
    var sound = false
    var firstPage = 1

    var host: String { URL(string: address(""))?.host()?.lowercased() ?? "" }
    private var templates: [String] { [url, body ?? ""] }
    var hasKeyHole: Bool { (templates + headers.values).contains { ServiceFormat.asksFor($0, "user_api_key") } }

    /// False when the recipe only asks for an ISBN or ASIN and the title has none
    func canAsk(_ ask: Ask) -> Bool {
        func has(_ name: String) -> Bool { templates.contains { ServiceFormat.asksFor($0, name) } }
        if ServiceFormat.words.contains(where: has) { return true }
        if has("isbn") && !ask.isbn.isEmpty || has("asin") && !ask.asin.isEmpty { return true }
        return !has("isbn") && !has("asin")
    }

    /// The address with the search words in place
    func address(_ query: String) -> String { address(Ask(query: query)) }
    func address(_ ask: Ask, key: String = "") -> String {
        var ok = CharacterSet.alphanumerics.intersection(CharacterSet(charactersIn: Unicode.Scalar(0)..<Unicode.Scalar(128)))
        ok.insert(charactersIn: "-_.* ")
        return ServiceFormat.ascii(ServiceFormat.fill(url, ask, key: key, page: firstPage) {
            ($0.addingPercentEncoding(withAllowedCharacters: ok) ?? $0).replacingOccurrences(of: " ", with: "+")
        })
    }

    func payload(_ ask: Ask, key: String = "") -> String? {
        guard let body else { return nil }
        return ServiceFormat.fill(body, ask, key: key, page: firstPage) { s in
            (try? JSONEncoder().encode([s])).map { String(String(decoding: $0, as: UTF8.self).dropFirst(2).dropLast(2)) } ?? ""
        }
    }

    /// The headers, with the key where the service wants it
    func headers(_ auth: ServiceAuth?, key: String, ask: Ask = Ask(query: "")) -> [String: String] {
        var out = headers.mapValues { ServiceFormat.fill($0, ask, key: key, page: firstPage) { $0 } }
        if let auth, !key.isEmpty, !hasKeyHole {
            switch auth.type {
            case "bearer": out[auth.header] = "Bearer " + key
            case "basic": out[auth.header] = "Basic " + Data(key.utf8).base64EncodedString()
            default: out[auth.header] = key
            }
        }
        return out
    }
}

/// Reads the recipe, and the answers from the service. The format is described in docs/SOURCES.md.
enum ServiceFormat {
    static func isService(_ o: [String: Any]) -> Bool { o["search"] is [String: Any] || o["discover"] != nil || isSound(o) }

    /// A Pageturner download source: one `request`, and the answers have links to the sound
    private static func isSound(_ o: [String: Any]) -> Bool { o["request"] is [String: Any] }

    static let words = ["query", "search", "searchterm", "term", "q", "keyword", "title"]
    static let noTorrents = "Eartide can't use torrent sources. Sources with direct links work."

    static func asksFor(_ template: String, _ name: String) -> Bool {
        template.matches(of: /\{\{?\s*([A-Za-z_]+)\s*\}?\}/).contains { $0.1.lowercased() == name }
    }

    /// Everything is filled in at once, so that a title with {words} in it can't change the address
    static func fill(_ template: String, _ ask: Ask, key: String, page: Int, write: (String) -> String) -> String {
        template.replacing(/\{\{?\s*([A-Za-z_]+)\s*\}?\}/) { m -> String in
            let name = m.1.lowercased()
            if words.contains(name) { return write(ask.query) }
            switch name {
            case "author": return write(ask.author)
            case "isbn": return write(ask.isbn)
            case "asin": return write(ask.asin)
            case "user_api_key": return write(key)
            case "narrator", "year", "series", "series_position": return ""
            case "page": return String(page)
            case "offset": return "0"
            case "limit": return "25"
            default: return String(m.0)
            }
        }
    }

    /// Files that can't be played
    private static func isNotSound(_ s: String) -> Bool {
        s.range(of: #"(^|\.)(zip|rar|7z|tar|gz|epub|pdf|mobi|azw3?|torrent|nzb)([?#].*)?$"#, options: [.regularExpression, .caseInsensitive]) != nil
    }

    /// Letters such as å in an address have to be written as %C3%A5
    static func ascii(_ url: String) -> String {
        url.utf8.map { b in
            (33...126).contains(b) && !#""<>\^`{|}"#.utf8.contains(b) ? String(UnicodeScalar(b)) : String(format: "%%%02X", b)
        }.joined()
    }

    private static func kind(_ value: Any?) -> Bool? {
        switch (value as? String)?.lowercased() {
        case "audiobook", "audiobooks", "book": return true
        case "podcast", "podcasts": return false
        default: return nil
        }
    }

    private static func strings(_ o: Any?) -> [(String, String)] {
        ((o as? [String: Any]) ?? [:]).compactMap { k, v in
            if let s = v as? String { return (k, s) }
            if let n = v as? NSNumber { return (k, CFGetTypeID(n) == CFBooleanGetTypeID() ? (n.boolValue ? "true" : "false") : n.stringValue) }
            return nil
        }.sorted { $0.0 < $1.0 }
    }

    /// `search` is the answer that a list without one of its own reads in the same way
    private static func call(_ any: Any?, _ fallback: Bool?, search: [String: Any]? = nil, sound: Bool = false) throws -> ServiceCall? {
        guard let o = any as? [String: Any], let req = o["request"] as? [String: Any] else { return nil }
        let res = o["response"] as? [String: Any] ?? search ?? [:]
        let type = (res["type"] as? String)?.lowercased() ?? ""
        guard type.isEmpty || type == "json" else { throw SourceError("This source reads \"\(type)\" answers. Eartide can only read \"json\".") }
        var url = (req["url"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        guard url.lowercased().hasPrefix("https://") || url.lowercased().hasPrefix("http://") else { return nil }
        for (k, v) in strings(req["params"] ?? req["query"]) {
            url += (url.contains("?") ? "&" : "?") + k + "="
            url += v.contains("{") ? v : (v.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? v)
        }
        var body = req["body"] as? String
        if body == nil, let b = req["body"], JSONSerialization.isValidJSONObject(b), let d = try? JSONSerialization.data(withJSONObject: b) {
            body = String(decoding: d, as: UTF8.self)
        }
        if body?.isEmpty == true { body = nil }
        var headers = Dictionary(strings(req["headers"]), uniquingKeysWith: { a, _ in a })
        if !headers.keys.contains(where: { $0.lowercased() == "accept" }) { headers["Accept"] = "application/json" }
        if body != nil, !headers.keys.contains(where: { $0.lowercased() == "content-type" }) { headers["Content-Type"] = "application/json" }
        let ms = (req["timeout"] as? NSNumber)?.doubleValue ?? (sound ? 30000 : 15000)
        return ServiceCall(url: url, method: (req["method"] as? String)?.uppercased() == "POST" ? "POST" : "GET", headers: headers, body: body,
                           timeout: min(120, max(3, ms / 1000)), resultsPath: res["resultsPath"] as? String ?? res["results"] as? String ?? "",
                           mapping: Dictionary(strings(res["mapping"] ?? search?["mapping"]), uniquingKeysWith: { a, _ in a }), audiobook: kind(o["kind"]) ?? fallback,
                           sound: sound, firstPage: ((o["pagination"] as? [String: Any])?["startAt"] as? NSNumber)?.intValue ?? 1)
    }

    private static func auth(_ any: Any?) -> ServiceAuth? {
        guard let o = any as? [String: Any] else { return nil }
        let type: String
        switch (o["type"] as? String)?.lowercased() {
        case "bearer": type = "bearer"
        case "basic": type = "basic"
        case "apikey", "api_key", "api-key", "header": type = "apikey"
        default: return nil
        }
        let header = (o["headerName"] as? String ?? "").trimmingCharacters(in: .whitespaces)
        let fine = header.wholeMatch(of: /[A-Za-z0-9_\-]+/) != nil
        return ServiceAuth(type: type, header: fine ? header : type == "apikey" ? "X-API-Key" : "Authorization", userProvided: o["userProvided"] as? Bool ?? true)
    }

    private static func parseSound(_ o: [String: Any]) throws -> SourceService {
        guard let c = try call(o, kind(o["kind"]) ?? true, sound: true) else { throw SourceError("The file has no web address to ask.") }
        guard ["url", "audio", "audioUrl", "streamUrl", "downloadUrl", "feed", "rss", "feedUrl"].contains(where: { c.mapping[$0]?.isEmpty == false }) else {
            let torrent = c.mapping.keys.contains { ["magneturl", "magnet", "infohash"].contains($0.lowercased()) }
            throw SourceError(torrent ? noTorrents : "The mapping has no \"url\" to the sound.")
        }
        return service(o, c, [])
    }

    private static func service(_ o: [String: Any], _ search: ServiceCall?, _ sections: [ServiceSection]) -> SourceService {
        let rate = o["rateLimit"] as? [String: Any]
        return SourceService(search: search, sections: sections,
                             perMinute: min(120, max(1, (rate?["requestsPerMinute"] as? NSNumber)?.intValue ?? 30)),
                             retry: min(30, max(0.5, ((rate?["retryAfterMs"] as? NSNumber)?.doubleValue ?? 3000) / 1000)), auth: auth(o["auth"]))
    }

    static func parse(_ o: [String: Any]) throws -> SourceService {
        if !(o["search"] is [String: Any]) && o["discover"] == nil { return try parseSound(o) }
        let answer = (o["search"] as? [String: Any])?["response"] as? [String: Any]
        let can = o["capabilities"] as? [String: Any]
        let fallback = kind(o["kind"])
        let search = can?["search"] as? Bool == false ? nil : try call(o["search"], fallback)
        let list = (o["discover"] as? [Any]) ?? ((o["discover"] as? [String: Any])?["sections"] as? [Any]) ?? []
        var seen = Set<String>()
        var sections: [ServiceSection] = []
        if can?["discover"] as? Bool != false {
            for (i, item) in list.enumerated() {
                guard let s = item as? [String: Any], let c = try call(s, fallback, search: answer) else { continue }
                let title = (s["title"] as? String) ?? (s["name"] as? String) ?? ""
                let id = (s["id"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? "\(i)"
                if seen.insert(id).inserted { sections.append(ServiceSection(id: id, title: title.isEmpty ? "List \(i + 1)" : title, call: c)) }
            }
        }
        guard search != nil || !sections.isEmpty else { throw SourceError("The file has no search or lists that Eartide can use.") }
        return service(o, search, Array(sections.prefix(40)))
    }

    /// Follows a path such as "data.items[0].name"
    static func find(_ root: Any?, _ path: String) -> Any? {
        var p = path.trimmingCharacters(in: .whitespaces)
        if p.hasPrefix("$") { p.removeFirst() }
        var at = root
        for step in p.replacingOccurrences(of: "[", with: ".").replacingOccurrences(of: "]", with: "").split(separator: ".").map(String.init) where step != "*" {
            if let o = at as? [String: Any] { at = o[step] }
            else if let a = at as? [Any] {
                if let i = Int(step) { at = a.indices.contains(i) ? a[i] : nil } else { at = (a.first as? [String: Any])?[step] }
            } else { return nil }
        }
        return at is NSNull ? nil : at
    }

    private static func plain(_ v: Any?) -> String? {
        var s: String?
        if let t = v as? String { s = t }
        else if let n = v as? NSNumber { s = CFGetTypeID(n) == CFBooleanGetTypeID() ? nil : n.stringValue }
        else if let a = v as? [Any] { s = a.compactMap { plain($0) }.prefix(4).joined(separator: ", ") }
        else if let o = v as? [String: Any] { s = ["name", "title", "label", "url", "value"].lazy.compactMap { plain(o[$0]) }.first }
        s = s?.trimmingCharacters(in: .whitespacesAndNewlines)
        return s?.isEmpty == false ? s : nil
    }

    private static func read(_ item: [String: Any], _ path: String?) -> String? {
        guard let path, !path.isEmpty else { return nil }
        guard path.contains("{") else { return plain(find(item, path)) }
        // "https://example.com/{id}.jpg"
        var out = path
        while let r = out.range(of: #"\{\{?\s*[A-Za-z0-9_.\[\]$]+\s*\}?\}"#, options: .regularExpression) {
            guard let v = plain(find(item, out[r].trimmingCharacters(in: CharacterSet(charactersIn: "{} ")))) else { return nil }
            out.replaceSubrange(r, with: v.replacingOccurrences(of: "{", with: ""))
        }
        return out.isEmpty ? nil : out
    }

    private static func web(_ s: String?, _ base: String) -> String? {
        guard let s else { return nil }
        let full = s.hasPrefix("//") ? "https:" + s : (s.contains("://") ? s : URL(string: s, relativeTo: URL(string: ascii(fill(base, Ask(query: ""), key: "", page: 1) { $0 })))?.absoluteString ?? "")
        return full.lowercased().hasPrefix("http://") || full.lowercased().hasPrefix("https://") ? full : nil
    }

    /// Apple sends small covers, but has the same picture in other sizes
    private static func bigCover(_ url: String?) -> String? {
        guard let url, url.contains("mzstatic.com") else { return url }
        return url.replacingOccurrences(of: #"/\d+x\d+(bb|cc)?([-.])"#, with: "/600x600bb$2", options: .regularExpression)
    }

    /// The shows in an answer. Results with a feed are normal podcasts, the others get a page with what is known about them.
    static func shows(_ data: Data, call: ServiceCall, sourceURL: String) throws -> [SourceShow] {
        guard let root = try? JSONSerialization.jsonObject(with: data, options: .fragmentsAllowed) else { throw SourceError("The answer was not JSON.") }
        let found = call.resultsPath.isEmpty ? root : find(root, call.resultsPath)
        guard let list = found as? [Any] ?? (found as? [String: Any])?.values.lazy.compactMap({ $0 as? [Any] }).first else { return [] }
        var seen = Set<String>()
        return list.prefix(200).compactMap { any in
            guard let item = any as? [String: Any] else { return nil }
            func pick(_ names: String...) -> String? { names.lazy.compactMap { read(item, call.mapping[$0]) }.first }
            guard let title = pick("title", "name") else { return nil }
            let author = pick("author", "authors", "artist")
            // Fields that Apple's services always have, also when the file does not mention them
            let feed = web(pick("feed", "rss", "feedUrl") ?? plain(item["feedUrl"]), call.url)
            let direct = pick("audio", "audioUrl") ?? (call.sound ? pick("streamUrl", "downloadUrl", "url") : nil)
            let audio = feed == nil ? web(direct, call.url) : nil
            // Only what can be played: no archives, books to read or torrents
            if call.sound && feed == nil {
                guard let audio, !isNotSound(audio), !isNotSound(pick("format") ?? "") else { return nil }
            }
            let sample = feed == nil && audio == nil ? web(pick("sample", "preview", "previewUrl") ?? plain(item["previewUrl"]), call.url) : nil
            let id = pick("id", "isbn", "asin") ?? SourceFormat.hash(title + "|" + (author ?? "") + (call.sound ? "|" + (audio ?? "null") : ""))
            let key = feed ?? "item:" + SourceFormat.hash(sourceURL) + ":" + id
            guard seen.insert(key).inserted else { return nil }
            let cover = bigCover(web(pick("cover", "image", "artwork"), call.url))
            let year = pick("publishedYear", "year", "releaseDate").flatMap { y in y.range(of: #"\d{4}"#, options: .regularExpression).map { String(y[$0]) } }
            let series = pick("seriesName").map { $0 + (pick("seriesPosition").map { " " + $0 } ?? "") }
            let rating = pick("rating").flatMap(Double.init).flatMap { $0 > 0 ? String(format: "rated %.1f of 5", $0) : nil }
            let extra = [pick("narrator", "narrators").map { "Read by " + $0 }, series, pick("publisher"), year, rating].compactMap { $0 }.joined(separator: ", ")
            let text = [pick("subtitle"), pick("description", "summary")?.strippedHTML, extra].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: "\n\n")
            let genre = pick("genres", "genre", "category", "categories")?.split(separator: ",").first.map { $0.trimmingCharacters(in: .whitespaces) }
            var s = SourceShow(key: key, id: id, feed: feed, title: title, author: author, image: cover, description: text.isEmpty ? nil : text, category: genre,
                               language: pick("language"), audiobook: kind(pick("kind")) ?? call.audiobook ?? kind(item["wrapperType"]) ?? (feed == nil))
            s.link = web(pick("link", "webUrl") ?? (call.sound ? nil : pick("url")) ?? plain(item["collectionViewUrl"]) ?? plain(item["trackViewUrl"]), call.url)
            s.isSample = sample != nil
            let minutes = call.mapping["durationUnit"]?.lowercased().hasPrefix("min") == true
            if let sound = audio ?? sample {
                s.episodes = [Episode(id: key + "#" + SourceFormat.hash(sound), podcastFeed: key, podcastTitle: title, title: audio != nil ? title : "Sample", summary: nil,
                                      audioURL: sound, pubDate: nil, duration: audio != nil ? FeedParser.parseDuration(pick("duration")).map { minutes ? $0 * 60 : $0 } : nil, artworkURL: cover)]
            }
            return s
        }
    }
}
