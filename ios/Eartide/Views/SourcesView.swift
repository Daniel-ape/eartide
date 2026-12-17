import SwiftUI
import UniformTypeIdentifiers

/// Opens Settings > Sources from an empty page
struct AddSourceButton: View {
    var body: some View {
        NavigationLink { SourcesView() } label: {
            Text("Add a source")
                .font(.system(size: 16, weight: .bold))
                .foregroundStyle(Theme.onAccent)
                .padding(.horizontal, 24)
                .frame(height: 50)
                .background(Theme.accent, in: Capsule())
        }
        .buttonStyle(PressableStyle())
        .frame(maxWidth: .infinity)
    }
}

/// Settings > Sources: add JSON files that bring podcasts into the app
struct SourcesView: View {
    private let sources = Sources.shared
    @State private var link = ""
    @State private var error: String?
    @State private var info: String?
    @State private var picking = false
    @State private var removing: Source?
    @State private var keying: Source?
    @State private var key = ""
    private let warning = Color(red: 1, green: 0.71, blue: 0.33)

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                Text("Add a link or a JSON file to get more podcasts and audiobooks in the app.")
                    .font(.system(size: 16)).lineSpacing(4)
                    .foregroundStyle(Theme.secondary)
                    .padding(.horizontal, 4)
                    .padding(.bottom, 16)
                TextField("Link to a source", text: $link, prompt: Text(verbatim: "https://example.com/podcasts.json").foregroundStyle(Theme.secondary))
                    .keyboardType(.URL).textContentType(.URL).submitLabel(.done)
                    .textInputAutocapitalization(.never).autocorrectionDisabled()
                    .padding(.leading, 16)
                    .padding(.trailing, link.isEmpty ? 16 : 48)
                    .frame(height: 54)
                    .background(Theme.card2, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                    .overlay { RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(Theme.line, lineWidth: 1) }
                    .accessibilityIdentifier("source-link")
                    .overlay(alignment: .trailing) {
                        if !link.isEmpty {
                            Button { link = ""; error = nil } label: {
                                Image(systemName: "xmark.circle.fill").foregroundStyle(Theme.secondary).frame(width: 48, height: 54).contentShape(Rectangle())
                            }
                            .accessibilityLabel("Clear the link")
                        }
                    }
                    .onChange(of: link) { _, v in if !v.isEmpty { error = nil; info = nil } }
                    .onSubmit(addLink)
                if let error { note(error, warning) }
                if let info { note(info, .white) }
                HStack(spacing: 10) {
                    Button(action: addLink) {
                        ZStack {
                            if sources.isBusy { ProgressView().tint(Theme.onAccent) } else { Text("Add link") }
                        }
                        .font(.system(size: 16, weight: .bold))
                        .foregroundStyle(Theme.onAccent)
                        .frame(maxWidth: .infinity).frame(height: 50)
                        .background(Theme.accent.opacity(canAdd || sources.isBusy ? 1 : 0.45), in: Capsule())
                    }
                    .disabled(!canAdd)
                    Button { picking = true } label: {
                        Label("Choose file", systemImage: "doc.badge.plus")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(.white)
                            .frame(maxWidth: .infinity).frame(height: 50)
                            .background(Theme.card2, in: Capsule())
                    }
                }
                .buttonStyle(PressableStyle())
                .padding(.top, 12)
                Button(action: paste) {
                    Label("Paste JSON", systemImage: "doc.on.clipboard")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity).frame(height: 50)
                        .background(Theme.card2, in: Capsule())
                }
                .buttonStyle(PressableStyle())
                .padding(.top, 10)

                if !sources.list.isEmpty {
                    Text("Your sources")
                        .font(.system(size: 21, weight: .bold))
                        .padding(.top, 32).padding(.bottom, 12)
                        .accessibilityAddTraits(.isHeader)
                    ForEach(sources.list) { card($0) }
                }
                Text("Sources are made by other people. Only add ones you trust and that are allowed to share the audio. If a source can search, your search words are sent to its service.")
                    .font(.system(size: 13)).lineSpacing(3)
                    .foregroundStyle(Theme.secondary)
                    .padding(.horizontal, 4).padding(.top, 18)
            }
            .padding(16)
            .frame(maxWidth: 640)
            .frame(maxWidth: .infinity)
        }
        .scrollDismissesKeyboard(.interactively)
        .background(ScreenBackground())
        .navigationTitle("Sources")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if sources.list.contains(where: { !$0.isFile }) {
                ToolbarItem(placement: .topBarTrailing) {
                    Button {
                        Task {
                            let failed = await sources.refresh(force: true)
                            await sources.loadRows(force: true)
                            info = failed == 0 ? "Sources are up to date" : "\(failed) could not be refreshed"
                        }
                    } label: { Image(systemName: "arrow.clockwise") }
                    .disabled(sources.isBusy)
                    .accessibilityLabel("Refresh sources")
                }
            }
        }
        .fileImporter(isPresented: $picking, allowedContentTypes: [.json, .plainText, .data]) { result in
            add {
                let url = try result.get()
                let open = url.startAccessingSecurityScopedResource()
                defer { if open { url.stopAccessingSecurityScopedResource() } }
                return try sources.addFile(try Data(contentsOf: url))
            }
        }
        .alert("Key for \(keying?.parsed.name ?? "")", isPresented: Binding(get: { keying != nil }, set: { if !$0 { keying = nil } }), presenting: keying) { s in
            SecureField("Key", text: $key).textInputAutocapitalization(.never).autocorrectionDisabled()
            Button("Save") {
                guard !key.trimmingCharacters(in: .whitespaces).isEmpty else { return }
                do { try sources.setKey(s, key); error = nil } catch { self.error = error.localizedDescription }
            }
            Button("Cancel", role: .cancel) {}
        } message: { s in
            Text(verbatim: (s.parsed.service?.auth?.type == "basic" ? "Write it as name:password. " : "You get it from the service. ")
                 + "It is stored only on this device and sent only to " + (s.parsed.service?.hosts ?? []).joined(separator: ", ") + ".")
        }
        .alert("Remove \(removing?.parsed.name ?? "")?", isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } }), presenting: removing) { s in
            Button("Remove", role: .destructive) { sources.remove(s) }
            Button("Cancel", role: .cancel) {}
        } message: { s in
            Text(s.isMetadata ? "Covers and descriptions from this file go back to the originals."
                              : "Its shows disappear from Podcasts and Audiobooks. Shows you follow stay in your library.")
        }
    }

    private var canAdd: Bool { !sources.isBusy && !link.trimmingCharacters(in: .whitespaces).isEmpty }

    private func addLink() {
        guard canAdd else { return }
        add { try await sources.addLink(link) }
    }

    private func paste() {
        let text = (UIPasteboard.general.string ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        if text.isEmpty { info = nil; error = "Copy the JSON text first, then tap Paste JSON." } else { add { try sources.addFile(Data(text.utf8)) } }
    }

    private func add(_ work: @escaping @MainActor () async throws -> Source) {
        error = nil
        info = nil
        Task {
            do {
                let s = try await work()
                link = ""
                info = "Added \(s.parsed.name): \(s.parsed.contents.lowercased())" + (s.parsed.skipped > 0 ? ", \(s.parsed.skipped) skipped" : "")
            } catch { self.error = error.localizedDescription }
        }
    }

    private func note(_ s: String, _ c: Color) -> some View {
        Text(verbatim: s).font(.system(size: 14)).foregroundStyle(c).padding(.horizontal, 4).padding(.top, 10)
    }

    private func card(_ s: Source) -> some View {
        HStack(spacing: 12) {
            Image(systemName: s.isMetadata ? "wand.and.stars" : s.parsed.service == nil ? "dot.radiowaves.left.and.right" : s.parsed.service?.search?.sound == true ? "waveform" : "magnifyingglass")
                .font(.system(size: 20, weight: .medium))
                .foregroundStyle(s.enabled ? Theme.accent : Theme.secondary)
                .frame(width: 28)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: s.parsed.name).font(.system(size: 16, weight: .semibold)).lineLimit(1)
                Text(verbatim: (s.isMetadata ? "Metadata for " : s.parsed.service == nil ? "Provider, " : "") + s.parsed.contents).font(.system(size: 13)).foregroundStyle(Theme.secondary)
                if s.parsed.service?.needsKey == true {
                    let lacks = sources.lacksKey(s)
                    Button { key = ""; keying = s } label: {
                        Text(verbatim: lacks ? "Add your key" : "Change key").font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(lacks ? Theme.accent : Theme.secondary).padding(.vertical, 8).contentShape(Rectangle())
                    }
                }
                if let e = s.error { Text(verbatim: e).font(.system(size: 13)).foregroundStyle(warning).lineLimit(2) }
            }
            Spacer(minLength: 0)
            Button { removing = s } label: {
                Image(systemName: "trash").foregroundStyle(Theme.secondary).frame(width: 44, height: 44).contentShape(Rectangle())
            }
            .accessibilityLabel("Remove \(s.parsed.name)")
            Toggle(isOn: Binding(get: { s.enabled }, set: { sources.setEnabled(s, $0) })) { Text(verbatim: s.parsed.name) }
                .labelsHidden().tint(Theme.accent)
        }
        .padding(.leading, 14).padding(.trailing, 14).padding(.vertical, 12)
        .background(Theme.card, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay { RoundedRectangle(cornerRadius: 20, style: .continuous).strokeBorder(Theme.line, lineWidth: 1) }
        .padding(.bottom, 10)
    }
}
