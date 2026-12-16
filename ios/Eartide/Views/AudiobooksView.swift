import SwiftUI

/// Ljudböcker: egen flik med utvalda böcker, nya böcker, kategorier och alla böcker
struct BookRow: View {
    let books: [Podcast]

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            LazyHStack(alignment: .top, spacing: 12) {
                ForEach(books) { b in
                    NavigationLink(value: b) { PodcastTile(podcast: b) }
                        .buttonStyle(PressableStyle())
                }
            }
            .padding(.horizontal, 16)
        }
    }
}

/// Alla ljudböcker i två kolumner
private struct BookGrid: View {
    let books: [Podcast]

    var body: some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 150, maximum: 240), spacing: 14)], spacing: 18) {
            ForEach(books) { b in
                NavigationLink(value: b) {
                    VStack(alignment: .leading, spacing: 3) {
                        Artwork(url: b.artworkURL, radius: 14)
                        Text(b.title).font(.subheadline.weight(.semibold)).foregroundStyle(.white).lineLimit(1)
                            .padding(.top, 4)
                        Text(b.author).font(.caption).foregroundStyle(Theme.secondary).lineLimit(1)
                    }
                }
                .buttonStyle(PressableStyle())
            }
        }
        .padding(.horizontal, 16)
    }
}
