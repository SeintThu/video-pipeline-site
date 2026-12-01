import re
from pathlib import Path
from urllib.parse import urlparse

import httpx

from app.douyin.cookies import CookieProvider
from app.douyin.errors import PermanentDownloadError, TransientDownloadError

DOUYIN_HOSTS = {"douyin.com", "www.douyin.com", "v.douyin.com", "iesdouyin.com", "www.iesdouyin.com"}
URL_PATTERN = re.compile(r"https?://[^\s<>\"']+", re.IGNORECASE)
VIDEO_PATTERN = re.compile(r"/video/(\d+)")
REDIRECT_STATUSES = {301, 302, 303, 307, 308}


class DouyinDownloader:
    def __init__(
        self,
        storage_dir: str | Path,
        cookie_provider: CookieProvider,
        timeout: float = 30.0,
        client: httpx.Client | None = None,
    ) -> None:
        self.storage_dir = Path(storage_dir)
        self.cookie_provider = cookie_provider
        self.timeout = timeout
        self.client = client or httpx.Client(follow_redirects=False, timeout=timeout)

    def resolve_video_url(self, share_url: str) -> str:
        current = share_url.strip().rstrip(".,，。")
        for _ in range(10):
            parsed = urlparse(current)
            if parsed.scheme not in {"http", "https"} or not self._allowed_host(parsed.hostname):
                raise PermanentDownloadError("URL is not a supported Douyin share or video URL")
            if VIDEO_PATTERN.search(parsed.path):
                return current
            try:
                response = self.client.get(current, headers=self._headers())
            except httpx.TimeoutException as error:
                raise TransientDownloadError("Timed out resolving Douyin share URL") from error
            except httpx.TransportError as error:
                raise TransientDownloadError("Network error resolving Douyin share URL") from error
            if response.status_code in REDIRECT_STATUSES:
                location = response.headers.get("location")
                if not location:
                    raise PermanentDownloadError("Douyin share URL returned a redirect without a location")
                current = str(response.url.join(location))
                continue
            if response.status_code >= 500 or response.status_code == 429:
                raise TransientDownloadError(f"Douyin share resolution returned HTTP {response.status_code}")
            if response.status_code >= 400:
                raise PermanentDownloadError(f"Douyin share resolution returned HTTP {response.status_code}")
            match = URL_PATTERN.search(response.text)
            if not match:
                raise PermanentDownloadError("Could not find a video URL in Douyin share response")
            current = match.group(0).rstrip(".,，。")
        raise PermanentDownloadError("Too many redirects while resolving Douyin share URL")

    def download(self, job_id: str | int, share_url: str) -> Path:
        video_url = self.resolve_video_url(share_url)
        destination = self.storage_dir / str(job_id) / "raw.mp4"
        destination.parent.mkdir(parents=True, exist_ok=True)
        temporary = destination.with_suffix(".mp4.part")
        headers = self._headers()
        headers["Referer"] = video_url
        try:
            with self.client.stream("GET", video_url, headers=headers, follow_redirects=True) as response:
                if response.status_code >= 500 or response.status_code == 429:
                    raise TransientDownloadError(f"Douyin video download returned HTTP {response.status_code}")
                if response.status_code >= 400:
                    raise PermanentDownloadError(f"Douyin video download returned HTTP {response.status_code}")
                with temporary.open("wb") as output:
                    for chunk in response.iter_bytes():
                        output.write(chunk)
            if temporary.stat().st_size == 0:
                raise PermanentDownloadError("Douyin returned an empty video")
            temporary.replace(destination)
            return destination
        except httpx.TimeoutException as error:
            raise TransientDownloadError("Timed out downloading Douyin video") from error
        except httpx.TransportError as error:
            raise TransientDownloadError("Network error downloading Douyin video") from error
        finally:
            temporary.unlink(missing_ok=True)

    def _headers(self) -> dict[str, str]:
        headers = {"User-Agent": "Mozilla/5.0 (compatible; VideoPipeline/1.0)"}
        cookie = self.cookie_provider.get()
        if cookie:
            headers["Cookie"] = cookie
        return headers

    @staticmethod
    def _allowed_host(hostname: str | None) -> bool:
        if hostname is None:
            return False
        return any(hostname == host or hostname.endswith("." + host) for host in DOUYIN_HOSTS)
