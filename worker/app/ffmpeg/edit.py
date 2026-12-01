import subprocess
from pathlib import Path


def build_edit_command(source: str | Path, destination: str | Path) -> list[str]:
    return [
        "ffmpeg", "-nostdin", "-y", "-i", str(source),
        "-vf", "hflip,scale=1080:1920:force_original_aspect_ratio=increase,crop=1080:1920",
        "-c:v", "libx264", "-preset", "medium", "-crf", "20",
        "-c:a", "aac", "-movflags", "+faststart", str(destination),
    ]


def edit_video(source: str | Path, destination: str | Path) -> Path:
    source_path = Path(source)
    destination_path = Path(destination)
    destination_path.parent.mkdir(parents=True, exist_ok=True)
    temporary_path = destination_path.with_name(destination_path.stem + ".part" + destination_path.suffix)
    try:
        subprocess.run(build_edit_command(source_path, temporary_path), check=True)
        if not temporary_path.exists() or temporary_path.stat().st_size == 0:
            raise RuntimeError("FFmpeg completed without producing output")
        temporary_path.replace(destination_path)
        return destination_path
    finally:
        temporary_path.unlink(missing_ok=True)
