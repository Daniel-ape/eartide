import SwiftUI
import AVKit
import UniformTypeIdentifiers

/// Rund profilbild med initial (eller en figur om inget namn finns)
struct ProfileAvatar: View {
    let name: String
    var size: CGFloat = 40
    var busy = false

    var body: some View {
        ZStack {
            Circle().fill(LinearGradient(colors: [Theme.deep, Theme.accent2],
                                         startPoint: .topLeading, endPoint: .bottomTrailing))
            if let first = name.trimmingCharacters(in: .whitespaces).first {
                Text(String(first).uppercased())
                    .font(.system(size: size * 0.42, weight: .heavy))
                    .foregroundStyle(Theme.onAccent)
            } else {
                Image(systemName: "person.fill")
                    .font(.system(size: size * 0.42, weight: .semibold))
                    .foregroundStyle(Theme.onAccent)
            }
        }
        .frame(width: size, height: size)
        .overlay(alignment: .bottomTrailing) {
            if busy {
                Circle()
                    .fill(Theme.accent)
                    .frame(width: size * 0.3, height: size * 0.3)
                    .overlay(Circle().stroke(Theme.bg, lineWidth: 2))
            }
        }
    }
}

/// AirPlay-knapp (systemets egen)
struct AirPlayButton: UIViewRepresentable {
    func makeUIView(context: Context) -> AVRoutePickerView {
        let v = AVRoutePickerView()
        v.tintColor = .white
        v.activeTintColor = UIColor(Theme.accent)
        v.prioritizesVideoDevices = false
        return v
    }

    func updateUIView(_ uiView: AVRoutePickerView, context: Context) {}
}

/// Inställningarna, som öppnas i helskärm från kugghjulet på Hem
struct SettingsView: View {
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            AppSettingsView(onReset: { dismiss() })
                .toolbar {
                    ToolbarItem(placement: .topBarLeading) {
                        Button { dismiss() } label: {
                            Image(systemName: "chevron.left").fontWeight(.semibold)
                        }
                        .accessibilityLabel("Tillbaka")
                    }
                }
        }
    }
}

/// The settings page: playback, downloads, theme, sources, data and about
struct AppSettingsView: View {
    @EnvironmentObject var library: Library
    @EnvironmentObject var player: Player
    @EnvironmentObject var catalog: CatalogService
    /// Closes the settings after the app has been reset
    var onReset: () -> Void = {}

    @AppStorage("skipBack") private var skipBack = 15
    @AppStorage("skipForward") private var skipForward = 30
    @AppStorage("autoNext") private var autoNext = true
    @AppStorage("autoDownload") private var autoDownload = false
    @AppStorage("deleteAfterPlay") private var deleteAfterPlay = false
    @AppStorage("notifyNew") private var notifyNew = true
    @AppStorage("theme") private var theme = "black"

    @State private var showLogin = false
    @State private var showAdmin = false
    @State private var confirmClear = false
    @State private var confirmReset = false
    @State private var message: String?

    var body: some View {
        List {
            Section("Listening") {
                link("Playback", "Speed, skips and silence", icon: "play.fill") { page("Playback") { playback } }
                link("Downloads", "Automatic downloads and storage", icon: "arrow.down.to.line") { page("Downloads") { downloads } }
                link("Notifications", "New episodes from shows you follow", icon: "bell.fill") { page("Notifications") { notifications } }
            }
            .listRowBackground(Theme.card)

            Section("Personalize") {
                link("Appearance", theme == "dynamic" ? "Dynamic theme" : "Black theme", icon: "paintpalette.fill") { AppearanceView() }
                link("Sources", "Add podcasts with a link or a file", icon: "puzzlepiece.extension.fill") { SourcesView() }
                link("Your podcasts", "Refresh and export", icon: "square.stack.fill") { page("Your podcasts") { podcasts } }
            }
            .listRowBackground(Theme.card)

            Section("About") {
                link("About Eartide", "Version, privacy and terms", icon: "info.circle.fill") { AboutView() }
                link("Data", "Clear history or reset the app", icon: "externaldrive.fill") { page("Data") { data } }
                if catalog.hasBackend {
                    Button {
                        if catalog.isAdmin { showAdmin = true } else { showLogin = true }
                    } label: {
                        SettingsLabel(title: catalog.isAdmin ? "Admin" : "Admin sign-in", sub: nil, icon: "checkmark.shield.fill")
                    }
                }
            }
            .listRowBackground(Theme.card)
        }
        .tint(Theme.accent)
        .scrollContentBackground(.hidden)
        .background(ScreenBackground())
        .navigationTitle("Settings")
        .navigationBarTitleDisplayMode(.inline)
        .onChange(of: skipBack) { _, _ in player.applySkipIntervals() }
        .onChange(of: skipForward) { _, _ in player.applySkipIntervals() }
        .fullScreenCover(isPresented: $showLogin) {
            AdminLoginView(onSuccess: {
                Task {
                    try? await Task.sleep(nanoseconds: 600_000_000)
                    showAdmin = true
                }
            })
            .environmentObject(catalog).preferredColorScheme(.dark)
        }
        .fullScreenCover(isPresented: $showAdmin) {
            AdminView().environmentObject(catalog).environmentObject(library).preferredColorScheme(.dark)
        }
    }

    private func link<D: View>(_ title: String, _ sub: String, icon: String, @ViewBuilder to: @escaping () -> D) -> some View {
        NavigationLink { to() } label: { SettingsLabel(title: title, sub: sub, icon: icon) }
            .accessibilityIdentifier("settings-" + title)
    }

    /// A page with one group of settings
    private func page<C: View>(_ title: String, @ViewBuilder content: () -> C) -> some View {
        List { content().listRowBackground(Theme.card) }
            .tint(Theme.accent)
            .scrollContentBackground(.hidden)
            .background(ScreenBackground())
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .alert(I18n.t(message ?? ""), isPresented: Binding(get: { message != nil }, set: { if !$0 { message = nil } })) {
                Button("OK", role: .cancel) {}
            }
    }

    @ViewBuilder
    private var playback: some View {
        Section {
            Picker("Hoppa bakåt", selection: $skipBack) { ForEach([10, 15, 30], id: \.self) { Text("\($0) s").tag($0) } }
            Picker("Hoppa framåt", selection: $skipForward) { ForEach([15, 30, 45, 60], id: \.self) { Text("\($0) s").tag($0) } }
            Picker("Hastighet", selection: Binding(
                get: { (Double(player.rate) * 100).rounded() / 100 },
                set: { player.setRate(Float($0)) }
            )) {
                let now = (Double(player.rate) * 100).rounded() / 100
                ForEach(Array(Set([0.8, 1.0, 1.2, 1.5, 2.0, now])).sorted(), id: \.self) { r in Text(verbatim: String(format: "%g×", r)).tag(r) }
            }
        }
        Section {
            toggle("Spela nästa i kön automatiskt", "När ett avsnitt tar slut", $autoNext)
            toggle("Hoppa över tystnad", "Pauser spelas snabbare", $player.skipSilence)
            toggle("Röstförstärkning", "Tydligare röster och jämnare ljud", $player.voiceBoost)
        }
    }

    @ViewBuilder
    private var downloads: some View {
        Section {
            toggle("Ladda ner nya avsnitt automatiskt", "Senaste avsnittet i poddarna du följer", $autoDownload)
            toggle("Ta bort när avsnittet är spelat", "Frees up space", $deleteAfterPlay)
        }
    }

    @ViewBuilder
    private var notifications: some View {
        Section {
            toggle("Nya avsnitt", "Säger till när poddar och ljudböcker du följer får nya avsnitt", $notifyNew)
                .onChange(of: notifyNew) { _, on in
                    Task {
                        if on { await NewEpisodes.requestPermission() }
                        NewEpisodes.schedule()
                    }
                }
        }
    }

    @ViewBuilder
    private var podcasts: some View {
        Section {
            Button {
                Task {
                    await library.refreshAll()
                    message = "Alla poddar uppdaterade"
                }
            } label: {
                HStack {
                    Label("Uppdatera alla poddar", systemImage: "arrow.clockwise")
                    Spacer()
                    if library.isRefreshing { ProgressView() }
                }
            }
            OPMLImportButton { Label("Import from another app", systemImage: "square.and.arrow.down") }
            if !library.subscriptions.isEmpty {
                ShareLink(item: OPMLDocument(xml: library.opmlString()), preview: SharePreview("Eartide-podcasts.opml")) {
                    HStack {
                        Label("Exportera mina poddar", systemImage: "square.and.arrow.up")
                        Spacer()
                        Text(verbatim: "OPML").foregroundStyle(Theme.secondary)
                    }
                }
            }
        }
    }

    @ViewBuilder
    private var data: some View {
        Section {
            Button { confirmClear = true } label: { Label("Rensa lyssningshistorik", systemImage: "clock.arrow.circlepath") }
                .confirmationDialog("Rensa lyssningshistoriken?", isPresented: $confirmClear, titleVisibility: .visible) {
                    Button("Rensa", role: .destructive) {
                        library.clearHistory()
                        library.clearHistoryList()
                        message = "Historiken rensad"
                    }
                } message: {
                    Text("Var du slutade och vad du har spelat tas bort. Det går inte att ångra.")
                }
            Button(role: .destructive) { confirmReset = true } label: { Label("Återställ appen", systemImage: "trash").foregroundStyle(.red) }
                .confirmationDialog("Återställa appen?", isPresented: $confirmReset, titleVisibility: .visible) {
                    Button("Återställ", role: .destructive) {
                        player.stopAndClear()
                        library.resetAll()
                        catalog.logout()
                        UserDefaults.standard.set(false, forKey: "onboarded")
                        onReset()
                    }
                } message: {
                    Text("Alla poddar, nedladdningar och inställningar tas bort. Det går inte att ångra.")
                }
        }
    }

    private func toggle(_ title: LocalizedStringKey, _ sub: LocalizedStringKey, _ on: Binding<Bool>) -> some View {
        Toggle(isOn: on) {
            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                Text(sub).font(.footnote).foregroundStyle(Theme.secondary)
            }
        }
    }
}

private struct SettingsLabel: View {
    let title: String
    let sub: String?
    let icon: String

    var body: some View {
        HStack(spacing: 14) {
            Image(systemName: icon)
                .font(.system(size: 18, weight: .medium))
                .foregroundStyle(Theme.accent)
                .frame(width: 30)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: title).foregroundStyle(.white)
                if let sub { Text(verbatim: sub).font(.footnote).foregroundStyle(Theme.secondary) }
            }
        }
        .padding(.vertical, 4)
    }
}

/// Om Eartide: allt om appen, version, integritet, villkor och kontakt – inget öppnas i webbläsaren
struct AboutView: View {
    @Environment(\.dismiss) private var dismiss

    static var version: String {
        let v = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.0"
        let b = Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "1"
        return "\(v) (\(b))"
    }

    var body: some View {
        List {
            Section {
                VStack(spacing: 10) {
                    EartideIcon(size: 76).accessibilityHidden(true)
                    Text("Eartide").font(.title.weight(.heavy))
                    Text("Version \(Self.version)").font(.footnote).foregroundStyle(Theme.secondary)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 12)
                .listRowBackground(Color.clear)
            }

            ForEach(Array(AppInfo.about.enumerated()), id: \.offset) { _, sec in
                Section(I18n.t(sec.0)) {
                    Tx(sec.1).font(.subheadline)
                }
                .listRowBackground(Theme.card)
            }

            Section("Mer") {
                NavigationLink {
                    InfoPage(title: "Integritetspolicy", sections: AppInfo.privacy)
                } label: {
                    Label("Integritetspolicy", systemImage: "hand.raised")
                }
                NavigationLink {
                    InfoPage(title: "Användarvillkor", sections: AppInfo.terms)
                } label: {
                    Label("Användarvillkor", systemImage: "doc.text")
                }
                NavigationLink {
                    InfoPage(title: "Kontakt och support", sections: AppInfo.contact, copyText: AppInfo.contactAddress)
                } label: {
                    Label("Kontakt och support", systemImage: "envelope")
                }
            }
            .listRowBackground(Theme.card)

            Section {
                Text("© 2026 Eartide")
                    .font(.footnote).foregroundStyle(Theme.secondary)
                    .frame(maxWidth: .infinity)
                    .listRowBackground(Color.clear)
            }
        }
        .tint(Theme.accent)
        .scrollContentBackground(.hidden)
        .background(ScreenBackground())
        .navigationTitle("Om Eartide")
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

struct StatColumn: View {
    let value: String
    let label: String

    var body: some View {
        VStack(spacing: 2) {
            Tx(value).font(.headline).foregroundStyle(Theme.accent2).lineLimit(1).minimumScaleFactor(0.7)
            Tx(label).font(.caption).foregroundStyle(Theme.secondary)
        }
        .frame(maxWidth: .infinity)
    }
}

struct StatBox: View {
    let value: String
    let label: String

    var body: some View {
        VStack(spacing: 2) {
            Tx(value).font(.headline).lineLimit(1).minimumScaleFactor(0.7)
            Tx(label).font(.caption).foregroundStyle(Theme.secondary)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 10)
        .background(Theme.card, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }
}

