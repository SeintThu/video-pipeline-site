from pathlib import Path
from unittest.mock import patch

from app.ffmpeg.edit import build_edit_command, edit_video


def test_command_mirrors_and_frames_video_to_vertical_1080x1920():
    command = build_edit_command("raw.mp4", "final.mp4")

    assert command[:5] == ["ffmpeg", "-nostdin", "-y", "-i", "raw.mp4"]
    assert command[command.index("-vf") + 1] == (
        "hflip,scale=1080:1920:force_original_aspect_ratio=increase,crop=1080:1920"
    )
    assert command[-1] == "final.mp4"


def test_edit_video_atomically_moves_successful_output(tmp_path: Path):
    source = tmp_path / "raw.mp4"
    source.touch()
    destination = tmp_path / "final.mp4"

    def fake_run(command, check):
        Path(command[-1]).write_bytes(b"final-video")

    with patch("app.ffmpeg.edit.subprocess.run", side_effect=fake_run) as run:
        result = edit_video(source, destination)

    assert result == destination
    assert destination.read_bytes() == b"final-video"
    run.assert_called_once()
    assert not (tmp_path / "final.part.mp4").exists()
