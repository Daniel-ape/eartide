import Foundation

/// Sök i Apple Podcasts-katalogen (gratis, ingen nyckel behövs).
enum PodcastAPI {
    private struct SearchResponse: Decodable { let results: [Item] }
    private struct Item: Decodable {
        var collectionId: Int? = nil
        let collectionName: String?
        let artistName: String?
        let artworkUrl600: String?
        let artworkUrl100: String?
        let feedUrl: String?
        let primaryGenreName: String?
    }

    private struct TopResponse: Decodable {
        let feed: Feed
        struct Feed: Decodable { let results: [Entry] }
        struct Entry: Decodable { let id: String }
    }

    static func search(_ term: String) async throws -> [Podcast] {
        var c = URLComponents(string: "https://itunes.apple.com/search")!
        c.queryItems = [
            URLQueryItem(name: "media", value: "podcast"),
            URLQueryItem(name: "entity", value: "podcast"),
            URLQueryItem(name: "limit", value: "40"),
            URLQueryItem(name: "term", value: term)
        ]
        guard let url = c.url else { return [] }
        let (data, _) = try await URLSession.shared.data(from: url)
        return map(try JSONDecoder().decode(SearchResponse.self, from: data).results)
    }

    /// Apple Podcasts topplista för ett land, i rätt ordning (nummer 1 först)
    static func top(country: String, limit: Int = 50) async throws -> [Podcast] {
        // Apple har två adresser för topplistorna; prova den nya först
        var ids: [String] = []
        for host in ["rss.marketingtools.apple.com", "rss.applemarketingtools.com"] {
            guard let url = URL(string: "https://\(host)/api/v2/\(country)/podcasts/top/\(limit)/podcasts.json") else { continue }
            var req = URLRequest(url: url)
            req.timeoutInterval = 12
            if let (data, _) = try? await URLSession.shared.data(for: req),
               let r = try? JSONDecoder().decode(TopResponse.self, from: data), !r.feed.results.isEmpty {
                ids = r.feed.results.map { $0.id }
                break
            }
        }
        guard !ids.isEmpty,
              let lookup = URL(string: "https://itunes.apple.com/lookup?entity=podcast&country=\(country)&id=\(ids.joined(separator: ","))")
        else { return [] }
        let (d2, _) = try await URLSession.shared.data(from: lookup)
        let items = try JSONDecoder().decode(SearchResponse.self, from: d2).results
        let rank = Dictionary(ids.enumerated().map { ($1, $0) }, uniquingKeysWith: { a, _ in a })
        let sorted = items.sorted { (rank[$0.collectionId.map(String.init) ?? ""] ?? 999) < (rank[$1.collectionId.map(String.init) ?? ""] ?? 999) }
        return map(sorted)
    }

    private static func map(_ items: [Item]) -> [Podcast] {
        var seen = Set<String>()
        return items.compactMap { i in
            guard let feed = i.feedUrl, let name = i.collectionName, !seen.contains(feed) else { return nil }
            seen.insert(feed)
            return Podcast(feedURL: feed, title: name, author: i.artistName ?? "",
                           artworkURL: i.artworkUrl600 ?? i.artworkUrl100, summary: nil,
                           category: i.primaryGenreName)
        }
    }
}

/// Topplistor från Apple Podcasts (Finland, Sverige, USA). Sparas en dag så att de syns direkt.
@MainActor
final class TopCharts: ObservableObject {
    static let shared = TopCharts()
    struct Chart: Hashable {
        let code: String
        let title: String
        let country: String
    }

    static let countries: [Chart] = [
        Chart(code: "us", title: "Topp 50 i USA", country: "USA"),
        Chart(code: "gb", title: "Topp 50 i Storbritannien", country: "Storbritannien"),
        Chart(code: "ca", title: "Topp 50 i Kanada", country: "Kanada"),
        Chart(code: "au", title: "Topp 50 i Australien", country: "Australien"),
        Chart(code: "se", title: "Topp 50 i Sverige", country: "Sverige"),
        Chart(code: "fi", title: "Topp 50 i Finland", country: "Finland"),
        Chart(code: "no", title: "Topp 50 i Norge", country: "Norge"),
        Chart(code: "dk", title: "Topp 50 i Danmark", country: "Danmark"),
        Chart(code: "is", title: "Topp 50 i Island", country: "Island"),
    ]

    @Published private(set) var lists: [String: [Podcast]] = [:]
    private var loadedAt: [String: Date] = [:]
    private var loading = false

    private struct Cached: Codable {
        let date: Date
        let items: [Podcast]
    }

    private init() {
        for c in Self.countries {
            if let d = UserDefaults.standard.data(forKey: "topchart." + c.code),
               let cached = try? JSONDecoder().decode(Cached.self, from: d) {
                lists[c.code] = cached.items
                loadedAt[c.code] = cached.date
            }
        }
    }

    /// Topics on the welcome pages, and Apple's categories that belong to them
    static let topics: [(name: String, categories: Set<String>)] = [
        ("True crime", ["True Crime"]),
        ("Comedy", ["Comedy", "Comedy Interviews", "Improv", "Stand-Up"]),
        ("News", ["News", "Daily News", "Politics", "News Commentary", "Entertainment News", "Business News", "Government"]),
        ("Society", ["Society & Culture", "Documentary", "Personal Journals", "Relationships", "Philosophy"]),
        ("Sports", ["Sports", "Sport", "Football", "Soccer", "Hockey", "Cricket", "Rugby", "Golf", "Running", "Basketball", "Baseball", "Fantasy Sports"]),
        ("History", ["History"]),
        ("Business", ["Business", "Investing", "Entrepreneurship", "Careers", "Marketing", "Management"]),
        ("Health", ["Health & Fitness", "Mental Health", "Self-Improvement", "Medicine", "Nutrition", "Fitness", "Sexuality"]),
    ]

    /// The chart for the user's country, filled up with the others in English
    private var nearby: [Podcast] {
        var seen = Set<String>()
        let here = Locale.current.region?.identifier.lowercased() ?? "us"
        return ([here] + ["us", "gb", "ca", "au"]).flatMap { lists[$0] ?? [] }.filter { seen.insert($0.feedURL).inserted }
    }

    func inTopic(_ name: String) -> [Podcast] {
        guard let names = Self.topics.first(where: { $0.name == name })?.categories else { return [] }
        return nearby.filter { names.contains($0.category ?? "") }
    }

    /// One from every topic at a time, so that all picked topics are seen at once
    func suggestions(_ picked: Set<String>) -> [Podcast] {
        if picked.isEmpty { return Array(nearby.prefix(24)) }
        let found = Self.topics.map(\.name).filter { picked.contains($0) }.map { inTopic($0) }
        var out: [Podcast] = []
        for i in 0..<12 { for l in found where l.indices.contains(i) { out.append(l[i]) } }
        return Array(out.prefix(24))
    }

    static func title(for code: String) -> String {
        countries.first { $0.code == code }?.title ?? "Topplista"
    }

    private struct SiteCharts: Decodable {
        struct Item: Decodable { let f: String; let t: String; let a: String?; let i: String?; let c: String? }
        let charts: [String: [Item]]
    }

    private func store(_ code: String, _ items: [Podcast]) {
        lists[code] = items
        loadedAt[code] = Date()
        if let d = try? JSONEncoder().encode(Cached(date: Date(), items: items)) {
            UserDefaults.standard.set(d, forKey: "topchart." + code)
        }
    }

    /// Snabbt: alla tre listorna i en liten färdig fil på hemsidan (uppdateras var sjätte timme)
    private func loadFromSite() async -> Bool {
        guard let url = URL(string: "https://raw.githubusercontent.com/Daniel-ape/eartide/charts/charts.json") else { return false }
        var req = URLRequest(url: url)
        req.timeoutInterval = 8
        guard let (data, _) = try? await URLSession.shared.data(for: req),
              let site = try? JSONDecoder().decode(SiteCharts.self, from: data) else { return false }
        var any = false
        for c in Self.countries {
            let items = (site.charts[c.code] ?? []).map {
                Podcast(feedURL: $0.f, title: $0.t, author: $0.a ?? "", artworkURL: $0.i, summary: nil, category: $0.c)
            }
            if !items.isEmpty { store(c.code, items); any = true }
        }
        return any
    }

    /// Hämtar listorna som är äldre än sex timmar
    func refresh() async {
        guard !loading else { return }
        guard Self.countries.contains(where: { Date().timeIntervalSince(loadedAt[$0.code] ?? .distantPast) > 6 * 3600 }) else { return }
        loading = true
        defer { loading = false }
        _ = await loadFromSite()
        // Det som hemsidan inte hade (eller om den inte svarar): direkt från Apple
        await withTaskGroup(of: (String, [Podcast]?).self) { group in
            for c in Self.countries where Date().timeIntervalSince(loadedAt[c.code] ?? .distantPast) > 6 * 3600 {
                group.addTask { (c.code, try? await PodcastAPI.top(country: c.code)) }
            }
            for await (code, items) in group {
                guard let items, !items.isEmpty else { continue }
                lists[code] = items
                loadedAt[code] = Date()
                if let d = try? JSONEncoder().encode(Cached(date: Date(), items: items)) {
                    UserDefaults.standard.set(d, forKey: "topchart." + code)
                }
            }
        }
    }
}
