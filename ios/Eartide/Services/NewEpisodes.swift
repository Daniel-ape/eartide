import Foundation
import BackgroundTasks
import UserNotifications

/// Notiser om nya avsnitt: iOS väcker appen i bakgrunden då och då, appen kollar poddarna man följer
/// och visar en notis om något nytt har kommit.
enum NewEpisodes {
    static let taskID = "com.danielape.eartide.refresh"
    /// Biblioteket som bakgrundskollen uppdaterar (sätts när appen startar)
    @MainActor static weak var library: Library?

    /// Det iOS kör när appen väcks i bakgrunden
    @MainActor
    static func runInBackground() async {
        guard let library else { return }
        await check(library)
    }
    private static let seenKey = "notifiedLatest"

    static var enabled: Bool {
        UserDefaults.standard.object(forKey: "notifyNew") as? Bool ?? true
    }

    /// Ber iOS om att få köra igen om några timmar
    static func schedule() {
        guard enabled else {
            BGTaskScheduler.shared.cancel(taskRequestWithIdentifier: taskID)
            return
        }
        let req = BGAppRefreshTaskRequest(identifier: taskID)
        req.earliestBeginDate = Date().addingTimeInterval(3 * 3600)
        try? BGTaskScheduler.shared.submit(req)
    }

    /// Frågar om lov att visa notiser (bara första gången)
    @discardableResult
    static func requestPermission() async -> Bool {
        (try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge])) ?? false
    }

    /// Kommer ihåg det senaste avsnittet för varje podd, så bara riktigt nya avsnitt ger notis
    @MainActor
    static func rememberLatest(_ library: Library) {
        var seen: [String: Double] = [:]
        for p in library.subscriptions {
            let newest = (library.episodesByFeed[p.feedURL] ?? []).compactMap(\.pubDate).max()
            seen[p.feedURL] = newest?.timeIntervalSince1970 ?? 0
        }
        UserDefaults.standard.set(seen, forKey: seenKey)
    }

    /// Körs i bakgrunden: uppdatera poddarna och visa notiser för det nya
    @MainActor
    static func check(_ library: Library) async {
        schedule()
        guard enabled else { return }
        let before = UserDefaults.standard.dictionary(forKey: seenKey) as? [String: Double] ?? [:]
        await library.refreshAll()
        var fresh: [Episode] = []
        for p in library.subscriptions {
            guard let last = before[p.feedURL] else { continue } // ny podd: kom bara ihåg
            let eps = library.episodesByFeed[p.feedURL] ?? []
            fresh += eps.filter { ($0.pubDate?.timeIntervalSince1970 ?? 0) > last }.prefix(3)
        }
        rememberLatest(library)
        guard !fresh.isEmpty else { return }
        let settings = await UNUserNotificationCenter.current().notificationSettings()
        guard settings.authorizationStatus == .authorized || settings.authorizationStatus == .provisional else { return }
        for e in fresh.sorted(by: { ($0.pubDate ?? .distantPast) > ($1.pubDate ?? .distantPast) }).prefix(5) {
            let c = UNMutableNotificationContent()
            c.title = e.podcastTitle
            c.body = I18n.t("Nytt avsnitt: #").replacingOccurrences(of: "#", with: e.title)
            c.sound = .default
            c.threadIdentifier = e.podcastFeed
            let r = UNNotificationRequest(identifier: e.id, content: c, trigger: nil)
            try? await UNUserNotificationCenter.current().add(r)
        }
    }
}
