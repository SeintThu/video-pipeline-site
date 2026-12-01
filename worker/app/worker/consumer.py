import logging

from app.config import settings
from app.douyin.cookies import CookieProvider
from app.douyin.downloader import DouyinDownloader
from app.worker.download_consumer import run_consumer as run_download_consumer
from app.worker.edit_consumer import run_consumer as run_edit_consumer

logging.basicConfig(level=logging.INFO)


def main() -> None:
    downloader = DouyinDownloader(
        storage_dir=settings.pipeline_storage_dir,
        cookie_provider=CookieProvider(settings.douyin_cookie_file),
        timeout=settings.download_timeout_seconds,
    )
    import threading

    edit_thread = threading.Thread(
        target=run_edit_consumer,
        args=(settings.rabbitmq_url, settings.pipeline_storage_dir),
        daemon=True,
        name="video-edit-consumer",
    )
    edit_thread.start()
    run_download_consumer(settings.rabbitmq_url, downloader)


if __name__ == "__main__":
    main()
