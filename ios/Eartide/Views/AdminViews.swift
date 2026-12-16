import SwiftUI
import UIKit
import UniformTypeIdentifiers

/// Inloggning för admin (e-post och lösenord)
struct AdminLoginView: View {
    @EnvironmentObject var catalog: CatalogService
    @Environment(\.dismiss) private var dismiss
    @State private var email = ""
    @State private var password = ""
    @State private var busy = false
    @State private var errorText: String?
    var onSuccess: () -> Void = {}

    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: 12) {
                Text("Logga in med ditt admin-konto för att lägga till och ta bort poddar i Eartide.")
                    .font(.subheadline)
                    .foregroundStyle(Theme.secondary)
                    .padding(.bottom, 4)
                field(icon: "envelope", content: AnyView(
                    TextField("E-post", text: $email)
                        .keyboardType(.emailAddress)
                        .textContentType(.username)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                ))
                field(icon: "lock", content: AnyView(
                    SecureField("Lösenord", text: $password)
                        .textContentType(.password)
                        .onSubmit { Task { await login() } }
                ))
                if let errorText {
                    Tx(errorText).font(.footnote).foregroundStyle(.red)
                }
                Button {
                    Task { await login() }
                } label: {
                    ZStack {
                        if busy { ProgressView().tint(.white) } else { Text("Logga in").font(.headline) }
                    }
                    .frame(maxWidth: .infinity)
                    .frame(height: 54)
                    .foregroundStyle(Theme.onAccent)
                    .glassButton(Theme.accent, tint: Theme.accent, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                }
                .buttonStyle(PressableStyle())
                .disabled(busy)
                .padding(.top, 6)
                Spacer()
            }
            .padding(20)
            .background(Theme.bg)
            .navigationTitle("Admin")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button { dismiss() } label: { Image(systemName: "chevron.left").fontWeight(.semibold) }
                        .accessibilityLabel("Tillbaka")
                }
            }
            .onChange(of: email) { _, _ in errorText = nil }
            .onChange(of: password) { _, _ in errorText = nil }
        }
        .presentationDetents([.medium, .large])
    }

    private func field(icon: String, content: AnyView) -> some View {
        HStack(spacing: 10) {
            Image(systemName: icon).foregroundStyle(Theme.secondary).frame(width: 22)
            content
        }
        .padding(.horizontal, 14)
        .frame(height: 52)
        .background(Theme.card2, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous)
            .stroke(errorText == nil ? Color.clear : Color.red.opacity(0.7), lineWidth: 1.5))
    }

    private func login() async {
        let e = email.trimmingCharacters(in: .whitespaces)
        guard !e.isEmpty, !password.isEmpty else { errorText = "Fyll i e-post och lösenord."; return }
        busy = true
        defer { busy = false }
        do {
            try await catalog.login(email: e, password: password)
            onSuccess()
            dismiss()
        } catch {
            errorText = error.localizedDescription
        }
    }
}

/// Adminpanelen: översikt, snabbval, utvalda poddar, meddelande, admins och alla poddar
struct AdminView: View {
    @EnvironmentObject var catalog: CatalogService
    @EnvironmentObject var library: Library
    @Environment(\.dismiss) private var dismiss
    @State private var showAdd = false
    @State private var showAnnouncement = false
    @State private var showAdmins = false
    @State private var selecting = false
    @State private var selected = Set<String>()
    @State private var confirmBulk = false
    @State private var removing = false
    @State private var message: String?
    @State private var showImporter = false
    /// Importen läggs in som dolda: syns bara för admin
    @State private var importPrivate = false
    @State private var importProgress: (done: Int, total: Int)?
    @State private var scanProgress: (done: Int, total: Int)?
    @State private var foundBooks: [Podcast] = []
    @State private var confirmBooks = false
    @State private var query = ""
    @State private var editing: Podcast?
    /// Vilken del av katalogen admin sköter just nu
    @State private var books = false
    @State private var brokenProgress: (done: Int, total: Int)?
    @State private var broken: [Podcast] = []
    @State private var showBroken = false
    @State private var showOrder = false
    @State private var showStats = false
    @State private var showTrash = false
    @State private var working = false

    private var items: [Podcast] { books ? catalog.adminAudiobooks : catalog.adminPodcasts }
    private var featuredItems: [Podcast] { items.filter { $0.featured == true } }
    private var noun: String { books ? "ljudböcker" : "poddar" }

    /// Kollar alla flöden i den del man tittar på och visar de som inte svarar
    private func checkBroken() {
        let list = items
        brokenProgress = (0, list.count)
        Task {
            let found = await catalog.findBrokenFeeds(list) { done, total in brokenProgress = (done, total) }
            brokenProgress = nil
            if found.isEmpty {
                message = "Alla \(list.count) flöden fungerar."
            } else {
                broken = found
                showBroken = true
            }
        }
    }

    /// Ändrar alla markerade på en gång
    private func bulk(_ text: String, _ change: @escaping (inout Podcast) -> Void) {
        let list = items.filter { selected.contains($0.feedURL) }
        working = true
        Task {
            do {
                try await catalog.updateMany(list, change)
                message = "\(text): \(list.count) st."
                withAnimation { selecting = false; selected.removeAll() }
            } catch { message = error.localizedDescription }
            working = false
        }
    }

    private var bulkMenu: some View {
        Menu {
            Button { bulk("Utvalda") { $0.featured = true } } label: { Label("Gör utvalda", systemImage: "star.fill") }
            Button { bulk("Inte utvalda") { $0.featured = false } } label: { Label("Ta bort från utvalda", systemImage: "star.slash") }
            Menu {
                ForEach(SearchView.browseCategories.map(\.0), id: \.self) { c in
                    Button(c) { bulk("Kategori \(c)") { $0.category = c } }
                }
            } label: { Label("Byt kategori", systemImage: "square.grid.2x2") }
            if books {
                Button { bulk("Flyttade till Podcast") { $0.kind = "podcast" } } label: { Label("Flytta till Podcast", systemImage: "mic") }
            } else {
                Button { bulk("Flyttade till Ljudböcker") { $0.kind = "audiobook" } } label: { Label("Flytta till Ljudböcker", systemImage: "book") }
            }
            Menu {
                Button { bulk("Språk") { $0.language = "sv" } } label: { Text(verbatim: "Svenska") }
                Button { bulk("Språk") { $0.language = "fi" } } label: { Text(verbatim: "Suomi") }
                Button { bulk("Språk") { $0.language = "en" } } label: { Text(verbatim: "English") }
                Button("Gissa själv") { bulk("Språk") { $0.language = "auto" } }
            } label: { Label("Byt språk", systemImage: "globe") }
            Button { bulk("Dolda") { $0.hidden = true } } label: { Label("Dölj", systemImage: "eye.slash") }
            Button { bulk("Visas igen") { $0.hidden = false } } label: { Label("Visa igen", systemImage: "eye") }
        } label: {
            HStack(spacing: 8) {
                if working { ProgressView().tint(Theme.onAccent) } else { Image(systemName: "slider.horizontal.3") }
                Text("Ändra \(selected.count)")
            }
            .font(.headline)
            .foregroundStyle(Theme.onAccent)
            .frame(maxWidth: .infinity)
            .frame(height: 52)
            .glassButton(Theme.accent, tint: Theme.accent, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .shadow(color: .black.opacity(0.4), radius: 12, y: 4)
        }
        .disabled(working)
    }

    /// Går igenom alla poddar och föreslår de som ser ut som ljudböcker
    private func scanBooks() {
        scanProgress = (0, catalog.podcasts.count)
        Task {
            let found = await catalog.scanForAudiobooks { done, total in scanProgress = (done, total) }
            scanProgress = nil
            if found.isEmpty {
                message = "Hittade inga ljudböcker bland poddarna."
            } else {
                foundBooks = found
                confirmBooks = true
            }
        }
    }

    private var filtered: [Podcast] {
        let q = query.trimmingCharacters(in: .whitespaces).lowercased()
        guard !q.isEmpty else { return items }
        return items.filter { $0.title.lowercased().contains(q) || $0.author.lowercased().contains(q) }
    }

    var body: some View {
        NavigationStack {
            List {
                // Podcast eller ljudböcker
                Section {
                    Picker("Katalog", selection: $books) {
                        Text("Podcast").tag(false)
                        Text("Ljudböcker").tag(true)
                    }
                    .pickerStyle(.segmented)
                    .onChange(of: books) { _, _ in selecting = false; selected.removeAll(); query = "" }
                }
                .listRowBackground(Color.clear)
                .listRowInsets(EdgeInsets(top: 4, leading: 0, bottom: 4, trailing: 0))

                // Översikt
                Section {
                    HStack(spacing: 14) {
                        Image(systemName: "checkmark.shield.fill")
                            .font(.title2)
                            .foregroundStyle(Theme.accent)
                            .frame(width: 50, height: 50)
                            .background(Theme.accent.opacity(0.14), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        VStack(alignment: .leading, spacing: 2) {
                            Text("\(items.count) \(noun)").font(.title3.weight(.bold))
                            Text(catalog.adminEmail.isEmpty ? "\(featuredItems.count) utvalda" : "\(featuredItems.count) utvalda · \(catalog.adminEmail)")
                                .font(.footnote)
                                .foregroundStyle(Theme.secondary)
                                .lineLimit(1)
                        }
                        Spacer(minLength: 0)
                    }
                    .padding(.vertical, 4)
                }
                .listRowBackground(Theme.card)

                // Snabbval
                Section {
                    LazyVGrid(columns: [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)], spacing: 10) {
                        AdminTile(icon: "plus", title: "Lägg till RSS", gold: true) { showAdd = true }
                        AdminTile(icon: "square.and.arrow.down", title: importProgress == nil ? "Importera OPML" : "Importerar…") {
                            if importProgress == nil { importPrivate = false; showImporter = true }
                        }
                        AdminTile(icon: "lock", title: "Importera privata") {
                            if importProgress == nil { importPrivate = true; showImporter = true }
                        }
                        AdminTile(icon: "megaphone", title: catalog.announcement?.active == true ? "Meddelande (på)" : "Meddelande") { showAnnouncement = true }
                        AdminTile(icon: "person.2", title: "Admins") { showAdmins = true }
                        if !books {
                            AdminTile(icon: "book", title: scanProgress == nil ? "Hitta ljudböcker" : "Letar…") {
                                if scanProgress == nil { scanBooks() }
                            }
                        }
                        AdminTile(icon: "exclamationmark.triangle", title: brokenProgress == nil ? "Trasiga flöden" : "Kollar…") {
                            if brokenProgress == nil { checkBroken() }
                        }
                        AdminTile(icon: "arrow.up.arrow.down", title: "Ändra ordning") { showOrder = true }
                        AdminTile(icon: "chart.bar", title: "Statistik") { showStats = true }
                        AdminTile(icon: "trash", title: catalog.trash.isEmpty ? "Papperskorg" : "Papperskorg (\(catalog.trash.count))") { showTrash = true }
                    }
                    if let brokenProgress {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("Kollar flöden: \(brokenProgress.done) av \(brokenProgress.total)…")
                                .font(.subheadline.weight(.semibold))
                            ProgressView(value: Double(brokenProgress.done), total: Double(max(brokenProgress.total, 1)))
                                .tint(Theme.accent)
                        }
                        .padding(14)
                        .background(Theme.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    }
                    if let scanProgress {
                        VStack(alignment: .leading, spacing: 8) {
                            Text("Letar efter ljudböcker: \(scanProgress.done) av \(scanProgress.total) poddar…")
                                .font(.subheadline.weight(.semibold))
                            ProgressView(value: Double(scanProgress.done), total: Double(max(scanProgress.total, 1)))
                                .tint(Theme.accent)
                        }
                        .padding(14)
                        .background(Theme.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    }
                    if let importProgress {
                        VStack(alignment: .leading, spacing: 8) {
                            Text(importProgress.total == 0 ? "Läser filen…" : "Importerar \(importProgress.done) av \(importProgress.total)…")
                                .font(.subheadline.weight(.semibold))
                            ProgressView(value: Double(importProgress.done), total: Double(max(importProgress.total, 1)))
                                .tint(Theme.accent)
                        }
                        .padding(14)
                        .background(Theme.card, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    }
                }
                .listRowBackground(Color.clear)
                .listRowInsets(EdgeInsets(top: 4, leading: 0, bottom: 4, trailing: 0))

                // Utvalda
                Section {
                    if featuredItems.isEmpty {
                        Text("Tryck på stjärnan vid en podd så visas den överst under Podcast för alla.")
                            .font(.footnote)
                            .foregroundStyle(Theme.secondary)
                    } else {
                        ScrollView(.horizontal, showsIndicators: false) {
                            LazyHStack(spacing: 12) {
                                ForEach(featuredItems) { p in
                                    Button { editing = p } label: {
                                        VStack(alignment: .leading, spacing: 4) {
                                            Artwork(url: p.artworkURL, size: 84, radius: 10)
                                            Text(p.title).font(.caption.weight(.semibold)).lineLimit(1).frame(width: 84, alignment: .leading)
                                        }
                                    }
                                    .buttonStyle(PressableStyle())
                                }
                            }
                            .padding(.vertical, 4)
                        }
                    }
                } header: {
                    Label("Utvalda", systemImage: "star.fill").foregroundStyle(Theme.accent)
                }
                .listRowBackground(Theme.card)

                // Alla poddar
                Section {
                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass").foregroundStyle(Theme.secondary)
                        TextField("Sök i katalogen", text: $query)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                        if !query.isEmpty {
                            Button { query = "" } label: { Image(systemName: "xmark.circle.fill").foregroundStyle(Theme.secondary) }
                                .buttonStyle(.plain)
                        }
                    }
                    if selecting && !filtered.isEmpty {
                        Button {
                            let ids = Set(filtered.map(\.feedURL))
                            if ids.isSubset(of: selected) { selected.subtract(ids) } else { selected.formUnion(ids) }
                        } label: {
                            Text(Set(filtered.map(\.feedURL)).isSubset(of: selected) ? "Avmarkera alla" : "Välj alla \(filtered.count)")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(Theme.accent)
                        }
                    }
                    if items.isEmpty {
                        Text(books ? "Inga ljudböcker än. Tryck på ”Lägg till RSS” eller importera en OPML-fil." : "Inga poddar än. Tryck på ”Lägg till RSS”.")
                            .foregroundStyle(Theme.secondary)
                    }
                    ForEach(filtered) { p in
                        AdminPodcastRow(podcast: p, selecting: selecting, isOn: selected.contains(p.feedURL),
                                        onStar: { toggleStar(p) }) {
                            if selecting {
                                if selected.contains(p.feedURL) { selected.remove(p.feedURL) } else { selected.insert(p.feedURL) }
                            } else {
                                editing = p
                            }
                        }
                    }
                } header: {
                    HStack {
                        Text("Alla \(noun) (\(items.count))")
                        Spacer()
                        if !items.isEmpty {
                            Button(selecting ? "Avbryt" : "Välj flera") {
                                withAnimation(.easeInOut(duration: 0.2)) { selecting.toggle(); selected.removeAll() }
                            }
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(Theme.accent)
                            .textCase(nil)
                        }
                    }
                } footer: {
                    Text("Tryck på en podd för att ändra namn, kategori eller omslag. Alla användare ser poddarna här.")
                }
                .listRowBackground(Theme.card)

                Section {
                    Button(role: .destructive) {
                        catalog.logout()
                        dismiss()
                    } label: {
                        Label("Logga ut som admin", systemImage: "rectangle.portrait.and.arrow.right")
                    }
                }
                .listRowBackground(Theme.card)
            }
            .scrollContentBackground(.hidden)
            .background(Theme.bg)
            .safeAreaInset(edge: .bottom) {
                if selecting && !selected.isEmpty {
                    HStack(spacing: 10) {
                    bulkMenu
                    Button {
                        confirmBulk = true
                    } label: {
                        HStack(spacing: 8) {
                            if removing { ProgressView().tint(.white) } else { Image(systemName: "trash") }
                            Text(removing ? "Tar bort…" : "Ta bort \(selected.count)")
                        }
                        .font(.headline)
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity)
                        .frame(height: 52)
                        .glassButton(Color(red: 0.85, green: 0.27, blue: 0.23), tint: Color(red: 0.85, green: 0.27, blue: 0.23), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        .shadow(color: .black.opacity(0.4), radius: 12, y: 4)
                    }
                    .buttonStyle(PressableStyle())
                    .disabled(removing)
                    }
                    .padding(.horizontal, 16)
                    .padding(.bottom, 8)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
                }
            }
            .confirmationDialog("Ta bort \(selected.count) \(selected.count == 1 ? "podd" : "poddar") från Eartide?",
                                isPresented: $confirmBulk, titleVisibility: .visible) {
                Button("Ta bort \(selected.count)", role: .destructive) {
                    let pods = catalog.all.filter { selected.contains($0.feedURL) }
                    removing = true
                    Task {
                        do {
                            try await catalog.removeMany(pods, library: library)
                            selected.removeAll()
                            selecting = false
                        } catch {
                            message = "Kunde inte ta bort alla: \(error.localizedDescription)"
                        }
                        removing = false
                    }
                }
            } message: {
                Text("De flyttas till papperskorgen och syns inte i appen. Du kan återställa dem därifrån.")
            }
            .onAppear {
            }
            .task { await catalog.loadAnnouncement() }
            .navigationTitle("Adminpanel")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button { dismiss() } label: { Image(systemName: "chevron.left").fontWeight(.semibold) }
                        .accessibilityLabel("Tillbaka")
                }
            }
            .sheet(isPresented: $showOrder) {
                AdminOrderView(books: books).environmentObject(catalog).preferredColorScheme(.dark)
            }
            .sheet(isPresented: $showTrash) {
                AdminTrashView().environmentObject(catalog).environmentObject(library).preferredColorScheme(.dark)
            }
            .sheet(isPresented: $showStats) {
                AdminStatsView().environmentObject(catalog).preferredColorScheme(.dark)
            }
            .sheet(isPresented: $showBroken) {
                AdminBrokenView(list: broken).environmentObject(catalog).environmentObject(library).preferredColorScheme(.dark)
            }
            .sheet(isPresented: $showAdd) {
                AdminAddView(startAsBook: books).environmentObject(catalog).preferredColorScheme(.dark)
            }
            .sheet(isPresented: $showAnnouncement) {
                AnnouncementEditor().environmentObject(catalog).preferredColorScheme(.dark)
            }
            .sheet(isPresented: $showAdmins) {
                AdminsView().environmentObject(catalog).preferredColorScheme(.dark)
            }
            .sheet(item: $editing) { p in
                AdminEditView(original: p).environmentObject(catalog).environmentObject(library).preferredColorScheme(.dark)
            }
            .fileImporter(isPresented: $showImporter,
                          allowedContentTypes: [UTType(filenameExtension: "opml"), .xml, .data].compactMap { $0 }) { result in
                guard case .success(let url) = result else { return }
                Task { await runImport(url) }
            }
            .confirmationDialog("Hittade \(foundBooks.count) \(foundBooks.count == 1 ? "ljudbok" : "ljudböcker")", isPresented: $confirmBooks, titleVisibility: .visible) {
                Button("Flytta till Ljudböcker") {
                    let list = foundBooks
                    Task {
                        do {
                            try await catalog.setKind(list, audiobook: true)
                            message = "\(list.count) flyttade till Ljudböcker."
                        } catch { message = error.localizedDescription }
                    }
                }
                Button("Avbryt", role: .cancel) {}
            } message: {
                Text(foundBooks.prefix(12).map(\.title).joined(separator: "\n") + (foundBooks.count > 12 ? "\n…" : ""))
            }
            .alert(I18n.t(message ?? ""), isPresented: Binding(get: { message != nil }, set: { if !$0 { message = nil } })) {
                Button("OK", role: .cancel) {}
            }
        }
    }

    private func toggleStar(_ p: Podcast) {
        Task {
            do { try await catalog.setFeatured(p, !(p.featured ?? false)) } catch { message = error.localizedDescription }
        }
    }

    private func runImport(_ url: URL) async {
        let access = url.startAccessingSecurityScopedResource()
        defer { if access { url.stopAccessingSecurityScopedResource() } }
        guard let data = try? Data(contentsOf: url) else {
            message = "Kunde inte öppna filen."
            return
        }
        importProgress = (0, 0)
        defer { importProgress = nil }
        do {
            let r = try await catalog.importOPML(data, asBook: books, privateOnly: importPrivate) { done, total in
                Task { @MainActor in importProgress = (done, total) }
            }
            if r.total == 0 {
                message = "Hittade inga poddar i filen. Kontrollera att det är en OPML-fil."
                return
            }
            var lines = [I18n.t("\(r.added) nya poddar lades till.")]
            if r.existed > 0 { lines.append(I18n.t("\(r.existed) fanns redan i Eartide.")) }
            if !r.failed.isEmpty {
                let names = r.failed.prefix(5).joined(separator: ", ")
                lines.append(I18n.t("\(r.failed.count) gick inte att läsa:") + " \(names)\(r.failed.count > 5 ? " " + I18n.t("m.fl.") : "")")
            }
            message = lines.joined(separator: "\n")
        } catch {
            message = "Importen misslyckades: \(error.localizedDescription)"
        }
    }
}

/// Ruta i adminpanelens snabbval
private struct AdminTile: View {
    let icon: String
    let title: String
    var gold = false
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 10) {
                Image(systemName: icon)
                    .font(.system(size: 18, weight: .semibold))
                    .foregroundStyle(gold ? Theme.onAccent : Theme.accent)
                    .frame(width: 34, height: 34)
                    .background(gold ? Color.white.opacity(0.25) : Theme.accent.opacity(0.14), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                Tx(title)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(gold ? Theme.onAccent : .white)
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(14)
            .background(gold ? AnyShapeStyle(Theme.accent) : AnyShapeStyle(Theme.card), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        }
        .buttonStyle(PressableStyle())
    }
}

/// Rad i adminpanelens poddlista
private struct AdminPodcastRow: View {
    let podcast: Podcast
    let selecting: Bool
    let isOn: Bool
    let onStar: () -> Void
    let onTap: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            if selecting {
                Image(systemName: isOn ? "checkmark.circle.fill" : "circle")
                    .font(.title3)
                    .foregroundStyle(isOn ? Theme.accent : Color.white.opacity(0.35))
            }
            Artwork(url: podcast.artworkURL, size: 48, radius: 8)
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    Text(podcast.title).font(.subheadline.weight(.semibold)).lineLimit(1)
                    if podcast.isHidden {
                        Label("Dold", systemImage: "eye.slash")
                            .labelStyle(.titleAndIcon)
                            .font(.caption2.weight(.bold))
                            .foregroundStyle(Theme.secondary)
                            .padding(.horizontal, 6).padding(.vertical, 2)
                            .background(Color.white.opacity(0.08), in: Capsule())
                    }
                }
                .opacity(podcast.isHidden ? 0.6 : 1)
                Text([podcast.author, Theme.categoryName(podcast.category) ?? ""].filter { !$0.isEmpty }.joined(separator: " · "))
                    .font(.caption)
                    .foregroundStyle(Theme.secondary)
                    .lineLimit(1)
            }
            Spacer(minLength: 4)
            if !selecting {
                Button(action: onStar) {
                    Image(systemName: podcast.featured == true ? "star.fill" : "star")
                        .foregroundStyle(podcast.featured == true ? Theme.accent : Color.white.opacity(0.35))
                        .frame(width: 36, height: 36)
                }
                .buttonStyle(PressableStyle())
                .accessibilityLabel(podcast.featured == true ? "Ta bort från utvalda" : "Gör utvald")
                Image(systemName: "chevron.right")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(Color.white.opacity(0.3))
            }
        }
        .contentShape(Rectangle())
        .onTapGesture(perform: onTap)
        .accessibilityAddTraits(selecting && isOn ? .isSelected : [])
    }
}

/// Ändra en podd: namn, upphovsman, kategori, omslag, utvald – eller ta bort den
struct AdminEditView: View {
    @EnvironmentObject var catalog: CatalogService
    @EnvironmentObject var library: Library
    @Environment(\.dismiss) private var dismiss
    let original: Podcast
    @State private var p: Podcast
    @State private var saving = false
    @State private var error: String?
    @State private var confirmDelete = false
    @State private var fetchingArt = false

    init(original: Podcast) {
        self.original = original
        _p = State(initialValue: original)
    }

    private static let categories = SearchView.browseCategories.map(\.0)

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    HStack {
                        Spacer()
                        Artwork(url: p.artworkURL, size: 140, radius: 16)
                        Spacer()
                    }
                    .listRowBackground(Color.clear)
                }
                Section("Uppgifter") {
                    TextField("Namn", text: $p.title)
                    TextField("Upphovsman", text: $p.author)
                    Picker("Kategori", selection: Binding(get: { Theme.categoryName(p.category) ?? "" }, set: { p.category = $0.isEmpty ? nil : $0 })) {
                        Text("Ingen").tag("")
                        ForEach(Self.categories, id: \.self) { Text($0).tag($0) }
                        if let c = Theme.categoryName(p.category), !Self.categories.contains(c) { Text(c).tag(c) }
                    }
                    .tint(Theme.accent)
                }
                .listRowBackground(Theme.card)
                Section {
                    TextField("Länk till omslagsbild", text: Binding(get: { p.artworkURL ?? "" }, set: { p.artworkURL = $0.isEmpty ? nil : $0 }), axis: .vertical)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .font(.footnote)
                    Button {
                        Task {
                            fetchingArt = true
                            if let a = await catalog.artworkFromFeed(p) { p.artworkURL = a } else { error = "Hittade inget omslag i flödet." }
                            fetchingArt = false
                        }
                    } label: {
                        HStack {
                            Label("Hämta omslaget från flödet", systemImage: "arrow.down.circle")
                            Spacer()
                            if fetchingArt { ProgressView() }
                        }
                    }
                    .disabled(fetchingArt)
                } header: { Text("Omslag") } footer: { Text("Klistra in en bildlänk, eller hämta omslaget som podden själv har just nu.") }
                .listRowBackground(Theme.card)
                Section {
                    Toggle(isOn: Binding(get: { p.featured ?? false }, set: { p.featured = $0 })) {
                        Label("Utvald", systemImage: "star.fill")
                    }
                    .tint(Theme.accent)
                } footer: { Text("Utvalda poddar visas överst under Podcast och på startsidan.") }
                .listRowBackground(Theme.card)
                Section {
                    Toggle(isOn: Binding(get: { p.isAudiobook }, set: { p.kind = $0 ? "audiobook" : "podcast" })) {
                        Label("Ljudbok", systemImage: "book.fill")
                    }
                    .tint(Theme.accent)
                } footer: { Text("Ljudböcker visas under fliken Ljudböcker i stället för bland poddarna.") }
                .listRowBackground(Theme.card)
                Section {
                    Picker(selection: Binding(get: { p.language ?? "auto" }, set: { p.language = $0 })) {
                        Text("Gissa själv (\(LanguageGuess.guess(p.title + " " + (p.summary ?? "") + " " + p.author).uppercased()))").tag("auto")
                        Text(verbatim: "Svenska").tag("sv")
                        Text(verbatim: "Suomi").tag("fi")
                        Text(verbatim: "English").tag("en")
                    } label: {
                        Label("Språk", systemImage: "globe")
                    }
                } footer: { Text("Visas som SV, FI eller EN på omslagen. Appen gissar från titel och beskrivning om du inte väljer.") }
                .listRowBackground(Theme.card)
                Section {
                    Toggle(isOn: Binding(get: { p.isHidden }, set: { p.hidden = $0 })) {
                        Label("Dold", systemImage: "eye.slash")
                    }
                    .tint(Theme.accent)
                } footer: { Text("Dolda syns inte i appen, men finns kvar här i adminpanelen. Bra om ett flöde är trasigt en tid.") }
                .listRowBackground(Theme.card)
                Section {
                    Button("Ta bort podden", role: .destructive) { confirmDelete = true }
                }
                .listRowBackground(Theme.card)
            }
            .scrollContentBackground(.hidden)
            .background(Theme.bg)
            .navigationTitle("Ändra podd")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Avbryt") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    if saving { ProgressView() } else {
                        Button("Spara") { save() }
                            .fontWeight(.bold)
                            .disabled(p == original || p.title.trimmingCharacters(in: .whitespaces).isEmpty)
                    }
                }
            }
            .confirmationDialog("Ta bort \(original.title) från Eartide?", isPresented: $confirmDelete, titleVisibility: .visible) {
                Button("Ta bort", role: .destructive) {
                    Task {
                        do { try await catalog.remove(original, library: library); dismiss() }
                        catch { self.error = error.localizedDescription }
                    }
                }
            } message: { Text("Den flyttas till papperskorgen och syns inte i appen. Du kan återställa den därifrån.") }
            .alert(I18n.t(error ?? ""), isPresented: Binding(get: { error != nil }, set: { if !$0 { error = nil } })) {
                Button("OK", role: .cancel) {}
            }
        }
    }

    private func save() {
        saving = true
        Task {
            do {
                var copy = p
                copy.title = copy.title.trimmingCharacters(in: .whitespaces)
                if copy.featured == nil { copy.featured = original.featured }
                try await catalog.update(copy)
                dismiss()
            } catch {
                self.error = error.localizedDescription
            }
            saving = false
        }
    }
}

/// Meddelande som visas överst på Hem för alla användare
struct AnnouncementEditor: View {
    @EnvironmentObject var catalog: CatalogService
    @Environment(\.dismiss) private var dismiss
    @State private var text = ""
    @State private var active = true
    @State private var saving = false
    @State private var error: String?

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("T.ex. Nya poddar varje vecka!", text: $text, axis: .vertical)
                        .lineLimit(3...6)
                } header: { Text("Meddelande") } footer: { Text("Visas överst på startsidan. Användaren kan stänga det, men ett nytt meddelande visas igen.") }
                .listRowBackground(Theme.card)
                Section {
                    Toggle("Visa för alla", isOn: $active).tint(Theme.accent)
                }
                .listRowBackground(Theme.card)
                if !text.isEmpty {
                    Section("Förhandsvisning") {
                        AnnouncementBanner(text: text, onClose: nil)
                            .listRowBackground(Color.clear)
                            .listRowInsets(EdgeInsets())
                    }
                }
            }
            .scrollContentBackground(.hidden)
            .background(Theme.bg)
            .navigationTitle("Meddelande till alla")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Avbryt") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    if saving { ProgressView() } else {
                        Button("Spara") {
                            saving = true
                            Task {
                                do {
                                    try await catalog.saveAnnouncement(message: text.trimmingCharacters(in: .whitespacesAndNewlines),
                                                                       active: active && !text.isEmpty)
                                    dismiss()
                                } catch { self.error = error.localizedDescription }
                                saving = false
                            }
                        }
                        .fontWeight(.bold)
                    }
                }
            }
            .onAppear {
                text = catalog.announcement?.message ?? ""
                active = catalog.announcement?.active ?? true
            }
            .alert(I18n.t(error ?? ""), isPresented: Binding(get: { error != nil }, set: { if !$0 { error = nil } })) {
                Button("OK", role: .cancel) {}
            }
        }
    }
}

/// Banner överst på Hem med adminens meddelande
struct AnnouncementBanner: View {
    let text: String
    var onClose: (() -> Void)?

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            Image(systemName: "megaphone.fill")
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(Theme.onAccent)
                .frame(width: 32, height: 32)
                .background(Theme.accent, in: Circle())
            Tx(text)
                .font(.subheadline)
                .foregroundStyle(.white)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.top, 6)
            if let onClose {
                Button(action: onClose) {
                    Image(systemName: "xmark")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(Theme.secondary)
                        .frame(width: 30, height: 30)
                }
                .buttonStyle(PressableStyle())
                .accessibilityLabel("Stäng meddelandet")
            }
        }
        .padding(12)
        .background(Theme.card, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(Theme.accent.opacity(0.35), lineWidth: 1))
    }
}

/// Lista över admins: lägg till eller ta bort
struct AdminsView: View {
    @EnvironmentObject var catalog: CatalogService
    @Environment(\.dismiss) private var dismiss
    @State private var admins: [CatalogService.AdminUser] = []
    @State private var loading = true
    @State private var email = ""
    @State private var password = ""
    @State private var busy = false
    @State private var error: String?
    @State private var info: String?

    var body: some View {
        NavigationStack {
            Form {
                Section("Admins") {
                    if loading { ProgressView() }
                    ForEach(admins) { a in
                        HStack {
                            ProfileAvatar(name: a.email ?? "?", size: 30)
                            Text(a.email ?? a.user_id).lineLimit(1)
                            Spacer()
                            if a.email?.lowercased() == catalog.adminEmail.lowercased() {
                                Text("Du").font(.caption).foregroundStyle(Theme.secondary)
                            }
                        }
                        .swipeActions {
                            if a.email?.lowercased() != catalog.adminEmail.lowercased() {
                                Button("Ta bort", role: .destructive) { remove(a) }
                            }
                        }
                    }
                }
                .listRowBackground(Theme.card)
                Section {
                    TextField("E-post", text: $email)
                        .keyboardType(.emailAddress)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    SecureField("Lösenord (bara för nytt konto)", text: $password)
                    Button {
                        add()
                    } label: {
                        if busy { ProgressView() } else { Text("Lägg till admin").fontWeight(.semibold) }
                    }
                    .disabled(busy || !email.contains("@"))
                    .tint(Theme.accent)
                } header: { Text("Ny admin") } footer: {
                    Text("Har personen inget konto än, skriv ett lösenord så skapas kontot. Personen loggar sedan in under Profil → Logga in som admin. Svep åt vänster på en admin för att ta bort.")
                }
                .listRowBackground(Theme.card)
            }
            .scrollContentBackground(.hidden)
            .background(Theme.bg)
            .navigationTitle("Admins")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Klar") { dismiss() }.fontWeight(.bold) } }
            .task { await reload() }
            .alert(I18n.t(error ?? ""), isPresented: Binding(get: { error != nil }, set: { if !$0 { error = nil } })) { Button("OK", role: .cancel) {} }
            .alert(info ?? "", isPresented: Binding(get: { info != nil }, set: { if !$0 { info = nil } })) { Button("OK", role: .cancel) {} }
        }
    }

    private func reload() async {
        loading = true
        do { admins = try await catalog.listAdmins() } catch { self.error = error.localizedDescription }
        loading = false
    }

    private func add() {
        busy = true
        Task {
            do {
                try await catalog.addAdmin(email: email, password: password)
                info = "\(email) är nu admin."
                email = ""; password = ""
                await reload()
            } catch { self.error = error.localizedDescription }
            busy = false
        }
    }

    private func remove(_ a: CatalogService.AdminUser) {
        Task {
            do { try await catalog.removeAdmin(a.user_id); await reload() } catch { self.error = error.localizedDescription }
        }
    }
}

/// Lägg till podd: sök i Apple Podcasts eller klistra in en RSS-länk
struct AdminAddView: View {
    @EnvironmentObject var catalog: CatalogService
    @Environment(\.dismiss) private var dismiss

    enum Mode: Hashable { case search, rss }
    @State private var mode: Mode = .search
    @State private var query = ""
    @State private var results: [Podcast]?
    @State private var searching = false
    @State private var rss = ""
    @State private var preview: FeedParser.Result?
    @State private var fetching = false
    @State private var adding: String?
    @State private var errorText: String?
    @State private var searchTask: Task<Void, Never>?
    @State private var asBook = false
    @State private var privateOnly = false
    var startAsBook = false

    var body: some View {
        NavigationStack {
            VStack(spacing: 14) {
                Picker("Sätt", selection: $mode) {
                    Text("Sök podd").tag(Mode.search)
                    Text("RSS-länk").tag(Mode.rss)
                }
                .pickerStyle(.segmented)

                Picker("Typ", selection: $asBook) {
                    Label("Podd", systemImage: "mic.fill").tag(false)
                    Label("Ljudbok", systemImage: "book.fill").tag(true)
                }
                .pickerStyle(.segmented)

                Toggle(isOn: $privateOnly) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Bara för mig").font(.subheadline.weight(.semibold))
                        Text("Syns bara när du är inloggad som admin").font(.caption).foregroundStyle(Theme.secondary)
                    }
                }
                .tint(Theme.accent)

                if mode == .search { searchPane } else { rssPane }
                Spacer(minLength: 0)
            }
            .padding(16)
            .background(Theme.bg)
            .navigationTitle(asBook ? "Lägg till ljudbok" : "Lägg till podd")
            .onAppear { asBook = startAsBook }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Stäng") { dismiss() } }
            }
            .alert(I18n.t(errorText ?? ""), isPresented: Binding(get: { errorText != nil }, set: { if !$0 { errorText = nil } })) {
                Button("OK", role: .cancel) {}
            }
        }
    }

    private var searchPane: some View {
        VStack(spacing: 8) {
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass").foregroundStyle(Theme.secondary)
                TextField("Sök i Apple Podcasts", text: $query)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .submitLabel(.search)
                    .onSubmit { runSearch(immediately: true) }
            }
            .padding(.horizontal, 14)
            .frame(height: 46)
            .background(Theme.card2, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
            .onChange(of: query) { _, _ in runSearch(immediately: false) }

            ScrollView {
                LazyVStack(spacing: 0) {
                    if searching {
                        SkeletonRows(count: 3)
                    } else if let results {
                        if results.isEmpty {
                            Text("Inga träffar.").foregroundStyle(Theme.secondary).padding(.top, 20)
                        }
                        ForEach(results) { p in
                            HStack(spacing: 12) {
                                Artwork(url: p.artworkURL, size: 52, radius: 8)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(p.title).font(.subheadline.weight(.bold)).lineLimit(2)
                                    Text([p.author, Theme.categoryName(p.category) ?? ""].filter { !$0.isEmpty }.joined(separator: " · "))
                                        .font(.caption).foregroundStyle(Theme.secondary).lineLimit(1)
                                }
                                Spacer()
                                addButton(for: p)
                            }
                            .padding(.vertical, 8)
                        }
                    } else {
                        Text("Sök efter en podd och tryck på Lägg till.")
                            .font(.subheadline)
                            .foregroundStyle(Theme.secondary)
                            .padding(.top, 20)
                    }
                }
            }
        }
    }

    private var rssPane: some View {
        VStack(spacing: 12) {
            HStack(spacing: 10) {
                Image(systemName: "link").foregroundStyle(Theme.secondary)
                TextField("https://exempel.se/feed.xml", text: $rss)
                    .keyboardType(.URL)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .onSubmit { Task { await fetchFeed() } }
            }
            .padding(.horizontal, 14)
            .frame(height: 52)
            .background(Theme.card2, in: RoundedRectangle(cornerRadius: 14, style: .continuous))

            HStack(spacing: 10) {
                PasteButton(payloadType: String.self) { strings in
                    let s = strings.first?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
                    Task { @MainActor in rss = s }
                }
                .buttonBorderShape(.capsule)
                .tint(Theme.card2)
                Button {
                    Task { await fetchFeed() }
                } label: {
                    ZStack {
                        if fetching { ProgressView().tint(.white) } else { Text("Hämta podden").font(.subheadline.weight(.bold)) }
                    }
                    .frame(maxWidth: .infinity)
                    .frame(height: 44)
                    .foregroundStyle(Theme.onAccent)
                    .glassButton(Theme.accent, tint: Theme.accent, in: Capsule())
                }
                .buttonStyle(PressableStyle())
                .disabled(fetching)
            }

            if let preview {
                HStack(spacing: 12) {
                    Artwork(url: preview.podcast.artworkURL, size: 64, radius: 10)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(preview.podcast.title).font(.headline).lineLimit(2)
                        Text("\(preview.podcast.author) · \(preview.episodes.count) avsnitt")
                            .font(.caption).foregroundStyle(Theme.secondary).lineLimit(1)
                    }
                    Spacer()
                }
                .padding(12)
                .background(Theme.card2, in: RoundedRectangle(cornerRadius: 14, style: .continuous))

                if catalog.contains(preview.podcast.feedURL) {
                    Text("Podden finns redan i Eartide.").font(.footnote).foregroundStyle(Theme.secondary)
                } else {
                    Button {
                        Task { await add(preview.podcast) }
                    } label: {
                        Label("Lägg till i Eartide", systemImage: "plus")
                            .font(.headline)
                            .foregroundStyle(Theme.onAccent)
                            .frame(maxWidth: .infinity)
                            .frame(height: 52)
                            .glassButton(Theme.accent, tint: Theme.accent, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    }
                    .buttonStyle(PressableStyle())
                    .disabled(adding != nil)
                }
            }
        }
    }

    @ViewBuilder
    private func addButton(for p: Podcast) -> some View {
        if catalog.contains(p.feedURL) {
            Text("Tillagd")
                .font(.footnote.weight(.bold))
                .foregroundStyle(Theme.secondary)
                .padding(.horizontal, 14)
                .frame(height: 36)
                .background(Theme.card2, in: Capsule())
        } else {
            Button {
                Task {
                    var full = p
                    if let r = try? await FeedParser.fetch(feedURL: p.feedURL) {
                        full = r.podcast
                        if full.category == nil { full.category = p.category }
                        if full.artworkURL == nil { full.artworkURL = p.artworkURL }
                    }
                    await add(full)
                }
            } label: {
                ZStack {
                    if adding == p.feedURL { ProgressView().tint(.white) } else { Text("Lägg till").font(.footnote.weight(.bold)) }
                }
                .foregroundStyle(Theme.onAccent)
                .padding(.horizontal, 14)
                .frame(minWidth: 86)
                .frame(height: 36)
                .glassButton(Theme.accent, tint: Theme.accent, in: Capsule())
            }
            .buttonStyle(PressableStyle())
            .disabled(adding != nil)
        }
    }

    private func runSearch(immediately: Bool) {
        searchTask?.cancel()
        let term = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !term.isEmpty else { results = nil; searching = false; return }
        searchTask = Task {
            if !immediately { try? await Task.sleep(nanoseconds: 450_000_000) }
            if Task.isCancelled { return }
            searching = true
            let found = (try? await PodcastAPI.search(term)) ?? []
            if Task.isCancelled { return }
            results = found
            searching = false
        }
    }

    private func fetchFeed() async {
        let v = rss.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !v.isEmpty else { errorText = "Klistra in en länk först."; return }
        fetching = true
        defer { fetching = false }
        do {
            preview = try await FeedParser.fetch(feedURL: FeedParser.normalize(v))
        } catch {
            errorText = "Kunde inte läsa flödet. Kontrollera att länken är ett RSS-flöde."
        }
    }

    private func add(_ p: Podcast) async {
        adding = p.feedURL
        defer { adding = nil }
        var p = p
        // Det admin valde (Podd eller Ljudbok) gäller alltid, inte appens gissning
        p.kind = asBook ? "audiobook" : "podcast"
        if privateOnly { p.hidden = true }
        do {
            try await catalog.add(p)
        } catch {
            errorText = error.localizedDescription.contains("duplicate") ? "Podden finns redan i Eartide." : "Kunde inte lägga till: \(error.localizedDescription)"
        }
    }
}

/// Ändra ordning: dra för att flytta. Överst i listan = först i topplistan i appen.
struct AdminOrderView: View {
    @EnvironmentObject var catalog: CatalogService
    @Environment(\.dismiss) private var dismiss
    let books: Bool
    @State private var list: [Podcast] = []
    @State private var onlyFeatured = false
    @State private var saving = false
    @State private var error: String?

    private var shown: [Podcast] { onlyFeatured ? list.filter { $0.featured == true } : list }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Picker("Visa", selection: $onlyFeatured) {
                        Text("Alla").tag(false)
                        Text("Utvalda").tag(true)
                    }
                    .pickerStyle(.segmented)
                } footer: {
                    Text("Dra i raderna för att ändra ordning. Det som ligger överst visas först i appen.")
                }
                .listRowBackground(Color.clear)

                Section {
                    ForEach(shown) { p in
                        HStack(spacing: 12) {
                            Artwork(url: p.artworkURL, size: 40, radius: 7)
                            Text(p.title).font(.subheadline.weight(.semibold)).lineLimit(1)
                            Spacer()
                            if p.featured == true { Image(systemName: "star.fill").foregroundStyle(Theme.accent).font(.caption) }
                        }
                    }
                    .onMove(perform: move)
                }
                .listRowBackground(Theme.card)
            }
            .environment(\.editMode, .constant(.active))
            .scrollContentBackground(.hidden)
            .background(Theme.bg)
            .navigationTitle(books ? "Ordning: ljudböcker" : "Ordning: poddar")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Avbryt") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    if saving { ProgressView() } else {
                        Button("Spara") { save() }.fontWeight(.bold)
                    }
                }
            }
            .onAppear { list = books ? catalog.adminAudiobooks : catalog.adminPodcasts }
            .alert(I18n.t(error ?? ""), isPresented: Binding(get: { error != nil }, set: { if !$0 { error = nil } })) {
                Button("OK", role: .cancel) {}
            }
        }
    }

    /// Flyttar i den lista som visas och för över det till hela listan
    private func move(from: IndexSet, to: Int) {
        var visible = shown
        visible.move(fromOffsets: from, toOffset: to)
        if onlyFeatured {
            // Utvalda byter plats sinsemellan, de andra ligger kvar där de var
            var it = visible.makeIterator()
            list = list.map { $0.featured == true ? (it.next() ?? $0) : $0 }
        } else {
            list = visible
        }
    }

    private func save() {
        saving = true
        Task {
            do {
                try await catalog.setOrder(list)
                dismiss()
            } catch { self.error = error.localizedDescription }
            saving = false
        }
    }
}

/// Siffror om katalogen
struct AdminStatsView: View {
    @EnvironmentObject var catalog: CatalogService
    @Environment(\.dismiss) private var dismiss

    private var weekAgo: Date { Date().addingTimeInterval(-7 * 24 * 3600) }

    private func isNew(_ p: Podcast) -> Bool {
        guard let s = p.createdAt else { return false }
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let d = f.date(from: s) ?? ISO8601DateFormatter().date(from: s)
        return (d ?? .distantPast) > weekAgo
    }

    var body: some View {
        let pods = catalog.adminPodcasts
        let books = catalog.adminAudiobooks
        let all = pods + books
        let cats = Dictionary(grouping: all) { Theme.categoryName($0.category) ?? "Ingen kategori" }
            .map { ($0.key, $0.value.count) }
            .sorted { $0.1 > $1.1 }
        NavigationStack {
            List {
                Section {
                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 10) {
                        StatBox(value: "\(pods.count)", label: "poddar")
                        StatBox(value: "\(books.count)", label: "ljudböcker")
                        StatBox(value: "\(all.filter(isNew).count)", label: "nya senaste veckan")
                        StatBox(value: "\(all.filter { $0.featured == true }.count)", label: "utvalda")
                        StatBox(value: "\(all.filter(\.isHidden).count)", label: "dolda")
                        StatBox(value: "\(cats.count)", label: "kategorier")
                    }
                    .listRowBackground(Color.clear)
                    .listRowInsets(EdgeInsets())
                }
                Section("Per kategori") {
                    ForEach(cats, id: \.0) { c in
                        HStack {
                            Tx(c.0)
                            Spacer()
                            Text("\(c.1)").foregroundStyle(Theme.secondary).monospacedDigit()
                        }
                    }
                }
                .listRowBackground(Theme.card)
            }
            .scrollContentBackground(.hidden)
            .background(Theme.bg)
            .navigationTitle("Statistik")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Klar") { dismiss() }.fontWeight(.bold) } }
        }
    }
}

/// Flöden som inte gick att läsa: dölj eller ta bort dem
struct AdminBrokenView: View {
    @EnvironmentObject var catalog: CatalogService
    @EnvironmentObject var library: Library
    @Environment(\.dismiss) private var dismiss
    @State var list: [Podcast]
    @State private var working = false
    @State private var error: String?
    @State private var confirmDelete = false

    var body: some View {
        NavigationStack {
            List {
                Section {
                    ForEach(list) { p in
                        HStack(spacing: 12) {
                            Artwork(url: p.artworkURL, size: 44, radius: 8)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(p.title).font(.subheadline.weight(.semibold)).lineLimit(1)
                                Text(p.feedURL).font(.caption2).foregroundStyle(Theme.secondary).lineLimit(1)
                            }
                        }
                    }
                } footer: {
                    Text("De här flödena svarade inte eller saknar avsnitt just nu. Ibland är det tillfälligt, då är det bättre att dölja än att ta bort.")
                }
                .listRowBackground(Theme.card)

                Section {
                    Button {
                        run { try await catalog.updateMany(list) { $0.hidden = true } }
                    } label: { Label("Dölj alla \(list.count)", systemImage: "eye.slash") }
                    Button(role: .destructive) {
                        confirmDelete = true
                    } label: { Label("Ta bort alla \(list.count)", systemImage: "trash") }
                }
                .listRowBackground(Theme.card)
                .disabled(working)
            }
            .scrollContentBackground(.hidden)
            .background(Theme.bg)
            .navigationTitle("Trasiga flöden (\(list.count))")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    if working { ProgressView() } else { Button("Klar") { dismiss() }.fontWeight(.bold) }
                }
            }
            .confirmationDialog("Ta bort \(list.count) från Eartide?", isPresented: $confirmDelete, titleVisibility: .visible) {
                Button("Ta bort", role: .destructive) { run { try await catalog.removeMany(list, library: library) } }
            } message: { Text("De flyttas till papperskorgen och syns inte i appen. Du kan återställa dem därifrån.") }
            .alert(I18n.t(error ?? ""), isPresented: Binding(get: { error != nil }, set: { if !$0 { error = nil } })) {
                Button("OK", role: .cancel) {}
            }
        }
    }

    private func run(_ action: @escaping () async throws -> Void) {
        working = true
        Task {
            do { try await action(); dismiss() } catch { self.error = error.localizedDescription }
            working = false
        }
    }
}


/// Papperskorgen: det admin har tagit bort. Går att återställa, eller ta bort för alltid.
struct AdminTrashView: View {
    @EnvironmentObject var catalog: CatalogService
    @EnvironmentObject var library: Library
    @Environment(\.dismiss) private var dismiss
    @State private var selected: Set<String> = []
    @State private var working = false
    @State private var error: String?
    @State private var confirmForever = false

    private var chosen: [Podcast] {
        selected.isEmpty ? catalog.trash : catalog.trash.filter { selected.contains($0.feedURL) }
    }

    var body: some View {
        NavigationStack {
            List {
                if catalog.trash.isEmpty {
                    Text("Papperskorgen är tom.").foregroundStyle(Theme.secondary)
                        .listRowBackground(Theme.card)
                } else {
                    Section {
                        ForEach(catalog.trash) { p in
                            Button {
                                if selected.contains(p.feedURL) { selected.remove(p.feedURL) } else { selected.insert(p.feedURL) }
                            } label: {
                                HStack(spacing: 12) {
                                    Image(systemName: selected.contains(p.feedURL) ? "checkmark.circle.fill" : "circle")
                                        .foregroundStyle(selected.contains(p.feedURL) ? Theme.accent : Theme.secondary)
                                    Artwork(url: p.artworkURL, size: 44, radius: 8)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(p.title).font(.subheadline.weight(.semibold)).lineLimit(1)
                                        Tx(p.isAudiobook ? "Ljudbok" : "Podcast").font(.caption2).foregroundStyle(Theme.secondary)
                                    }
                                }
                            }
                            .foregroundStyle(.primary)
                        }
                    } footer: {
                        Text("Det som ligger här syns inte i appen. Markera några, eller välj ingen för att gälla alla.")
                    }
                    .listRowBackground(Theme.card)

                    Section {
                        Button {
                            run { try await catalog.restore(chosen) }
                        } label: { Label(selected.isEmpty ? "Återställ alla" : "Återställ \(selected.count)", systemImage: "arrow.uturn.backward") }
                        Button(role: .destructive) {
                            confirmForever = true
                        } label: { Label(selected.isEmpty ? "Töm papperskorgen" : "Ta bort \(selected.count) för alltid", systemImage: "trash.slash") }
                    }
                    .listRowBackground(Theme.card)
                    .disabled(working)
                }
            }
            .scrollContentBackground(.hidden)
            .background(Theme.bg)
            .navigationTitle("Papperskorg")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    if working { ProgressView() } else { Button("Klar") { dismiss() }.fontWeight(.bold) }
                }
            }
            .confirmationDialog("Ta bort för alltid?", isPresented: $confirmForever, titleVisibility: .visible) {
                Button("Ta bort för alltid", role: .destructive) { run { try await catalog.deleteForever(chosen, library: library) } }
            } message: { Text("Det här går inte att ångra.") }
            .alert(I18n.t(error ?? ""), isPresented: Binding(get: { error != nil }, set: { if !$0 { error = nil } })) {
                Button("OK", role: .cancel) {}
            }
        }
    }

    private func run(_ action: @escaping () async throws -> Void) {
        working = true
        Task {
            do { try await action(); selected.removeAll() } catch { self.error = error.localizedDescription }
            working = false
        }
    }
}
