import argparse
import io
import zipfile
from pathlib import Path, PurePosixPath
import subprocess
import sys

blocked_exact = {"clash95.c", "save-data.json", "clash.cfg", "options.cfg", "palette.data"}
blocked_prefixes = ("save/", "retail/", "reference/")
blocked_suffixes = (
    ".exe", ".dll", ".res", ".avi", ".wav", ".iso", ".img",
    ".idb", ".i64", ".id0", ".id1", ".nam", ".til", ".gpr",
    ".rep", ".dmp", ".dump", ".dat", ".fac", ".clashproj", ".recovery", ".s32", ".gfx", ".pcx",
    ".pal", ".map", ".mab", ".mp3", ".ogg", ".mid", ".midi", ".flac", ".mp4",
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
game_headers = (b"llrs", b"\\x89PNG", b"RIFF", b"GIF8")


def prohibited(path):
    name = PurePosixPath(path).name
    return (name in blocked_exact or path.startswith(blocked_prefixes)
            or path.endswith(blocked_suffixes) or ".7z." in name
            or name.startswith("setup_clash_"))


def package_files(archive, violations, parent=""):
    count = 0
    for entry in archive.infolist():
        if entry.is_dir():
            continue
        count += 1
        path = entry.filename.replace("\\", "/").lower()
        label = f"{parent}{entry.filename}"
        if path.startswith("/") or ".." in PurePosixPath(path).parts:
            violations.append(f"unexpected package path: {label}")
            continue
        if not parent and (path in package_exceptions or (
                path.startswith("clashsaveeditor/runtime/bin/") and path.endswith(".dll"))):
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
        elif not path.endswith(".class"):
            with archive.open(entry) as stream:
                if stream.read(4) in game_headers:
                    violations.append(f"unexpected media or game archive: {label}")
    return count


def check_sources(violations):
    tracked = subprocess.check_output(["git", "ls-files", "-z"]).decode().split("\\0")
    for raw in tracked:
        if not raw:
            continue
        path = raw.replace("\\", "/")
        lower = path.lower()
        # The documentation preview uses synthetic bytes and editor-drawn markers.
        if path in {"docs/images/studio-workspace.png", "gradle/wrapper/gradle-wrapper.jar"}:
            continue
        if prohibited(lower) or lower.endswith(".jar"):
            violations.append(f"blocked tracked file: {path}")
            continue
        file = Path(raw)
        if path == "tools/check-public-boundary.py" or not file.is_file():
            continue
        with file.open("rb") as stream:
            if stream.read(4) in game_headers:
                violations.append(f"unexpected media or game archive: {path}")
                continue
        if file.stat().st_size > 1_000_000:
            continue
        try:
            text = file.read_text(encoding="utf-8")
        except UnicodeDecodeError:
            continue
        for marker in blocked_text:
            if marker in text:
                violations.append(f"blocked provenance marker {marker!r}: {path}")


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
