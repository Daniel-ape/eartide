import SwiftUI

/// Which of your sources have the whole book. Shown for titles that were found by a source without the sound.
struct BookSourcesView: View {
    let podcast: Podcast
    private let sources = Sources.shared

    var body: some View {
        let list = sources.copySources(podcast.feedURL)
        VStack(alignment: .leading, spacing: 20) {
            if list.isEmpty {
                Text("None of your sources can look for the whole book. Add one that has the audio, for example LibriVox.")
                    .font(.system(size: 15)).foregroundStyle(Theme.secondary)
            }
            ForEach(list, id: \.url) { s in SourceAnswer(source: s, podcast: podcast) }
            HStack(spacing: 10) {
                NavigationLink { SourcesView() } label: { pill(Label("Add a source", systemImage: "plus")) }
                    .buttonStyle(PressableStyle())
                if let page = sources.page(podcast.feedURL) {
                    Link(destination: page) {
                        pill(Text(verbatim: "Open on " + (page.host()?.replacingOccurrences(of: "www.", with: "") ?? "the web")))
                    }
                }
            }
        }
        .frame(maxWidth: 640, alignment: .leading)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 18).padding(.vertical, 18)
    }

    private func pill(_ content: some View) -> some View {
        content.font(.system(size: 15, weight: .semibold)).foregroundStyle(.white).lineLimit(1)
            .padding(.horizontal, 16).frame(height: 44).background(Theme.card2, in: Capsule())
    }
}

private struct SourceAnswer: View {
    let source: Source
    let podcast: Podcast
    @State private var found: [Sources.Copy]?
    @State private var failed: String?
    @State private var attempt = 0

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text(verbatim: source.parsed.name).font(.system(size: 17, weight: .semibold)).lineLimit(1)
                Spacer()
                if failed != nil {
                    Text("No answer").foregroundStyle(Theme.secondary)
                } else if let found {
                    Text(verbatim: found.isEmpty ? "Not available" : "\(found.count) found")
                        .foregroundStyle(found.isEmpty ? Theme.secondary : Theme.accent)
                } else {
                    ProgressView().controlSize(.small).accessibilityLabel("Looking")
                }
            }
            .font(.system(size: 15, weight: .medium))
            if let failed {
                Text(verbatim: failed).font(.system(size: 14)).foregroundStyle(Theme.secondary)
                Button("Try again") { attempt += 1 }.font(.system(size: 15, weight: .semibold)).tint(Theme.accent)
            }
            ForEach(found ?? []) { c in
                NavigationLink(value: c.podcast) {
                    HStack(spacing: 12) {
                        Artwork(url: c.podcast.artworkURL ?? podcast.artworkURL, size: 50, radius: 11)
                        VStack(alignment: .leading, spacing: 3) {
                            Text(verbatim: c.podcast.title).font(.system(size: 16, weight: .semibold)).lineLimit(2).multilineTextAlignment(.leading)
                            Text(verbatim: [c.podcast.author, "\(c.score)% match"].filter { !$0.isEmpty }.joined(separator: ", "))
                                .font(.system(size: 13)).foregroundStyle(Theme.secondary).lineLimit(1)
                        }
                        Spacer(minLength: 0)
                        Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(Theme.secondary)
                    }
                    .foregroundStyle(.white)
                    .padding(10).padding(.trailing, 4)
                    .background(Theme.card, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(.white.opacity(0.08)))
                }
                .buttonStyle(PressableStyle())
                .accessibilityIdentifier("copy")
            }
        }
        .task(id: "\(podcast.feedURL) \(attempt)") {
            guard found == nil || failed != nil else { return }
            failed = nil
            do { found = try await Sources.shared.copies(source, podcast) } catch {
                if Task.isCancelled { return }
                failed = (error as? SourceError).map { $0.message.hasPrefix("error") ? "The service answered with: " + $0.message : $0.message } ?? "The service did not answer."
            }
        }
    }
}
