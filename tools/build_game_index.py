"""Build compact platform indexes from https://gamesdb.launchbox-app.com/Metadata.zip.
Run python tools/build_game_index.py PATH_TO_METADATA_ZIP from repo/.
No images, overview text or URLs containing credentials are bundled.
"""
import collections
import gzip
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET
import zipfile

PLATFORMS = {
    "Nintendo Entertainment System": "nes", "Super Nintendo Entertainment System": "snes",
    "Nintendo 64": "n64", "Nintendo Game Boy": "gb", "Nintendo Game Boy Color": "gbc",
    "Nintendo Game Boy Advance": "gba", "Nintendo DS": "nds", "Sony Playstation": "psx",
    "Sony PSP": "psp", "Sega Dreamcast": "dreamcast", "Sega Genesis": "genesis",
    "Sega Game Gear": "gg", "Sega Master System": "sms",
    "NEC TurboGrafx-16": "pce", "Atari 2600": "atari2600",
}
AUTO_LIMITS = {
    "Fanart - Background": (0, 4),
    "Banner": (1, 2),
}
PICKER_LIMITS = {
    "Fanart - Background": (0, 20),
    "Banner": (1, 10),
}


def build(path):
    records = {}
    with zipfile.ZipFile(path) as archive, archive.open("Metadata.xml") as stream:
        # Only parse game and image records, without retaining the full document.
        for line in stream:
            if line not in (b"  <Game>\n", b"  <GameImage>\n", b"  <Game>\r\n", b"  <GameImage>\r\n"):
                continue
            block = [line]
            end = line.replace(b"<", b"</")
            for row in stream:
                block.append(row)
                if row == end:
                    break
            if b"GameImage" in line and not any(b"<Type>" + t.encode() + b"</Type>" in b"".join(block) for t in PICKER_LIMITS):
                continue
            node = ET.fromstring(b"".join(block))
            key = node.findtext("DatabaseID")
            if node.tag == "Game":
                platform = PLATFORMS.get(node.findtext("Platform"))
                if not platform or node.findtext("ReleaseType") != "Released":
                    continue
                fields = [node.findtext(k) or "" for k in ("Name", "ReleaseDate", "Genres", "Developer")]
                fields[1] = fields[1][:4]
                fields[2] = fields[2].split(";")[0]
                records[key] = (platform, fields, ([], []))
            elif key in records:
                name = node.findtext("FileName") or ""
                if re.fullmatch(r"[0-9a-fA-F-]{36}\.(?:jpg|png)", name):
                    slot, limit = PICKER_LIMITS[node.findtext("Type")]
                    bucket = records[key][2][slot]
                    if len(bucket) < limit and name not in bucket:
                        bucket.append(name)

    by_system = collections.defaultdict(list)
    for platform, fields, (backgrounds, banners) in records.values():
        auto_bg_limit = AUTO_LIMITS["Fanart - Background"][1]
        auto_bn_limit = AUTO_LIMITS["Banner"][1]
        cols = fields + [
            ",".join(backgrounds[:auto_bg_limit]),
            ",".join(banners[:auto_bn_limit]),
            ",".join(backgrounds[auto_bg_limit:]),
            ",".join(banners[auto_bn_limit:]),
        ]
        by_system[platform].append("\t".join(" ".join(s.split()) for s in cols))
    assert set(by_system) == set(PLATFORMS.values())
    out = Path(__file__).resolve().parents[1] / "launcher/app/src/main/assets/launchbox"
    out.mkdir(exist_ok=True, parents=True)
    for platform, lines in sorted(by_system.items()):
        data = ("\n".join(sorted(lines)) + "\n").encode("utf-8")
        (out / (platform + ".tsv.gz")).write_bytes(gzip.compress(data, mtime=0))
        print(platform, len(lines))


if __name__ == "__main__":
    build(sys.argv[1])
