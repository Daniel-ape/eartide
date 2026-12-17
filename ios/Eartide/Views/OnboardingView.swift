import SwiftUI
import UniformTypeIdentifiers

/// Lets the user pick an OPML file from another podcast app and follows everything in it
struct OPMLImportButton<L: View>: View {
    @EnvironmentObject var library: Library
    var onDone: () -> Void = {}
    @ViewBuilder let label: () -> L
    @State private var picking = false
    @State private var message: String?

    var body: some View {
        Button { picking = true } label: { label() }
            .fileImporter(isPresented: $picking, allowedContentTypes: [UTType(filenameExtension: "opml"), .xml, .data].compactMap { $0 }) { result in
                guard case .success(let url) = result else { return }
                let open = url.startAccessingSecurityScopedResource()
                defer { if open { url.stopAccessingSecurityScopedResource() } }
                let n = (try? Data(contentsOf: url)).map { library.importOPML($0) } ?? 0
                if n > 0 { onDone() } else { message = "No new podcasts in that file" }
            }
            .alert(message ?? "", isPresented: Binding(get: { message != nil }, set: { if !$0 { message = nil } })) { Button("OK", role: .cancel) {} }
    }
}

/// Shown the first time the app is opened: welcome, topics, and shows to follow
struct OnboardingView: View {
    var onFinish: () -> Void
    @EnvironmentObject var library: Library
    @ObservedObject private var charts = TopCharts.shared
    @State private var step = 0
    @State private var forward = true
    @State private var topics = Set<String>()
    @State private var picked: [Podcast] = []

    private let soft = Color(white: 0.77)

    var body: some View {
        ZStack {
            Color.black.ignoresSafeArea()
            Group {
                switch step {
                case 0: welcome
                case 1: pickTopics
                default: pickShows
                }
            }
            .transition(.asymmetric(insertion: .offset(x: forward ? 60 : -60).combined(with: .opacity), removal: .offset(x: forward ? -60 : 60).combined(with: .opacity)))
        }
        .foregroundStyle(.white)
        .task { await charts.refresh() }
    }

    private func go(_ to: Int) {
        forward = to > step
        withAnimation(.spring(response: 0.4, dampingFraction: 0.9)) { step = to }
    }

    private func pink(_ title: String, _ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(verbatim: title).font(.system(size: 18, weight: .bold)).foregroundStyle(Themes.black.onAccent)
                .frame(maxWidth: .infinity).frame(height: 56).background(Themes.black.accent, in: Capsule())
        }
        .buttonStyle(PressableStyle())
    }

    // MARK: 1. Welcome

    private var welcome: some View {
        GeometryReader { g in
            let wide = g.size.width > 900
            ZStack(alignment: .bottom) {
                TideOfCovers(covers: charts.suggestions(Set(TopCharts.topics.map(\.name))).compactMap(\.artworkURL))
                    .frame(width: g.size.width, height: g.size.height, alignment: .top)
                LinearGradient(stops: [.init(color: .clear, location: 0.36), .init(color: .black, location: wide ? 0.72 : 0.58)], startPoint: .top, endPoint: .bottom)
                    .ignoresSafeArea()
                let layout = wide ? AnyLayout(HStackLayout(alignment: .bottom, spacing: 60)) : AnyLayout(VStackLayout(alignment: .leading, spacing: 30))
                layout {
                    VStack(alignment: .leading, spacing: 14) {
                        Text("Welcome to Eartide").font(.system(size: wide ? 62 : 42, weight: .bold)).tracking(wide ? -2.2 : -1.4).accessibilityAddTraits(.isHeader)
                        Text("Follow shows you like and always pick up where you left off. No account needed.")
                            .font(.system(size: wide ? 20 : 17)).lineSpacing(4).foregroundStyle(soft).frame(maxWidth: 520, alignment: .leading)
                    }
                    .fixedSize(horizontal: false, vertical: true)
                    if wide { Spacer(minLength: 0) }
                    VStack(spacing: 6) {
                        pink("Get started") { go(1) }
                        OPMLImportButton(onDone: onFinish) {
                            Text("Import from another app").font(.system(size: 16, weight: .semibold)).frame(maxWidth: .infinity).frame(height: 52).contentShape(Rectangle())
                        }
                        .buttonStyle(PressableStyle())
                    }
                    .frame(maxWidth: wide ? 330 : .infinity)
                }
                .frame(maxWidth: wide ? .infinity : 520)
                .padding(.horizontal, wide ? 64 : 26)
                .padding(.bottom, wide ? 40 : 8)
            }
        }
    }

    // MARK: 2. Topics

    private func bar(_ n: Int) -> some View {
        HStack(spacing: 16) {
            Button { go(n - 1) } label: {
                Image(systemName: "chevron.left").font(.system(size: 18, weight: .semibold)).frame(width: 44, height: 44).background(Themes.black.card2, in: Circle())
            }
            .accessibilityLabel("Back")
            WaveLine(fraction: Double(n) / 2, color: Themes.black.accent, rest: Color(white: 0.18), amplitude: 4, wavelength: 24, stroke: 4.5)
            Button(action: onFinish) { Text("Skip").font(.system(size: 16, weight: .semibold)).foregroundStyle(soft).frame(height: 44).contentShape(Rectangle()) }
        }
        .buttonStyle(PressableStyle())
    }

    private func page<C: View>(_ n: Int, _ title: String, _ text: String, button: String, action: @escaping () -> Void, @ViewBuilder content: () -> C) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                bar(n)
                Text(verbatim: title).font(.system(size: 34, weight: .bold)).tracking(-1).padding(.top, 24).accessibilityAddTraits(.isHeader)
                Text(verbatim: text).font(.system(size: 16)).lineSpacing(3).foregroundStyle(soft).padding(.top, 10).padding(.bottom, 22)
                content()
            }
            .padding(.horizontal, 22).padding(.top, 6).padding(.bottom, 20)
            .frame(maxWidth: 700).frame(maxWidth: .infinity)
        }
        .safeAreaInset(edge: .bottom) {
            pink(button, action).frame(maxWidth: 656).padding(.horizontal, 22).padding(.top, 34).padding(.bottom, 8).frame(maxWidth: .infinity)
                .background(LinearGradient(stops: [.init(color: .clear, location: 0), .init(color: .black, location: 0.36)], startPoint: .top, endPoint: .bottom).ignoresSafeArea())
        }
    }

    private var pickTopics: some View {
        var used = Set<String>()
        let cards: [(String, String?)] = TopCharts.topics.map { t in
            (t.name, charts.inTopic(t.name).lazy.compactMap(\.artworkURL).first { used.insert($0).inserted })
        }
        return page(1, "What do you like to listen to?", "Pick as many as you want.", button: "Continue", action: { go(2) }) {
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 150, maximum: 340), spacing: 12)], spacing: 12) {
                ForEach(cards, id: \.0) { name, art in topicCard(name, art) }
            }
        }
    }

    private func topicCard(_ name: String, _ art: String?) -> some View {
        let on = topics.contains(name)
        let shape = RoundedRectangle(cornerRadius: 24, style: .continuous)
        return Button { if on { topics.remove(name) } else { topics.insert(name) } } label: {
            Color.clear.frame(height: 108).frame(maxWidth: .infinity)
                .overlay { RemoteImage(url: art, maxPixel: 400) { Themes.black.card2 } }
                .overlay { LinearGradient(colors: [.black.opacity(0.1), .black.opacity(0.8)], startPoint: .top, endPoint: .bottom) }
                .overlay(alignment: .bottomLeading) { Text(verbatim: name).font(.system(size: 17, weight: .bold)).padding(.leading, 14).padding(.bottom, 12) }
                .clipShape(shape)
                .overlay { if on { shape.strokeBorder(Themes.black.accent, lineWidth: 3) } }
                .overlay(alignment: .topTrailing) {
                    if on {
                        Image(systemName: "checkmark").font(.system(size: 14, weight: .heavy)).foregroundStyle(Themes.black.onAccent)
                            .frame(width: 30, height: 30).background(Themes.black.accent, in: Circle()).padding(10).transition(.scale.combined(with: .opacity))
                    }
                }
                .contentShape(shape)
        }
        .buttonStyle(PressableStyle())
        .animation(.spring(response: 0.3, dampingFraction: 0.7), value: on)
        .sensoryFeedback(.selection, trigger: on)
        .accessibilityLabel(name)
        .accessibilityAddTraits(on ? .isSelected : [])
    }

    // MARK: 3. Shows

    private var pickShows: some View {
        let shows = charts.suggestions(topics)
        let label = picked.isEmpty ? "Start without following" : (picked.count == 1 ? "Start with 1 show" : "Start with \(picked.count) shows")
        let text = shows.isEmpty ? "The charts could not be loaded. You can find shows later under Podcasts."
            : (topics.isEmpty ? "Popular right now." : "Popular right now in the topics you picked.")
        return page(2, "Follow a few shows", text, button: label, action: {
            for p in picked.reversed() where !library.isSubscribed(p) { library.toggleSubscription(p) }
            onFinish()
        }) {
            LazyVStack(spacing: 16) {
                ForEach(Array(shows.enumerated()), id: \.element.feedURL) { i, p in
                    let on = picked.contains { $0.feedURL == p.feedURL }
                    HStack(spacing: 14) {
                        Artwork(url: p.artworkURL, size: 68, radius: 15)
                        VStack(alignment: .leading, spacing: 3) {
                            Text(verbatim: p.title).font(.system(size: 17, weight: .semibold)).lineLimit(2)
                            Text(verbatim: Theme.categoryName(p.category).map(I18n.t) ?? p.author).font(.system(size: 14)).foregroundStyle(Themes.black.secondary).lineLimit(1)
                        }
                        Spacer(minLength: 0)
                        Button { if on { picked.removeAll { $0.feedURL == p.feedURL } } else { picked.append(p) } } label: {
                            Text(verbatim: on ? "Following" : "Follow").font(.system(size: 15, weight: .bold)).foregroundStyle(on ? Themes.black.accent : .black)
                                .frame(width: 104, height: 44).background(on ? Themes.black.card2 : .white, in: Capsule())
                        }
                        .buttonStyle(PressableStyle())
                        .sensoryFeedback(.selection, trigger: on)
                        .accessibilityLabel((on ? "Following " : "Follow ") + p.title)
                        .accessibilityIdentifier("suggestion-\(i)")
                    }
                }
            }
        }
    }
}

/// Covers from the top charts, lying on three waves as in the logo. They roll in once.
private struct TideOfCovers: View {
    let covers: [String]
    @State private var shown = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    private static let colors: [Color] = [0xB5352A, 0x5B3FD0, 0xFFD23F, 0x0F4A47, 0xF7B5C8, 0xF26A36, 0x1C7C4A, 0x2B2F3B, 0xBFE3C0, 0x3D7BC9, 0xDDE8C4, 0xA9CBE0].map { (v: Int) in
        Color(red: Double(v >> 16 & 255) / 255, green: Double(v >> 8 & 255) / 255, blue: Double(v & 255) / 255)
    }

    var body: some View {
        GeometryReader { g in
            let size: CGFloat = g.size.width > 600 ? 150 : 122
            let gap = size * 0.107, amp = size * 0.13, length = size * 3.03
            let count = Int((g.size.width + size) / (size + gap)) + 2
            ZStack(alignment: .topLeading) {
                ForEach(0..<3, id: \.self) { row in
                    ForEach(0..<count, id: \.self) { i in
                        let x = -size * 0.62 + CGFloat(row) * size * 0.3 + CGFloat(i) * (size + gap)
                        let phase = Double((x + size / 2) / length) * 2 * .pi + Double(row) * 0.9
                        let y = amp + amp * CGFloat(sin(phase)) + CGFloat(row) * size * 1.23
                        let turn = atan(Double(amp) * 2 * .pi / Double(length) * cos(phase)) * 0.62
                        let n = row * 5 + i
                        cover(n, size).rotationEffect(.radians(turn)).offset(x: x + (shown || reduceMotion ? 0 : (row == 1 ? -150 : 150)), y: y)
                    }
                }
            }
            .opacity(shown ? 1 : 0)
        }
        .accessibilityHidden(true)
        .onAppear { withAnimation(.timingCurve(0.16, 1, 0.3, 1, duration: 1.5).delay(0.6)) { shown = true } }
    }

    private func cover(_ n: Int, _ size: CGFloat) -> some View {
        Color.clear.frame(width: size, height: size)
            .overlay { RemoteImage(url: covers.isEmpty ? nil : covers[n % covers.count], maxPixel: 400) { Self.colors[n % Self.colors.count] } }
            .clipShape(RoundedRectangle(cornerRadius: size * 0.2, style: .continuous))
    }
}
