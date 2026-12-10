# A plugin system for this reader: what it would have to be

Scoping, not a design. Written from the code on `readium` as it stands.

## What already exists
- `plugin/PluginInstaller.kt` installs a `.mktp` file: a zip with `plugin.json`, a JavaScript entry
  file, and whatever that entry needs. It checks the id, the api version (1), that the entry exists,
  and that every declared capability is on a fixed list: `reader.selection`, `reader.text`,
  `reader.controls`, `ui.panel`, `storage`. It copies the zip into private storage and never runs it.
- A row per plugin in the database (name, version, description, entry, capabilities, enabled,
  installed at, folder), a switch to enable or disable, and a remove.
- `reader/PluginStore.kt`: a private key-value store per plugin.
- Nothing else. There is no JavaScript engine, no API object, no bridge from the reader into a
  plugin, no signing, no update path, and no containment if a plugin misbehaves.

## What would have to be built

### 1. Packaging
A `.mktp` is a zip. Manifest fields: id, name, version, api, entry, capabilities. To be safe it also
needs a size limit on the zip and on unpacked files, and a checksum recorded at install. Signing is
possible (a key per author) but only means something if there is a store or a list of authors he
trusts; without one it is ceremony. Cost: small.

### 2. Runtime
Two honest options.
- **A WebView per plugin, offscreen.** No new dependency, JavaScript and DOM available, and the app
  already runs a WebView for the book. Isolation is decent if the plugin page is loaded from the
  plugin's own folder with network blocked, and every call crosses one narrow bridge. Costs memory
  and needs care to keep the book's own WebView untouched.
- **A native engine (QuickJS or similar).** Stronger isolation, no DOM, no network at all by default,
  but a native library per ABI, roughly 2-8 MB added to the app, and JNI work. Slower to build.

### 3. The API: what a plugin can reach
Every capability must name exact calls, and nothing outside them:
- `reader.selection`, `reader.text`: read the selected text or the text on screen. Read only.
- `reader.controls`: ask the reader to go forward, back, or to a place; inject CSS into the book.
- `ui.panel`: draw a panel or a row in one designated place, with a defined size.
- `storage`: its own key-value namespace.
Not reachable: the file system, the library database, his notes, other plugins, and the network
unless a `net.http` capability is added later with a host allowlist. Every call is a function on one
bridge object; a plugin has no other door.

### 4. Lifecycle and containment
Load when its panel opens, unload when the screen closes. Every call into a plugin and every call out
of it goes through a timeout and a catch, so a plugin that throws or hangs cannot take the app down;
one that fails repeatedly is disabled with a visible note in Arabic. A memory ceiling per plugin.

### 5. Install, update, remove
Install from a file he picks, enable, disable, remove: all exist. Add: a plain-Arabic sheet of what
the plugin asks for before it is installed, a confirm step, refusal of unknown capabilities and of a
mismatched api version (both exist), and a real update that keeps the plugin's stored data.

### 6. What he should know
A plugin is code he chooses to run. A small whitelisted API is the only real protection: it decides
what a plugin can touch, and it should stay small on purpose. No mechanism here can protect him from
a plugin he installs from someone he does not trust.

## Cost, one person, on this codebase
- Runtime, bridge and capability plumbing on the WebView route: 3-5 days.
- Manifest hardening, update semantics, the Arabic permission sheet: 1 day.
- One capability pair working end to end (selection plus a panel, so a plugin can do something he can
  see): 2-3 days.
- A sample plugin, written documentation, failure containment checked: 1-2 days.
- To a usable first version: about 7-11 working days. Every step needs his phone, since none of this
  can be verified without one.
- The native engine instead of a WebView: 3-5 days more, and a bigger app.

## Order
The additions he wants one at a time are separate builds and do not depend on this. The plugin system
only comes first if someone other than us is going to write the additions.
