"""Regression checks using synthetic in-memory archives and temporary paths."""
from io import BytesIO
from pathlib import Path
import runpy
import subprocess
import sys
import tempfile
from zipfile import ZipFile


def bundle(name, data):
    out = BytesIO()
    with ZipFile(out, "w") as archive:
        archive.writestr(name, data)
    return out.getvalue()


checker = Path(__file__).resolve().with_name("check-public-boundary.py")
package_files = runpy.run_path(str(checker))["package_files"]


def scan(data, expected_ok):
    violations = []
    with ZipFile(BytesIO(data)) as archive:
        package_files(archive, violations)
    if expected_ok:
        assert not violations, violations
    else:
        assert any("blocked package file" in v or "unexpected media" in v
                   for v in violations), violations


with tempfile.TemporaryDirectory() as temp:
    root = Path(temp)
    # A prohibited file between two ordinary tracked files must be checked separately.
    probe = root / "probe"
    probe.mkdir()
    subprocess.run(["git", "init", "--quiet"], cwd=probe, check=True)
    for name in ("a.md", "middle.res", "z.md"):
        (probe / name).write_bytes(b"fixture")
    (probe / "disguised.raw").write_bytes(b"\x89PNG")
    # Keep a null byte outside the first megabyte, plus a legitimate large text file.
    (probe / "large.raw").write_bytes(b"A" * 1_000_001 + b"\x00")
    (probe / "notes.md").write_bytes(b"a" * 1_000_001)
    subprocess.run(["git", "add", "--force", "--", "a.md", "middle.res", "z.md", "disguised.raw",
                    "large.raw", "notes.md"],
                   cwd=probe, check=True)
    result = subprocess.run([sys.executable, str(checker)], cwd=probe,
                            capture_output=True, text=True, check=False)
    assert result.returncode != 0 and "blocked tracked file: middle.res" in result.stderr, result.stderr
    assert "unexpected media, executable or save: disguised.raw" in result.stderr, result.stderr

    assert "unexpected binary source file: large.raw" in result.stderr, result.stderr
    assert "notes.md" not in result.stderr, result.stderr

    scan(bundle("ClashSaveEditor/runtime/lib/tzdb.dat", b"fixture"), True)
    scan(bundle("ClashSaveEditor/app/editor.jar", bundle("app/Main.class", b"\xca\xfe\xba\xbe")), True)
    scan(bundle("ClashSaveEditor/app/editor.jar", bundle("app/Main.class", b"llrs_fake")), False)
    scan(bundle("mcp/lib/common.jar", bundle("app/Extra.class", b"graphics")), False)
    editor = "ClashSaveEditor/app/desktop-2.0.0-example.jar"
    resource = "com/lis/clash/desktop/pl.tsv"
    scan(bundle(editor, bundle(resource, "Open\tOtwórz\n".encode())), True)
    scan(bundle(editor, bundle("com/lis/clash/desktop/unexpected.raw", b"fixture")), False)
    scan(bundle("mcp/lib/core-2.0.0.jar", bundle("data/level", b"fixture")), False)
    notice = "META-INF/clash-hd-LICENSE.txt"
    license_data = (checker.parent.parent / "core/src/main/resources" / notice).read_bytes()
    scan(bundle("mcp/lib/core-2.0.0.jar", bundle(notice, license_data)), True)
    scan(bundle("mcp/lib/core-2.0.0.jar", bundle(notice, b"fixture")), False)
    scan(bundle(editor, bundle(notice, license_data)), False)
    scan(bundle("ClashSaveEditor/runtime/bin/extra.dll", b"llrs_archive"), False)
    scan(bundle("app/renamed", b"MZ" + bytes(62)), False)
    scan(bundle("app/portrait.raw", b"\x89PNG"), False)
    scan(bundle("assets/world.bin.raw", bytes(586414)), False)
    for name in ("data/Normal.RES", "Screens/portrait.PNG", "0.Fac", "setup_clash_test.exe",
                 "gfx/units.dlx", "STRATEG/PRIOR", "terrain.data"):
        scan(bundle(name, b"fixture"), False)
    for name, data in (("app/test.dat", b"fixture"), ("renamed.raw", b"llrs_example"),
                       ("backgr1.s32", b"fixture"), ("draft.clashproj", b"fixture")):
        scan(bundle("app/editor.jar", bundle(name, data)), False)
print("PACKAGE_BOUNDARY_TESTS_OK")
