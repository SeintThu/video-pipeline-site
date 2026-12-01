import json
import subprocess
from pathlib import Path
from typing import Any


def probe_media(path: str | Path) -> dict[str, Any]:
    """Return ffprobe metadata for a media file. Requires ffprobe on PATH."""
    result = subprocess.run(
        ["ffprobe", "-v", "error", "-show_format", "-show_streams", "-of", "json", str(path)],
        check=True,
        capture_output=True,
        text=True,
    )
    return json.loads(result.stdout)
