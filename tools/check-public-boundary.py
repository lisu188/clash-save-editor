import argparse
import hashlib
import re
import io
import zipfile
from pathlib import Path, PurePosixPath
import subprocess
import sys

blocked_exact = {"clash95.c", "save-data.json", "clash.cfg", "options.cfg", "palette.data", "prior"}
blocked_prefixes = ("save/", "retail/", "reference/", "strateg/")
blocked_suffixes = (
    ".exe", ".dll", ".res", ".avi", ".wav", ".iso", ".img",
    ".idb", ".i64", ".id0", ".id1", ".nam", ".til", ".gpr",
    ".rep", ".dmp", ".dump", ".dat", ".fac", ".clashproj", ".recovery", ".s32", ".gfx", ".pcx",
    ".pal", ".dlx", ".data", ".map", ".mab", ".mp3", ".ogg", ".mid", ".midi", ".flac", ".mp4",
    ".png", ".jpeg", ".jpg", ".bmp", ".webp", ".gif", ".zip", ".7z", ".rar", ".bin",
)
blocked_text = ("Hex-Rays", "clash-disassembly")

# These are runtime data tables, launchers and the application renderer in jpackage.
package_exceptions = {
    "clashsaveeditor/clashsaveeditor.exe",
    "clashsaveeditor/runtime/bin/java.exe",
    "clashsaveeditor/app/skiko-windows-x64.dll",
    "clashsaveeditor/app/icudtl.dat",
    "clashsaveeditor/runtime/lib/tzdb.dat",
    "clashsaveeditor/runtime/lib/security/public_suffix_list.dat",
}
game_headers = (b"llrs", b"\x89PNG", b"RIFF", b"GIF8")


# Only these non-code files belong in our own application JARs.
editor_resources = {
    "meta-inf/manifest.mf",
    "meta-inf/com.lis_core.kotlin_module",
    "meta-inf/com.lis_desktop.kotlin_module",
    "meta-inf/com.lis_mcp.kotlin_module",
    "com/lis/clash/desktop/pl.tsv",
}
preview_sha256 = "c0f8854b4658df3671156cac8ad2f905bd4dc145940a4888c71f7495ca4ca488"


hd_license = "meta-inf/clash-hd-license.txt"


def matches_hd_license(data):
    return hashlib.sha256(data.replace(b"\r\n", b"\n")).hexdigest() == (
        "5089a9f37b290a1bd4c357261d6ad4e6486c61fb683bde0e3670d5524c81d3bc"
    )


def prohibited(path):
    name = PurePosixPath(path).name
    return (name in blocked_exact or path.startswith(blocked_prefixes)
            or path.endswith(blocked_suffixes) or ".7z." in name
            or name.startswith("setup_clash_"))


def package_files(archive, violations, parent=""):
    count = 0
    jar_name = PurePosixPath(parent.removesuffix("!/")).name.lower()
    own_jar = re.match(r"(?:core|desktop|mcp)-[0-9]+\.", jar_name) is not None
    for entry in archive.infolist():
        if entry.is_dir():
            continue
        count += 1
        path = entry.filename.replace("\\", "/").lower()
        label = f"{parent}{entry.filename}"
        if path.startswith("/") or ".." in PurePosixPath(path).parts:
            violations.append(f"unexpected package path: {label}")
            continue
        if own_jar and path == hd_license and jar_name.startswith("core-"):
            if entry.file_size > 2048 or not matches_hd_license(archive.read(entry)):
                violations.append(f"blocked package file in place of generator license: {label}")
            continue
        if own_jar and not (path.endswith(".class") or path in editor_resources):
            violations.append(f"blocked package file in editor module: {label}")
            continue
        if not parent and (path in package_exceptions or (
                path.startswith("clashsaveeditor/runtime/bin/") and path.endswith(".dll"))):
            with archive.open(entry) as stream:
                if stream.read(4) in game_headers:
                    violations.append(f"unexpected media or game archive: {label}")
            continue
        if parent.startswith("ClashSaveEditor/app/kotlinx-coroutines-core-jvm-") and path == "debugprobeskt.bin":
            continue
        if prohibited(path):
            violations.append(f"blocked package file: {label}")
        elif path.endswith(".jar"):
            if parent:
                violations.append(f"unexpected nested archive: {label}")
            else:
                with zipfile.ZipFile(io.BytesIO(archive.read(entry))) as jar:
                    count += package_files(jar, violations, label + "!/")
        else:
            with archive.open(entry) as stream:
                header = stream.read(4)
                if header in game_headers or header.startswith(b"MZ") or entry.file_size == 586414:
                    violations.append(f"unexpected media, executable or save: {label}")
                elif path.endswith(".class") and header != b"\xca\xfe\xba\xbe":
                    violations.append(f"blocked package file posing as bytecode: {label}")
    return count


def check_sources(violations):
    tracked = subprocess.check_output(["git", "ls-files", "-z"]).decode("utf-8").split("\0")
    for raw in tracked:
        if not raw:
            continue
        path = raw.replace("\\", "/")
        lower = path.lower()
        # The documentation preview uses synthetic bytes and editor-drawn markers.
        if path == "docs/images/studio-workspace.png":
            if hashlib.sha256(Path(raw).read_bytes()).hexdigest() != preview_sha256:
                violations.append("review the synthetic workspace screenshot before updating its SHA-256")
            continue
        if path == "gradle/wrapper/gradle-wrapper.jar":
            continue
        if lower == "core/src/main/resources/" + hd_license:
            if Path(raw).stat().st_size > 2048 or not matches_hd_license(Path(raw).read_bytes()):
                violations.append(f"unexpected generator license: {path}")
            continue
        if "/src/main/resources/" in lower and lower != "desktop/src/main/resources/com/lis/clash/desktop/pl.tsv":
            violations.append(f"unapproved application resource: {path}")
            continue
        if prohibited(lower) or lower.endswith(".jar"):
            violations.append(f"blocked tracked file: {path}")
            continue
        file = Path(raw)
        if path == "tools/check-public-boundary.py" or not file.is_file():
            continue
        with file.open("rb") as stream:
            header = stream.read(4)
            if header in game_headers or header.startswith(b"MZ") or file.stat().st_size == 586414:
                violations.append(f"unexpected media, executable or save: {path}")
                continue
        # Read all tracked sources with bounded memory. Keep enough overlap for
        # a provenance marker to span two reads.
        overlap = max(map(len, blocked_text)) - 1
        tail = ""
        try:
            with file.open("r", encoding="utf-8") as source:
                while chunk := source.read(64 * 1024):
                    if "\x00" in chunk:
                        violations.append(f"unexpected binary source file: {path}")
                        break
                    text = tail + chunk
                    for marker in blocked_text:
                        if marker in text:
                            violations.append(f"blocked provenance marker {marker!r}: {path}")
                    tail = text[-overlap:]
        except UnicodeDecodeError:
            violations.append(f"unexpected binary source file: {path}")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--package", type=Path, help="Also check the portable ZIP and its JARs")
    options = parser.parse_args()
    violations = []
    check_sources(violations)
    if options.package:
        with zipfile.ZipFile(options.package) as package:
            entries = package_files(package, violations)
        print(f"Checked {entries} portable archive and JAR entries")

    if violations:
        print("\n".join(violations), file=sys.stderr)
        sys.exit(1)

    print("PUBLIC_BOUNDARY_OK")


if __name__ == "__main__":
    main()
