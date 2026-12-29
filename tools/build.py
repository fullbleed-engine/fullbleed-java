"""Build a platform JAR locally or assemble native libraries from a CI matrix."""

import argparse
import hashlib
import os
import platform
import shutil
import subprocess
import sys
import tempfile
import tomllib
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DIST = ROOT / "dist"
BUILD = ROOT / "build"
POM = (ROOT / "tools/fullbleed.pom").read_bytes()
VERSION = ET.fromstring(POM).findtext("{*}version")
ARTIFACT = "fullbleed-" + VERSION
REPO = DIST / "maven/dev/fullbleed/fullbleed"
SRC = ROOT / "src/main/java"
PLATFORMS = {
    "windows-x86_64": "fullbleed_java.dll",
    "linux-x86_64": "libfullbleed_java.so",
    "linux-aarch64": "libfullbleed_java.so",
    "macos-x86_64": "libfullbleed_java.dylib",
    "macos-aarch64": "libfullbleed_java.dylib",
}
NOTICES = ("LICENSE", "THIRD_PARTY_LICENSES.md")


def jdk(name):
    home = os.environ.get("JAVA_HOME")
    return str(Path(home) / "bin" / name) if home else name


def run(*args):
    subprocess.run(list(map(str, args)), cwd=ROOT, check=True)


def java(*args):
    run(jdk("java"), "--enable-native-access=ALL-UNNAMED", "-Xcheck:jni", *args)


def compile_java(target, *files, cp=None):
    options = ["-cp", cp] if cp else []
    run(
        jdk("javac"),
        "--release",
        "17",
        "-encoding",
        "UTF-8",
        "-Xlint:all",
        "-Werror",
        "-d",
        target,
        *options,
        *sorted(files),
    )


def host():
    system = {"win32": "windows", "darwin": "macos", "linux": "linux"}[sys.platform]
    arch = platform.machine().lower()
    return system + "-" + {"amd64": "x86_64", "arm64": "aarch64"}.get(arch, arch)


def native():
    run(
        "cargo",
        "build",
        "--release",
        "--locked",
        "--manifest-path",
        "native/Cargo.toml",
    )
    target = Path(os.getenv("CARGO_TARGET_DIR", ROOT / "native/target"))
    key = host()
    path = BUILD / "native" / key / PLATFORMS[key]
    path.parent.mkdir(exist_ok=True, parents=True)
    shutil.copyfile(target / "release" / path.name, path)
    return path


def put(z, name, content):
    entry = zipfile.ZipInfo(name)
    entry.compress_type = zipfile.ZIP_DEFLATED
    entry.create_system = 3
    entry.external_attr = 0o100644 << 16
    z.writestr(entry, content)


def tree(z, folder):
    for path in sorted(folder.rglob("*")):
        if path.is_file():
            put(z, path.relative_to(folder).as_posix(), path.read_bytes())


def jar(path, folder, libraries=None):
    with zipfile.ZipFile(path, "w") as z:
        manifest = "Manifest-Version: 1.0\r\n"
        if libraries:
            manifest += (
                "Automatic-Module-Name: dev.fullbleed\r\n"
                f"Implementation-Version: {VERSION}\r\n"
            )
        put(z, "META-INF/MANIFEST.MF", manifest + "\r\n")
        for notice in NOTICES:
            put(z, "META-INF/" + notice, (ROOT / notice).read_bytes())
        tree(z, folder)
        for lib in libraries or []:
            data = lib.read_bytes()
            key = "dev/fullbleed/native/" + lib.parent.name + "/" + lib.name
            put(z, key, data)
            put(z, key + ".sha256", hashlib.sha256(data).hexdigest() + "\n")


def package(universal):
    cargo = tomllib.loads((ROOT / "native/Cargo.toml").read_text())
    api = (SRC / "dev/fullbleed/Fullbleed.java").read_text("utf-8")
    engine = cargo["dependencies"]["fullbleed"]["version"].removeprefix("=")
    if (
        VERSION != cargo["package"]["version"]
        or f' VERSION = "{VERSION}"' not in api
        or f' ENGINE_VERSION = "{engine}"' not in api
    ):
        raise ValueError("Check Java, Cargo and Maven versions")
    BUILD.mkdir(exist_ok=True)
    DIST.mkdir(exist_ok=True)
    if universal:
        libraries = [BUILD / "native" / key / lib for key, lib in PLATFORMS.items()]
        out = REPO / VERSION
        out.mkdir(exist_ok=True, parents=True)
    else:
        libraries = [native()]
        out = DIST
    binary = out / (ARTIFACT + ".jar")
    sources = sorted(SRC.rglob("*.java"))
    with tempfile.TemporaryDirectory(dir=BUILD) as temp:
        root = Path(temp)
        compile_java(root / "classes", *sources)
        jar(binary, root / "classes", libraries)
        run(
            jdk("javadoc"),
            "--release",
            "17",
            "-quiet",
            "-encoding",
            "UTF-8",
            "-Xdoclint:all",
            "-Werror",
            "-notimestamp",
            "-d",
            root / "docs",
            *sources,
        )
        if universal:
            jar(out / (ARTIFACT + "-javadoc.jar"), root / "docs")
            jar(out / (ARTIFACT + "-sources.jar"), SRC)
    if universal:
        (out / (ARTIFACT + ".pom")).write_bytes(POM)
        (REPO / "maven-metadata.xml").write_text(
            f"""<metadata>
  <groupId>dev.fullbleed</groupId>
  <artifactId>fullbleed</artifactId>
  <versioning>
    <latest>{VERSION}</latest>
    <release>{VERSION}</release>
    <versions><version>{VERSION}</version></versions>
  </versioning>
</metadata>
""",
            encoding="utf-8",
        )
        for file in sorted(REPO.rglob("*")):
            if file.suffix in {".xml", ".pom", ".jar"}:
                for algo in ("sha1", "sha256", "sha512"):
                    digest = hashlib.new(algo, file.read_bytes()).hexdigest()
                    file.with_name(file.name + "." + algo).write_text(
                        digest, encoding="ascii"
                    )
        with zipfile.ZipFile(DIST / "maven.zip", "w") as z:
            tree(z, DIST / "maven")
    print(binary, hashlib.sha256(binary.read_bytes()).hexdigest())


def test(binary):
    binary = binary.resolve(strict=True)
    output = BUILD / "sample output"
    output.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=BUILD) as temp:
        compile_java(
            temp,
            *(ROOT / "src/test/java").rglob("*.java"),
            ROOT / "examples/Invoice.java",
            cp=binary,
        )
        cp = os.pathsep.join((temp, str(binary)))
        java("-cp", cp, "dev.fullbleed.RenderTest", output)
        java("-cp", cp, "Invoice", output)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=("local", "native", "universal", "test"))
    parser.add_argument("--jar", type=Path, default=DIST / (ARTIFACT + ".jar"))
    args = parser.parse_args()
    if args.command == "native":
        native()
    elif args.command == "test":
        test(args.jar)
    else:
        package(args.command == "universal")


if __name__ == "__main__":
    main()
