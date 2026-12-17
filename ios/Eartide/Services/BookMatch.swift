import Foundation

/// Decides if two titles are the same book, so the sources can be asked for a title that another source found
enum BookMatch {
    private static let noise: Set<String> = ["the", "a", "an", "en", "ett", "unabridged", "abridged", "oforkortad", "audiobook", "ljudbok"]

    private static func swap(_ s: String, _ pattern: String, _ with: String) -> String {
        s.replacingOccurrences(of: pattern, with: with, options: [.regularExpression, .caseInsensitive])
    }

    /// "The Whale: A Novel (Unabridged)" becomes "The Whale"
    private static func main(_ title: String) -> String {
        let plain = swap(title, #"\([^)]*\)|\[[^\]]*\]"#, " ").trimmingCharacters(in: .whitespaces)
        let first = swap(plain, #"(:|;|, or |\s[-–—]\s).*$"#, "").trimmingCharacters(in: .whitespaces)
        return first.isEmpty ? (plain.isEmpty ? title : plain) : first
    }

    private static func isNumber(_ s: String) -> Bool { s.allSatisfy(\.isNumber) }

    private static func words(_ s: String) -> Set<String> {
        let plain = s.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: Locale(identifier: "en_US_POSIX")).lowercased()
        return Set(plain.split { !$0.isLetter && !$0.isNumber }.map(String.init).filter { ($0.count > 1 || isNumber($0)) && !noise.contains($0) })
    }

    private static func numbers(_ s: String) -> Set<String> { words(s).filter(isNumber) }

    /// What a source is asked for
    static func query(_ title: String) -> String {
        let m = swap(swap(main(title), "[-–—,]", " "), #"\s+"#, " ").trimmingCharacters(in: .whitespaces)
        let short = swap(m, #"^(the|an?|en|ett)\s+"#, "")
        return short.isEmpty ? m : short
    }

    /// 0 to 100. Another author or another number in a series is never a match.
    static func score(_ title: String, _ author: String, _ otherTitle: String, _ otherAuthor: String) -> Int {
        let a = words(main(title)), b = words(main(otherTitle))
        guard !a.isEmpty, !b.isEmpty, numbers(title) == numbers(otherTitle) else { return 0 }
        let by = words(author), otherBy = words(otherAuthor)
        let known = !by.isEmpty && !otherBy.isEmpty
        if known && by.isDisjoint(with: otherBy) { return 0 }
        let same = 200 * a.intersection(b).count / (a.count + b.count)
        return same < 70 ? 0 : known ? same : same * 9 / 10
    }

    /// Some services only have a file name, such as "Bram Stoker - Dracula"
    static func best(_ title: String, _ author: String, _ otherTitle: String, _ otherAuthor: String) -> Int {
        let whole = score(title, author, otherTitle, otherAuthor)
        let parts = otherTitle.split(separator: /\s[-–—]\s/).map(String.init)
        guard otherAuthor.isEmpty, !author.isEmpty, parts.count > 1 else { return whole }
        return parts.reduce(whole) { m, part in max(m, score(title, author, part, parts.filter { $0 != part }.joined(separator: " "))) }
    }
}
