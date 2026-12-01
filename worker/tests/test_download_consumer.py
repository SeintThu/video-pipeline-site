import json
from types import SimpleNamespace
from unittest.mock import Mock

import pytest

from app.douyin.errors import PermanentDownloadError, TransientDownloadError
from app.worker.download_consumer import handle_download_message


@pytest.fixture
def delivery():
    return SimpleNamespace(delivery_tag=7)


def test_success_publishes_edit_message_and_acks(delivery, tmp_path):
    channel = Mock()
    downloader = Mock()
    downloader.download.return_value = tmp_path / "job/raw.mp4"

    handle_download_message(
        channel, delivery, None,
        json.dumps({"jobId": "job", "sourceUrl": "https://www.douyin.com/video/1"}).encode(),
        downloader,
    )

    channel.basic_publish.assert_called_once()
    assert channel.basic_publish.call_args.kwargs["routing_key"] == "video.edit"
    channel.basic_ack.assert_called_once_with(delivery_tag=7)


def test_transient_failure_requeues(delivery):
    channel = Mock()
    downloader = Mock()
    downloader.download.side_effect = TransientDownloadError("temporary")

    handle_download_message(
        channel, delivery, None,
        json.dumps({"jobId": "job", "sourceUrl": "https://v.douyin.com/share"}).encode(),
        downloader,
    )

    channel.basic_nack.assert_called_once_with(delivery_tag=7, requeue=True)


def test_permanent_failure_goes_to_dead_letter_queue(delivery):
    channel = Mock()
    downloader = Mock()
    downloader.download.side_effect = PermanentDownloadError("bad url")

    handle_download_message(
        channel, delivery, None,
        json.dumps({"jobId": "job", "sourceUrl": "https://v.douyin.com/share"}).encode(),
        downloader,
    )

    channel.basic_nack.assert_called_once_with(delivery_tag=7, requeue=False)
