package com.danielape.eartide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SourceFormatTest {
    private val url = "https://example.com/lists/my.json"

    private fun rejects(raw: String) {
        try {
            SourceFormat.parse(raw, url)
        } catch (e: SourceException) {
            return
        }
        fail("Should have been rejected: $raw")
    }

    @Test fun readsPlainFeedLinks() {
        val s = SourceFormat.parse("""{"type":"provider","name":"A","shows":["https://a.com/feed.xml","not a link://x"]}""", url)
        assertEquals("A", s.name)
        assertEquals(listOf("https://a.com/feed.xml"), s.shows.map { it.key })
        assertEquals(1, s.skipped)
    }

    @Test fun readsEpisodesAndRelativeLinks() {
        val s = SourceFormat.parse(
            """{"shows":[{"id":"b","title":"B","image":"b.jpg","episodes":[
              {"title":"Old","audio":"1.mp3","date":"2026-01-01","duration":"1:02:33"},
              {"title":"New","audio":"2.mp3","date":"2026-02-01","duration":90},
              {"title":"No audio"}]}]}""", url,
        )
        val show = s.shows.single()
        assertEquals("https://example.com/lists/b.jpg", show.image)
        assertEquals(listOf("New", "Old"), show.episodes.map { it.title })
        assertEquals("https://example.com/lists/2.mp3", show.episodes[0].audioUrl)
        assertEquals(90.0, show.episodes[0].duration!!, 0.01)
        assertEquals(3753.0, show.episodes[1].duration!!, 0.01)
    }

    @Test fun audiobooksStartWithChapterOneLast() {
        val s = SourceFormat.parse("""{"shows":[{"title":"C","kind":"audiobook","episodes":[{"title":"1","audio":"https://a.com/1.mp3"},{"title":"2","audio":"https://a.com/2.mp3"}]}]}""", url)
        assertEquals(listOf("2", "1"), s.shows.single().episodes.map { it.title })
        assertTrue(s.shows.single().toPodcast().isAudiobook)
    }

    @Test fun metadataChangesOnlyWhatIsWritten() {
        val s = SourceFormat.parse("""{"type":"metadata","shows":[{"feed":"https://a.com/f","title":"Better"},{"title":"No target"}]}""", url)
        assertEquals(1, s.skipped)
        val p = s.shows.single().dress(Podcast(feedUrl = "https://a.com/f", title = "Old", author = "Me"))
        assertEquals("Better", p.title)
        assertEquals("Me", p.author)
    }

    @Test fun onlyWebLinksAreAllowed() {
        rejects("""{"shows":["file:///data/secret.xml"]}""")
        rejects("""{"shows":[{"title":"X","episodes":[{"audio":"content://x/1"}]}]}""")
    }

    @Test fun rejectsBadFiles() {
        rejects("<html>")
        rejects("""{"name":"No shows"}""")
        rejects("""{"type":"other","shows":["https://a.com/f"]}""")
    }

    private val recipe = """{"id":"x","name":"iTunes (SE)","version":"1.0.0","icon":"book-open","capabilities":{"search":true,"discover":true},
      "search":{"request":{"method":"GET","url":"https://itunes.apple.com/search?term={QUERY}&media=audiobook&limit=25","headers":{"Accept":"application/json"},"timeout":15000},
        "response":{"type":"json","resultsPath":"results","mapping":{"title":"collectionName","author":"artistName","cover":"artworkUrl100","description":"description","isbn":"collectionId","publisher":"copyright","publishedYear":"releaseDate","genres":"primaryGenreName"}}},
      "discover":{"sections":[{"id":"best","title":"Bästsäljare","request":{"url":"https://itunes.apple.com/search?term=bästsäljare+ljudbok"},"response":{"resultsPath":"results","mapping":{"title":"collectionName"}}}]},
      "rateLimit":{"requestsPerMinute":20,"retryAfterMs":3000}}"""

    @Test fun readsSearchSources() {
        val s = SourceFormat.parse(recipe, url)
        assertEquals("service", s.type)
        assertEquals("Search and 1 list", s.contents)
        val service = s.service!!
        assertEquals(20, service.perMinute)
        assertEquals("https://itunes.apple.com/search?term=sm%C3%A5+barn+%26+djur&media=audiobook&limit=25", service.search!!.address("små barn & djur"))
        assertEquals("https://itunes.apple.com/search?term=b%C3%A4sts%C3%A4ljare+ljudbok", service.sections.single().call.address(""))
    }

    @Test fun readsAnswersFromAService() {
        val call = SourceFormat.parse(recipe, url).service!!.search!!
        val shows = ServiceFormat.shows("""{"resultCount":2,"results":[
          {"wrapperType":"audiobook","collectionId":77,"collectionName":"Boken","artistName":"Anna","artworkUrl100":"https://is1-ssl.mzstatic.com/image/a/100x100bb.jpg","description":"En <b>bok</b>","copyright":"Forlaget","releaseDate":"2024-05-01T07:00:00Z","primaryGenreName":"Deckare","previewUrl":"https://a.com/p.m4a","collectionViewUrl":"https://books.apple.com/x"},
          {"collectionName":"Utan ljud"},{"artistName":"No title"}]}""", call, url)
        assertEquals(listOf("Boken", "Utan ljud"), shows.map { it.title })
        val book = shows[0]
        assertTrue(book.key.startsWith("item:") && book.key.endsWith(":77"))
        assertTrue(book.toPodcast().isAudiobook && book.isSample)
        assertEquals("https://is1-ssl.mzstatic.com/image/a/600x600bb.jpg", book.image)
        assertEquals("En bok\n\nForlaget, 2024", book.description)
        assertEquals("https://a.com/p.m4a", book.episodes.single().audioUrl)
        assertEquals("https://books.apple.com/x", book.link)
        assertTrue(shows[1].episodes.isEmpty())
    }

    @Test fun readsNestedFieldsTemplatesAndFeeds() {
        val s = SourceFormat.parse("""{"name":"N","search":{"kind":"audiobook","request":{"url":"https://a.com/find","params":{"q":"{query}"}},
          "response":{"resultsPath":"data.items","mapping":{"title":"info.name","author":"{people[0].first} {people[0].last}","feed":"rss","cover":"/img/{id}.jpg"}}}}""", url)
        val call = s.service!!.search!!
        assertEquals("https://a.com/find?q=moby+dick", call.address("moby dick"))
        val show = ServiceFormat.shows("""{"data":{"items":[{"id":5,"info":{"name":"Moby Dick"},"people":[{"first":"Herman","last":"Melville"}],"rss":"https://a.com/5.xml"}]}}""", call, url).single()
        assertEquals("https://a.com/5.xml", show.key)
        assertEquals("Herman Melville", show.author)
        assertEquals("https://a.com/img/5.jpg", show.image)
        assertTrue(show.toPodcast().isAudiobook)
    }

    @Test fun findsTheSameBook() {
        assertEquals("Whale", BookMatch.query("The Whale: A Novel (Unabridged)"))
        assertEquals("Moby Dick", BookMatch.query("Moby-Dick"))
        assertEquals(100, BookMatch.score("Moby-Dick (Unabridged)", "Herman Melville", "Moby Dick, or the Whale", "Herman Melville"))
        assertEquals(0, BookMatch.score("Dracula", "Bram Stoker", "Dracula", "Someone Else"))
        assertEquals(0, BookMatch.score("Class Smith 3", "Leon West", "Class Smith 2", "Leon West"))
        assertEquals(90, BookMatch.score("Dracula", "Bram Stoker", "Dracula", ""))
        assertEquals(100, BookMatch.score("Röda rummet", "August Strindberg", "Roda rummet", "Strindberg, August"))
        assertEquals(0, BookMatch.score("Dracula", "Bram Stoker", "The Lair of the White Worm", "Bram Stoker"))
    }

    @Test fun refusesOtherKindsOfServices() {
        rejects("""{"type":"torrent","name":"T","request":{"url":"https://a.com/q?x={TITLE}"},"response":{"mapping":{"title":"name","infoHash":"h"}}}""")
        rejects("""{"name":"X","search":{"request":{"url":"https://a.com/?q={QUERY}"},"response":{"type":"html"}}}""")
        rejects("""{"name":"X","search":{"request":{"url":"file:///etc"},"response":{}}}""")
    }
}
