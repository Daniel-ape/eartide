import SwiftUI

/// The logo: an E made of sound waves, drawn in a 100 x 100 box. Part 0 is the stem and 1...3 are the waves.
private struct MarkShape: Shape {
    let part: Int
    func path(in r: CGRect) -> Path {
        var p = Path()
        var at = CGPoint.zero
        func curve(_ a: CGFloat, _ b: CGFloat, _ c: CGFloat, _ d: CGFloat, _ x: CGFloat, _ y: CGFloat) {
            let end = CGPoint(x: at.x + x, y: at.y + y)
            p.addCurve(to: end, control1: CGPoint(x: at.x + a, y: at.y + b), control2: CGPoint(x: at.x + c, y: at.y + d))
            at = end
        }
        at = CGPoint(x: 24, y: [22, 22, 50, 78][part])
        p.move(to: at)
        switch part {
        case 0: p.addLine(to: CGPoint(x: 24, y: 78))
        case 2: curve(7, -8, 14, -8, 21, 0); curve(7, 8, 14, 8, 19, 1)
        default: curve(9, -9, 17, -9, 26, 0); curve(9, 9, 17, 9, 26, 0)
        }
        return p.applying(CGAffineTransform(scaleX: r.width / 100, y: r.height / 100))
    }
}

struct EartideMark: View {
    let color: Color
    let size: CGFloat
    /// false to true draws the mark like waves rolling in
    var drawn = true
    var body: some View {
        ZStack {
            ForEach(0..<4, id: \.self) { i in
                MarkShape(part: i).trim(from: 0, to: drawn ? 1 : 0)
                    .stroke(color, style: StrokeStyle(lineWidth: size * 0.115, lineCap: .round, lineJoin: .round))
                    .opacity(drawn ? 1 : 0)
                    .animation(.timingCurve(0.5, 0, 0.1, 1, duration: 0.6).delay(Double(i) * 0.1), value: drawn)
            }
        }
        .frame(width: size, height: size)
    }
}

/// The app icon as a picture
struct EartideIcon: View {
    let size: CGFloat
    var body: some View {
        EartideMark(color: Themes.black.onAccent, size: size * 0.66)
            .frame(width: size, height: size)
            .background(Themes.black.accent, in: RoundedRectangle(cornerRadius: size * 0.225, style: .continuous))
            .accessibilityHidden(true)
    }
}

extension View {
    func outlinedCard(_ color: Color, radius: CGFloat) -> some View {
        background(color, in: RoundedRectangle(cornerRadius: radius, style: .continuous))
            .overlay { RoundedRectangle(cornerRadius: radius, style: .continuous).strokeBorder(Theme.line, lineWidth: 1) }
    }
}

/// The part that has been played, as a wave that gets calm just before the place where you are
private struct WaveShape: Shape {
    var fraction: Double
    let amplitude: CGFloat
    let wavelength: CGFloat
    let stroke: CGFloat
    var animatableData: Double { get { fraction } set { fraction = newValue } }

    func path(in r: CGRect) -> Path {
        let start = stroke / 2, end = min(r.width - stroke / 2, max(start, r.width * fraction))
        var p = Path()
        p.move(to: CGPoint(x: start, y: r.midY))
        var x = start
        while x < end {
            let calm = min(1, (end - x) / (wavelength * 0.6))
            p.addLine(to: CGPoint(x: x, y: r.midY + amplitude * calm * sin((x - start) / wavelength * 2 * .pi)))
            x += 1.5
        }
        p.addLine(to: CGPoint(x: end, y: r.midY))
        return p
    }
}

/// The tide line: what you have heard is a wave, what is left is still water
struct WaveLine: View {
    let fraction: Double
    var color: Color = Theme.accent
    var rest: Color = .white.opacity(0.2)
    var amplitude: CGFloat = 2.8
    var wavelength: CGFloat = 18
    var stroke: CGFloat = 3.6
    var knob: CGFloat = 0

    var body: some View {
        GeometryReader { g in
            let f = min(1, max(0, fraction)), x = g.size.width * f
            ZStack(alignment: .leading) {
                Capsule().fill(rest).frame(width: max(0, g.size.width - x), height: stroke).offset(x: x)
                if f > 0 {
                    WaveShape(fraction: f, amplitude: amplitude, wavelength: wavelength, stroke: stroke)
                        .stroke(color, style: StrokeStyle(lineWidth: stroke, lineCap: .round, lineJoin: .round))
                }
                if knob > 0 { Circle().fill(color).frame(width: knob, height: knob).offset(x: min(max(0, x - knob / 2), g.size.width - knob)) }
            }
            .frame(maxHeight: .infinity)
        }
        .frame(height: max(amplitude * 2 + stroke, knob) + 2)
        .accessibilityHidden(true)
    }
}

struct PlayedBar: View {
    let fraction: Double
    var body: some View { WaveLine(fraction: fraction) }
}

@MainActor
func playedFraction(_ e: Episode, library: Library, player: Player) -> Double {
    let current = player.current?.id == e.id
    let total = current && player.duration > 0 ? player.duration : e.duration ?? 0
    let pos = current ? player.currentTime : library.position(for: e)
    return total > 0 ? min(1, max(0, pos / total)) : 0
}

/// Your podcasts: small cards, two in a row on iPhone and three on iPad
struct YourPodcasts: View {
    @EnvironmentObject var library: Library
    @Environment(\.horizontalSizeClass) private var sizeClass
    let pods: [Podcast]

    var body: some View {
        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: sizeClass == .regular ? 3 : 2), spacing: 10) {
            ForEach(pods) { p in
                let n = library.newCount(p.feedURL)
                NavigationLink(value: p) {
                    HStack(spacing: 10) {
                        Artwork(url: p.artworkURL, size: 44, radius: 11)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(verbatim: p.title).font(.system(size: 14, weight: .semibold)).foregroundStyle(.white).lineLimit(1)
                            Text(verbatim: n == 0 ? "Nothing new" : (n == 1 ? "1 new episode" : "\(n) new episodes"))
                                .font(.system(size: 12)).foregroundStyle(n > 0 ? Theme.accent : Theme.secondary).lineLimit(1)
                        }
                        Spacer(minLength: 0)
                    }
                    .padding(.leading, 8).padding(.trailing, 10)
                    .frame(height: 60)
                    .outlinedCard(Theme.card, radius: 16)
                }
                .buttonStyle(PressableStyle())
            }
        }
        .padding(.horizontal, 16)
    }
}

/// How long do you have? Pick a time and an episode that fits starts playing
struct PickCard: View {
    @EnvironmentObject var library: Library
    @EnvironmentObject var player: Player
    @AppStorage("pickMinutes") private var picked = 30
    @State private var message: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 12) {
                WaveSign().stroke(Theme.accent, style: StrokeStyle(lineWidth: 2.5, lineCap: .round))
                    .overlay(alignment: .leading) { Circle().fill(Theme.accent).frame(width: 8, height: 8).padding(.leading, 7) }
                    .frame(width: 44, height: 44)
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text("How long do you have?").font(.system(size: 17, weight: .bold))
                    Text(verbatim: message ?? "Get an episode you can finish").font(.system(size: 14)).foregroundStyle(Theme.secondary)
                }
            }
            HStack(spacing: 8) {
                ForEach([(15, "15 min"), (30, "30 min"), (60, "1 hour")], id: \.0) { m, label in
                    let on = picked == m
                    Button {
                        picked = m
                        if let e = pick(m) { message = nil; player.playAndOpen(e) } else { message = "No unplayed episode fits in \(label)" }
                    } label: {
                        Text(verbatim: label)
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(on ? Theme.onAccent : .white)
                            .frame(maxWidth: .infinity).frame(height: 44)
                            .background(on ? Theme.accent : Color.white.opacity(0.09), in: Capsule())
                    }
                    .buttonStyle(PressableStyle())
                    .accessibilityIdentifier("pick-\(m)")
                }
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .outlinedCard(Theme.mini, radius: 28)
    }

    /// Finds an unplayed episode from the podcasts you follow that fits in the time you have
    private func pick(_ minutes: Int) -> Episode? {
        let target = Double(minutes) * 60
        var fits: [(e: Episode, left: Double)] = []
        for p in library.subscriptions where !p.isAudiobook {
            for e in (library.episodesByFeed[p.feedURL] ?? []).prefix(40) {
                guard let d = e.duration, !library.isPlayed(e), e.id != player.current?.id else { continue }
                let left = d - library.position(for: e)
                if left > 60 && left <= target * 1.03 { fits.append((e, left)) }
            }
        }
        let close = fits.filter { $0.left >= target * 0.6 }
        if close.isEmpty { return fits.sorted { $0.left > $1.left }.prefix(4).randomElement()?.e }
        let newest = close.sorted { ($0.e.pubDate ?? .distantPast) > ($1.e.pubDate ?? .distantPast) }
        return newest.prefix(12).randomElement()?.e
    }
}

private struct WaveSign: Shape {
    func path(in r: CGRect) -> Path {
        let u = r.width / 44, c = CGPoint(x: 11 * u, y: 22 * u)
        var p = Path()
        for radius in [12.0, 20.0, 28.0] {
            let a = 42.0 * .pi / 180
            p.move(to: CGPoint(x: c.x + radius * u * cos(-a), y: c.y + radius * u * sin(-a)))
            p.addArc(center: c, radius: radius * u, startAngle: .radians(-a), endAngle: .radians(a), clockwise: false)
        }
        return p
    }
}

/// What you were listening to, in the colors of its cover. One tap continues.
struct HeroCard: View {
    @EnvironmentObject var library: Library
    @EnvironmentObject var player: Player
    let episode: Episode
    @State private var cover: Palette?

    var body: some View {
        let top = cover?.top ?? Theme.card2
        Button { player.playAndOpen(episode) } label: {
            VStack(spacing: 14) {
                HStack(spacing: 14) {
                    Artwork(url: episode.artworkURL, size: 92, radius: 19)
                    VStack(alignment: .leading, spacing: 4) {
                        Text(verbatim: episode.title).font(.system(size: 19, weight: .bold)).tracking(-0.3).lineLimit(2).multilineTextAlignment(.leading)
                        Text(verbatim: episode.podcastTitle).font(.system(size: 14)).foregroundStyle(.white.opacity(0.8)).lineLimit(1)
                    }
                    Spacer(minLength: 0)
                }
                Spacer(minLength: 0)
                HStack(spacing: 14) {
                    VStack(alignment: .leading, spacing: 5) {
                        WaveLine(fraction: playedFraction(episode, library: library, player: player), color: cover?.accent ?? .white,
                                 rest: .white.opacity(0.26), amplitude: 4, wavelength: 24, stroke: 4.5)
                        Text(verbatim: remainingLabel(episode, library: library, player: player)).font(.system(size: 13, weight: .semibold)).foregroundStyle(.white.opacity(0.88))
                    }
                    Image(systemName: "play.fill").font(.system(size: 22, weight: .bold)).foregroundStyle(.black)
                        .frame(width: 54, height: 54).background(.white, in: Circle())
                }
            }
            .foregroundStyle(.white)
            .padding(14)
            .background(LinearGradient(colors: [top.mix(with: .white, by: 0.1), top.mix(with: .black, by: 0.42)], startPoint: .topLeading, endPoint: .bottomTrailing),
                        in: RoundedRectangle(cornerRadius: 30, style: .continuous))
        }
        .buttonStyle(PressableStyle())
        .accessibilityLabel("Continue \(episode.title), \(episode.podcastTitle)")
        .accessibilityIdentifier("hero")
        .task(id: episode.artworkURL) { cover = await coverPalette(episode.artworkURL) }
    }
}

/// An episode as a big cover with its title below
struct EpisodeTile: View {
    @EnvironmentObject var player: Player
    let episode: Episode

    var body: some View {
        Button { player.playAndOpen(episode) } label: {
            VStack(alignment: .leading, spacing: 2) {
                Artwork(url: episode.artworkURL, size: 152, radius: 18).padding(.bottom, 7)
                Text(verbatim: episode.title).font(.system(size: 15, weight: .semibold)).foregroundStyle(.white).lineLimit(1)
                Text(verbatim: [episode.podcastTitle, episode.duration?.shortDuration ?? ""].filter { !$0.isEmpty }.joined(separator: ", "))
                    .font(.system(size: 13)).foregroundStyle(Theme.secondary).lineLimit(1)
            }
            .frame(width: 152, alignment: .leading)
        }
        .buttonStyle(PressableStyle())
    }
}

/// Browse: the biggest categories as picture tiles
struct CategoryTiles: View {
    let items: [Podcast]
    let books: Bool
    let featured: Set<String>

    private var cards: [(String, Podcast)] {
        var used = Set<String>()
        return Dictionary(grouping: items) { Theme.categoryName($0.category) ?? "" }
            .filter { !$0.key.isEmpty }
            .sorted { ($0.value.count, $1.key) > ($1.value.count, $0.key) }
            .map { name, list in
                let pick = list.first { featured.contains($0.feedURL) && !used.contains($0.feedURL) } ?? list.first { !used.contains($0.feedURL) } ?? list[0]
                used.insert(pick.feedURL)
                return (name, pick)
            }
    }

    var body: some View {
        let all = cards
        HStack(alignment: .firstTextBaseline) {
            Text("Browse").font(.system(size: 21, weight: .bold)).tracking(-0.3).accessibilityAddTraits(.isHeader)
            Spacer()
            if all.count > 8 {
                NavigationLink(value: DiscoverRoute(books: books)) { Text("Visa alla") }
                    .font(.subheadline.weight(.semibold)).foregroundStyle(Theme.accent)
            }
        }
        .padding(.horizontal, 16).padding(.top, 30).padding(.bottom, 12)
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 160, maximum: 320), spacing: 10)], spacing: 10) {
            ForEach(all.prefix(8), id: \.0) { name, cover in
                NavigationLink(value: CategoryRoute(name: name, books: books)) { DiscoverCard(name: name, cover: cover) }
                    .buttonStyle(PressableStyle())
            }
        }
        .padding(.horizontal, 16)
    }
}

/// The audiobook you are listening to, at the top of Audiobooks
struct BookToContinue: View {
    @EnvironmentObject var library: Library
    @EnvironmentObject var player: Player
    let episode: Episode

    var body: some View {
        HStack(spacing: 16) {
            Artwork(url: episode.artworkURL, size: 116, radius: 18)
            VStack(alignment: .leading, spacing: 3) {
                Text(verbatim: episode.podcastTitle).font(.system(size: 20, weight: .bold)).lineLimit(1)
                Text(verbatim: episode.title).font(.system(size: 14)).foregroundStyle(Theme.secondary).lineLimit(1)
                PlayedBar(fraction: playedFraction(episode, library: library, player: player)).padding(.vertical, 9)
                Button { player.playAndOpen(episode) } label: {
                    Label("Resume", systemImage: "play.fill")
                        .font(.system(size: 15, weight: .bold)).foregroundStyle(.black)
                        .padding(.horizontal, 18).frame(height: 44)
                        .background(.white, in: Capsule())
                }
                .buttonStyle(PressableStyle())
            }
            Spacer(minLength: 0)
        }
        .padding(14)
        .frame(maxWidth: 560)
        .outlinedCard(Theme.mini, radius: 28)
        .padding(.horizontal, 16).padding(.top, 22)
    }
}
