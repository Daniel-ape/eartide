# Sources

Anyone can make a source for Eartide. A source is one JSON file. Put it online (GitHub works well) and share the link, or send the file itself.

In the app: **Settings > Sources**. Paste the link and tap **Add link**, or tap **Choose file**.

Links are read again every six hours, so changes reach everyone who has added them. A file picked on the phone does not update by itself.

There are two types:

| Type | What it does |
|---|---|
| `provider` | Brings podcasts and audiobooks into the app |
| `metadata` | Improves shows that already exist: cover, title, author, description, category |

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

## Good to know

- The limit is 8 MB and 5000 shows per file.
- Broken shows are skipped, and the app says how many.
- Sources are stored only on the phone. The app does not check or recommend any source.
- Share only audio that you have the right to share.

`source.schema.json` describes the format for editors such as VS Code. Add `"$schema": "https://raw.githubusercontent.com/Daniel-ape/eartide/main/docs/source.schema.json"` to the top of your file to get help while you write.
