#!/usr/bin/env python3
"""
Automated Manchester United journalist & transfer news updater.
Pulls free Google News RSS queries scoped strictly to Manchester United + trusted journalists
(Fabrizio Romano, David Ornstein, Laurie Whitwell, Carl Anka, Simon Stone, Paul Hirst,
Rob Dawson, James Ducker, Matteo Moretto, Ben Jacobs, plus ManUtd.com).
Updates data/live_feed.json in-place while preserving all fixture/table/squad data.
Zero external dependencies (Python 3 stdlib only).
"""
from __future__ import annotations

import datetime as dt
import email.utils
import hashlib
import html
import json
import re
import sys
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
FEED_PATH = ROOT / "data" / "live_feed.json"
ASSET_PATH = ROOT / "app" / "src" / "main" / "assets" / "club_data.json"

CLUB_INCLUDE_RE = re.compile(
    r"\b(manchester united|man utd|man united|red devils|old trafford|pochettino|"
    r"bruno fernandes|rashford|mainoo|mbeumo|tielemans|mount|dorgu|mazraoui|lammens|"
    r"zirkzee|de ligt|lisandro|shaw|maguire|dalot|cunha|andrey santos|amad|baleba|"
    r"shea lacey|ayden heaven|ratcliffe|ineos|carrington)\b",
    re.IGNORECASE,
)

# Guard against Barça-only noise leaking into Man Utd feed
OTHER_CLUB_ONLY_RE = re.compile(
    r"\b(barcelona|barça|camp nou|hansi flick|laporta|espanyol|real zaragoza|la liga)\b",
    re.IGNORECASE,
)

JOURNALISTS = [
    ("Fabrizio Romano", 1, '"Fabrizio Romano" "Manchester United"', re.compile(r"fabrizio\s+romano", re.I)),
    ("David Ornstein", 1, '"David Ornstein" "Manchester United"', re.compile(r"david\s+ornstein|ornstein", re.I)),
    ("Laurie Whitwell", 1, '"Laurie Whitwell" "Manchester United"', re.compile(r"laurie\s+whitwell|whitwell", re.I)),
    ("Carl Anka", 1, '"Carl Anka" "Manchester United"', re.compile(r"carl\s+anka", re.I)),
    ("Simon Stone", 1, '"Simon Stone" "Manchester United"', re.compile(r"simon\s+stone", re.I)),
    ("Paul Hirst", 1, '"Paul Hirst" "Manchester United"', re.compile(r"paul\s+hirst", re.I)),
    ("Rob Dawson", 2, '"Rob Dawson" "Manchester United"', re.compile(r"rob\s+dawson", re.I)),
    ("James Ducker", 1, '"James Ducker" "Manchester United"', re.compile(r"james\s+ducker|ducker", re.I)),
    ("Matteo Moretto", 1, '"Matteo Moretto" "Manchester United"', re.compile(r"matteo\s+moretto|moretto", re.I)),
    ("Ben Jacobs", 1, '"Ben Jacobs" "Manchester United"', re.compile(r"ben\s+jacobs", re.I)),
    ("ManUtd.com", 0, 'site:manutd.com/en/news', re.compile(r"manutd\.com|manchester united official", re.I)),
]

GOOGLE_NEWS_QUERIES = [
    ('"Fabrizio Romano" ("Manchester United" OR "Man Utd")', "Fabrizio Romano", 1),
    ('"David Ornstein" ("Manchester United" OR "Man Utd")', "David Ornstein", 1),
    ('"Laurie Whitwell" ("Manchester United" OR "Man Utd")', "Laurie Whitwell", 1),
    ('"Simon Stone" ("Manchester United" OR "Man Utd")', "Simon Stone", 1),
    ('"James Ducker" OR "Paul Hirst" "Manchester United"', "Tier 1 Beat", 1),
    ('"Manchester United" transfer news when:7d', "Man Utd News", 2),
    ('"Manchester United" injury update when:7d', "Man Utd News", 2),
    ('site:manutd.com/en/news', "ManUtd.com", 0),
]

TRANSFER_RE = re.compile(
    r"\b(transfer|sign|signing|deal|bid|offer|loan|contract|extension|renewal|"
    r"release clause|wishlist|target|shortlist|here we go|exit|sell|selling|staying|"
    r"leaving|budget|mendes|monitoring|race for|swap|free agent|"
    r"january window|summer window|move|linked|interest|winter window|dealsheet)\b",
    re.IGNORECASE,
)
INJURY_RE = re.compile(
    r"\b(injur|sidelined|hamstring|knee|ankle|fitness|return|recovery|doubt|"
    r"ruled out|medical|surgery|miss|out for|suspended|ban)\b",
    re.IGNORECASE,
)
MATCH_RE = re.compile(
    r"\b(premier league|champions league|fa cup|efl cup|carabao|lineup|preview|report|"
    r"score|goals|win|beats|draw|defeat|fixture|kickoff)\b",
    re.IGNORECASE,
)


def classify_tag(title: str) -> str:
    if TRANSFER_RE.search(title):
        return "TRANSFER"
    if INJURY_RE.search(title):
        return "INJURY"
    if MATCH_RE.search(title):
        return "MATCH"
    return "CLUB"


def detect_journalist(title: str, source: str, default_j: str, default_tier: int) -> tuple[str, int]:
    hay = f"{title} {source}"
    for name, tier, _q, rx in JOURNALISTS:
        if rx.search(hay):
            return name, tier
    return default_j, default_tier


def clean_title(raw_title: str, source: str) -> str:
    t = html.unescape(raw_title).strip()
    if source and t.endswith(f" - {source}"):
        t = t[: -(len(source) + 3)].strip()
    t = re.sub(r"\s+", " ", t)
    return t


def parse_pub_date(raw_date: str | None) -> dt.datetime:
    if raw_date:
        try:
            parsed = email.utils.parsedate_to_datetime(raw_date)
            if parsed.tzinfo is None:
                parsed = parsed.replace(tzinfo=dt.timezone.utc)
            return parsed.astimezone(dt.timezone.utc)
        except Exception:
            pass
    return dt.datetime.now(dt.timezone.utc)


def fetch_rss(query: str) -> list[dict]:
    url = (
        "https://news.google.com/rss/search?q="
        + urllib.parse.quote_plus(query)
        + "&hl=en-IN&gl=IN&ceid=IN:en"
    )
    req = urllib.request.Request(
        url,
        headers={"User-Agent": "ManUtdFC-NewsFeed/1.3 (+https://github.com/raghulgit001/man-utd-tracker)"},
    )
    with urllib.request.urlopen(req, timeout=12) as resp:
        xml_bytes = resp.read()
    root = ET.fromstring(xml_bytes)
    items = []
    for node in root.findall("./channel/item")[:10]:
        title = (node.findtext("title") or "").strip()
        link = (node.findtext("link") or "").strip()
        pub = (node.findtext("pubDate") or "").strip()
        source_el = node.find("source")
        source = (source_el.text if source_el is not None and source_el.text else "Google News").strip()
        if title and link.startswith("http"):
            items.append({"title": title, "link": link, "pub": pub, "source": source})
    return items


def main() -> int:
    if not FEED_PATH.exists():
        print(f"Feed file not found: {FEED_PATH}", file=sys.stderr)
        return 1

    now = dt.datetime.now(dt.timezone.utc)
    seen_keys: set[str] = set()
    collected: list[dict] = []
    errors = 0

    for query, default_j, default_tier in GOOGLE_NEWS_QUERIES:
        try:
            rows = fetch_rss(query)
        except Exception as exc:
            errors += 1
            print(f"WARN query failed ({query}): {exc}", file=sys.stderr)
            continue

        for row in rows:
            title = clean_title(row["title"], row["source"])
            if not CLUB_INCLUDE_RE.search(title):
                continue
            if OTHER_CLUB_ONLY_RE.search(title) and "manchester united" not in title.lower() and "man utd" not in title.lower():
                continue

            norm_key = re.sub(r"[^a-z0-9]+", "", title.lower())[:56]
            if norm_key in seen_keys:
                continue
            seen_keys.add(norm_key)

            pub_dt = parse_pub_date(row["pub"])
            journalist, tier = detect_journalist(title, row["source"], default_j, default_tier)
            tag = classify_tag(title)
            age_hours = (now - pub_dt).total_seconds() / 3600.0
            is_breaking = (tier == 1 and age_hours <= 48.0)
            story_id = "mun-" + hashlib.sha1(norm_key.encode("utf-8")).hexdigest()[:10]

            collected.append(
                {
                    "id": story_id,
                    "tag": tag,
                    "headline": title[:140],
                    "source": row["source"],
                    "journalist": journalist,
                    "tier": tier,  # 1 = Tier 1 journalist, 0 = Official Club, 2 = Tier 2 / General
                    "url": row["link"],
                    "publishedAtUtc": pub_dt.strftime("%Y-%m-%dT%H:%M:%SZ"),
                    "isBreaking": is_breaking,
                }
            )

    if not collected:
        print(f"No live RSS items fetched (errors={errors}). Keeping existing newsTicker intact.")
        return 0

    collected.sort(
        key=lambda x: (
            1 if x["isBreaking"] else 0,
            1 if x["tier"] == 1 else (0.5 if x["tier"] == 0 else 0),
            x["publishedAtUtc"],
        ),
        reverse=True,
    )
    top_items = collected[:24]

    data = json.loads(FEED_PATH.read_text(encoding="utf-8"))
    old_items = data.get("newsTicker", [])
    if json.dumps(old_items, sort_keys=True) == json.dumps(top_items, sort_keys=True):
        print("newsTicker unchanged.")
        return 0

    data["newsTicker"] = top_items
    data["newsUpdatedAtUtc"] = now.strftime("%Y-%m-%dT%H:%M:%SZ")
    out_text = json.dumps(data, indent=2, ensure_ascii=False) + "\n"
    FEED_PATH.write_text(out_text, encoding="utf-8")
    if ASSET_PATH.exists():
        ASSET_PATH.write_text(out_text, encoding="utf-8")
    print(f"Updated {FEED_PATH.name} with {len(top_items)} Man Utd stories (breaking={sum(1 for x in top_items if x['isBreaking'])}).")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
