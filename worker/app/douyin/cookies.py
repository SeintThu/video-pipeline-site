from pathlib import Path


class CookieProvider:
    def __init__(self, path: str | Path) -> None:
        self.path = Path(path)
        self._signature: tuple[int, int] | None = None
        self._cookies: str | None = None

    def get(self) -> str | None:
        try:
            stat = self.path.stat()
        except FileNotFoundError:
            self._signature = None
            self._cookies = None
            return None
        signature = (stat.st_mtime_ns, stat.st_size)
        if signature != self._signature:
            self._cookies = self.path.read_text(encoding="utf-8").strip() or None
            self._signature = signature
        return self._cookies
