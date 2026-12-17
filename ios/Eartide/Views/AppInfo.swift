import SwiftUI

/// All information om appen, visas inne i appen (ingen webbläsare)
enum AppInfo {
    static let about: [(String, String)] = [
        ("What is Eartide?", "Eartide is an app for podcasts and audiobooks. Follow shows you like and always pick up where you left off. The app is free, you don't need an account and there are no ads."),
        ("What you can do", "• Home shows your podcasts, what you have started and what is new.\n• How long do you have? starts an episode that fits in 15, 30 or 60 minutes.\n• Sources let you add podcasts and audiobooks with a link or a JSON file.\n• The player has speed, a sleep timer, skips, a queue and casting.\n• Download episodes and listen without internet.\n• Export the podcasts you follow as an OPML file."),
        ("Audiobooks", "Audiobooks are shown in chapter order from the beginning."),
        ("Copyright", "Podcasts and audiobooks belong to their creators. Eartide stores no audio files and plays everything from the creators' own feeds or from the sources you add. Covers are loaded in a smaller size through the image service wsrv.nl. If you want a show removed from Eartide's own catalog, contact us.")
    ]
    static let privacy: [(String, String)] = [
        ("In short", "Eartide collects no personal data. What you do in the app stays on your device."),
        ("No account", "You don't need an account to use Eartide, and the app doesn't ask for your email, phone number or name."),
        ("What is saved on your device", "The shows you follow, where you are in an episode, your queue, liked and downloaded episodes, your history, your sources and your settings are saved only on your device. None of it is sent to us. If you delete the app, all of it is gone."),
        ("No ads and no tracking", "The app has no ads and no tools for analytics or tracking."),
        ("What the app gets from the internet", "The app gets episodes from the shows' own feeds, covers through the image service wsrv.nl, top charts from GitHub and Apple, the sources you have added, and the shared catalog if there is one. As with all internet traffic, those services can see your device's IP address."),
        ("Sources with search", "If you add a source that can search, what you search for is sent to the service that the source uses. Lists from such a source are also loaded from that service."),
        ("Changes", "If the policy changes, this text is updated in the app. Last updated 16 December 2026.")
    ]
    static let terms: [(String, String)] = [
        ("Use", "Eartide is free to use for listening to podcasts and audiobooks for your own use."),
        ("Content", "Podcasts and audiobooks are made by others and belong to their creators. We are not responsible for what is said in them."),
        ("Sources", "Sources are made by other people. Only add sources you trust and that are allowed to share the audio."),
        ("Availability", "We can't promise that everything always works. A feed can for example stop working if its creator removes it."),
        ("Changes", "The app and these terms can change. Last updated 16 December 2026.")
    ]
    static let contact: [(String, String)] = [
        ("Get in touch", "Have you found a problem or do you have an idea? Are you a creator who wants something removed? Write to us."),
        ("How to reach us", "Write on the project's page on GitHub, under Issues:\ngithub.com/Daniel-ape/eartide/issues")
    ]
    static let contactAddress = "https://github.com/Daniel-ape/eartide/issues"
}

/// En sida med rubriker och text, t.ex. integritetspolicyn. Har samma bakåtknapp som inställningarna.
struct InfoPage: View {
    @Environment(\.dismiss) private var dismiss
    let title: String
    let sections: [(String, String)]
    var copyText: String? = nil
    @State private var copied = false

    var body: some View {
        List {
            ForEach(Array(sections.enumerated()), id: \.offset) { _, s in
                Section(I18n.t(s.0)) {
                    Tx(s.1).font(.subheadline).textSelection(.enabled)
                }
                .listRowBackground(Theme.card)
            }
            if let copyText {
                Section {
                    Button {
                        UIPasteboard.general.string = copyText
                        copied = true
                    } label: {
                        Label(copied ? "Kopierad" : "Kopiera adressen", systemImage: copied ? "checkmark" : "doc.on.doc")
                    }
                }
                .listRowBackground(Theme.card)
            }
        }
        .tint(Theme.accent)
        .scrollContentBackground(.hidden)
        .background(ScreenBackground())
        .navigationTitle(I18n.t(title))
        .navigationBarTitleDisplayMode(.inline)
        .navigationBarBackButtonHidden(true)
        .toolbar {
            ToolbarItem(placement: .topBarLeading) {
                Button { dismiss() } label: { Image(systemName: "chevron.left").fontWeight(.semibold) }
                    .accessibilityLabel("Tillbaka")
            }
        }
    }
}
