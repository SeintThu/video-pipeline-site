from pathlib import Path

import httpx
import pytest

from app.douyin.cookies import CookieProvider
from app.douyin.downloader import DouyinDownloader
from app.douyin.errors import PermanentDownloadError, TransientDownloadError


def make_client(handler):
    return httpx.Client(transport=httpx.MockTransport(handler), follow_redirects=False)


def test_resolves_share_redirect_and_downloads_video(tmp_path: Path):
    requests = []

    def handler(request):
        requests.append(request)
        if request.url.path == "/share":
            return httpx.Response(302, headers={"Location": "https://www.douyin.com/video/123"})
        if request.url.path == "/video/123":
            return httpx.Response(200, content=b"video-bytes")
        raise AssertionError(request.url)

    downloader = DouyinDownloader(tmp_path, CookieProvider(tmp_path / "cookies"), client=make_client(handler))

    path = downloader.download("job-1", "https://v.douyin.com/share")

    assert path == tmp_path / "job-1" / "raw.mp4"
    assert path.read_bytes() == b"video-bytes"
    assert len(requests) == 2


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
