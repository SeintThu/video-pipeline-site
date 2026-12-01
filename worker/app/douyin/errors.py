class DownloadError(Exception):
    """Base class for expected downloader failures."""


class TransientDownloadError(DownloadError):
    """A temporary network or upstream failure that should be retried."""


class PermanentDownloadError(DownloadError):
    """An invalid URL or unrecoverable upstream response."""
