# Changes to the vendored foliate-js

`app/src/main/assets/foliate/` is foliate-js (MIT, `johnfactotum/foliate-js`) copied as is,
with one change.

## paginator.js: guard against a negative column start

```js
const contentStart = this.#vertical ? 0
    : Math.max(0, this.#rtl
        ? rootRect.right - contentRect.right
        : contentRect.left - rootRect.left)
```

Chromium reports a negative start for right-to-left content laid out in a
left-to-right container. foliate-js added it to the content size, which collapsed
the page count of a section to two or three pages and left the rest of the
section unreachable, so the reader appeared to lose most of the chapter.

The guard only clamps a value that should never be negative. It is marked with a
`Maktaba patch` comment in the file. Worth sending upstream.

## v0.1.3: the reader page and the app stop guessing about each other

- `assets/boot.js` (new, classic script, loaded after the module is requested): holds an
  open request until `reader.js` has run, and reports anything that breaks before or
  inside the module to the app. Before this, an open request that arrived while the
  engine was still loading was lost, and a module that never loaded reported nothing at
  all: the reader spun for twelve seconds and then said the book did not open.
- `assets/reader.js`: sets `window.ReaderReady` and replays a held open request.
- `MaktabaAssetsPathHandler` (new): serves the reader's own files with explicit content
  types. A module script served with anything but a JavaScript type is refused by the
  WebView before it runs, and the platform's guess is not the same on every phone.
- The reader screen shows why a book did not open: the WebView version, the book file
  and size, the page URL and load error, `typeof Reader` / `ReaderReady` / `readyState`,
  the last console line, and a copy button. The same lines go to `files/reader.log`.
