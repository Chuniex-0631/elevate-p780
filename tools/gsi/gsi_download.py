"""Publish a downloaded archive only after length and ZIP checks."""
from pathlib import Path
from tempfile import NamedTemporaryFile
from urllib.request import urlopen
from zipfile import ZipFile
import shutil


def download(url, target):
    dest = Path(target)
    dest.parent.mkdir(parents=True, exist_ok=True)
    with urlopen(url, timeout=60) as response:
        size = int(response.headers.get('Content-Length', 0))
        tmp = NamedTemporaryFile(dir=dest.parent, delete=False)
        path = Path(tmp.name)
        try:
            with tmp:
                shutil.copyfileobj(response, tmp, 1024 * 1024)
            if size and path.stat().st_size != size:
                raise ValueError('Incomplete download')
            with ZipFile(path) as archive:
                if not archive.namelist() or archive.testzip() is not None:
                    raise ValueError('Archive integrity check failed')
            path.replace(dest)
        finally:
            path.unlink(missing_ok=True)
    print('Saved', dest)
