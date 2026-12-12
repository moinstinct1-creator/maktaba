# المكتبة

An Arabic-first EPUB reader for Android. Native Kotlin + Jetpack Compose around a
vendored copy of [foliate-js](https://github.com/johnfactotum/foliate-js) (MIT) for
pagination, so the app owns the interface and the engine stays the proven one.

- arm64 only, minSdk 26, targetSdk 36
- reads EPUB 2 and 3, paginated, direction taken from the book with a manual switch
- Amiri bundled as the reading font, line height floored so tashkeel is never clipped
- day, sepia and night; full screen; position saved per book
- library with real covers, continue-reading row, progress per book

Builds run on GitHub Actions and publish a signed APK to Releases.

## Dictionaries (القواميس)

A dictionary is a pack: one `.mkt` file holding the entries, an index by head word, the licence
and the address of the source it was built from. Packs install from a file the reader already has
(Settings › القواميس › ثبّت من ملف). No Arabic pack is published for download; they are given as
files and installed from them.

The four Arabic packs are built from the OpenITI corpus (Open Islamicate Texts Initiative),
release 2025.1.9, and are used under **CC BY-NC-SA 4.0**
(https://creativecommons.org/licenses/by-nc-sa/4.0/). Each pack carries `LICENSE.txt` and
`SOURCE.txt`, and the dictionaries screen shows the name, the licence and the source under every
installed dictionary.

| Work | OpenITI text | Source |
|---|---|---|
| لسان العرب — ابن منظور | `0711IbnManzurIfriqi.LisanCarab.Shamela0001687-ara1` | https://raw.githubusercontent.com/OpenITI/0725AH/master/data/0711IbnManzurIfriqi/0711IbnManzurIfriqi.LisanCarab/0711IbnManzurIfriqi.LisanCarab.Shamela0001687-ara1.mARkdown |
| القاموس المحيط — الفيروزآبادي | `0817MajdDinFiruzabadi.QamusMuhit.JK001437-ara1` | https://raw.githubusercontent.com/OpenITI/0825AH/master/data/0817MajdDinFiruzabadi/0817MajdDinFiruzabadi.QamusMuhit/0817MajdDinFiruzabadi.QamusMuhit.JK001437-ara1 |
| تاج العروس — الزبيدي | `1205MurtadaZabidi.TajCarus.ShamAY0034693-ara1` | https://raw.githubusercontent.com/OpenITI/1225AH/master/data/1205MurtadaZabidi/1205MurtadaZabidi.TajCarus/1205MurtadaZabidi.TajCarus.ShamAY0034693-ara1 |
| أساس البلاغة — الزمخشري | `0538JarAllahZamakhshari.AsasBalagha.JK007032-ara1` | https://raw.githubusercontent.com/OpenITI/0550AH/master/data/0538JarAllahZamakhshari/0538JarAllahZamakhshari.AsasBalagha/0538JarAllahZamakhshari.AsasBalagha.JK007032-ara1 |

The text in the packs is unmodified apart from the split at head words and the index. The licence
asks three things of anyone who passes a pack on: name OpenITI and the text above, use it
non-commercially, and keep the same licence on the copy. The English pack, GCIDE (Webster, the GNU
dictionary), is GPL-3.0-or-later and carries its own licence and source.

Citation for the corpus:

> Nigst, L., Romanov, M., Savant, S. B., Seydi, M., & Verkinderen, P. (2025). OpenITI: a
> Machine-Readable Corpus of Islamicate Texts (Version 2025.1.9) [Dataset]. Zenodo.
> https://doi.org/10.5281/zenodo.17767721
