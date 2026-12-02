from pathlib import Path

import httpx
import pytest
from unittest.mock import patch

from app.douyin.cookies import CookieProvider
from app.douyin.downloader import DouyinDownloader
from app.douyin.errors import PermanentDownloadError, TransientDownloadError


def make_client(handler):
    return httpx.Client(transport=httpx.MockTransport(handler), follow_redirects=False)


def mp4_bytes():
    return b"\x00\x00\x00\x18ftypisom\x00\x00\x02\x00"


def test_downloads_valid_mp4_from_ytdlp(tmp_path: Path):
    downloader = DouyinDownloader(tmp_path, CookieProvider(tmp_path / "cookies"))

    with patch.object(DouyinDownloader, "_download_with_ytdlp", side_effect=lambda url, path: path.write_bytes(mp4_bytes())):
        path = downloader.download("job-1", "https://v.douyin.com/share")

    assert path == tmp_path / "job-1" / "raw.mp4"
    assert path.read_bytes() == mp4_bytes()


def test_rejects_invalid_mp4_response(tmp_path: Path):
    downloader = DouyinDownloader(tmp_path, CookieProvider(tmp_path / "cookies"))

    with patch.object(DouyinDownloader, "_download_with_ytdlp", side_effect=lambda url, path: path.write_bytes(b"not a video")):
        with pytest.raises(PermanentDownloadError, match="not a valid MP4"):
            downloader.download("job-1", "https://v.douyin.com/share")


def test_rejects_discovery_page_url(tmp_path: Path):
    downloader = DouyinDownloader(tmp_path, CookieProvider(tmp_path / "cookies"))

    with pytest.raises(PermanentDownloadError, match="discovery page"):
        downloader.resolve_video_url("https://www.douyin.com/jingxuan?modal_id=123")


def test_cookie_provider_hot_reloads_file(tmp_path: Path):
    cookie_file = tmp_path / "cookies"
    cookie_file.write_text("session=one", encoding="utf-8")
    provider = CookieProvider(cookie_file)
    assert provider.get() == "session=one"
    cookie_file.write_text("session=two-longer", encoding="utf-8")
    assert provider.get() == "session=two-longer"


def test_temporary_upstream_error_is_retryable(tmp_path: Path):
    def handler(request):
        return httpx.Response(503)

    downloader = DouyinDownloader(tmp_path, CookieProvider(tmp_path / "cookies"), client=make_client(handler))

    with pytest.raises(TransientDownloadError):
        downloader.resolve_video_url("https://v.douyin.com/share")


def test_invalid_host_is_permanent(tmp_path: Path):
    downloader = DouyinDownloader(tmp_path, CookieProvider(tmp_path / "cookies"), client=make_client(lambda _: None))

    with pytest.raises(PermanentDownloadError):
        downloader.resolve_video_url("https://example.com/video/123")
