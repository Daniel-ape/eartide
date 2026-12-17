#!/usr/bin/env python3
"""Collects the Apple Podcasts charts in one small file, charts.json, so the app does not have to ask Apple many times."""
import json, urllib.request, datetime, sys

COUNTRIES = ["fi", "se", "no", "dk", "is", "us", "gb", "ca", "au"]
HOSTS = ["rss.marketingtools.apple.com", "rss.applemarketingtools.com"]

def get(url):
    req = urllib.request.Request(url, headers={"User-Agent": "Eartide/1.0"})
    with urllib.request.urlopen(req, timeout=30) as r:
        return json.load(r)

def chart(cc):
    ids = []
    for host in HOSTS:
        try:
            ids = [x["id"] for x in get(f"https://{host}/api/v2/{cc}/podcasts/top/50/podcasts.json")["feed"]["results"]]
            if ids: break
        except Exception as e:
            print(cc, host, e, file=sys.stderr)
    if not ids: return []
    res = get(f"https://itunes.apple.com/lookup?entity=podcast&country={cc}&lang=en_us&id={','.join(ids)}")["results"]
    rank = {i: n for n, i in enumerate(ids)}
    out, seen = [], set()
    for r in sorted(res, key=lambda r: rank.get(str(r.get("collectionId")), 999)):
        f = r.get("feedUrl")
        if not f or f in seen: continue
        seen.add(f)
        art = r.get("artworkUrl600") or r.get("artworkUrl100") or ""
        out.append({"f": f, "t": r.get("collectionName") or "Podcast", "a": r.get("artistName") or "",
                    "i": art.replace("600x600bb", "400x400bb"), "c": r.get("primaryGenreName")})
    return out

charts = {}
for cc in COUNTRIES:
    try: charts[cc] = chart(cc)
    except Exception as e: print(cc, e, file=sys.stderr)
    print(cc, len(charts.get(cc, [])))
# Keep the old lists if Apple did not answer
try:
    old = json.load(open("charts.json"))["charts"]
    for cc in COUNTRIES:
        if not charts.get(cc) and old.get(cc): charts[cc] = old[cc]
except Exception: pass
json.dump({"updated": datetime.datetime.utcnow().isoformat() + "Z", "charts": charts},
          open("charts.json", "w"), ensure_ascii=False, separators=(",", ":"))
