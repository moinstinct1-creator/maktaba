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
