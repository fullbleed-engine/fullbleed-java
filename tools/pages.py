"""Publish only versioned release files matching the checked-in SHA-256 list."""

import argparse
import hashlib
import io
import json
import shutil
import urllib.request
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
URL = "https://github.com/fullbleed-engine/fullbleed-java/releases/download/v0.1.0/"


def extract(blob, dest):
    with zipfile.ZipFile(io.BytesIO(blob)) as archive:
        if sum(member.file_size for member in archive.infolist()) > 160_000_000:
            raise ValueError("Oversize archive")
        for member in archive.infolist():
            path = dest / member.filename
            if not path.resolve().is_relative_to(dest.resolve()) or path.exists():
                raise ValueError(member.filename)
            if not member.is_dir():
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_bytes(archive.read(member))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--assets", type=Path, help="Directory of offline release assets"
    )
    parser.add_argument("--output", type=Path, default=ROOT / "build/pages")
    args = parser.parse_args()
    dest = args.output
    shutil.copytree(ROOT / "site", dest)
    checks = json.loads((ROOT / "tools/release.json").read_bytes())
    for name, expected in checks.items():
        if Path(name).name != name or name in (".", ".."):
            raise ValueError(name)
        if args.assets:
            blob = (args.assets / name).read_bytes()
        else:
            with urllib.request.urlopen(URL + name, timeout=120) as response:
                blob = response.read()
        if hashlib.sha256(blob).hexdigest() != expected:
            raise ValueError(f"Release hash mismatch for {name}")
        if name == "maven.zip":
            extract(blob, dest / "maven")
        elif name.endswith("-javadoc.jar"):
            extract(blob, dest / "api")
        else:
            (dest / name).write_bytes(blob)
    jar = dest / "maven/dev/fullbleed/fullbleed/0.1.0/fullbleed-0.1.0.jar"
    if (
        hashlib.sha256(jar.read_bytes()).hexdigest()
        != jar.with_suffix(".jar.sha256").read_text()
    ):
        raise ValueError("Maven JAR hash mismatch")
    for name in (
        "api/index.html",
        "api/dev/fullbleed/Fullbleed.html",
        "index.html",
        "invoice.png",
        "receipt.pdf",
        "pass.pdf",
        "invoice.pdf",
    ):
        if not (dest / name).stat().st_size:
            raise ValueError(name)
    print("Verified release assets, Maven JAR and API docs")


if __name__ == "__main__":
    main()
