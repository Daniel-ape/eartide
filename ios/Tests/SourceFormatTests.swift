import XCTest
@testable import Eartide

/// The same cases as android/app/src/test/.../SourceFormatTest.kt, so both apps read source files the same way
final class SourceFormatTests: XCTestCase {
    private let url = "https://example.com/lists/my.json"

    private func parse(_ raw: String) throws -> ParsedSource { try SourceFormat.parse(raw, url: url) }

    func testReadsPlainFeedLinks() throws {
        let s = try parse(#"{"type":"provider","name":"A","shows":["https://a.com/feed.xml","not a link://x"]}"#)
        XCTAssertEqual(s.name, "A")
        XCTAssertEqual(s.shows.map(\.key), ["https://a.com/feed.xml"])
        XCTAssertEqual(s.skipped, 1)
    }

    func testReadsEpisodesAndRelativeLinks() throws {
        let s = try parse(#"""
        {"shows":[{"id":"b","title":"B","image":"b.jpg","episodes":[
          {"title":"Old","audio":"1.mp3","date":"2026-01-01","duration":"1:02:33"},
          {"title":"New","audio":"2.mp3","date":"2026-02-01T10:00:00Z","duration":90},
          {"title":"No audio"}]}]}
        """#)
        let show = try XCTUnwrap(s.shows.first)
        XCTAssertEqual(show.image, "https://example.com/lists/b.jpg")
        XCTAssertEqual(show.episodes.map(\.title), ["New", "Old"])
        XCTAssertEqual(show.episodes[0].audioURL, "https://example.com/lists/2.mp3")
        XCTAssertEqual(show.episodes[0].duration, 90)
        XCTAssertEqual(show.episodes[1].duration, 3753)
    }

    func testAudiobooksStartWithChapterOneLast() throws {
        let s = try parse(#"{"shows":[{"title":"C","kind":"audiobook","episodes":[{"title":"1","audio":"https://a.com/1.mp3"},{"title":"2","audio":"https://a.com/2.mp3"}]}]}"#)
        XCTAssertEqual(s.shows[0].episodes.map(\.title), ["2", "1"])
        XCTAssertTrue(s.shows[0].toPodcast().isAudiobook)
    }

    func testMetadataChangesOnlyWhatIsWritten() throws {
        let s = try parse(#"{"type":"metadata","shows":[{"feed":"https://a.com/f","title":"Better"},{"title":"No target"}]}"#)
        XCTAssertEqual(s.skipped, 1)
        let p = s.shows[0].dress(Podcast(feedURL: "https://a.com/f", title: "Old", author: "Me"))
        XCTAssertEqual(p.title, "Better")
        XCTAssertEqual(p.author, "Me")
    }

    func testOnlyWebLinksAreAllowed() {
        XCTAssertThrowsError(try parse(#"{"shows":["file:///data/secret.xml"]}"#))
        XCTAssertThrowsError(try parse(#"{"shows":[{"title":"X","episodes":[{"audio":"content://x/1"}]}]}"#))
    }

    func testRejectsBadFiles() {
        XCTAssertThrowsError(try parse("<html>"))
        XCTAssertThrowsError(try parse(#"{"name":"No shows"}"#))
        XCTAssertThrowsError(try parse(#"{"type":"other","shows":["https://a.com/f"]}"#))
    }

    func testGitHubPagesBecomeRawFiles() {
        XCTAssertEqual(Sources.normalize("github.com/a/b/blob/main/x/y.json?plain=1"), "https://raw.githubusercontent.com/a/b/main/x/y.json")
        XCTAssertEqual(Sources.normalize(" https://a.com/x.json "), "https://a.com/x.json")
    }
}
