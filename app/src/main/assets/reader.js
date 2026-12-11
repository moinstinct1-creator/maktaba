// المكتبة reader layer: a thin bridge between the Android app and foliate-js.
// foliate-js owns pagination and EPUB parsing; this file owns preferences,
// direction, the styles injected into the book, and the messages to Kotlin.

import { makeBook } from './foliate/view.js'
import { Overlayer } from './foliate/overlayer.js'
import { loadPlugins } from './plugins.js'

const ANDROID = window.Android
const post = (name, ...args) => {
    try {
        if (ANDROID && typeof ANDROID[name] === 'function') ANDROID[name](...args)
    } catch (e) {
        console.error('bridge', e)
    }
}
const fail = e => {
    const message = String(e && e.message ? e.message : e)
    const where = e && e.stack ? String(e.stack).split('\n').slice(1, 3).join(' | ') : ''
    post('error', where ? message + ' @ ' + where : message)
}
window.addEventListener('error', e => fail(e.message || e.error))
window.addEventListener('unhandledrejection', e => fail(e.reason))

const THEMES = {
    day: { bg: '#FBF7EE', fg: '#1A1A1A', link: '#7A5B2E', rule: '#DCD2BC' },
    sepia: { bg: '#F2E7CE', fg: '#3A2E1C', link: '#6B4B1E', rule: '#D2BE97' },
    night: { bg: '#101010', fg: '#C7C7C7', link: '#8FB3D9', rule: '#333333' },
}

/** The build this script belongs to, so a stale copy in a WebView cannot pretend to be new. */
const BUILD = '0.3.74'

const state = {
    prefs: {
        theme: 'day',
        fontSize: 20,
        lineHeight: 1.9,
        direction: 'auto',
        bookStyles: false,
    },
    view: null,
    book: null,
    url: null,
    cfi: null,
    rtl: false,
    ready: false,
    // The chapter he is reading, so a note can say where it sits in the book.
    place: '',
    // The notes the app sent, and the keys of the ones drawn on the page now.
    noteList: [],
    noteKeys: [],
    plugins: [],
    selectionCallbacks: [],
    lastSelection: '',
}

const labelOf = x => {
    if (!x) return ''
    if (typeof x === 'string') return x
    const keys = Object.keys(x)
    return keys.length ? String(x[keys[0]]) : ''
}

const tocOf = book => {
    const out = []
    const walk = (items, depth) => {
        for (const item of items || []) {
            out.push({ label: labelOf(item.label), href: item.href || '', depth })
            if (item.subitems) walk(item.subitems, depth + 1)
        }
    }
    walk(book.toc, 0)
    return out
}

const isRtlLanguage = lang => /^(ar|fa|he|ur|ps|ckb|sd|ug)/i.test(String(lang || ''))

// Page progression and text direction are separate: forcing Latin page turns on
// Arabic text must not lay the text out left to right, which reverses the order
// of the columns. So the switch picks the progression, and the text direction
// only follows it when the book's language is not right to left.
const decideDirection = book => {
    const langRtl = isRtlLanguage(book.metadata?.language)
    const auto = langRtl ? 'rtl' : book.dir === 'rtl' ? 'rtl' : 'ltr'
    const pref = state.prefs.direction
    const progression = pref === 'rtl' || pref === 'ltr' ? pref : auto
    const content = pref === 'auto' ? auto
        : pref === 'rtl' ? 'rtl'
        : langRtl ? 'rtl' : 'ltr'
    return { progression, content }
}

// Line height never drops below the floor: Arabic marks sit above and below the
// baseline and get clipped by tight leading.
const buildCSS = () => {
    const theme = THEMES[state.prefs.theme] || THEMES.day
    const lineHeight = Math.max(1.75, Number(state.prefs.lineHeight) || 1.9)
    const fontSize = Math.max(12, Math.min(48, Number(state.prefs.fontSize) || 20))
    const dir = state.rtl ? 'rtl' : 'ltr'
    return `
@namespace epub "http://www.idpf.org/2007/ops";
@font-face {
    font-family: 'Amiri';
    font-weight: normal;
    font-style: normal;
    src: url('/assets/fonts/Amiri-Regular.ttf') format('truetype');
}
@font-face {
    font-family: 'Amiri';
    font-weight: bold;
    font-style: normal;
    src: url('/assets/fonts/Amiri-Bold.ttf') format('truetype');
}
html {
    background: ${theme.bg} !important;
}
body {
    background: ${theme.bg} !important;
    color: ${theme.fg} !important;
    direction: ${dir} !important;
    font-family: 'Amiri', serif !important;
    font-size: ${fontSize}px !important;
    line-height: ${lineHeight} !important;
    padding: 0 !important;
    margin: 0 !important;
    -webkit-hyphens: manual !important;
    hyphens: manual !important;
}
p, li, blockquote, dd, dt, td, th, div, span, section, article {
    line-height: ${lineHeight} !important;
    -webkit-hyphens: manual !important;
    hyphens: manual !important;
}
p {
    margin: 0 0 ${(fontSize * 0.55).toFixed(1)}px 0 !important;
    text-indent: 0 !important;
}
h1, h2, h3, h4, h5, h6 {
    color: ${theme.fg} !important;
    line-height: 1.7 !important;
    margin: ${(fontSize * 0.7).toFixed(1)}px 0 ${(fontSize * 0.4).toFixed(1)}px 0 !important;
}
a { color: ${theme.link} !important; }
img, svg, image { max-width: 100% !important; height: auto !important; }
/* A table comes out of a Word document with its own grid. It is laid out to the page's width and
   its cells wrap, so nothing is ever cut off at the page edge: the reader pages the book into a
   fixed box and has no sideways pan, so a table wider than the page would lose its far columns.
   Word's column widths are kept as shares of that width, in a colgroup the converter writes. */
table { border-collapse: collapse !important; width: 100% !important; table-layout: fixed !important;
        margin: 0 0 ${(fontSize * 0.55).toFixed(1)}px 0 !important; }
th, td { padding: 0.25em 0.4em !important; vertical-align: top !important;
         overflow-wrap: anywhere !important; word-break: break-word !important; }
th { font-weight: bold !important; text-align: start !important; }
table.mk-bordered th, table.mk-bordered td { border: 1px solid ${theme.rule} !important; }
/* A footnote's text sits at the end of its chapter and opens from its number, the way the
   reader's own footnotes do. */
.mk-notes { font-size: 0.85em !important; opacity: 0.85 !important;
            border-top: 1px solid ${theme.rule} !important; margin-top: 1em !important; }
.mk-note { margin: 0.5em 0 0 0 !important; }
.mk-ref a { text-decoration: none !important; }
pre { white-space: pre-wrap !important; }
::selection { background: rgba(128, 110, 60, .3); }
`
}

const applyThemeToShell = () => {
    const theme = THEMES[state.prefs.theme] || THEMES.day
    document.documentElement.style.background = theme.bg
    document.body.style.background = theme.bg
}

const onRelocate = e => {
    const detail = e.detail || {}
    try {
        const place = labelOf(detail.tocItem?.label)
        if (place) state.place = place
    } catch (e) { /* the label is a nicety, never a reason to stop */ }
    const location = detail.location || {}
    if (detail.cfi) state.cfi = detail.cfi
    // Pages, not locations. `location` counts 1024-character blocks, which is why
    // the counter read "1 / 249" for a short novel. The renderer knows the pages
    // of the section on screen, and `fraction` is the place in the whole book.
    let page = 0
    let pages = 0
    try {
        page = Number(state.view?.renderer?.page || 0)
        pages = Number(state.view?.renderer?.pages || 0)
    } catch (e) { /* only the counter is lost */ }
    post(
        'progress',
        String(detail.cfi || ''),
        Number(detail.fraction || 0),
        page,
        pages,
        state.rtl ? 1 : 0,
    )
    sendProbe()
}


// ---- the measured box -----------------------------------------------------

// The page is sized in pixels taken from the window itself. A percentage chain
// (html 100% -> body 100% -> foliate-view 100%) can resolve to zero inside a
// Compose WebView, and then the engine measures a zero-height section, calls it
// one page, and paints nothing at all. Pixels from the window cannot do that.
const sizeView = () => {
    const view = document.querySelector('foliate-view')
    if (!view) return false
    const vv = window.visualViewport
    const w = Math.round((vv && vv.width) || window.innerWidth
        || document.documentElement.clientWidth || 0)
    const h = Math.round((vv && vv.height) || window.innerHeight
        || document.documentElement.clientHeight || 0)
    if (w > 0) view.style.width = w + 'px'
    if (h > 0) view.style.height = h + 'px'
    return w > 0 && h > 0
}

const relayout = () => {
    if (!state.view) return
    try {
        state.view.renderer.render()
    } catch (e) { /* nothing laid out yet */ }
}

// The first layout pass can run before the WebView has a size. Keep asking for
// another one for a moment, so a size that arrives late still lays out pages.
const relayoutSoon = (tries = 8) => {
    sizeView()
    relayout()
    if (tries <= 0) return
    setTimeout(() => {
        if (!state.view) return
        relayoutSoon(tries - 1)
        if (tries === 1) sendProbe()
    }, 250)
}

// What is actually on the page, and the box it was measured in: if the text is
// there but the picture is not, that is a different fault from an empty page.
const sendProbe = () => {
    try {
        const view = document.querySelector('foliate-view')
        const renderer = state.view && state.view.renderer
        const contents = contentsOf()
        const doc = contents[0] && contents[0].doc
        const images = doc ? Array.from(doc.images || []) : []
        const shown = images.filter(img => img.complete && img.naturalWidth > 0).length
        const text = doc && doc.body && doc.body.innerText ? doc.body.innerText.length : 0
        const w = Math.round(view ? view.clientWidth : 0)
        const h = Math.round(view ? view.clientHeight : 0)
        const pages = Number((renderer && renderer.pages) || 0)
        const d = (renderer && renderer.__mkDiag) || {}
        post('log', `page: حروف=${text} صور=${shown}/${images.length}`
            + ` · عرض=${w} ارتفاع=${h} صفحات=${pages}`
            + ` · إزاحة=${d.offset ?? '?'} تحويل=${d.transform ?? '?'}`
            + ` تمرير=${d.scroll ?? '?'} اتجاه=${d.direction ?? '?'}`)
    } catch (e) { /* the page moved on; nothing to measure */ }
}

window.addEventListener('resize', () => { sizeView(); relayout() })
if (window.visualViewport) {
    window.visualViewport.addEventListener('resize', () => { sizeView(); relayout() })
}

// ---- plugin context -------------------------------------------------------

const contentsOf = () => {
    try {
        return state.view?.renderer?.getContents?.() || []
    } catch (e) {
        return []
    }
}

const getSelection = () => {
    for (const { doc } of contentsOf()) {
        try {
            const selection = doc.getSelection?.()
            const text = selection ? String(selection) : ''
            if (text && text.trim()) return text.trim()
        } catch (e) { /* frame gone */ }
    }
    return ''
}

const pageText = () => {
    const { doc } = contentsOf()[0] || {}
    if (!doc || !doc.body) return ''
    return String(doc.body.innerText || doc.body.textContent || '').trim()
}

const chapterText = () => {
    const label = state.book?.toc ? labelOf(state.book.toc[0]?.label) : ''
    return label
}

/**
 * The words he has selected, with the place in the book that holds them. A note is kept by that
 * place, not by a page number, so it still lands on the same words after the font changes.
 */
const selectionNow = () => {
    const found = window.MaktabaSelection()
    return found ? JSON.parse(found) : null
}

const pollSelection = () => {
    const found = selectionNow()
    const text = found ? found.text : ''
    if (text !== state.lastSelection) {
        state.lastSelection = text
        showSelectionBar(Boolean(text))
        showDiagnostics(text)
        post('log', 'mk-diag: ' + (text ? 'selection ' + text.length : 'none'))
        // The app is told first: its bar is what offers to keep the passage.
        post('selection', text, found ? JSON.stringify(found) : '', text ? state.place : '')
        for (const callback of state.selectionCallbacks) {
            try {
                callback(text)
            } catch (e) {
                fail(e)
            }
        }
    }
}
setInterval(pollSelection, 400)

/**
 * A place inside the page he is reading, as a path from the page element down to the text node and
 * an offset in it. The reader lays each section into its own element rather than a frame of its own,
 * so a CFI for a selection does not survive the trip back; a path into the section does, and it does
 * not move when the font, the size or the paper colour changes.
 */
const pathIn = (node, root) => {
    const path = []
    let step = node
    while (step && step !== root) {
        const parent = step.parentNode
        if (!parent) return null
        path.unshift(Array.prototype.indexOf.call(parent.childNodes, step))
        step = parent
    }
    return step === root ? path : null
}

const nodeAtPath = (root, path) => {
    let node = root
    for (const index of path || []) {
        if (!node || !node.childNodes) return null
        node = node.childNodes[index]
    }
    return node || null
}

/** The element the section was laid into: what `body` means for this page. */
const pageRoot = doc => {
    try { return doc.body || doc.documentElement } catch (e) { return null }
}

const rangeOf = (doc, anchor) => {
    const root = pageRoot(doc)
    if (!root || !anchor) return null
    const start = nodeAtPath(root, anchor.s)
    const end = nodeAtPath(root, anchor.e)
    if (!start || !end) return null
    try {
        const range = doc.createRange()
        range.setStart(start, anchor.so)
        range.setEnd(end, anchor.eo)
        return range
    } catch (e) {
        return null
    }
}

/**
 * The notes he keeps, drawn over the words they belong to. The app holds them and sends the whole
 * list whenever it changes, so what is on the page is always what is in the database. Each note is
 * drawn on its own section's layer, and the note's own id is the key the layer is asked about when
 * he taps a marked passage.
 */
const drawNotes = () => {
    const contents = contentsOf()
    for (const { overlayer } of contents) {
        if (!overlayer) continue
        for (const key of state.noteKeys) {
            try { overlayer.remove(key) } catch (e) { /* not on this page */ }
        }
    }
    state.noteKeys = []
    for (const note of state.noteList || []) {
        const item = contents.find(x => x.index === note.i)
        if (!item || !item.overlayer) continue
        const range = rangeOf(item.doc, note)
        if (!range) continue
        try {
            item.overlayer.add(note.key, range, Overlayer.highlight, { color: note.colour })
            state.noteKeys.push(note.key)
        } catch (e) { /* a place that no longer resolves is left alone */ }
    }
}

window.MaktabaNotes = {
    show(list) {
        state.noteList = list || []
        drawNotes()
    },
    goTo(anchor) {
        const view = state.view
        if (!view || !anchor) return
        const item = contentsOf().find(x => x.index === anchor.i)
        if (item) {
            const range = rangeOf(item.doc, anchor)
            if (range) {
                const rect = range.getBoundingClientRect?.()
                if (rect) {
                    const el = range.startContainer?.parentElement
                    if (el && el.scrollIntoView) el.scrollIntoView({ block: 'center' })
                }
                return
            }
        }
        // Not on the page in front of him: ask the reader for that section, then draw again.
        try {
            view.goTo(view.getCFI(anchor.i)).then(() => setTimeout(drawNotes, 220)).catch(fail)
        } catch (e) { fail(e) }
    },
}

/**
 * Our own bar, drawn in the page itself. The platform's selection toolbar belongs to Android and
 * only some of its versions let an app add to it, so the two words he needs cannot live there
 * alone: they live here, at the foot of the page, and appear the moment a passage is selected.
 */
const selectionBar = () => {
    let bar = document.getElementById('mk-selection-bar')
    if (bar) return bar
    const style = document.createElement('style')
    style.textContent = `
        #mk-selection-bar {
            position: fixed; inset-inline: 0; bottom: 14px; margin: auto;
            width: fit-content; display: none; gap: 4px; align-items: center;
            padding: 4px 6px; border-radius: 14px; z-index: 2147483000;
            box-shadow: 0 2px 10px rgba(0, 0, 0, .28);
            font: 600 15px/1.2 'Amiri', serif;
            -webkit-user-select: none; user-select: none;
        }
        #mk-selection-bar button {
            border: 0; background: transparent; padding: 7px 14px; border-radius: 10px;
            font: inherit; cursor: pointer;
        }
    `
    document.head.append(style)
    bar = document.createElement('div')
    bar.id = 'mk-selection-bar'
    const mark = document.createElement('button')
    mark.textContent = 'تظليل'
    const note = document.createElement('button')
    note.textContent = 'ملاحظة'
    // The press must not take the selection away before the words are read.
    for (const button of [mark, note]) {
        button.addEventListener('pointerdown', e => e.preventDefault())
    }
    mark.addEventListener('click', () => post('markSelection'))
    note.addEventListener('click', () => post('noteSelection'))
    bar.append(mark, note)
    document.body.append(bar)
    return bar
}

/**
 * One line at the head of the page, for this build only: it says which script is running and
 * whether a selection has been seen. If it is missing, the WebView is running an older copy of
 * this file; if it says «no selection» while words are selected, the page cannot see them.
 */
const showDiagnostics = text => {
    let line = document.getElementById('mk-diag')
    if (!line) {
        const style = document.createElement('style')
        style.textContent = `
            #mk-diag {
                position: fixed; bottom: 96px; inset-inline: 0; margin: auto; width: fit-content;
                padding: 3px 12px; z-index: 2147483001; pointer-events: none;
                font: 600 12px/1.4 sans-serif; border-radius: 10px; opacity: .92;
            }
        `
        document.head.append(style)
        line = document.createElement('div')
        line.id = 'mk-diag'
        document.body.append(line)
    }
    const theme = THEMES[state.prefs.theme] || THEMES.day
    line.style.background = theme.fg
    line.style.color = theme.bg
    line.textContent = 'MK ' + BUILD + ' · ' + (text ? 'selected ' + text.length : 'no selection')
}

const showSelectionBar = visible => {
    const bar = selectionBar()
    const theme = THEMES[state.prefs.theme] || THEMES.day
    bar.style.background = theme.bg
    bar.style.border = '1px solid ' + theme.rule
    for (const button of bar.querySelectorAll('button')) button.style.color = theme.link
    bar.style.display = visible ? 'flex' : 'none'
}

/** Drops the selection, which also takes the platform's toolbar away with it. */
window.MaktabaClearSelection = () => {
    for (const { doc } of contentsOf()) {
        try { doc.getSelection()?.removeAllRanges() } catch (e) { /* frame gone */ }
    }
    state.lastSelection = ''
    showSelectionBar(false)
}

/**
 * What he has selected, with the place that holds it, for the two words the app puts in the
 * selection menu. Empty when nothing is selected.
 */
window.MaktabaSelection = () => {
    for (const { doc, index } of contentsOf()) {
        try {
            const selection = doc?.getSelection?.()
            if (!selection || selection.isCollapsed) continue
            const text = String(selection).trim()
            if (!text) continue
            const root = pageRoot(doc)
            const range = selection.getRangeAt(0)
            const s = pathIn(range.startContainer, root)
            const e = pathIn(range.endContainer, root)
            if (!s || !e) continue
            return JSON.stringify({
                text,
                i: index,
                s,
                so: range.startOffset,
                e,
                eo: range.endOffset,
                place: state.place,
            })
        } catch (err) { /* frame gone */ }
    }
    return ''
}

const startPlugins = () => {
    state.selectionCallbacks = []
    loadPlugins(state.plugins, pluginContext())
}

const open = async (url, cfi, prefsJson, pluginsJson, fraction, attempt = 0) => {
    const stage = name => post('log', name)
    try {
        if (prefsJson) Object.assign(state.prefs, JSON.parse(prefsJson))
        if (pluginsJson) {
            try { state.plugins = JSON.parse(pluginsJson) || [] } catch (e) { state.plugins = [] }
        }
        state.url = url
        state.cfi = cfi || null
        state.fraction = Number(fraction) || 0
        state.ready = false
        applyThemeToShell()

        if (state.view) {
            try { state.view.close() } catch (e) { /* already gone */ }
            state.view.remove()
            state.view = null
        }
        for (const el of Array.from(document.body.querySelectorAll('foliate-view'))) el.remove()

        stage('read:start')
        sizeView()
        const book = await makeBook(url)
        state.book = book
        stage('read:done')
        const { progression, content } = decideDirection(book)
        book.dir = progression
        state.rtl = content === 'rtl'

        if (!state.prefs.bookStyles && book.transformTarget) {
            book.transformTarget.addEventListener('data', ({ detail }) => {
                if (detail && detail.type === 'text/css') detail.data = Promise.resolve('')
            })
        }

        const view = document.createElement('foliate-view')
        state.view = view
        document.body.append(view)
        stage('view:open')
        await view.open(book)
        stage('view:opened')

        view.addEventListener('relocate', onRelocate)
        // A section that has just been laid out has an empty layer: the notes are put back on it.
        view.addEventListener('create-overlay', () => {
            if (state.noteList?.length) drawNotes()
        })
        // Tapping a marked passage opens the note that is on it.
        view.addEventListener('show-annotation', e => {
            const value = e.detail?.value
            if (value) post('annotation', String(value))
        })
        try {
            view.renderer.setAttribute('margin', '10px')
            view.renderer.setStyles(buildCSS())
        } catch (e) {
            fail(e)
        }

        stage('view:init')
        sizeView()
        await view.init({ lastLocation: state.cfi })
        // The fraction is only a way to find the page when there is no position
        // at all. A position that fails is dropped, never replaced by a guess.
        // It runs once the view has settled, because a jump issued during init
        // is dropped on the floor.
        if (!state.cfi && state.fraction > 0) {
            setTimeout(() => {
                try {
                    state.view?.goToFraction(state.fraction)
                        .catch(e => post('log', 'fraction: ' + (e && e.message ? e.message : e)))
                } catch (e) { post('log', 'fraction: ' + (e && e.message ? e.message : e)) }
            }, 120)
        }
        stage('view:inited')

        state.ready = true
        relayoutSoon()
        post('ready', labelOf(book.metadata?.title), labelOf(book.metadata?.author),
            JSON.stringify(tocOf(book)))
        startPlugins()
    } catch (e) {
        // A reader that forgets where he was is a nuisance. A reader that shows
        // nothing is broken. So: forget everything and open at the beginning.
        if (attempt === 0) {
            post('log', 'open:retry ' + (e && e.message ? e.message : e))
            try { state.view?.close?.() } catch (e2) { /* already gone */ }
            try { state.view?.remove?.() } catch (e2) { /* already gone */ }
            state.view = null
            for (const el of Array.from(document.body.querySelectorAll('foliate-view'))) el.remove()
            return open(url, '', prefsJson, pluginsJson, 0, 1)
        }
        fail('open: ' + (e && e.message ? e.message : e))
    }
}

const reopen = async () => {
    if (!state.url) return
    const cfi = state.cfi
    await open(state.url, cfi, JSON.stringify(state.prefs))
}

const applyPrefs = json => {
    let next
    try { next = JSON.parse(json) } catch (e) { return }
    const relayout = next.direction !== state.prefs.direction
        || next.bookStyles !== state.prefs.bookStyles
    Object.assign(state.prefs, next)
    applyThemeToShell()
    if (!state.view) return
    if (relayout) { reopen(); return }
    try {
        state.view.renderer.setStyles(buildCSS())
        state.view.renderer.render()
    } catch (e) {
        fail(e)
    }
}

const move = action => {
    if (!state.view || !state.ready) return
    try {
        const result = state.view[action]()
        if (result && result.catch) result.catch(fail)
    } catch (e) {
        fail(e)
    }
}

window.Reader = {
    open,
    applyPrefs,
    setPlugins: json => {
        try { state.plugins = JSON.parse(json) || [] } catch (e) { state.plugins = [] }
        startPlugins()
    },
    next: () => move('next'),
    prev: () => move('prev'),
    goLeft: () => move('goLeft'),
    goRight: () => move('goRight'),
    tap: zone => {
        if (zone === 0) move('goLeft')
        else if (zone === 2) move('goRight')
    },
    swipe: dx => {
        if (dx < 0) move('goLeft')
        else move('goRight')
    },
    goToHref: href => {
        if (!state.view || !href) return
        state.view.goTo(href).catch(fail)
    },
    goToFraction: fraction => {
        if (!state.view) return
        state.view.goToFraction(Number(fraction)).catch(fail)
    },
    state: () => JSON.stringify({
        rtl: state.rtl,
        ready: state.ready,
        cfi: state.cfi,
        title: labelOf(state.book?.metadata?.title),
    }),
}

window.ReaderReady = true
// Drawn the moment the page is up, before any selection exists: this is the line that says
// whether this script is the one running at all.
showDiagnostics('')
post('log', 'mk-diag: loaded ' + BUILD)
post('pageLoaded')
// An open request that arrived before this module finished loading waits here.
if (window.__mkBoot) window.Reader.open(...window.__mkBoot)
