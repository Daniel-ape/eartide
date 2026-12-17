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

    private let recipe = #"""
    {"id":"x","name":"iTunes (SE)","version":"1.0.0","icon":"book-open","capabilities":{"search":true,"discover":true},
     "search":{"request":{"method":"GET","url":"https://itunes.apple.com/search?term={QUERY}&media=audiobook&limit=25","headers":{"Accept":"application/json"},"timeout":15000},
       "response":{"type":"json","resultsPath":"results","mapping":{"title":"collectionName","author":"artistName","cover":"artworkUrl100","description":"description","isbn":"collectionId","publisher":"copyright","publishedYear":"releaseDate","genres":"primaryGenreName"}}},
     "discover":{"sections":[{"id":"best","title":"Bästsäljare","request":{"url":"https://itunes.apple.com/search?term=bästsäljare+ljudbok"},"response":{"resultsPath":"results","mapping":{"title":"collectionName"}}}]},
     "rateLimit":{"requestsPerMinute":20,"retryAfterMs":3000}}
    """#

    func testReadsSearchSources() throws {
        let s = try parse(recipe)
        XCTAssertEqual(s.type, "service")
        XCTAssertEqual(s.contents, "Search and 1 list")
        let service = try XCTUnwrap(s.service)
        XCTAssertEqual(service.perMinute, 20)
        XCTAssertEqual(service.search?.address("små barn & djur"), "https://itunes.apple.com/search?term=sm%C3%A5+barn+%26+djur&media=audiobook&limit=25")
        XCTAssertEqual(service.sections.first?.call.address(""), "https://itunes.apple.com/search?term=b%C3%A4sts%C3%A4ljare+ljudbok")
    }

    func testReadsAnswersFromAService() throws {
        let call = try XCTUnwrap(try parse(recipe).service?.search)
        let answer = #"""
        {"resultCount":2,"results":[
          {"wrapperType":"audiobook","collectionId":77,"collectionName":"Boken","artistName":"Anna","artworkUrl100":"https://is1-ssl.mzstatic.com/image/a/100x100bb.jpg","description":"En <b>bok</b>","copyright":"Forlaget","releaseDate":"2024-05-01T07:00:00Z","primaryGenreName":"Deckare","previewUrl":"https://a.com/p.m4a","collectionViewUrl":"https://books.apple.com/x"},
          {"collectionName":"Utan ljud"},{"artistName":"No title"}]}
        """#
        let shows = try ServiceFormat.shows(Data(answer.utf8), call: call, sourceURL: url)
        XCTAssertEqual(shows.map(\.title), ["Boken", "Utan ljud"])
        let book = shows[0]
        XCTAssertTrue(book.key.hasPrefix("item:") && book.key.hasSuffix(":77"))
        XCTAssertTrue(book.toPodcast().isAudiobook && book.isSample)
        XCTAssertEqual(book.image, "https://is1-ssl.mzstatic.com/image/a/600x600bb.jpg")
        XCTAssertEqual(book.description, "En bok\n\nForlaget, 2024")
        XCTAssertEqual(book.episodes.map(\.audioURL), ["https://a.com/p.m4a"])
        XCTAssertEqual(book.link, "https://books.apple.com/x")
        XCTAssertTrue(shows[1].episodes.isEmpty)
    }

    private let sound = #"""
    { // a Pageturner download source
      "id":"d","name":"Files","version":"1.0.0","type":"directDownload",
      "auth":{"type":"bearer","headerName":"Authorization","userProvided":true},
      "request":{"method":"POST","url":"https://a.com/find?p={PAGE}","body":{"t":"{TITLE}","a":"{AUTHOR}"},"timeout":60000},
      "response":{"type":"json","resultsPath":"hits","mapping":{"title":"name","url":"file","format":"ext","duration":"min","durationUnit":"minutes",}},
      "pagination":{"type":"page","paramName":"p","startAt":0}, /* the end */
    }
    """#

    func testReadsPageturnerDownloadSources() throws {
        let s = try parse(sound)
        XCTAssertEqual(s.contents, "Audio search")
        let service = try XCTUnwrap(s.service)
        XCTAssertTrue(service.needsKey)
        XCTAssertEqual(service.hosts, ["a.com"])
        let call = try XCTUnwrap(service.search)
        let ask = Ask(query: #"Say "{AUTHOR}""#, author: "Ann")
        XCTAssertEqual(call.address(ask), "https://a.com/find?p=0")
        let body = try XCTUnwrap(try JSONSerialization.jsonObject(with: Data(XCTUnwrap(call.payload(ask)).utf8)) as? [String: String])
        XCTAssertEqual(body, ["t": #"Say "{AUTHOR}""#, "a": "Ann"])
        XCTAssertEqual(call.headers(service.auth, key: "abc")["Authorization"], "Bearer abc")
        let answer = #"{"hits":[{"name":"Ann - Whale","file":"/w.mp3","min":90},{"name":"Zip","file":"/w.zip"},{"name":"Rar","file":"/x","ext":"rar"},{"name":"No link"}]}"#
        let shows = try ServiceFormat.shows(Data(answer.utf8), call: call, sourceURL: url)
        XCTAssertEqual(shows.map(\.title), ["Ann - Whale"])
        XCTAssertEqual(shows[0].episodes.map(\.audioURL), ["https://a.com/w.mp3"])
        XCTAssertEqual(shows[0].episodes[0].duration, 5400)
        XCTAssertTrue(shows[0].toPodcast().isAudiobook && !shows[0].isSample && shows[0].link == nil)
    }

    func testPutsTheKeyWhereTheServiceWantsIt() throws {
        func service(_ auth: String, _ address: String) throws -> SourceService {
            try XCTUnwrap(try parse(#"{"name":"K","auth":\#(auth),"search":{"request":{"url":"\#(address)"},"response":{"mapping":{"title":"t"}}}}"#).service)
        }
        let header = try service(#"{"type":"apiKey","headerName":"X-Key","userProvided":true}"#, "https://a.com/?q={QUERY}")
        XCTAssertEqual(header.search?.headers(header.auth, key: "k")["X-Key"], "k")
        let basic = try service(#"{"type":"basic"}"#, "https://a.com/?q={QUERY}")
        XCTAssertEqual(basic.search?.headers(basic.auth, key: "a:b")["Authorization"], "Basic YTpi")
        let inURL = try service(#"{"type":"apiKey","userProvided":true}"#, "https://a.com/?q={QUERY}&key={USER_API_KEY}")
        XCTAssertEqual(inURL.search?.address(Ask(query: "x"), key: "a&b"), "https://a.com/?q=x&key=a%26b")
        XCTAssertEqual(inURL.search?.headers(inURL.auth, key: "a&b").values.contains("a&b"), false)
        XCTAssertFalse(try service(#"{"type":"none"}"#, "https://a.com/?q={QUERY}").needsKey)
    }

    func testListsUseTheAnswerFromTheSearch() throws {
        let s = try XCTUnwrap(try parse(#"""
        {"name":"L","search":{"request":{"url":"https://a.com/?q={QUERY}"},"response":{"resultsPath":"r","mapping":{"title":"t","subtitle":"s","seriesName":"n","seriesPosition":"p","rating":"x"}}},
         "discover":{"sections":[{"id":"new","title":"New","request":{"url":"https://a.com/new"}}]}}
        """#).service)
        let show = try XCTUnwrap(try ServiceFormat.shows(Data(#"{"r":[{"t":"Book","s":"A tale","n":"Saga","p":2,"x":4.5}]}"#.utf8), call: s.sections[0].call, sourceURL: url).first)
        XCTAssertEqual(show.description, "A tale\n\nSaga 2, rated 4.5 of 5")
    }

    func testAsksForAnISBNOnlyWhenThereIsOne() throws {
        let call = try XCTUnwrap(try parse(#"{"name":"I","type":"stream","request":{"url":"https://a.com/{ISBN}"},"response":{"mapping":{"title":"t","url":"u"}}}"#).service?.search)
        XCTAssertFalse(call.canAsk(Ask(query: "Dracula")))
        XCTAssertEqual(call.address(Ask(query: "Dracula", isbn: "9780141439846")), "https://a.com/9780141439846")
    }

    func testFileNamesMatchTheBook() {
        XCTAssertEqual(BookMatch.best("Dracula", "Bram Stoker", "Bram Stoker - Dracula (Unabridged)", ""), 100)
        XCTAssertEqual(BookMatch.best("Dracula", "Bram Stoker", "Someone Else - Other", ""), 0)
    }

    func testRefusesTorrentOnlySources() {
        XCTAssertThrowsError(try parse(#"{"type":"stream","name":"T","request":{"url":"https://a.com/q?x={TITLE}"},"response":{"mapping":{"title":"name","magnetUrl":"m"}}}"#))
    }

    func testReadsNestedFieldsTemplatesAndFeeds() throws {
        let s = try parse(#"""
        {"name":"N","search":{"kind":"audiobook","request":{"url":"https://a.com/find","params":{"q":"{query}"}},
         "response":{"resultsPath":"data.items","mapping":{"title":"info.name","author":"{people[0].first} {people[0].last}","feed":"rss","cover":"/img/{id}.jpg"}}}}
        """#)
        let call = try XCTUnwrap(s.service?.search)
        XCTAssertEqual(call.address("moby dick"), "https://a.com/find?q=moby+dick")
        let answer = #"{"data":{"items":[{"id":5,"info":{"name":"Moby Dick"},"people":[{"first":"Herman","last":"Melville"}],"rss":"https://a.com/5.xml"}]}}"#
        let show = try XCTUnwrap(try ServiceFormat.shows(Data(answer.utf8), call: call, sourceURL: url).first)
        XCTAssertEqual(show.key, "https://a.com/5.xml")
        XCTAssertEqual(show.author, "Herman Melville")
        XCTAssertEqual(show.image, "https://a.com/img/5.jpg")
        XCTAssertTrue(show.toPodcast().isAudiobook)
    }

    func testFindsTheSameBook() {
        XCTAssertEqual(BookMatch.query("The Whale: A Novel (Unabridged)"), "Whale")
        XCTAssertEqual(BookMatch.query("Moby-Dick"), "Moby Dick")
        XCTAssertEqual(BookMatch.score("Moby-Dick (Unabridged)", "Herman Melville", "Moby Dick, or the Whale", "Herman Melville"), 100)
        XCTAssertEqual(BookMatch.score("Dracula", "Bram Stoker", "Dracula", "Someone Else"), 0)
        XCTAssertEqual(BookMatch.score("Class Smith 3", "Leon West", "Class Smith 2", "Leon West"), 0)
        XCTAssertEqual(BookMatch.score("Dracula", "Bram Stoker", "Dracula", ""), 90)
        XCTAssertEqual(BookMatch.score("Röda rummet", "August Strindberg", "Roda rummet", "Strindberg, August"), 100)
        XCTAssertEqual(BookMatch.score("Dracula", "Bram Stoker", "The Lair of the White Worm", "Bram Stoker"), 0)
    }

    func testRefusesOtherKindsOfServices() {
        XCTAssertThrowsError(try parse(#"{"type":"torrent","name":"T","request":{"url":"https://a.com/q?x={TITLE}"},"response":{"mapping":{"title":"name","infoHash":"h"}}}"#))
        XCTAssertThrowsError(try parse(#"{"name":"X","search":{"request":{"url":"https://a.com/?q={QUERY}"},"response":{"type":"html"}}}"#))
        XCTAssertThrowsError(try parse(#"{"name":"X","search":{"request":{"url":"file:///etc"},"response":{}}}"#))
    }
}
