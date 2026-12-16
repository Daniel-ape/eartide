import GoogleCast
import SwiftUI
import UIKit
import AVKit
import AVFoundation

/// Chromecast: hittar enheter på samma wifi och skickar avsnittet dit.
/// Telefonen blir då en fjärrkontroll; spelaren i appen styr ljudet på tv:n eller högtalaren.
final class CastManager: NSObject, ObservableObject, GCKSessionManagerListener {
    static let shared = CastManager()

    @Published private(set) var isConnected = false
    @Published private(set) var deviceName: String?
    weak var player: Player?

    /// Var avsnittet var på tv:n när anslutningen bröts, så telefonen kan fortsätta därifrån
    private var lastRemotePosition: Double = 0

    static func setup() {
        let criteria = GCKDiscoveryCriteria(applicationID: kGCKDefaultMediaReceiverApplicationID)
        let options = GCKCastOptions(discoveryCriteria: criteria)
        options.physicalVolumeButtonsWillControlDeviceVolume = true
        options.suspendSessionsWhenBackgrounded = false
        // Leta efter enheter direkt, inte först när Googles egen Cast-knapp trycks (den finns inte i appen)
        options.startDiscoveryAfterFirstTapOnCastButton = false
        GCKCastContext.setSharedInstanceWith(options)
        GCKCastContext.sharedInstance().sessionManager.add(shared)
    }

    var client: GCKRemoteMediaClient? {
        GCKCastContext.sharedInstance().sessionManager.currentCastSession?.remoteMediaClient
    }

    func disconnect() {
        lastRemotePosition = client?.approximateStreamPosition() ?? lastRemotePosition
        GCKCastContext.sharedInstance().sessionManager.endSessionAndStopCasting(true)
    }

    private func started(_ session: GCKSession) {
        isConnected = true
        deviceName = session.device.friendlyName
        MainActor.assumeIsolated { player?.castDidStart() }
    }

    private func ended() {
        let was = isConnected
        isConnected = false
        deviceName = nil
        let pos = lastRemotePosition
        lastRemotePosition = 0
        if was { MainActor.assumeIsolated { player?.castDidEnd(position: pos) } }
    }

    /// Spelaren meddelar var tv:n är, så läget finns kvar om anslutningen bryts plötsligt
    func remember(position: Double) {
        if position > 0 { lastRemotePosition = position }
    }

    // MARK: GCKSessionManagerListener

    func sessionManager(_ sessionManager: GCKSessionManager, didStart session: GCKSession) {
        started(session)
    }

    func sessionManager(_ sessionManager: GCKSessionManager, didResumeSession session: GCKSession) {
        started(session)
    }

    func sessionManager(_ sessionManager: GCKSessionManager, willEnd session: GCKSession) {
        if let c = client { remember(position: c.approximateStreamPosition()) }
    }

    func sessionManager(_ sessionManager: GCKSessionManager, didEnd session: GCKSession, withError error: Error?) {
        ended()
    }

    func sessionManager(_ sessionManager: GCKSessionManager, didFailToStart session: GCKSession, withError error: Error) {
        ended()
    }
}

/// Googles egen Cast-knapp: visar enheterna på nätverket och lyser när appen castar
struct CastButton: UIViewRepresentable {
    var color: UIColor = .white

    func makeUIView(context: Context) -> GCKUICastButton {
        let b = GCKUICastButton(frame: CGRect(x: 0, y: 0, width: 24, height: 24))
        b.tintColor = color
        return b
    }

    func updateUIView(_ uiView: GCKUICastButton, context: Context) {
        uiView.tintColor = color
    }
}

extension Episode {
    /// Ljudtypen gissad från adressen (Chromecast vill veta den)
    var audioMimeType: String {
        let path = (URL(string: audioURL)?.path ?? audioURL).lowercased()
        if path.hasSuffix(".m4a") || path.hasSuffix(".mp4") || path.hasSuffix(".m4b") || path.hasSuffix(".aac") { return "audio/mp4" }
        if path.hasSuffix(".ogg") || path.hasSuffix(".oga") || path.hasSuffix(".opus") { return "audio/ogg" }
        if path.hasSuffix(".wav") { return "audio/wav" }
        return "audio/mpeg"
    }
}

/// Chromecast-enheterna på samma wifi (Android TV, Google TV, Google Home/Nest, Chromecast)
final class CastDevices: NSObject, ObservableObject, GCKDiscoveryManagerListener {
    @Published private(set) var devices: [GCKDevice] = []

    private var manager: GCKDiscoveryManager { GCKCastContext.sharedInstance().discoveryManager }

    func start() {
        manager.add(self)
        manager.passiveScan = false
        manager.startDiscovery()
        update()
    }

    func stop() {
        manager.passiveScan = true
        manager.remove(self)
    }

    private func update() {
        devices = (0..<manager.deviceCount).map { manager.device(at: $0) }
            .sorted { ($0.friendlyName ?? "") < ($1.friendlyName ?? "") }
    }

    func didUpdateDeviceList() { update() }
}

/// Knappen längst ner i spelaren: öppnar listan över var ljudet kan spelas
struct OutputButton: View {
    @ObservedObject private var cast = CastManager.shared
    @State private var show = false

    var body: some View {
        Button { show = true } label: {
            Image(systemName: cast.isConnected ? "tv.and.mediabox.fill" : "airplayaudio")
                .font(.title2)
                .foregroundStyle(cast.isConnected ? Theme.accent : Color.white.opacity(0.85))
        }
        .sheet(isPresented: $show) {
            OutputSheet().presentationDetents([.medium, .large])
        }
        .task {
        }
    }
}

/// Alla ställen ljudet kan spelas: telefonen, Chromecast-enheter och AirPlay/Bluetooth
struct OutputSheet: View {
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var cast = CastManager.shared
    @StateObject private var found = CastDevices()
    @State private var picker = AirPlayPicker.Holder()
    @State private var connecting: String?

    var body: some View {
        NavigationStack {
            List {
                Section {
                    row(icon: "iphone", name: I18n.t("Den här iPhonen"), detail: airPlayRouteName, on: !cast.isConnected) {
                        if cast.isConnected { CastManager.shared.disconnect() }
                        dismiss()
                    }
                }
                Section {
                    ForEach(found.devices, id: \.deviceID) { d in
                        let name = d.friendlyName ?? "Chromecast"
                        let on = cast.isConnected && cast.deviceName == name
                        row(icon: icon(for: d), name: name, detail: d.modelName, on: on, busy: connecting == d.deviceID) {
                            if on { dismiss(); return }
                            connecting = d.deviceID
                            GCKCastContext.sharedInstance().sessionManager.startSession(with: d)
                        }
                    }
                    if found.devices.isEmpty {
                        HStack(spacing: 10) {
                            ProgressView()
                            Tx("Letar efter Chromecast-enheter på ditt wifi …")
                                .font(.footnote)
                                .foregroundStyle(Theme.secondary)
                        }
                        .listRowBackground(Color.white.opacity(0.06))
                    }
                } header: {
                    Tx("Chromecast och Google TV")
                } footer: {
                    Tx("Tv:n eller högtalaren måste vara på samma wifi som telefonen.")
                }
                Section {
                    row(icon: "airplayaudio", name: I18n.t("AirPlay och Bluetooth"), detail: nil, on: false, chevron: true) {
                        if cast.isConnected { CastManager.shared.disconnect() }
                        picker.show()
                    }
                } header: {
                    Tx("Apple-enheter och hörlurar")
                }
            }
            .scrollContentBackground(.hidden)
            .background(AirPlayPicker(holder: picker).frame(width: 1, height: 1).opacity(0.01))
            .navigationTitle(Tx("Spela på"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button { dismiss() } label: { Tx("Klar") }
                }
            }
        }
        .foregroundStyle(.white)
        .glassSheetBackground()
        .onAppear { found.start() }
        .onDisappear { found.stop() }
        .onChange(of: cast.isConnected) { _, on in
            if on { dismiss() }
            connecting = nil
        }
    }

    /// Namnet på AirPlay-enheten eller hörlurarna om ljudet går dit just nu
    private var airPlayRouteName: String? {
        guard let out = AVAudioSession.sharedInstance().currentRoute.outputs.first,
              out.portType != .builtInSpeaker, out.portType != .builtInReceiver else { return nil }
        return out.portName
    }

    private func icon(for d: GCKDevice) -> String {
        let m = (d.modelName ?? "").lowercased()
        if m.contains("home") || m.contains("nest") || m.contains("speaker") || m.contains("audio") { return "hifispeaker.fill" }
        if m.contains("group") { return "hifispeaker.2.fill" }
        return "tv"
    }

    private func row(icon: String, name: String, detail: String?, on: Bool, busy: Bool = false, chevron: Bool = false,
                     action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 14) {
                Image(systemName: icon)
                    .font(.title3)
                    .frame(width: 30)
                    .foregroundStyle(on ? Theme.accent : .white)
                VStack(alignment: .leading, spacing: 1) {
                    Text(verbatim: name)
                        .font(.body.weight(on ? .bold : .regular))
                        .foregroundStyle(on ? Theme.accent : .white)
                    if let detail, !detail.isEmpty {
                        Text(verbatim: detail).font(.caption).foregroundStyle(Theme.secondary)
                    }
                }
                Spacer()
                if busy {
                    ProgressView()
                } else if on {
                    Image(systemName: "checkmark").font(.body.weight(.bold)).foregroundStyle(Theme.accent)
                } else if chevron {
                    Image(systemName: "chevron.right").font(.caption.weight(.bold)).foregroundStyle(Theme.secondary)
                }
            }
            .contentShape(Rectangle())
        }
        .listRowBackground(Color.white.opacity(0.06))
    }
}

/// Osynlig AirPlay-väljare som kan öppnas från menyn
struct AirPlayPicker: UIViewRepresentable {
    final class Holder {
        weak var view: AVRoutePickerView?
        func show() {
            guard let v = view else { return }
            for case let b as UIButton in v.subviews { b.sendActions(for: .touchUpInside) }
        }
    }

    let holder: Holder

    func makeUIView(context: Context) -> AVRoutePickerView {
        let v = AVRoutePickerView()
        v.prioritizesVideoDevices = false
        holder.view = v
        return v
    }

    func updateUIView(_ uiView: AVRoutePickerView, context: Context) { holder.view = uiView }
}
