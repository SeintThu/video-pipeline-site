import subprocess
from pathlib import Path


def convert_video(source: str | Path, destination: str | Path) -> None:
    """Convert a video to H.264/AAC MP4 using FFmpeg."""
    subprocess.run(
        [
            "ffmpeg", "-nostdin", "-y", "-i", str(source), "-c:v", "libx264",
            "-c:a", "aac", "-movflags", "+faststart", str(destination),
        ],
        check=True,
    )
