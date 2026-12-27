#!/usr/bin/env python3
"""Builds `aliases.tsv` for a dictionary pack: the forms each entry answers to.

A pack is an `index.tsv` (key, offset, length) over `entries.bin`, and a lookup in the reader
finds an entry only when the word it was given reduces to one of those keys. The reader has a few
rules for that reduction, and they stop where Arabic stops being regular: «استعانوا» is «عون» and
no rule in the reader says so. This script does the part the reader cannot: it reads the pack's own
text, takes the root of every word in it, and writes down every word that belongs to the entry it
appeared in. The reader then asks this table before it guesses.

Run it on a pack directory:

    python3 aliases.py /path/to/pack            # writes aliases.tsv beside index.tsv
    python3 aliases.py /path/to/pack --report   # only says what it would write

The file it writes is `alias<TAB>place`, one line per form, sorted by the form, where `place` is
the entry's line number in `index.tsv`. The reader binary-searches it, so it must stay sorted: this
script sorts it, and a pack that carries it must not be edited by hand.
"""

import argparse
import os
import re
import sys

# The reader's own reduction (Dictionaries.key): diacritics and tatweel out, the alef and hamza
# forms to one alef, alef maqsura to ya, ta marbuta to ha, a lone hamza dropped, anything that is
# not a letter or a digit to a space.
DROPPED = set('\u0640')
RANGES = [('\u064B', '\u0652'), ('\u06D6', '\u06ED')]
MAP = {
    '\u0623': '\u0627', '\u0625': '\u0627', '\u0622': '\u0627', '\u0671': '\u0627',
    '\u0649': '\u064A',
    '\u0629': '\u0647',
    '\u0624': '\u0648',
    '\u0626': '\u064A',
}
VOWELS = '\u0627\u0648\u064A'


def key(word):
    out = []
    for ch in word.lower():
        if ch in DROPPED or ch == '\u0670':
            continue
        if any(lo <= ch <= hi for lo, hi in RANGES):
            continue
        if ch == '\u0621':
            continue
        ch = MAP.get(ch, ch)
        out.append(ch if ch.isalnum() or ch in "'-" else ' ')
    text = re.sub(r'\s+', ' ', ''.join(out)).strip()
    return text.lstrip(''.join(c for c in text if not c.isalnum()))


def strip_vowels(word):
    return ''.join(ch for ch in word if ch not in VOWELS)


def roots_of(form):
    if not form:
        return []
    return [strip_vowels(form[:-1]) + form[-1], strip_vowels(form)]


def root_letters(stem):
    bare = strip_vowels(stem)
    if len(bare) >= 3:
        return [bare]
    if len(bare) == 2:
        first, last = bare[0], bare[1]
        return [first + '\u0648' + last, first + '\u064A' + last,
                first + last + '\u0648', first + last + '\u064A']
    return []


def root_of_pattern(form):
    out = []
    if len(form) >= 6 and form.startswith('\u0627\u0633\u062A'):
        out += root_letters(form[3:])
    if len(form) >= 5 and form[0] == '\u0627' and form[2] == '\u062A':
        out += root_letters(form[1] + form[3:])
    if len(form) >= 4 and form[0] in '\u0645\u062A\u0646\u064A\u0627':
        bare = strip_vowels(form[1:])
        if len(bare) == 3:
            out.append(bare)
    return out


def root_of_plural(form):
    """The broken plurals the reader does not try, because a wrong guess there costs a wrong
    meaning in his hands. Here it costs nothing: every candidate is checked against the pack's own
    text before it is written down."""
    out = []
    # أفعال: أَعْوان -> عون
    if len(form) == 5 and form[0] == '\u0627' and form[1] not in VOWELS and form[2] in VOWELS:
        out += root_letters(form[1] + form[3:])
    # فعول: عيون -> عين
    if len(form) == 4 and form[0] not in VOWELS and form[1] in VOWELS:
        out += root_letters(form[0] + form[2:])
    # مفاعيل: مكاتيب -> كتب
    if form.startswith('\u0645') and len(form) >= 6 and form[2] in VOWELS:
        out += root_letters(form[1] + form[3:])
    # فعائل: رسائل -> رسل
    if len(form) == 5 and form[0] not in VOWELS and form[2] == '\u0627' and form[3] in VOWELS:
        out += root_letters(form[0] + form[1] + form[4])
    return out


def roots_of_word(word):
    """Every root this word could belong to, the surest first, plus the word itself."""
    form = key(word)
    if not form:
        return []
    seen = []
    for root in [form] + roots_of(form) + root_of_pattern(form) + root_of_plural(form):
        if len(root) >= 2 and root not in seen:
            seen.append(root)
    return seen


WORD = re.compile('[\u0621-\u064A\u0671]{3,}')


def read_pack(directory):
    index = os.path.join(directory, 'index.tsv')
    entries = os.path.join(directory, 'entries.bin')
    if not os.path.isfile(index) or not os.path.isfile(entries):
        sys.exit('no index.tsv/entries.bin in %s' % directory)
    places = []
    with open(index, encoding='utf-8') as f:
        for line in f:
            parts = line.rstrip('\n').split('\t')
            if len(parts) < 3:
                continue
            try:
                offset, length = int(parts[1]), int(parts[2])
            except ValueError:
                continue
            if not parts[0]:
                continue
            places.append((parts[0], offset, length))
    with open(entries, 'rb') as f:
        text = f.read()
    return places, text


def main():
    parser = argparse.ArgumentParser(description='Write aliases.tsv for a dictionary pack.')
    parser.add_argument('pack', help='the pack directory: index.tsv and entries.bin')
    parser.add_argument('--report', action='store_true', help='count only, write nothing')
    parser.add_argument('--most', type=int, default=200,
                        help='the most forms one entry may claim (default 200)')
    args = parser.parse_args()

    places, text = read_pack(args.pack)
    keys = {head for head, _, _ in places}
    claimed = {}
    for number, (head, offset, length) in enumerate(places):
        # The entry's head is the form every word under it must reduce to: «عون» claims
        # «استعان» because «عون» is one of the roots the rule finds for it, and nothing else
        # in the entry is written down.
        own = key(head)
        if len(own) < 2:
            continue
        body = text[offset:offset + length].decode('utf-8', 'replace')
        added = 0
        for word in WORD.findall(body):
            if added >= args.most:
                break
            form = key(word)
            if not form or form in claimed or form in keys:
                continue
            if own in roots_of_word(form):
                claimed[form] = number
                added += 1
    rows = sorted(claimed.items())
    size = sum(len(name.encode('utf-8')) + 12 for name, _ in rows)
    print('entries: %d  aliases: %d  about %.1f MB' % (len(places), len(rows), size / 1e6))
    if args.report:
        return
    target = os.path.join(args.pack, 'aliases.tsv')
    with open(target, 'w', encoding='utf-8') as f:
        for name, number in rows:
            f.write('%s\t%d\n' % (name, number))
    print('wrote', target)


if __name__ == '__main__':
    main()
