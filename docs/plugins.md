# Plugins

A plugin is one file the user downloads and installs from inside the app. No
rebuild, no app update.

## The file

A zip (`.mktp` by convention) containing:

```
plugin.json        the manifest
main.js            the entry file named by the manifest
...                anything else the entry needs (css, fonts, json, images)
```

### plugin.json

```json
{
  "id": "com.example.dictionary",
  "name": "قاموس",
  "version": "1.0.0",
  "api": 1,
  "entry": "main.js",
  "description": "يترجم الكلمة المحددة",
  "capabilities": ["reader.selection", "ui.panel", "storage"]
}
```

- `id`: lowercase, `[a-z0-9][a-z0-9._-]{2,63}`. Unique. The install folder is named after it.
- `api`: must be `1`.
- `capabilities`: only these are accepted, anything else fails the install:
  `reader.selection`, `reader.text`, `reader.controls`, `ui.panel`, `storage`.

## What a plugin gets

The entry file runs once, inside the reader page, with a single argument named
`maktaba`. Nothing else is passed: `window`, `document`, `globalThis`, `fetch`,
`XMLHttpRequest`, `localStorage`, `Function`, `eval` and the rest of the browser
globals are shadowed with `undefined` in that scope.

```js
maktaba.plugin            // { id, name, version }
maktaba.book              // { title, author, rtl }
maktaba.log(...)          // goes to logcat
maktaba.selection.get()   // the selected text, or ""
maktaba.selection.onChange(cb)
maktaba.text.page()       // the text on the page
maktaba.reader.next() / .prev() / .goToHref(href)
maktaba.ui.panel(html, title)
maktaba.storage.get(key) / .set(key, value)
```

Each group only exists if the manifest asked for its capability.

The reader page allows `'unsafe-eval'` in its CSP because the host runs plugin
code with `new Function`, which is the only way to hand a plugin a scope without
the browser globals. The page itself loads nothing from the network.

## Where the line is

This is an API boundary, not a security sandbox. A determined plugin can still
find its way around JavaScript scoping inside the same page. Real isolation needs
a separate WebView process per plugin, which v1 does not do. What v1 does give:
plugins never see the book files, the library database or the app's storage
except through the calls above, and a plugin can be switched off or removed
without touching the app.
