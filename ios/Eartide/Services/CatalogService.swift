import Foundation
import Security
import SwiftUI

/// Poddkatalogen som admin sköter, plus admin-inloggningen.
@MainActor
final class CatalogService: ObservableObject {
    enum State { case noBackend, loading, ok, error }

    /// Allt i katalogen: både poddar och ljudböcker
    @Published private(set) var all: [Podcast] = []
    /// Bara poddar (ljudböcker har en egen flik)
    /// Dolda (privata) poddar syns bara för den som är inloggad som admin
    var podcasts: [Podcast] { everything.filter { !$0.isAudiobook } }
    var audiobooks: [Podcast] { everything.filter(\.isAudiobook) }
    /// What the user sees: the catalog plus shows from the user's own sources, with metadata files applied
    var everything: [Podcast] {
        let shown = all.filter { (isAdmin || !$0.isHidden) && !$0.isTrashed }.map { Sources.shared.withMetadata($0) }
        let known = Set(shown.map(\.feedURL))
        return shown + Sources.shared.podcasts.filter { !known.contains($0.feedURL) }
    }
    /// För adminpanelen: med de dolda (men inte de i papperskorgen)
    var adminPodcasts: [Podcast] { all.filter { !$0.isAudiobook && !$0.isTrashed } }
    var adminAudiobooks: [Podcast] { all.filter { $0.isAudiobook && !$0.isTrashed } }
    /// Papperskorgen: borttagna poddar och ljudböcker som går att återställa
    var trash: [Podcast] { all.filter(\.isTrashed) }
    var featuredBooks: [Podcast] { audiobooks.filter { $0.featured == true } }
    @Published private(set) var state: State = .loading
    @Published private(set) var isAdmin = false
    @Published private(set) var adminEmail = ""

    private struct Row: Codable {
        let id: String?
        let feed_url: String
        let title: String
        let author: String?
        let artwork_url: String?
        let category: String?
        let summary: String?
        let created_at: String?
        let featured: Bool?
        let kind: String?
        let hidden: Bool?
        let language: String?
        let deleted_at: String?
    }

    /// Meddelande som admin visar för alla överst på Hem
    struct Announcement: Codable, Equatable {
        var message: String
        var active: Bool
        var updated_at: String?
    }

    struct AdminUser: Decodable, Identifiable, Hashable {
        let user_id: String
        let email: String?
        var id: String { user_id }
    }

    @Published private(set) var announcement: Announcement?

    private struct Session: Codable {
        var accessToken: String
        var refreshToken: String
        var expiresAt: Double
        var email: String
    }

    private var session: Session?
    private let cacheURL = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("catalog.json")

    var hasBackend: Bool { !Config.supabaseURL.isEmpty && !Config.supabaseKey.isEmpty }
    private var base: String { Config.supabaseURL.trimmingCharacters(in: .whitespaces).trimmingCharacters(in: CharacterSet(charactersIn: "/")) }

    init() {
        if let data = try? Data(contentsOf: cacheURL), let cached = try? JSONDecoder().decode([Podcast].self, from: data) {
            all = cached
        }
        state = hasBackend ? (all.isEmpty ? .loading : .ok) : .noBackend
        session = Keychain.load()
        adminEmail = session?.email ?? ""
    }

    func contains(_ feed: String) -> Bool { all.contains { $0.feedURL == feed } }

    // MARK: Nätverk

    private struct APIError: LocalizedError {
        let status: Int
        let message: String
        var errorDescription: String? { message }
    }

    private func request(_ path: String, method: String = "GET", body: Data? = nil,
                         token: String? = nil, prefer: String? = nil) async throws -> Data {
        guard let url = URL(string: base + path) else { throw URLError(.badURL) }
        var req = URLRequest(url: url)
        req.httpMethod = method
        req.timeoutInterval = 15
        req.setValue(Config.supabaseKey, forHTTPHeaderField: "apikey")
        // Nya nycklar (sb_publishable_) ska bara ligga i apikey; Authorization används för inloggad admin
        if let bearer = token ?? (Config.supabaseKey.hasPrefix("eyJ") ? Config.supabaseKey : nil) {
            req.setValue("Bearer \(bearer)", forHTTPHeaderField: "Authorization")
        }
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        if let prefer { req.setValue(prefer, forHTTPHeaderField: "Prefer") }
        req.httpBody = body
        let (data, response) = try await URLSession.shared.data(for: req)
        let status = (response as? HTTPURLResponse)?.statusCode ?? 0
        guard (200..<300).contains(status) else {
            var message = "HTTP \(status)"
            if let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
                message = (obj["error_description"] ?? obj["msg"] ?? obj["message"] ?? obj["error"]) as? String ?? message
            }
            throw APIError(status: status, message: message)
        }
        return data
    }

    private func toPodcast(_ r: Row) -> Podcast {
        let c = Podcast.cleanTitle(r.title, author: r.author ?? "")
        return Podcast(feedURL: r.feed_url, title: c.title, author: c.author, artworkURL: r.artwork_url,
                summary: r.summary, category: r.category, catalogID: r.id, featured: r.featured, kind: r.kind,
                hidden: r.hidden, createdAt: r.created_at, language: r.language, deletedAt: r.deleted_at)
    }

    var featured: [Podcast] { podcasts.filter { $0.featured == true } }

    /// Felmeddelande som säger vad som saknas om databasen inte är uppdaterad än
    private func explain(_ error: Error) -> Error {
        let m = error.localizedDescription
        if m.contains("language") {
            return APIError(status: 0, message: "The database is missing something. Run supabase/setup.sql in Supabase (SQL Editor > Run).")
        }
        if m.contains("deleted_at") || m.contains("papperskorg") || m.contains("Lägg den i papperskorgen") {
            return APIError(status: 0, message: "The database is missing something. Run supabase/setup.sql in Supabase (SQL Editor > Run).")
        }
        if m.contains("hidden") || m.contains("admin_set_order") {
            return APIError(status: 0, message: "The database is missing something. Run supabase/setup.sql in Supabase (SQL Editor > Run).")
        }
        if m.contains("kind") {
            return APIError(status: 0, message: "The database is missing something. Run supabase/setup.sql in Supabase (SQL Editor > Run).")
        }
        if m.contains("featured") || m.contains("announcement") || m.contains("admin_list") || m.contains("admin_add")
            || m.contains("admin_remove") || m.contains("schema cache") || m.contains("Could not find") {
            return APIError(status: 0, message: "The database is missing something. Run supabase/setup.sql in Supabase (SQL Editor > Run).")
        }
        return error
    }

    // MARK: Meddelande till alla

    func loadAnnouncement() async {
        guard hasBackend,
              let data = try? await request("/rest/v1/announcement?select=message,active,updated_at&id=eq.1"),
              let rows = try? JSONDecoder().decode([Announcement].self, from: data) else { return }
        announcement = rows.first
    }

    func saveAnnouncement(message: String, active: Bool) async throws {
        guard let token = await validToken() else { throw LoginError.notAdmin }
        let body = try JSONSerialization.data(withJSONObject: ["message": message, "active": active,
                                                               "updated_at": ISO8601DateFormatter().string(from: Date())])
        do {
            let data = try await request("/rest/v1/announcement?id=eq.1", method: "PATCH", body: body, token: token, prefer: "return=representation")
            let rows = try JSONDecoder().decode([Announcement].self, from: data)
            if rows.isEmpty { throw APIError(status: 0, message: "The database is missing something. Run supabase/setup.sql in Supabase (SQL Editor > Run).") }
            announcement = rows.first
        } catch { throw explain(error) }
    }

    // MARK: Redigera poddar

    /// Sparar ändringar på en podd (namn, upphovsman, kategori, omslag, utvald)
    func update(_ p: Podcast) async throws {
        guard let token = await validToken(), let id = p.catalogID else { throw LoginError.notAdmin }
        var fields: [String: Any] = ["title": p.title, "author": p.author,
                                     "category": p.category ?? NSNull(), "artwork_url": p.artworkURL ?? NSNull()]
        if let f = p.featured { fields["featured"] = f }
        if let k = p.kind { fields["kind"] = k }
        if let h = p.hidden { fields["hidden"] = h }
        // Språk: skickas när admin har valt ett, eller tagit bort ett tidigare val ("auto")
        if let l = p.language { fields["language"] = l == "auto" ? NSNull() : l }
        let body = try JSONSerialization.data(withJSONObject: fields)
        let encoded = id.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? id
        do {
            _ = try await request("/rest/v1/podcasts?id=eq.\(encoded)", method: "PATCH", body: body, token: token)
        } catch { throw explain(error) }
        var saved = p
        if saved.language == "auto" { saved.language = nil }
        if let i = all.firstIndex(where: { $0.feedURL == p.feedURL }) { all[i] = saved }
        saveCache()
    }

    func setFeatured(_ p: Podcast, _ on: Bool) async throws {
        var copy = p
        copy.featured = on
        try await update(copy)
    }

    // MARK: Admins

    func listAdmins() async throws -> [AdminUser] {
        guard let token = await validToken() else { throw LoginError.notAdmin }
        do {
            let data = try await request("/rest/v1/rpc/admin_list", method: "POST", body: Data("{}".utf8), token: token)
            return try JSONDecoder().decode([AdminUser].self, from: data)
        } catch { throw explain(error) }
    }

    /// Gör ett konto till admin. Med lösenord skapas kontot först om det inte finns.
    func addAdmin(email: String, password: String) async throws {
        guard let token = await validToken() else { throw LoginError.notAdmin }
        let mail = email.trimmingCharacters(in: .whitespaces)
        if !password.isEmpty {
            let body = try JSONSerialization.data(withJSONObject: ["email": mail, "password": password])
            do {
                _ = try await request("/auth/v1/signup", method: "POST", body: body)
            } catch {
                // Finns kontot redan går vi vidare och gör det till admin
                let m = error.localizedDescription.lowercased()
                if !(m.contains("already") || m.contains("registered") || m.contains("exists")) { throw error }
            }
        }
        let body = try JSONSerialization.data(withJSONObject: ["p_email": mail])
        do {
            _ = try await request("/rest/v1/rpc/admin_add", method: "POST", body: body, token: token)
        } catch { throw explain(error) }
    }

    func removeAdmin(_ id: String) async throws {
        guard let token = await validToken() else { throw LoginError.notAdmin }
        let body = try JSONSerialization.data(withJSONObject: ["p_user": id])
        do {
            _ = try await request("/rest/v1/rpc/admin_remove", method: "POST", body: body, token: token)
        } catch { throw explain(error) }
    }

    // MARK: Katalog

    func load(syncing library: Library) async {
        guard hasBackend else { state = .noBackend; return }
        Task { await loadAnnouncement() }
        do {
            // Supabase skickar högst 1000 rader per anrop, så katalogen hämtas i omgångar
            var rows: [Row] = []
            let page = 1000
            while true {
                let data = try await request("/rest/v1/podcasts?select=*&order=sort_order.asc,created_at.desc,id.asc&limit=\(page)&offset=\(rows.count)")
                let chunk = try JSONDecoder().decode([Row].self, from: data)
                rows += chunk
                if chunk.count < page || rows.count >= 20000 { break }
            }
            all = rows.map(toPodcast)
            // Hämta de små omslagen i förväg så listorna visas direkt
            // De första (det som syns på Hem och Podcast) direkt i minnet, resten sparas på disk
            let art = all.compactMap(\.artworkURL)
            // Mellanstorleken först: den används av rutorna på Hem, Podcast och välkomstsidan
            ImageCache.shared.prefetch(Array(art.prefix(40)), maxPixel: 400)
            ImageCache.shared.prefetch(Array(art.prefix(40)), maxPixel: 160)
            ImageCache.shared.prefetch(art, maxPixel: 160, toMemory: false)
            ImageCache.shared.prefetch(art, maxPixel: 400, toMemory: false)
            state = .ok
            saveCache()
            library.syncWithCatalog(all)
        } catch {
            state = all.isEmpty ? .error : .ok
        }
    }

    private func saveCache() {
        if let data = try? JSONEncoder().encode(all) { try? data.write(to: cacheURL, options: .atomic) }
    }

    // MARK: Admin

    private func validToken() async -> String? {
        guard var s = session else { return nil }
        if Date().timeIntervalSince1970 > s.expiresAt - 60 {
            do {
                let body = try JSONSerialization.data(withJSONObject: ["refresh_token": s.refreshToken])
                let data = try await request("/auth/v1/token?grant_type=refresh_token", method: "POST", body: body)
                s = try parseSession(data, email: s.email)
                session = s
                Keychain.save(s)
            } catch {
                logout()
                return nil
            }
        }
        return s.accessToken
    }

    private func parseSession(_ data: Data, email: String) throws -> Session {
        guard let obj = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let access = obj["access_token"] as? String,
              let refresh = obj["refresh_token"] as? String else { throw URLError(.cannotParseResponse) }
        let expiresIn = obj["expires_in"] as? Double ?? 3600
        let expiresAt = obj["expires_at"] as? Double ?? Date().timeIntervalSince1970 + expiresIn
        let mail = ((obj["user"] as? [String: Any])?["email"] as? String) ?? email
        return Session(accessToken: access, refreshToken: refresh, expiresAt: expiresAt, email: mail)
    }

    @discardableResult
    func checkAdmin() async -> Bool {
        guard hasBackend, let token = await validToken() else { isAdmin = false; return false }
        do {
            let data = try await request("/rest/v1/admins?select=user_id", token: token)
            let rows = (try? JSONSerialization.jsonObject(with: data) as? [Any]) ?? []
            isAdmin = !rows.isEmpty
        } catch {
            isAdmin = false
        }
        return isAdmin
    }

    enum LoginError: LocalizedError {
        case wrongCredentials, notAdmin, network
        var errorDescription: String? {
            switch self {
            case .wrongCredentials: return "Fel e-post eller lösenord."
            case .notAdmin: return "Kontot har inte admin-behörighet."
            case .network: return "Kunde inte logga in. Kontrollera internetanslutningen."
            }
        }
    }

    func login(email: String, password: String) async throws {
        let body = try JSONSerialization.data(withJSONObject: ["email": email, "password": password])
        do {
            let data = try await request("/auth/v1/token?grant_type=password", method: "POST", body: body)
            let s = try parseSession(data, email: email)
            session = s
            Keychain.save(s)
            adminEmail = s.email
        } catch let e as APIError where e.status == 400 || e.status == 401 {
            throw LoginError.wrongCredentials
        } catch let e as APIError {
            throw e
        } catch {
            throw LoginError.network
        }
        if !(await checkAdmin()) {
            logout()
            throw LoginError.notAdmin
        }
    }

    func logout() {
        if let token = session?.accessToken {
            Task { _ = try? await request("/auth/v1/logout", method: "POST", token: token) }
        }
        session = nil
        Keychain.delete()
        isAdmin = false
        adminEmail = ""
    }

    func add(_ p: Podcast) async throws {
        guard let token = await validToken() else { throw LoginError.notAdmin }
        let row: [String: Any?] = [
            "feed_url": p.feedURL, "title": p.title, "author": p.author,
            "artwork_url": p.artworkURL, "category": p.category,
            "summary": String((p.summary ?? "").prefix(2000))
        ].merging(p.isAudiobook ? ["kind": "audiobook"] : [:]) { a, _ in a }
            .merging(p.isHidden ? ["hidden": true] : [:]) { a, _ in a }
        let body = try JSONSerialization.data(withJSONObject: row.mapValues { $0 ?? NSNull() })
        let data: Data
        do {
            data = try await request("/rest/v1/podcasts", method: "POST", body: body, token: token, prefer: "return=representation")
        } catch { throw explain(error) }
        if let r = try JSONDecoder().decode([Row].self, from: data).first {
            let np = toPodcast(r)
            all.removeAll { $0.feedURL == np.feedURL }
            all.insert(np, at: 0)
            saveCache()
        }
    }

    /// Läser flödet för varje podd i katalogen och returnerar dem som ser ut som ljudböcker
    func scanForAudiobooks(progress: @escaping @MainActor (Int, Int) -> Void) async -> [Podcast] {
        let list = podcasts
        let total = list.count
        var found: [Podcast] = []
        var done = 0
        progress(0, total)
        for start in stride(from: 0, to: total, by: 6) {
            let chunk = Array(list[start..<min(start + 6, total)])
            let hits = await withTaskGroup(of: Podcast?.self) { group -> [Podcast] in
                for p in chunk {
                    group.addTask {
                        guard let r = try? await FeedParser.fetch(feedURL: p.feedURL), r.isAudiobook else { return nil }
                        return p
                    }
                }
                var out: [Podcast] = []
                for await r in group { if let r { out.append(r) } }
                return out
            }
            found += hits
            done += chunk.count
            progress(done, total)
        }
        return found
    }

    // MARK: Fler adminverktyg

    /// Sparar ordningen: första i listan hamnar överst i appen
    func setOrder(_ list: [Podcast]) async throws {
        guard let token = await validToken() else { throw LoginError.notAdmin }
        let ids = list.compactMap(\.catalogID)
        let body = try JSONSerialization.data(withJSONObject: ["p_ids": ids])
        do {
            _ = try await request("/rest/v1/rpc/admin_set_order", method: "POST", body: body, token: token)
        } catch { throw explain(error) }
        // Samma ordning lokalt direkt, resten av katalogen efter
        let moved = Set(list.map(\.feedURL))
        all = list.compactMap { p in all.first { $0.feedURL == p.feedURL } } + all.filter { !moved.contains($0.feedURL) }
        saveCache()
    }

    /// Ändrar flera på en gång (kategori, utvald, typ, dold)
    func updateMany(_ list: [Podcast], _ change: (inout Podcast) -> Void) async throws {
        for var p in list {
            change(&p)
            try await update(p)
        }
    }

    /// Kollar alla flöden och returnerar de som inte går att läsa (eller saknar avsnitt)
    func findBrokenFeeds(_ list: [Podcast], progress: @escaping @MainActor (Int, Int) -> Void) async -> [Podcast] {
        let total = list.count
        var broken: [Podcast] = []
        var done = 0
        progress(0, total)
        for start in stride(from: 0, to: total, by: 6) {
            let chunk = Array(list[start..<min(start + 6, total)])
            let bad = await withTaskGroup(of: Podcast?.self) { group -> [Podcast] in
                for p in chunk {
                    group.addTask {
                        // Två försök till med längre väntan: vissa flöden (t.ex. Sveriges Radio) svarar ibland långsamt
                        for attempt in 0..<3 {
                            if let r = try? await FeedParser.fetch(feedURL: p.feedURL, timeout: attempt == 0 ? 30 : 60), !r.episodes.isEmpty { return nil }
                            try? await Task.sleep(nanoseconds: 2_000_000_000)
                        }
                        return p
                    }
                }
                var out: [Podcast] = []
                for await r in group { if let r { out.append(r) } }
                return out
            }
            broken += bad
            done += chunk.count
            progress(done, total)
        }
        return broken
    }

    /// Hämtar omslaget på nytt från flödet
    func artworkFromFeed(_ p: Podcast) async -> String? {
        try? await FeedParser.fetch(feedURL: p.feedURL).podcast.artworkURL
    }

    /// Flyttar poddar till Ljudböcker (eller tillbaka)
    func setKind(_ list: [Podcast], audiobook: Bool) async throws {
        for var p in list {
            p.kind = audiobook ? "audiobook" : "podcast"
            try await update(p)
        }
    }

    struct OPMLImportResult {
        var total = 0
        var added = 0
        var existed = 0
        var failed: [String] = []
    }

    /// Admin: lägger till alla poddar i en OPML-fil i katalogen. Hämtar flera flöden samtidigt.
    func importOPML(_ data: Data, asBook: Bool = false, privateOnly: Bool = false, progress: @escaping (Int, Int) -> Void) async throws -> OPMLImportResult {
        guard await validToken() != nil else { throw LoginError.notAdmin }
        var seen = Set<String>()
        let found = OPMLParser.parse(data)
            .map { (title: $0.0, feed: FeedParser.normalize($0.1)) }
            .filter { seen.insert($0.feed.lowercased()).inserted }
        var result = OPMLImportResult(total: found.count)
        let todo = found.filter { !contains($0.feed) }
        result.existed = found.count - todo.count
        var done = 0
        progress(0, todo.count)
        var index = 0
        while index < todo.count {
            let chunk = Array(todo[index..<min(index + 4, todo.count)])
            index += chunk.count
            let fetched = await withTaskGroup(of: (String, Podcast?).self) { group in
                for item in chunk {
                    group.addTask {
                        let r = try? await FeedParser.fetch(feedURL: item.feed)
                        return (item.title, r?.podcast)
                    }
                }
                var out: [(String, Podcast?)] = []
                for await r in group { out.append(r) }
                return out
            }
            for (title, pod) in fetched {
                if var pod {
                    // Det admin valde (Podcast eller Ljudböcker) gäller alltid, inte appens gissning
                    pod.kind = asBook ? "audiobook" : "podcast"
                    if privateOnly { pod.hidden = true }
                    do {
                        if !contains(pod.feedURL) { try await add(pod) }
                        result.added += 1
                    } catch {
                        if "\(error)".contains("duplicate") { result.existed += 1 } else { result.failed.append(title) }
                    }
                } else {
                    result.failed.append(title)
                }
                done += 1
                progress(done, todo.count)
            }
        }
        return result
    }

    /// "Ta bort" lägger podden i papperskorgen: den försvinner ur appen men kan återställas
    func remove(_ p: Podcast, library: Library) async throws {
        try await removeMany([p], library: library)
    }

    /// Admin: lägger många i papperskorgen på en gång (50 per anrop till servern)
    func removeMany(_ ps: [Podcast], library: Library) async throws {
        let now = ISO8601DateFormatter().string(from: Date())
        try await patchMany(ps, ["deleted_at": now])
        let ids = Set(ps.compactMap(\.catalogID))
        for i in all.indices where all[i].catalogID.map(ids.contains) ?? false { all[i].deletedAt = now }
        saveCache()
    }

    /// Tar tillbaka från papperskorgen
    func restore(_ ps: [Podcast]) async throws {
        try await patchMany(ps, ["deleted_at": NSNull()])
        let ids = Set(ps.compactMap(\.catalogID))
        for i in all.indices where all[i].catalogID.map(ids.contains) ?? false { all[i].deletedAt = nil }
        saveCache()
    }

    /// Tar bort för alltid. Går bara för sådant som redan ligger i papperskorgen.
    func deleteForever(_ ps: [Podcast], library: Library) async throws {
        guard let token = await validToken() else { throw LoginError.notAdmin }
        let ids = ps.filter(\.isTrashed).compactMap(\.catalogID)
        for chunk in stride(from: 0, to: ids.count, by: 50).map({ Array(ids[$0..<min($0 + 50, ids.count)]) }) {
            let encoded = Self.idList(chunk)
            do {
                _ = try await request("/rest/v1/podcasts?id=in.\(encoded)&deleted_at=not.is.null", method: "DELETE", token: token)
            } catch { throw explain(error) }
            let gone = Set(chunk)
            all.removeAll { $0.catalogID.map(gone.contains) ?? false }
        }
        saveCache()
        library.syncWithCatalog(all)
    }

    private static func idList(_ ids: [String]) -> String {
        let list = ids.map { "\"\($0)\"" }.joined(separator: ",")
        return "(\(list))".addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? ""
    }

    private func patchMany(_ ps: [Podcast], _ fields: [String: Any]) async throws {
        guard let token = await validToken() else { throw LoginError.notAdmin }
        let ids = ps.compactMap(\.catalogID)
        let body = try JSONSerialization.data(withJSONObject: fields)
        for chunk in stride(from: 0, to: ids.count, by: 50).map({ Array(ids[$0..<min($0 + 50, ids.count)]) }) {
            do {
                _ = try await request("/rest/v1/podcasts?id=in.\(Self.idList(chunk))", method: "PATCH", body: body, token: token)
            } catch { throw explain(error) }
        }
    }

    // MARK: Nyckelring (inloggningen sparas säkert)

    private enum Keychain {
        static let account = "eartide-admin-session"

        static func save(_ s: Session) {
            guard let data = try? JSONEncoder().encode(s) else { return }
            delete()
            let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
                                    kSecAttrAccount as String: account,
                                    kSecValueData as String: data,
                                    kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlock]
            SecItemAdd(q as CFDictionary, nil)
        }

        static func load() -> Session? {
            let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword,
                                    kSecAttrAccount as String: account,
                                    kSecReturnData as String: true,
                                    kSecMatchLimit as String: kSecMatchLimitOne]
            var out: AnyObject?
            guard SecItemCopyMatching(q as CFDictionary, &out) == errSecSuccess, let data = out as? Data else { return nil }
            return try? JSONDecoder().decode(Session.self, from: data)
        }

        static func delete() {
            let q: [String: Any] = [kSecClass as String: kSecClassGenericPassword, kSecAttrAccount as String: account]
            SecItemDelete(q as CFDictionary)
        }
    }
}
