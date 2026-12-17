# Sources

Anyone can make a source for Eartide. A source is one JSON file. Put it online (GitHub works well) and share the link, or send the file itself.

In the app: **Settings > Sources**. Paste the link and tap **Add link**, tap **Choose file**, or copy the text of a file and tap **Paste JSON**. `//` comments in the file are fine.

Links are read again every six hours, so changes reach everyone who has added them. A file picked on the phone does not update by itself.

There are four types:

| Type | What it does |
|---|---|
| `provider` | Brings podcasts and audiobooks into the app |
| `metadata` | Improves shows that already exist: cover, title, author, description, category |
| `directDownload` or `stream` | Finds the sound for a title. Same format as a Pageturner download source |
| A search source | Asks another service: search, and lists with covers. It has `search` or `discover` instead of `type` |

## Provider

The shortest one that works is a list of RSS links:

```json
{
  "type": "provider",
  "name": "My favorites",
  "shows": [
    "https://example.com/first/feed.xml",
    "https://example.com/second/feed.xml"
  ]
}
```

A show can have more details, and it can have its episodes in the file instead of a feed:

```json
{
  "type": "provider",
  "name": "My favorites",
  "author": "Your name",
  "shows": [
    {
      "id": "night-train",
      "title": "Night Train",
      "author": "Sam Example",
      "image": "covers/night-train.jpg",
      "description": "Stories from the sleeper car.",
      "category": "Society & Culture",
      "language": "en",
      "feed": "https://example.com/night-train/feed.xml"
    },
    {
      "id": "pinewood",
      "kind": "audiobook",
      "title": "Pinewood",
      "author": "Alex Example",
      "image": "covers/pinewood.jpg",
      "episodes": [
        { "title": "Chapter 1", "audio": "audio/pinewood-1.mp3", "duration": "28:10" },
        { "title": "Chapter 2", "audio": "audio/pinewood-2.mp3", "duration": "31:45" }
      ]
    }
  ]
}
```

Every show needs a `feed`, or `episodes` with at least one `audio` link. With `episodes` it also needs a `title` or an `id`.

### Fields for a show

| Field | Meaning |
|---|---|
| `id` | Your own short name. Keep it the same forever, because listening progress is tied to it |
| `title`, `author`, `description` | Text |
| `feed` | RSS link |
| `image` | Cover, square, at least 600 x 600 |
| `category` | For example `Comedy`, `News`, `True Crime`, `Society & Culture` |
| `language` | `en`, `sv`, `fi` and so on |
| `kind` | `podcast` (default) or `audiobook` |
| `episodes` | List of episodes, used when there is no `feed` |

### Fields for an episode

| Field | Meaning |
|---|---|
| `audio` | Link to the sound file. Required |
| `title`, `description`, `image` | Optional |
| `id` | Optional, but good if the audio link can change |
| `date` | `2026-12-16`. Podcasts are sorted by date when every episode has one |
| `duration` | Seconds (`1690`) or `28:10` or `1:02:33` |

Write podcast episodes with the newest first, and audiobook chapters from chapter one.

Links can be relative to the JSON file when it is online, like `covers/pinewood.jpg` above.

## Metadata

Point out a show with its `feed`, or with the `id` it has in a provider. Then write only what you want to change.

```json
{
  "type": "metadata",
  "name": "Better covers",
  "shows": [
    { "feed": "https://example.com/night-train/feed.xml", "image": "https://example.com/new-cover.jpg" },
    { "id": "pinewood", "description": "A mystery in the deep woods.", "category": "Fiction" }
  ]
}
```

If two metadata files change the same show, the one that was added first is used.

## Search sources

A search source is a recipe. It tells the app which address to ask, and which fields to read in the answer. The app then shows every list under Podcasts or Audiobooks, and uses the service when someone searches.

```json
{
  "name": "Podcast search",
  "search": {
    "kind": "podcast",
    "request": { "url": "https://itunes.apple.com/search?term={QUERY}&media=podcast&limit=25" },
    "response": {
      "type": "json",
      "resultsPath": "results",
      "mapping": {
        "title": "collectionName",
        "author": "artistName",
        "cover": "artworkUrl600",
        "feed": "feedUrl",
        "genres": "primaryGenreName"
      }
    }
  },
  "discover": { "sections": [] },
  "rateLimit": { "requestsPerMinute": 20, "retryAfterMs": 3000 }
}
```

Every item in `discover.sections` has an `id`, a `title`, and the same `request` and `response` as above. `capabilities` can turn `search` or `discover` off.

| Request | Meaning |
|---|---|
| `url` | `{QUERY}` is replaced with what the user types |
| `method`, `headers`, `body`, `params` | Optional. `GET` is the default |
| `timeout` | Milliseconds, 15000 by default and 120000 at most |

`resultsPath` points to the list in the answer, for example `data.items`. The values in `mapping` are field names. They can go deeper (`author.name`, `authors[0].name`) or be put together (`https://example.com/covers/{id}.jpg`).

| Mapping | Meaning |
|---|---|
| `title` | Required |
| `feed` | RSS link. The result becomes a normal podcast or audiobook that can be played |
| `audio` | Link to one sound file with the whole title, when there is no feed |
| `sample` | Link to a short sample |
| `link` | Web page that the app can open |
| `subtitle`, `author`, `cover`, `description`, `genres`, `language`, `narrator`, `publisher`, `publishedYear`, `seriesName`, `seriesPosition`, `rating`, `duration`, `kind` | Information that is shown |
| `durationUnit` | Write `minutes` when `duration` is in minutes |
| `id`, `isbn`, `asin` | What identifies the title |

A result without `feed` and `audio` gets a page with its information, but it can't be played. Services that only describe books, such as Apple's audiobook store, work like that. For them the app also plays the sample when the service has one.

When a search source only knows about a title, the title's page has a **Sources** tab. There the app asks every other source for the same title and author, and lists the ones that have the whole sound: a `feed`, an `audio` link, or a show in a provider. `examples/search-librivox.json` is one that does.

What the user searches for is sent to the service. Lists are loaded again after twelve hours. Torrent sources and services that answer with web pages are not supported.

## Pageturner files

Both kinds of files for Pageturner can be added as they are. A metadata provider is a search source. A download source with the type `directDownload` or `stream` looks like this:

```json
{
  "id": "my-files",
  "name": "My files",
  "version": "1.0.0",
  "type": "directDownload",
  "auth": { "type": "bearer", "userProvided": true },
  "request": { "method": "GET", "url": "https://example.com/find?title={TITLE}&author={AUTHOR}" },
  "response": {
    "type": "json",
    "resultsPath": "results",
    "mapping": { "title": "name", "author": "writer", "url": "file", "format": "format" }
  }
}
```

The app asks it when someone searches, and in the **Sources** tab of a title without the whole sound. `url` has to be a link to one sound file. Archives such as zip and rar are left out.

| Part | In Eartide |
|---|---|
| `auth` | `apiKey`, `bearer` or `basic`. The user adds the key under **Your sources**. It is encrypted on the device and sent only to the addresses in the file. `{USER_API_KEY}` puts it in the address, a header or the body instead |
| `{QUERY}`, `{TITLE}`, `{AUTHOR}`, `{ISBN}`, `{ASIN}`, `{PAGE}` | Filled in. ISBN and ASIN only when the title has one |
| `{NARRATOR}`, `{YEAR}`, `{SERIES}`, `{SERIES_POSITION}` | Always empty |
| `discover` without `response` | Read in the same way as `search` |
| `pagination` | Only the first page is read, from `startAt` |
| `matching` | Not used. Eartide compares title and author itself |
| `type`: `torrent`, `magnetUrl`, `infoHash` | Not supported, and there is no debrid |

## Good to know

- The limit is 8 MB and 5000 shows per file.
- Broken shows are skipped, and the app says how many.
- Sources are stored only on the phone. The app does not check or recommend any source.
- Share only audio that you have the right to share.

`source.schema.json` describes the format for editors such as VS Code. Add `"$schema": "https://raw.githubusercontent.com/Daniel-ape/eartide/main/docs/source.schema.json"` to the top of your file to get help while you write.
