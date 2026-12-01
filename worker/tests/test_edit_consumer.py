import json
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import Mock

import pytest

from app.douyin.errors import TransientDownloadError
from app.worker.edit_consumer import handle_edit_message
from app.worker.job_status import JobStatus, transition_status


def test_status_transition_from_editing_to_uploading():
    assert transition_status(JobStatus.EDITING, JobStatus.UPLOADING) == JobStatus.UPLOADING


def test_rejects_invalid_status_transition():
    with pytest.raises(ValueError, match="Invalid job status transition"):
        transition_status(JobStatus.PENDING, JobStatus.UPLOADING)


def test_edit_publishes_upload_message_and_acks(tmp_path: Path):
    job_dir = tmp_path / "job-1"
    job_dir.mkdir()
    (job_dir / "raw.mp4").write_bytes(b"raw")
    final_path = job_dir / "final.mp4"
    final_path.write_bytes(b"final")
    channel = Mock()
    method = SimpleNamespace(delivery_tag=9)
    editor = Mock(return_value=final_path)

    handle_edit_message(
        channel, method, None,
        json.dumps({"jobId": "job-1", "status": "EDITING"}).encode(),
        tmp_path, editor,
    )

    channel.basic_publish.assert_called_once()
    publish_args = channel.basic_publish.call_args.kwargs
    assert publish_args["exchange"] == "video.exchange"
    assert publish_args["routing_key"] == "video.upload"
    published = json.loads(publish_args["body"])
    assert published["status"] == "UPLOADING"
    assert published["finalPath"] == str(final_path)
    channel.basic_ack.assert_called_once_with(delivery_tag=9)


def test_edit_failure_requeues_for_retry(tmp_path: Path):
    job_dir = tmp_path / "job-1"
    job_dir.mkdir()
    (job_dir / "raw.mp4").write_bytes(b"raw")
    channel = Mock()
    method = SimpleNamespace(delivery_tag=10)
    editor = Mock(side_effect=TransientDownloadError("ffmpeg failed"))

    handle_edit_message(
        channel, method, None,
        json.dumps({"jobId": "job-1"}).encode(),
        tmp_path, editor,
    )

    channel.basic_nack.assert_called_once_with(delivery_tag=10, requeue=True)
