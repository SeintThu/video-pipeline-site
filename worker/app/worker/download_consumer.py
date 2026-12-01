import json
import logging
from typing import Any

import pika

from app.douyin.downloader import DouyinDownloader
from app.douyin.errors import PermanentDownloadError, TransientDownloadError

logger = logging.getLogger(__name__)
VIDEO_EXCHANGE = "video.exchange"
DOWNLOAD_QUEUE = "video.download"


def handle_download_message(
    channel: Any,
    method: Any,
    properties: Any,
    body: bytes,
    downloader: DouyinDownloader,
) -> None:
    delivery_tag = method.delivery_tag
    try:
        message = json.loads(body)
        job_id = message["jobId"]
        source_url = message["sourceUrl"]
        if isinstance(job_id, bool) or not isinstance(job_id, (str, int)) or not str(job_id).strip():
            raise PermanentDownloadError("Message jobId must be a non-empty string or integer")
        if not isinstance(source_url, str) or not source_url.strip():
            raise PermanentDownloadError("Message sourceUrl must be a non-empty URL")
        raw_path = downloader.download(job_id, source_url)
        channel.basic_publish(
            exchange=VIDEO_EXCHANGE,
            routing_key="video.edit",
            body=json.dumps({"jobId": job_id, "sourceUrl": source_url, "rawPath": str(raw_path)}),
            properties=pika.BasicProperties(delivery_mode=2, content_type="application/json"),
        )
        channel.basic_ack(delivery_tag=delivery_tag)
    except TransientDownloadError:
        logger.exception("Transient failure downloading video")
        channel.basic_nack(delivery_tag=delivery_tag, requeue=True)
    except (PermanentDownloadError, KeyError, TypeError, ValueError, json.JSONDecodeError):
        logger.exception("Permanent failure processing video download message")
        channel.basic_nack(delivery_tag=delivery_tag, requeue=False)


def run_consumer(rabbitmq_url: str, downloader: DouyinDownloader) -> None:
    connection = pika.BlockingConnection(pika.URLParameters(rabbitmq_url))
    channel = connection.channel()
    channel.exchange_declare(exchange=VIDEO_EXCHANGE, exchange_type="direct", durable=True)
    channel.exchange_declare(exchange="video.dlx", exchange_type="direct", durable=True)
    channel.queue_declare(
        queue=DOWNLOAD_QUEUE,
        durable=True,
        arguments={"x-dead-letter-exchange": "video.dlx", "x-dead-letter-routing-key": DOWNLOAD_QUEUE},
    )
    channel.queue_declare(queue=f"{DOWNLOAD_QUEUE}.dlq", durable=True)
    channel.queue_bind(queue=DOWNLOAD_QUEUE, exchange=VIDEO_EXCHANGE, routing_key=DOWNLOAD_QUEUE)
    channel.queue_bind(queue=f"{DOWNLOAD_QUEUE}.dlq", exchange="video.dlx", routing_key=DOWNLOAD_QUEUE)
    channel.basic_qos(prefetch_count=1)
    channel.basic_consume(
        queue=DOWNLOAD_QUEUE,
        on_message_callback=lambda ch, method, properties, body: handle_download_message(
            ch, method, properties, body, downloader
        ),
    )
    logger.info("Consuming %s messages", DOWNLOAD_QUEUE)
    channel.start_consuming()
