"""Regression checks using synthetic in-memory archives and temporary paths."""
from io import BytesIO
from pathlib import Path
import subprocess
import sys
import tempfile
from zipfile import ZipFile


def bundle(name, data):
    out = BytesIO()
    with ZipFile(out, "w") as archive:
        archive.writestr(name, data)
    return out.getvalue()


def scan(folder, data, expected_ok):
    path = folder / "test.zip"
    path.write_bytes(data)
    result = subprocess.run(
        [sys.executable, str(Path(__file__).with_name("check-public-boundary.py")),
         "--package", str(path)], capture_output=True, text=True, check=False,
    )
    if expected_ok:
        assert result.returncode == 0, result.stderr
    else:
        assert result.returncode != 0 and ("blocked package file" in result.stderr or
                "unexpected media" in result.stderr), result.stderr


with tempfile.TemporaryDirectory() as temp:
    root = Path(temp)
    scan(root, bundle("ClashSaveEditor/runtime/lib/tzdb.dat", b"fixture"), True)
    scan(root, bundle("ClashSaveEditor/app/editor.jar", bundle("app/Main.class", b"fixture")), True)
    for name in ("data/Normal.RES", "Screens/portrait.PNG", "0.Fac", "setup_clash_test.exe"):
        scan(root, bundle(name, b"fixture"), False)
    for name, data in (("app/test.dat", b"fixture"), ("renamed.raw", b"llrs_example"),
                       ("backgr1.s32", b"fixture"), ("draft.clashproj", b"fixture")):
        scan(root, bundle("app/editor.jar", bundle(name, data)), False)
print("PACKAGE_BOUNDARY_TESTS_OK")
