#!/usr/bin/env python3
"""Builds Folio's offline dictionary from Open English WordNet (WN-LMF XML, gzipped).

Usage: build_wordnet.py english-wordnet-2024.xml.gz out/wordnet.db

The database has three tables the app reads:
  synsets(id, pos, def, ex, words)  one meaning: definition, one example, its other words
  senses(word, synset, rank)        which meanings a lower-cased word has, most common first
  forms(form, word)                 irregular forms (went -> go, mice -> mouse)
"""
import gzip
import sqlite3
import sys
import xml.etree.ElementTree as ET

POS = {"n": "noun", "v": "verb", "a": "adjective", "s": "adjective", "r": "adverb"}


def main(src, out):
    synsets = {}  # id -> [pos, def, ex, members]
    senses = []  # (word, synset id, rank)
    forms = []
    words_of = {}
    with gzip.open(src, "rb") as f:
        for _, el in ET.iterparse(f, events=("end",)):
            if el.tag == "LexicalEntry":
                lemma = el.find("Lemma")
                word = lemma.get("writtenForm")
                low = word.lower()
                for rank, s in enumerate(el.findall("Sense")):
                    senses.append((low, s.get("synset"), rank))
                    words_of.setdefault(s.get("synset"), []).append(word)
                for form in el.findall("Form"):
                    w = form.get("writtenForm").lower()
                    if w != low:
                        forms.append((w, low))
                el.clear()
            elif el.tag == "Synset":
                d = el.find("Definition")
                ex = el.find("Example")
                synsets[el.get("id")] = [
                    POS.get(el.get("partOfSpeech"), el.get("partOfSpeech")),
                    (d.text or "").strip() if d is not None else "",
                    (ex.text or "").strip().strip('"') if ex is not None else None,
                ]
                el.clear()
    ids = {sid: i + 1 for i, sid in enumerate(sorted(synsets))}
    db = sqlite3.connect(out)
    db.executescript(
        """
        PRAGMA page_size = 4096;
        CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT) WITHOUT ROWID;
        CREATE TABLE synsets (id INTEGER PRIMARY KEY, pos TEXT NOT NULL, def TEXT NOT NULL, ex TEXT, words TEXT);
        CREATE TABLE senses (word TEXT NOT NULL, synset INTEGER NOT NULL, rank INTEGER NOT NULL,
            PRIMARY KEY (word, synset)) WITHOUT ROWID;
        CREATE TABLE forms (form TEXT NOT NULL, word TEXT NOT NULL, PRIMARY KEY (form, word)) WITHOUT ROWID;
        """
    )
    db.executemany(
        "INSERT INTO synsets VALUES (?, ?, ?, ?, ?)",
        ((ids[s], v[0], v[1], v[2], ", ".join(words_of.get(s, [])[:8])) for s, v in synsets.items()),
    )
    db.executemany("INSERT OR IGNORE INTO senses VALUES (?, ?, ?)", ((w, ids[s], r) for w, s, r in senses if s in ids))
    db.executemany("INSERT OR IGNORE INTO forms VALUES (?, ?)", forms)
    db.executemany(
        "INSERT INTO meta VALUES (?, ?)",
        [("source", "Open English WordNet 2024"), ("license", "CC BY 4.0"), ("version", "1")],
    )
    db.commit()
    db.execute("VACUUM")
    db.close()
    print(f"{len(synsets)} meanings, {len(senses)} senses, {len(forms)} forms")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
