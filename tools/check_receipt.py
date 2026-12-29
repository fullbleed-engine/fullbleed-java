"""Exercise the packaged Spring application over local HTTP."""

import os
import re
import subprocess
import time
from pathlib import Path
from urllib.error import HTTPError
from urllib.parse import urlencode
from urllib.request import urlopen

from pypdf import PdfReader

ROOT = Path(__file__).resolve().parents[1]
output = ROOT / "build"
output.mkdir(exist_ok=True)
jar = ROOT / "examples/spring-boot/target/receipt-1.0.0.jar"
log = output / "spring.log"
java = (
    str(Path(os.environ["JAVA_HOME"]) / "bin/java")
    if os.getenv("JAVA_HOME")
    else "java"
)
with log.open("wb") as handle:
    server = subprocess.Popen(
        [
            java,
            "--enable-native-access=ALL-UNNAMED",
            "-jar",
            str(jar),
            "--server.port=0",
        ],
        stdout=handle,
        stderr=subprocess.STDOUT,
    )
try:
    for _ in range(300):
        match = re.search(
            r"Tomcat started on port (\d+)", log.read_text(errors="replace")
        )
        if match or server.poll() is not None:
            break
        time.sleep(0.2)
    if not match:
        raise RuntimeError(log.read_text(errors="replace")[-2000:])
    url = "http://127.0.0.1:" + match.group(1) + "/receipt.pdf?"
    name = "R&D <b>Avery</b>"
    with urlopen(url + urlencode({"name": name}), timeout=30) as response:
        assert response.status == 200
        assert response.headers.get_content_type() == "application/pdf"
        assert "no-store" in response.headers["Cache-Control"]
        assert (
            response.headers["Content-Disposition"]
            == 'attachment; filename="receipt.pdf"'
        )
        receipt = output / "receipt.pdf"
        receipt.write_bytes(response.read())
    pdf = PdfReader(receipt, strict=True)
    assert len(pdf.pages) == 1
    text = pdf.pages[0].extract_text()
    assert name in text and "85.00" in text, text
    for invalid in ("a" * 37, "\n", "a\0b"):
        try:
            with urlopen(url + urlencode({"name": invalid}), timeout=5):
                raise AssertionError("Expected invalid name rejection")
        except HTTPError as e:
            assert e.code == 400, e
    with urlopen(url, timeout=20) as response:
        receipt.write_bytes(response.read())
    pdf = PdfReader(receipt, strict=True)
    assert len(pdf.pages) == 1 and "Avery Chen" in pdf.pages[0].extract_text()
    print(
        "Spring Boot passed. One-page PDF, escaped text, download headers, invalid input."
    )
finally:
    server.terminate()
    try:
        server.wait(timeout=10)
    except subprocess.TimeoutExpired:
        server.kill()
        server.wait()
