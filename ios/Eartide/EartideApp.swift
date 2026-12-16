import SwiftUI
import UIKit

@main
struct EartideApp: App {
    @StateObject private var library: Library
    @StateObject private var player: Player
    @StateObject private var catalog = CatalogService()

    init() {
        I18n.install()
        UIScrollView.appearance().showsVerticalScrollIndicator = false
        UIScrollView.appearance().showsHorizontalScrollIndicator = false
        CastManager.setup()
        let lib = Library()
        NewEpisodes.library = lib
        Sources.shared.library = lib
        _library = StateObject(wrappedValue: lib)
        _player = StateObject(wrappedValue: Player(library: lib))
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(\.locale, Locale(identifier: I18n.lang))
                .environmentObject(library)
                .environmentObject(player)
                .environmentObject(player.clock)
                .environmentObject(catalog)
                .scrollIndicators(.hidden)
                .preferredColorScheme(.dark)
        }
        // Notifications about new episodes: iOS wakes the app in the background now and then
        .backgroundTask(.appRefresh(NewEpisodes.taskID)) {
            await NewEpisodes.runInBackground()
        }
    }
}
