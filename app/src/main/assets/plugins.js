// Plugin host. A plugin is a folder with plugin.json and a plain JavaScript
// entry file. It runs inside the reader page with a single object, `maktaba`,
// and nothing else: the globals it could use to reach the app, the book files
// or the network are passed in as undefined. Only the capabilities named in the
// manifest are on that object.
//
// This is an API boundary, not a security sandbox. A determined plugin could
// still find its way around JavaScript scoping. Real isolation needs a separate
// WebView per plugin, which v1 does not do.

export const CAPABILITIES = [
    'reader.selection',
    'reader.text',
    'reader.controls',
    'ui.panel',
    'storage',
]

const ALLOWED = new Set(CAPABILITIES)

const BLOCKED = [
    'window', 'document', 'globalThis', 'self', 'top', 'parent', 'frames',
    'fetch', 'XMLHttpRequest', 'WebSocket', 'EventSource', 'localStorage',
    'sessionStorage', 'indexedDB', 'Function', 'eval', 'importScripts',
    'Worker', 'SharedWorker', 'navigator', 'location', 'history', 'caches',
    'crypto', 'indexedDB', 'openDatabase', 'WebAssembly',
]

const buildApi = (plugin, caps, ctx) => {
    const api = {
        version: 1,
        plugin: { id: plugin.id, name: plugin.name, version: plugin.version },
        book: {
            title: ctx.info.title,
            author: ctx.info.author,
            rtl: ctx.info.rtl,
        },
        log: (...args) => ctx.log(`[${plugin.id}] ${args.join(' ')}`),
    }
    if (caps.has('reader.selection')) {
        api.selection = {
            get: () => ctx.getSelection(),
            onChange: callback => ctx.onSelection(plugin.id, callback),
        }
    }
    if (caps.has('reader.text')) {
        api.text = {
            page: () => ctx.pageText(),
            chapter: () => ctx.chapterText(),
        }
    }
    if (caps.has('reader.controls')) {
        api.reader = {
            next: () => ctx.next(),
            prev: () => ctx.prev(),
            goToHref: href => ctx.goToHref(String(href)),
        }
    }
    if (caps.has('ui.panel')) {
        api.ui = {
            panel: (html, title) =>
                ctx.panel(plugin.id, String(title || plugin.name), String(html)),
            close: () => ctx.closePanel(plugin.id),
        }
    }
    if (caps.has('storage')) {
        api.storage = {
            get: key => ctx.storeGet(plugin.id, String(key)),
            set: (key, value) => ctx.storeSet(plugin.id, String(key), String(value)),
        }
    }
    return api
}

const runPlugin = async (plugin, ctx) => {
    const caps = new Set((plugin.capabilities || []).filter(c => ALLOWED.has(c)))
    const entry = String(plugin.entry || 'main.js')
    const url = `/plugins/${encodeURIComponent(plugin.id)}/${entry}`
    const response = await fetch(url)
    if (!response.ok) throw new Error(`cannot load ${entry} (${response.status})`)
    const code = await response.text()
    const api = buildApi(plugin, caps, ctx)
    const names = ['maktaba', ...BLOCKED]
    const values = [api, ...BLOCKED.map(() => undefined)]
    const factory = new Function(...names, `'use strict';\n${code}`)
    factory(...values)
}

export const loadPlugins = async (plugins, ctx) => {
    for (const plugin of plugins || []) {
        try {
            await runPlugin(plugin, ctx)
        } catch (e) {
            ctx.log(`plugin ${plugin && plugin.id}: ${e && e.message ? e.message : e}`)
        }
    }
}
