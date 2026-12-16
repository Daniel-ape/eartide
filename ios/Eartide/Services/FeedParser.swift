import Foundation

/// Läser ett podcast-RSS-flöde och gör om det till Podcast + Episode.
final class FeedParser: NSObject, XMLParserDelegate {
    struct Result {
        var podcast: Podcast
        var episodes: [Episode]
        /// Flödet ser ut som en ljudbok (se `looksLikeAudiobook`)
        var isAudiobook: Bool { podcast.isAudiobook }
    }

    private let feedURL: String
    private var channelTitle = ""
    private var channelAuthor = ""
    private var channelImage: String?
    private var channelSummary = ""
    private var channelCategory: String?
    private var channelCategories: [String] = []
    private var channelType = ""
    private var channelLink = ""
    private var channelGenerator = ""
    private var episodes: [Episode] = []

    private var inItem = false
    private var inImageTag = false
    private var text = ""
    private var item: [String: String] = [:]
    private var itemImage: String?
    private var itemEnclosure: String?

    init(feedURL: String) {
        self.feedURL = feedURL
    }

    static func normalize(_ input: String) -> String {
        var s = input.trimmingCharacters(in: .whitespacesAndNewlines)
        if s.lowercased().hasPrefix("feed://") { s = "https://" + String(s.dropFirst(7)) }
        if s.lowercased().hasPrefix("itpc://") || s.lowercased().hasPrefix("pcast://") {
            if let r = s.range(of: "://") { s = "https://" + String(s[r.upperBound...]) }
        }
        if !s.lowercased().hasPrefix("http") { s = "https://" + s }
        return s
    }

    static func fetch(feedURL: String, timeout: TimeInterval = 30) async throws -> Result {
        // Shows with their episodes in a source file have no feed to fetch
        if let r = try await Sources.shared.result(feedURL) { return r }
        guard let url = URL(string: feedURL) else { throw URLError(.badURL) }
        var req = URLRequest(url: url)
        req.setValue("Eartide/1.0 (iPhone; podcast app)", forHTTPHeaderField: "User-Agent")
        req.timeoutInterval = timeout
        let (data, _) = try await URLSession.shared.data(for: req)
        return try FeedParser(feedURL: feedURL).parse(data)
    }

    func parse(_ data: Data) throws -> Result {
        let parser = XMLParser(data: data)
        parser.delegate = self
        let ok = parser.parse()
        if !ok && episodes.isEmpty {
            throw parser.parserError ?? URLError(.cannotParseResponse)
        }
        if channelTitle.isEmpty && episodes.isEmpty {
            throw URLError(.cannotParseResponse)
        }
        let cleaned = Podcast.cleanTitle(channelTitle.isEmpty ? "Podcast" : channelTitle, author: channelAuthor)
        var podcast = Podcast(
            feedURL: feedURL,
            title: cleaned.title,
            author: cleaned.author,
            artworkURL: channelImage,
            summary: channelSummary.strippedHTML,
            category: channelCategory
        )
        let meta = [channelTitle, channelSummary, channelAuthor, channelLink, channelGenerator, feedURL]
            + channelCategories
        if Self.looksLikeAudiobook(meta: meta, type: channelType, episodeTitles: episodes.map(\.title)) {
            podcast.kind = "audiobook"
        }
        let eps = episodes.map { e -> Episode in
            var e = e
            e.podcastTitle = podcast.title
            if e.artworkURL == nil { e.artworkURL = channelImage }
            return e
        }
        var eps2 = eps
        // Ljudböcker (t.ex. LibriVox) har ofta samma eller inget datum på alla kapitel.
        // Då gäller flödets ordning: första kapitlet i flödet blir "äldst", så "Från början" börjar på kapitel 1.
        if Set(eps2.map { $0.pubDate?.timeIntervalSince1970 ?? 0 }).count <= 1, eps2.count > 1 {
            let base = eps2.first?.pubDate ?? Date(timeIntervalSince1970: 1_000_000_000)
            for i in eps2.indices { eps2[i].pubDate = base.addingTimeInterval(Double(i)) }
        }
        let sorted = eps2.sorted { ($0.pubDate ?? .distantPast) > ($1.pubDate ?? .distantPast) }
        return Result(podcast: podcast, episodes: sorted)
    }

    // MARK: XMLParserDelegate

    func parser(_ parser: XMLParser, didStartElement elementName: String, namespaceURI: String?,
                qualifiedName qName: String?, attributes attributeDict: [String: String] = [:]) {
        text = ""
        switch elementName {
        case "item", "entry":
            inItem = true
            item = [:]
            itemImage = nil
            itemEnclosure = nil
        case "enclosure":
            if inItem, let u = attributeDict["url"] {
                let type = attributeDict["type"] ?? ""
                if itemEnclosure == nil || type.hasPrefix("audio") { itemEnclosure = u }
            }
        case "itunes:image":
            if let href = attributeDict["href"] {
                if inItem { itemImage = href } else { channelImage = href }
            }
        case "image":
            if !inItem { inImageTag = true }
        case "itunes:category":
            if !inItem, let t = attributeDict["text"] {
                if channelCategory == nil { channelCategory = t }
                channelCategories.append(t)
            }
        default:
            break
        }
    }

    func parser(_ parser: XMLParser, foundCharacters string: String) {
        text += string
    }

    func parser(_ parser: XMLParser, foundCDATA CDATABlock: Data) {
        if let s = String(data: CDATABlock, encoding: .utf8) { text += s }
    }

    func parser(_ parser: XMLParser, didEndElement elementName: String, namespaceURI: String?,
                qualifiedName qName: String?) {
        let value = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if inItem {
            switch elementName {
            case "item", "entry":
                inItem = false
                if let audio = itemEnclosure {
                    let guid = (item["guid"]?.isEmpty == false ? item["guid"] : nil) ?? audio
                    let summary = item["description"] ?? item["itunes:summary"] ?? item["content:encoded"]
                    let ep = Episode(
                        id: feedURL + "#" + guid,
                        podcastFeed: feedURL,
                        podcastTitle: channelTitle,
                        title: item["title"] ?? "Avsnitt",
                        summary: summary?.strippedHTML,
                        audioURL: audio,
                        pubDate: FeedParser.parseDate(item["pubDate"] ?? item["published"]),
                        duration: FeedParser.parseDuration(item["itunes:duration"]),
                        artworkURL: itemImage
                    )
                    episodes.append(ep)
                }
            default:
                if !value.isEmpty && item[elementName] == nil { item[elementName] = value }
            }
        } else {
            switch elementName {
            case "title":
                if channelTitle.isEmpty && !inImageTag { channelTitle = value }
            case "itunes:author":
                if channelAuthor.isEmpty { channelAuthor = value }
            case "itunes:type":
                channelType = value.lowercased()
            case "link":
                if channelLink.isEmpty && !inImageTag { channelLink = value }
            case "generator":
                channelGenerator = value
            case "description", "itunes:summary":
                if channelSummary.isEmpty && !inImageTag { channelSummary = value }
            case "url":
                if inImageTag && channelImage == nil && !value.isEmpty { channelImage = value }
            case "image":
                inImageTag = false
            default:
                break
            }
        }
        text = ""
    }

    // MARK: Ljudbok eller podd?

    /// Ord som bara brukar finnas hos ljudböcker (på svenska, finska, engelska m.fl.) och kända ljudbokssajter
    private static let bookWords = ["ljudbok", "ljudböcker", "uppläsning", "audiobook", "audio book", "äänikirja",
                                    "hörbuch", "lydbok", "lydbog", "livre audio", "audiolibro",
                                    "librivox", "loyalbooks", "lit2go", "storynory"]

    /// Avsnitt som heter "Kapitel 3", "Chapter 12", "Luku 4" …
    private static let chapterRegex = try! NSRegularExpression(
        pattern: #"(?i)(^|[\s\-–:|(])(kapitel|kap\.|chapter|ch\.|luku|kapittel|kapitel)\s*\d+"#)
    /// "Del 2", "Part 3", "Osa 1" – används bara när flödet säger att det är en serie
    private static let partRegex = try! NSRegularExpression(
        pattern: #"(?i)(^|[\s\-–:|(])(del|part|osa)\s*\d+"#)

    /// Gissar om ett flöde är en ljudbok: ljudboksord i titeln/beskrivningen, eller att de flesta
    /// avsnitten heter "Kapitel 1", "Kapitel 2" … (eller "Del 1" om flödet är en serie).
    static func looksLikeAudiobook(meta: [String], type: String, episodeTitles: [String]) -> Bool {
        let text = meta.joined(separator: " ").lowercased()
        if bookWords.contains(where: { text.contains($0) }) { return true }
        let n = episodeTitles.count
        guard n >= 3 else { return false }
        func count(_ r: NSRegularExpression) -> Int {
            episodeTitles.filter { r.firstMatch(in: $0, range: NSRange($0.startIndex..., in: $0)) != nil }.count
        }
        let chapters = count(chapterRegex)
        if Double(chapters) >= Double(n) * 0.6 { return true }
        // En serie där nästan alla avsnitt heter "Del 1", "Del 2" … och som inte är för lång
        if type == "serial" && n <= 60 {
            let parts = count(partRegex)
            if Double(chapters + parts) >= Double(n) * 0.9 { return true }
        }
        return false
    }

    // MARK: Hjälpare

    private static let dateFormatters: [DateFormatter] = {
        let formats = [
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, d MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm:ss zzz",
            "EEE, d MMM yyyy HH:mm:ss zzz",
            "EEE, dd MMM yyyy HH:mm Z",
            "dd MMM yyyy HH:mm:ss Z",
            "yyyy-MM-dd'T'HH:mm:ssZZZZZ",
            "yyyy-MM-dd'T'HH:mm:ss.SSSZZZZZ"
        ]
        return formats.map { fmt in
            let f = DateFormatter()
            f.locale = Locale(identifier: "en_US_POSIX")
            f.dateFormat = fmt
            return f
        }
    }()

    static func parseDate(_ s: String?) -> Date? {
        guard let s = s?.trimmingCharacters(in: .whitespaces), !s.isEmpty else { return nil }
        for f in dateFormatters {
            if let d = f.date(from: s) { return d }
        }
        return nil
    }

    static func parseDuration(_ s: String?) -> TimeInterval? {
        guard let s = s?.trimmingCharacters(in: .whitespaces), !s.isEmpty else { return nil }
        let parts = s.split(separator: ":").compactMap { Double($0) }
        guard !parts.isEmpty else { return nil }
        let total = parts.reduce(0) { $0 * 60 + $1 }
        return total > 0 ? total : nil
    }
}
