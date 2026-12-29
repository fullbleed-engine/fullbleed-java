"""Read back the Java test files with independent PDF and PNG tooling."""

import argparse
import hashlib
import json
import platform
import sys
from pathlib import Path

import pypdfium2 as pdfium
from PIL import Image
from pypdf import PdfReader

ROOT = Path(__file__).resolve().parents[1]
BUILD = ROOT / "build"
OUTPUT = BUILD / "sample output"


def inspect(path, title, pages, expect):
    data = path.read_bytes()
    reader = PdfReader(path, strict=True)
    assert data.startswith(b"%PDF-") and data.rstrip().endswith(b"%%EOF")
    assert len(reader.pages) == pages
    assert reader.metadata.title == title
    extracted = [page.extract_text() for page in reader.pages]
    for i, fragment in expect:
        assert fragment in extracted[i], (path, fragment, extracted)
    with pdfium.PdfDocument(data) as doc:
        assert len(doc) == pages
        for n, page in enumerate(doc):
            image = page.render(scale=1).to_pil()
            assert image.convert("L").getextrema()[0] < 128
            if path.name == "two-pages.pdf" and n == 0:
                assert image.convert("RGB").getpixel((28, 48)) == (241, 44, 101)
    return {"pages": pages, "title": title, "sha256": hashlib.sha256(data).hexdigest()}


def main():
    if not __debug__:
        sys.exit("Run with assertions enabled")
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--examples", action="store_true")
    args = parser.parse_args()
    result = {"system": platform.system(), "arch": platform.machine()}
    result["invoice"] = inspect(
        OUTPUT / "invoice.pdf",
        "Sundial Press invoice SP-2048",
        1,
        [(0, "Ash & Alder Books"), (0, "$1,830.00"), (0, "Hand-sewn binding")],
    )
    rendered = PdfReader(OUTPUT / "invoice.pdf", strict=True)
    assert rendered.trailer["/Root"]["/Lang"] == "en-US"
    page = rendered.pages[0]
    assert (
        abs(page.mediabox.width - 595.28) < 1 and abs(page.mediabox.height - 841.89) < 1
    )
    result["break"] = inspect(
        OUTPUT / "two-pages.pdf",
        "Café test",
        2,
        [(0, "Café <A> & 'B' \"C\""), (1, "Page two")],
    )
    with Image.open(OUTPUT / "tile.png") as im:
        assert im.size == (288, 288)
        assert im.convert("RGB").getpixel((28, 48)) == (241, 44, 101)
    with Image.open(OUTPUT / "invoice.png") as im:
        assert (
            im.format == "PNG"
            and abs(im.width - 992) <= 1
            and abs(im.height - 1403) <= 1
        )
        assert im.convert("RGB").getpixel((700, 200))[0] > 200
        result["preview"] = im.size
    if args.examples:
        result["kotlin"] = inspect(
            ROOT / "examples/kotlin/pass.pdf",
            "Sundial Press workshop pass",
            1,
            [(0, "Sam & Riley"), (0, "Bookbinding basics")],
        )
        result["spring"] = inspect(
            BUILD / "receipt.pdf",
            "Workshop receipt",
            1,
            [(0, "R&D <b>Avery</b>"), (0, "$85.00")],
        )
    report = json.dumps(result, indent=2)
    (BUILD / "verification.json").write_text(report + "\n", encoding="utf-8")
    print(report)


if __name__ == "__main__":
    main()
