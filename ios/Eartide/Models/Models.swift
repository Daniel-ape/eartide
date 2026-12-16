import Foundation
import SwiftUI

struct Podcast: Codable, Identifiable, Hashable {
    var id: String { feedURL }
    let feedURL: String
    var title: String
    var author: String
    var artworkURL: String?
    var summary: String?
    var category: String?
    /// Id i databasen (för poddar som admin lagt till)
    var catalogID: String? = nil
    /// Admin har valt att visa podden överst
    var featured: Bool? = nil
    /// "audiobook" för ljudböcker, annars en vanlig podd
    var kind: String? = nil
    /// Admin har gömt den: finns kvar men visas inte i appen
    var hidden: Bool? = nil
    /// När den lades till i Eartide (från databasen)
    var createdAt: String? = nil
    /// Språk som admin har valt ("sv", "fi", "en"); nil = appen gissar
    var language: String? = nil
    /// Ligger i papperskorgen (admin har tagit bort den, men den går att återställa)
    var deletedAt: String? = nil

    var isAudiobook: Bool { kind == "audiobook" }
    var isTrashed: Bool { deletedAt != nil }

    /// "Merirosvo by Frederick Marryat (1792 - 1848)" → titel "Merirosvo", författare "Frederick Marryat"
    static func cleanTitle(_ title: String, author: String) -> (title: String, author: String) {
        let pattern = #"^(.+?)\s+by\s+(.+?)\s*\(\s*\d{3,4}\s*[-–]\s*\d{0,4}\s*\)\s*$"#
        guard let re = try? NSRegularExpression(pattern: pattern),
              let m = re.firstMatch(in: title, range: NSRange(title.startIndex..., in: title)),
              let t = Range(m.range(at: 1), in: title), let a = Range(m.range(at: 2), in: title) else { return (title, author) }
        let generic = author.isEmpty || author.lowercased().contains("librivox")
        return (String(title[t]), generic ? String(title[a]) : author)
    }
    var isHidden: Bool { hidden == true }

    /// Språket gissat från titel och beskrivning: "sv", "fi" eller "en"
    var languageCode: String { language ?? LanguageGuess.guess(title + " " + (summary ?? "") + " " + author) }
}

/// Sökning bland en podds avsnitt: alla ord ska finnas (i valfri ordning), ä/a och stora/små bokstäver spelar ingen roll,
/// och ett nummer hittar avsnittet med just det numret ("12" hittar "#12" och "Avsnitt 12", men inte "120").
enum EpisodeSearch {
    static func fold(_ s: String) -> String {
        s.folding(options: [.caseInsensitive, .diacriticInsensitive, .widthInsensitive], locale: nil)
    }
    static func tokens(_ q: String) -> [String] {
        fold(q).split(whereSeparator: { $0 == " " || $0 == "#" || $0 == "," }).map(String.init)
            .filter { !$0.isEmpty && !["avsnitt", "ep", "ep.", "episode", "jakso", "del", "part", "kapitel"].contains($0) || $0.allSatisfy(\.isNumber) }
    }
    private static func has(_ text: String, _ t: String) -> Bool {
        if t.allSatisfy(\.isNumber) {
            return text.range(of: "(^|[^0-9])0*\(t)([^0-9]|$)", options: .regularExpression) != nil
        }
        return text.contains(t)
    }
    /// 0 = träffar inte, 2 = alla ord i titeln, 1 = med beskrivningen
    static func score(_ e: Episode, _ toks: [String]) -> Int {
        guard !toks.isEmpty else { return 1 }
        let title = fold(e.title)
        if toks.allSatisfy({ has(title, $0) }) { return 2 }
        let all = title + " " + fold(e.summary ?? "")
        return toks.allSatisfy({ has(all, $0) }) ? 1 : 0
    }
    /// Titeln med sökorden markerade i guld
    static func highlighted(_ title: String, _ toks: [String]) -> AttributedString {
        var a = AttributedString(title)
        let folded = fold(title)
        guard folded.count == title.count else { return a }
        for t in toks where !t.isEmpty {
            var from = folded.startIndex
            while let r = folded.range(of: t, range: from..<folded.endIndex) {
                let lo = folded.distance(from: folded.startIndex, to: r.lowerBound), n = folded.distance(from: r.lowerBound, to: r.upperBound)
                let s = a.index(a.startIndex, offsetByCharacters: lo), e = a.index(s, offsetByCharacters: n)
                a[s..<e].foregroundColor = Theme.accent
                from = r.upperBound
            }
        }
        return a
    }
}

extension Episode {
    /// Kortare rubrik i listor: tar bort poddens namn i början eller slutet
    /// ("Heretics | Avsnitt 12: X" → "Avsnitt 12: X", "X - Merirosvo" → "X")
    static func shortTitle(_ title: String, podcast: String) -> String {
        var t = title.trimmingCharacters(in: .whitespaces)
        let p = Podcast.cleanTitle(podcast, author: "").title.trimmingCharacters(in: .whitespaces)
        guard p.count >= 3 else { return t }
        let seps = [" | ", " - ", " – ", " — ", ": ", " · "]
        for s in seps {
            if t.lowercased().hasPrefix((p + s).lowercased()) { t = String(t.dropFirst(p.count + s.count)); break }
            if t.lowercased().hasSuffix((s + p).lowercased()) { t = String(t.dropLast(p.count + s.count)); break }
        }
        let r = t.trimmingCharacters(in: .whitespaces)
        return r.isEmpty ? title : r
    }
}

struct Episode: Codable, Identifiable, Hashable {
    let id: String
    let podcastFeed: String
    var podcastTitle: String
    var title: String
    var summary: String?
    var audioURL: String
    var pubDate: Date?
    var duration: TimeInterval?
    var artworkURL: String?
}

enum Theme {
    // The colors come from the chosen theme (see Themes.swift), so every page follows when it changes
    static var accent: Color { Themes.shared.palette.accent }
    static var accent2: Color { Themes.shared.palette.accent }
    static var deep: Color { Themes.shared.palette.accent }
    static var navy: Color { Themes.shared.palette.card2 }
    static var onAccent: Color { Themes.shared.palette.onAccent }
    static var bg: Color { Themes.shared.palette.bottom }
    static var card: Color { Themes.shared.palette.card }
    static var card2: Color { Themes.shared.palette.card2 }
    static var mini: Color { Themes.shared.palette.mini }
    static var line: Color { Themes.shared.palette.line }
    static var secondary: Color { Themes.shared.palette.secondary }

    static let categoryNames: [String: String] = [
        "True Crime": "True crime", "Comedy": "Humor", "Sports": "Sport", "News": "Nyheter",
        "Society & Culture": "Samhälle", "History": "Historia", "Technology": "Teknik",
        "Business": "Ekonomi", "Health & Fitness": "Hälsa", "Education": "Lärande", "Arts": "Kultur",
        "Music": "Musik", "Science": "Vetenskap", "Leisure": "Fritid", "Kids & Family": "Familj",
        "TV & Film": "TV och film", "Religion & Spirituality": "Livsåskådning", "Fiction": "Fiktion",
        "Government": "Politik"
    ]

    static func categoryName(_ raw: String?) -> String? {
        guard let raw, !raw.isEmpty else { return nil }
        return categoryNames[raw] ?? raw
    }

    static var greeting: String {
        let h = Calendar.current.component(.hour, from: Date())
        if h < 5 { return "God natt" }
        if h < 10 { return "God morgon" }
        if h < 17 { return "Hej" }
        return "God kväll"
    }
}

extension Double {
    var clock: String {
        guard isFinite, self >= 0 else { return "0:00" }
        let t = Int(self)
        let h = t / 3600, m = (t % 3600) / 60, s = t % 60
        return h > 0 ? String(format: "%d:%02d:%02d", h, m, s) : String(format: "%d:%02d", m, s)
    }

    var shortDuration: String {
        guard isFinite else { return "" }
        let minutes = Int(self) / 60
        if minutes >= 60 { return "\(minutes / 60) h \(minutes % 60) min" }
        return "\(max(minutes, 1)) min"
    }
}

extension Date {
    /// Datum på appens språk (t.ex. "8 dec" / "8. jouluk." / "8 Dec")
    private static var formatters: [String: DateFormatter] = [:]
    private static func formatter(_ format: String) -> DateFormatter {
        let lang = I18n.lang
        let k = lang + format
        if let f = formatters[k] { return f }
        let f = DateFormatter()
        f.locale = Locale(identifier: lang == "fi" ? "fi_FI" : lang == "en" ? "en_GB" : "sv_SE")
        f.setLocalizedDateFormatFromTemplate(format)
        formatters[k] = f
        return f
    }

    /// Rubrik för att gruppera avsnitt per dag
    var dayGroup: String {
        let cal = Calendar.current
        let days = cal.dateComponents([.day], from: cal.startOfDay(for: self), to: cal.startOfDay(for: Date())).day ?? 0
        if days <= 0 { return "Idag" }
        if days == 1 { return "Igår" }
        if days < 7 { return "Den här veckan" }
        if days < 31 { return "Tidigare den här månaden" }
        return "Äldre"
    }

    var episodeLabel: String {
        let cal = Calendar.current
        if cal.isDateInToday(self) { return I18n.t("Idag") }
        if cal.isDateInYesterday(self) { return I18n.t("Igår") }
        if cal.component(.year, from: self) == cal.component(.year, from: Date()) {
            return Date.formatter("dMMM").string(from: self)
        }
        return Date.formatter("dMMMyyyy").string(from: self)
    }
}

extension String {
    var strippedHTML: String {
        var s = replacingOccurrences(of: "<br\\s*/?>", with: "\n", options: [.regularExpression, .caseInsensitive])
        s = s.replacingOccurrences(of: "</p>", with: "\n\n", options: .caseInsensitive)
        s = s.replacingOccurrences(of: "<[^>]+>", with: "", options: .regularExpression)
        let entities = ["&amp;": "&", "&lt;": "<", "&gt;": ">", "&quot;": "\"", "&#39;": "'", "&apos;": "'", "&nbsp;": " ", "&#8217;": "’", "&#8211;": "–"]
        for (k, v) in entities { s = s.replacingOccurrences(of: k, with: v) }
        s = s.replacingOccurrences(of: "\n{3,}", with: "\n\n", options: .regularExpression)
        return s.trimmingCharacters(in: .whitespacesAndNewlines)
    }
}

/// Gissar språket i en text genom att räkna vanliga småord på svenska, finska och engelska
enum LanguageGuess {
    private static let sv: Set<String> = ["hon", "han", "sig", "nu", "så", "bara", "varje", "vecka", "samtal", "berättar", "poddar", "sagor", "barn", "om", "vår", "våra", "oss", "dem", "där", "också", "någon", "något", "mycket", "tillsammans", "svensk", "sverige", "eller", "på", "alla", "den", "ska", "det", "som", "här", "också", "om", "är", "när", "mer", "jag", "med", "du", "podd", "för", "till", "från", "avsnitt", "kan", "av", "att", "har", "man", "inte", "vad", "och", "ett", "vi", "svenska", "hur"]
    private static let fi: Set<String> = ["minä", "sinä", "meidän", "jossa", "jotka", "uusi", "uudet", "viikko", "viikoittain", "jaksossa", "jaksot", "tarinoita", "lapsille", "satuja", "satu", "puhetta", "keskustelu", "kanssamme", "podcastissa", "suomeksi", "sinun", "meille", "joita", "joista", "nyt", "vielä", "sitten", "koska", "myöskin", "eli", "jo", "ole", "oli", "siitä", "tästä", "mukana", "kautta", "olen", "joka", "jakso", "ja", "he", "me", "mitä", "on", "suomi", "kuin", "kun", "hän", "te", "tai", "ei", "niin", "kanssa", "se", "myös", "vain", "kaikki", "ovat", "mutta", "tämä", "olla", "sekä", "että"]
    private static let en: Set<String> = ["our", "that", "from", "it", "you", "to", "episode", "what", "an", "with", "by", "on", "be", "is", "of", "and", "for", "this", "about", "show", "at", "how", "your", "we", "the", "they", "are", "in"]
    private static var cache: [String: String] = [:]

    static func guess(_ text: String) -> String {
        if let hit = cache[text] { return hit }
        let words = text.lowercased().split { !$0.isLetter }.map(String.init)
        var s = 0, f = 0, e = 0
        for w in words {
            if sv.contains(w) { s += 1 }
            if fi.contains(w) { f += 1 }
            if en.contains(w) { e += 1 }
        }
        let lower = text.lowercased()
        if lower.contains("å") { s += 2 }
        // Finska ord känns igen på dubbla vokaler och typiska ändelser (t.ex. "Satuhetki", "Tarinoita", "lapsille")
        // Svenska poddnamn: "Mytologipodden", "Creepypodden"
        s += 2 * words.filter { $0.contains("podd") }.count
        for w in words where w.count >= 4 {
            if ["aa", "ii", "uu", "yy", "ää", "öö", "kk"].contains(where: { w.contains($0) }) { f += 1 }
            if ["ssa", "ssä", "sta", "stä", "lla", "llä", "lle", "nen", "ksi", "ita", "itä", "tti", "ksen", "uja", "ia"].contains(where: { w.hasSuffix($0) }) { f += 1 }
        }
        let r: String
        if f > s && f > e { r = "fi" }
        else if e > s && e >= f { r = "en" }
        else if s > 0 && s >= f { r = "sv" }
        else if lower.contains("å") { r = "sv" }
        else if lower.contains("ä") || lower.contains("ö") { r = "fi" }
        else { r = "en" }
        cache[text] = r
        return r
    }

    /// Kort märkning som visas på omslagen
    static func label(_ code: String) -> String { code.uppercased() }
}
