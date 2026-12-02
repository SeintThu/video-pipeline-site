import html
import json
import re
import subprocess
from pathlib import Path
from urllib.parse import unquote, urlparse

import httpx

from app.douyin.cookies import CookieProvider
from app.douyin.errors import PermanentDownloadError, TransientDownloadError

DOUYIN_HOSTS = {
    "douyin.com",
    "www.douyin.com",
    "v.douyin.com",
    "iesdouyin.com",
    "www.iesdouyin.com",
}
CDN_VIDEO_HOST_SUFFIXES = (
    "douyinvod.com",
    "iesdouyin.com",
    "douyin.com",
    "snssdk.com",
    "bytecdn.cn",
    "byteimg.com",
    "zjcdn.com",
)
URL_PATTERN = re.compile(r"https?://[^\s<>\"']+", re.IGNORECASE)
VIDEO_ID_PATTERN = re.compile(r"/(?:video|share/video)/(\d+)")
ROUTER_DATA_PATTERN = re.compile(
    r"window\._ROUTER_DATA\s*=\s*(\{.*?\})\s*</script>",
    re.DOTALL,
)
DIRECT_VIDEO_URL_PATTERN = re.compile(
    r"https?://[^\"'\s<>\\]+?(?:\.mp4|/aweme/v1/play/|/playwm/)[^\"'\s<>\\]*",
    re.IGNORECASE,
)
REDIRECT_STATUSES = {301, 302, 303, 307, 308}
DEFAULT_USER_AGENT = (
    "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) "
    "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1"
)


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
            if parsed.scheme not in {"http", "https"}:
                raise PermanentDownloadError("URL is not a supported Douyin share or video URL")

            if self._is_direct_media_url(current):
                return current

            if not self._allowed_host(parsed.hostname):
                raise PermanentDownloadError("URL is not a supported Douyin share or video URL")

            if parsed.path.rstrip("/") in {"/jingxuan", "/discover", "/search"}:
                raise PermanentDownloadError("Submit a direct Douyin video or share URL, not a discovery page")

            video_match = VIDEO_ID_PATTERN.search(parsed.path)
            if video_match:
                video_id = video_match.group(1)
                page_url = (
                    current
                    if "iesdouyin.com" in (parsed.hostname or "")
                    else f"https://www.iesdouyin.com/share/video/{video_id}/"
                )
                page_html = self._fetch_text(page_url, referer=current)
                extracted = self._extract_stream_url_from_html(page_html)
                if extracted:
                    return extracted
                raise PermanentDownloadError("Could not extract video stream URL from Douyin page")

            response = self._get(current)
            if response.status_code in REDIRECT_STATUSES:
                location = response.headers.get("location")
                if not location:
                    raise PermanentDownloadError("Douyin share URL returned a redirect without a location")
                current = str(response.url.join(location))
                continue

            extracted = self._extract_stream_url_from_html(response.text)
            if extracted:
                return extracted

            match = URL_PATTERN.search(response.text)
            if not match:
                raise PermanentDownloadError("Could not find a video URL in Douyin share response")
            current = match.group(0).rstrip(".,，。\"'")

        raise PermanentDownloadError("Too many redirects while resolving Douyin share URL")

    def download(self, job_id: str | int, share_url: str) -> Path:
        destination = self.storage_dir / str(job_id) / "raw.mp4"
        destination.parent.mkdir(parents=True, exist_ok=True)
        temporary = destination.with_suffix(".mp4.part")
        try:
            self._download_with_ytdlp(share_url, temporary)
            if temporary.stat().st_size == 0:
                raise PermanentDownloadError("Douyin returned an empty video")
            with temporary.open("rb") as video_file:
                header = video_file.read(12)
            if len(header) < 8 or header[4:8] != b"ftyp":
                raise PermanentDownloadError("Douyin response is not a valid MP4 video")
            temporary.replace(destination)
            return destination
        finally:
            temporary.unlink(missing_ok=True)

    def _download_with_ytdlp(self, share_url: str, destination: Path) -> None:
        command = [
            "yt-dlp",
            "--no-warnings",
            "--no-playlist",
            "--format", "best[ext=mp4]/best",
            "--output", str(destination),
        ]
        cookie_file = self.cookie_provider.path
        cookie = self.cookie_provider.get()
        if not cookie:
            raise PermanentDownloadError(
                f"Douyin requires fresh cookies; configure {cookie_file} and restart the worker"
            )
        if cookie.lstrip().startswith(("# Netscape HTTP Cookie File", "# HTTP Cookie File")):
            command.extend(["--cookies", str(cookie_file)])
        else:
            command.extend(["--add-headers", f"Cookie:{cookie}"])
        command.append(share_url)
        try:
            subprocess.run(command, check=True, capture_output=True, text=True, timeout=self.timeout)
        except subprocess.TimeoutExpired as error:
            raise TransientDownloadError("Timed out downloading Douyin video") from error
        except FileNotFoundError as error:
            raise PermanentDownloadError("yt-dlp is not installed in the worker image") from error
        except subprocess.CalledProcessError as error:
            details = (error.stderr or "").strip().splitlines()
            detail = details[-1] if details else "yt-dlp could not download this Douyin URL"
            raise PermanentDownloadError(detail[:500]) from error

    def _get(self, url: str, referer: str | None = None) -> httpx.Response:
        headers = self._headers()
        if referer:
            headers["Referer"] = referer
        try:
            response = self.client.get(url, headers=headers)
        except httpx.TimeoutException as error:
            raise TransientDownloadError("Timed out resolving Douyin share URL") from error
        except httpx.TransportError as error:
            raise TransientDownloadError("Network error resolving Douyin share URL") from error

        if response.status_code in REDIRECT_STATUSES:
            return response
        if response.status_code >= 500 or response.status_code == 429:
            raise TransientDownloadError(f"Douyin share resolution returned HTTP {response.status_code}")
        if response.status_code >= 400:
            raise PermanentDownloadError(f"Douyin share resolution returned HTTP {response.status_code}")
        return response

    def _fetch_text(self, url: str, referer: str | None = None) -> str:
        current = url
        for _ in range(5):
            response = self._get(current, referer=referer)
            if response.status_code in REDIRECT_STATUSES:
                location = response.headers.get("location")
                if not location:
                    raise PermanentDownloadError("Douyin page returned a redirect without a location")
                current = str(response.url.join(location))
                continue
            return response.text
        raise PermanentDownloadError("Too many redirects while fetching Douyin video page")

    def _extract_stream_url_from_html(self, raw_html: str) -> str | None:
        if not raw_html:
            return None

        unescaped = html.unescape(raw_html)
        router_match = ROUTER_DATA_PATTERN.search(unescaped)
        if router_match:
            try:
                router_data = json.loads(router_match.group(1))
                found = self._find_play_url_in_obj(router_data)
                if found:
                    return self._normalize_media_url(found)
            except json.JSONDecodeError:
                pass

        direct_match = DIRECT_VIDEO_URL_PATTERN.search(unescaped)
        if direct_match:
            return self._normalize_media_url(direct_match.group(0))

        return None

    def _find_play_url_in_obj(self, node: object) -> str | None:
        if isinstance(node, dict):
            play_addr = node.get("play_addr")
            if isinstance(play_addr, dict):
                url_list = play_addr.get("url_list")
                if isinstance(url_list, list):
                    for candidate in url_list:
                        if isinstance(candidate, str) and candidate.startswith("http"):
                            return candidate
            for value in node.values():
                found = self._find_play_url_in_obj(value)
                if found:
                    return found
        elif isinstance(node, list):
            for item in node:
                found = self._find_play_url_in_obj(item)
                if found:
                    return found
        return None

    @staticmethod
    def _normalize_media_url(raw_url: str) -> str:
        cleaned = raw_url.strip().rstrip(".,，。\"'\\")
        cleaned = cleaned.replace("\\u002F", "/").replace("\\/", "/")
        cleaned = unquote(cleaned)
        if "/playwm/" in cleaned:
            cleaned = cleaned.replace("/playwm/", "/play/")
        return cleaned

    @staticmethod
    def _is_direct_media_url(url: str) -> bool:
        parsed = urlparse(url)
        host = (parsed.hostname or "").lower()
        path = parsed.path.lower()
        if path.endswith(".mp4") or "/aweme/v1/play/" in path or "/play/" in path or "/playwm/" in path:
            return any(host == suffix or host.endswith("." + suffix) for suffix in CDN_VIDEO_HOST_SUFFIXES)
        return False

    def _headers(self) -> dict[str, str]:
        headers = {
            "User-Agent": DEFAULT_USER_AGENT,
            "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language": "zh-CN,zh;q=0.9,en;q=0.8",
        }
        cookie = self.cookie_provider.get()
        if cookie:
            headers["Cookie"] = cookie
        return headers

    @staticmethod
    def _allowed_host(hostname: str | None) -> bool:
        if hostname is None:
            return False
        host = hostname.lower()
        return any(host == allowed or host.endswith("." + allowed) for allowed in DOUYIN_HOSTS)
