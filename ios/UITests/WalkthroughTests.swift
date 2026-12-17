import XCTest

/// Walks through the app like a person would, and saves pictures on the Mac in /tmp/eartide-shots
final class WalkthroughTests: XCTestCase {
    private let app = XCUIApplication()
    private let source = "https://raw.githubusercontent.com/Daniel-ape/eartide/main/ios/TestSource/"
    private var isPad: Bool { UIDevice.current.userInterfaceIdiom == .pad }

    override func setUp() { continueAfterFailure = true }

    private func shot(_ name: String) {
        let dir = URL(fileURLWithPath: "/tmp/eartide-shots")
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        try? XCUIScreen.main.screenshot().pngRepresentation.write(to: dir.appendingPathComponent((isPad ? "ipad-" : "iphone-") + name + ".png"))
    }

    private func open(_ tab: String) {
        let button = isPad ? app.buttons["menu-" + tab] : app.tabBars.buttons[tab]
        if !button.isHittable && !isPad { app.swipeDown(); sleep(1) }
        button.tap()
        sleep(1)
    }

    private func allowNotifications() {
        let allow = XCUIApplication(bundleIdentifier: "com.apple.springboard").buttons["Allow"]
        if allow.waitForExistence(timeout: 4) { allow.tap() }
    }

    private func closePlayer() {
        app.buttons["Close the player"].firstMatch.tap()
        sleep(1)
    }

    private func isPlaying(_ message: String) {
        let time = app.staticTexts["elapsed"].firstMatch
        XCTAssertTrue(time.waitForExistence(timeout: 20), message)
        var first = time.label
        for _ in 0..<30 where first == "0:00" { sleep(1); first = time.label }
        sleep(3)
        if time.label == first { print("PLAYING stuck, alert: \(app.alerts.staticTexts.allElementsBoundByIndex.map(\.label))") }
        XCTAssertNotEqual(time.label, first, message + ": the time does not move")
        print("PLAYING \(message): \(first) -> \(time.label)")
    }

    func testWalkthrough() {
        if isPad { XCUIDevice.shared.orientation = .landscapeLeft }
        app.launch()
        let start = app.buttons["Get started"]
        XCTAssertTrue(start.waitForExistence(timeout: 20))
        sleep(6)
        shot("01-welcome")
        start.tap()
        sleep(2)
        app.buttons["True crime"].firstMatch.tap()
        app.buttons["History"].firstMatch.tap()
        sleep(1)
        shot("01b-topics")
        app.buttons["Continue"].firstMatch.tap()
        let first = app.buttons["suggestion-0"]
        XCTAssertTrue(first.waitForExistence(timeout: 10), "No suggestions")
        first.tap()
        sleep(2)
        shot("01c-shows")
        app.buttons["Start with 1 show"].tap()
        allowNotifications()
        sleep(12)
        shot("02-home-empty")

        // Sources
        openSettings()
        shot("03-settings")
        app.buttons["settings-Sources"].tap()
        add(source + "missing.json")
        XCTAssertTrue(app.staticTexts["The file was not found (404). Check the link."].waitForExistence(timeout: 20))
        add(source + "provider.json")
        XCTAssertTrue(app.staticTexts["Eartide test"].waitForExistence(timeout: 30))
        add(source + "metadata.json")
        XCTAssertTrue(app.staticTexts["Test metadata"].waitForExistence(timeout: 30))
        add(source + "search.json")
        XCTAssertTrue(app.staticTexts["Search and 2 lists"].waitForExistence(timeout: 30))
        add("https://raw.githubusercontent.com/Daniel-ape/eartide/main/examples/search-librivox.json")
        XCTAssertTrue(app.staticTexts["LibriVox"].waitForExistence(timeout: 30))
        sleep(8)
        shot("04-sources")
        closeSettings()

        open("Audiobooks")
        sleep(6)
        shot("05-audiobooks")
        let book = app.staticTexts["Three Tones"].firstMatch
        XCTAssertTrue(book.waitForExistence(timeout: 10), "The metadata file should rename the audiobook")
        if book.exists { book.tap(); sleep(4); shot("06-audiobook"); back() }

        // A source that asks another service: lists, search and a page with a sample
        XCTAssertTrue(app.staticTexts["Bästsäljare"].firstMatch.waitForExistence(timeout: 20), "The lists from the search source are missing")
        app.swipeUp()
        sleep(2)
        shot("06b-lists")
        app.swipeDown()
        sleep(1)
        let field = app.textFields["Search audiobooks"].firstMatch
        field.tap()
        field.typeText("Dracula Bram Stoker\n")
        XCTAssertTrue(app.staticTexts["Search test"].firstMatch.waitForExistence(timeout: 30), "No answer from the search")
        sleep(3)
        shot("06c-search")
        let hit = app.buttons.containing(NSPredicate(format: "label CONTAINS[c] 'Dracula'")).firstMatch
        if hit.exists {
            hit.tap()
            // The whole book is in another source
            let copy = app.buttons["copy"].firstMatch
            XCTAssertTrue(copy.waitForExistence(timeout: 40), "LibriVox should have the whole book")
            sleep(3)
            shot("06d-item")
            if copy.exists {
                if !copy.isHittable { app.swipeUp() }
                copy.tap()
                let play = app.buttons["play-show"].firstMatch
                XCTAssertTrue(play.waitForExistence(timeout: 20))
                for _ in 0..<20 where !play.isEnabled { sleep(1) }
                shot("06e-whole-book")
                XCTAssertTrue(play.isEnabled, "The whole book has no chapters")
                back()
            }
            back()
        } else { XCTFail("No hit to open") }
        if app.buttons["Clear"].firstMatch.exists { app.buttons["Clear"].firstMatch.tap() }

        // Top chart: follow three shows
        open("Podcasts")
        sleep(3)
        shot("07-podcasts")
        for i in 0..<3 {
            if i > 0 { open("Podcasts") }
            let chart = app.staticTexts["Top 50 in the US"].firstMatch
            if !chart.waitForExistence(timeout: 40) { XCTFail("No top charts"); break }
            if !chart.isHittable { app.swipeUp() }
            chart.tap()
            sleep(3)
            if i == 0 { shot("08-chart") }
            let row = app.buttons["chart-\(i + 1)"].firstMatch
            guard row.waitForExistence(timeout: 10) else { XCTFail("No shows in the chart"); break }
            row.tap()
            let follow = app.buttons["follow-show"]
            XCTAssertTrue(follow.waitForExistence(timeout: 10))
            sleep(5)
            if follow.label != "Following" { follow.tap() }
            allowNotifications()
            sleep(2)
            if i == 0 { shot("09-show") }
            back(); back()
        }

        open("Home")
        sleep(8)
        shot("10-home")
        let pick = app.buttons["pick-60"]
        XCTAssertTrue(pick.waitForExistence(timeout: 10))
        pick.tap()
        isPlaying("How long do you have")
        sleep(4)
        shot("11-player")
        closePlayer()
        sleep(2)
        shot("12-home-playing")
        app.buttons["mini-play"].firstMatch.tap()
        app.swipeUp()
        sleep(2)
        shot("13-home-scrolled")
        app.swipeDown()

        // Dynamic theme
        openSettings()
        app.buttons["settings-Appearance"].tap()
        shot("13-appearance-black")
        app.buttons["Dynamic"].firstMatch.tap()
        sleep(3)
        shot("14-appearance")
        closeSettings()
        open("Library")
        shot("15-library")
        app.staticTexts["Your listening"].firstMatch.tap()
        sleep(2)
        shot("15-listening")
        back()
        open("Home")
        shot("16-home-dynamic")

        // An audiobook from the provider that is only a feed link
        open("Audiobooks")
        sleep(2)
        shot("17-audiobooks-dynamic")
        app.staticTexts["Three Tones"].firstMatch.tap()
        let play = app.buttons["play-show"].firstMatch
        XCTAssertTrue(play.waitForExistence(timeout: 10))
        sleep(3)
        play.tap()
        sleep(1)
        app.staticTexts["Chapter 1"].firstMatch.tap()
        isPlaying("Audiobook from a source")
        sleep(2)
        shot("18-audiobook-player")
        if isPad {
            XCUIDevice.shared.orientation = .portrait
            sleep(3)
            shot("19-portrait")
        }
        XCTAssertEqual(app.state, .runningForeground)
    }

    private func openSettings() {
        if isPad { app.buttons["menu-Settings"].tap() } else { app.buttons["Settings"].firstMatch.tap() }
        sleep(1)
    }

    private func back() {
        app.navigationBars.buttons.firstMatch.tap()
        sleep(1)
    }

    private func closeSettings() { back(); back() }

    private func add(_ link: String) {
        let field = app.textFields["source-link"]
        XCTAssertTrue(field.waitForExistence(timeout: 10))
        field.tap()
        let clear = app.buttons["Clear the link"].firstMatch
        if clear.exists { clear.tap(); field.tap() }
        field.typeText(link + "\n")
        sleep(1)
    }
}
