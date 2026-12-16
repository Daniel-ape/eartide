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
}
