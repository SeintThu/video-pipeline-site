import json
import logging
from pathlib import Path
from typing import Any, Callable

import pika

from app.douyin.errors import PermanentDownloadError, TransientDownloadError
from app.ffmpeg.edit import edit_video
from app.worker.job_status import JobStatus, transition_status

logger = logging.getLogger(__name__)
VIDEO_EXCHANGE = "video.exchange"
EDIT_QUEUE = "video.edit"


def handle_edit_message(
    channel: Any,
    method: Any,
    properties: Any,
    body: bytes,
    storage_dir: str | Path,
    editor: Callable[[str | Path, str | Path], Path] = edit_video,
) -> None:
    delivery_tag = method.delivery_tag
    try:
        message = json.loads(body)
        job_id = message["jobId"]
        if isinstance(job_id, bool) or not isinstance(job_id, (str, int)) or not str(job_id).strip():
            raise PermanentDownloadError("Message jobId must be a non-empty string or integer")
        source_path = Path(storage_dir) / str(job_id) / "raw.mp4"
        destination_path = Path(storage_dir) / str(job_id) / "final.mp4"
        if not source_path.is_file():
            raise PermanentDownloadError(f"Raw video does not exist: {source_path}")
        status = transition_status(message.get("status", JobStatus.EDITING), JobStatus.UPLOADING)
        try:
            final_path = editor(source_path, destination_path)
        except (OSError, subprocess.SubprocessError) as error:
            raise TransientDownloadError("FFmpeg edit failed") from error
        if not Path(final_path).is_file() or Path(final_path).stat().st_size == 0:
            raise TransientDownloadError("FFmpeg did not produce final video")
        upload_message = {
            **message,
            "status": status.value,
            "rawPath": str(source_path),
            "finalPath": str(final_path),
        }
        channel.basic_publish(
            exchange=VIDEO_EXCHANGE,
            routing_key="q.video.upload",
            body=json.dumps(upload_message),
            properties=pika.BasicProperties(delivery_mode=2, content_type="application/json"),
        )
        channel.basic_ack(delivery_tag=delivery_tag)
    except TransientDownloadError:
        logger.exception("Transient failure editing video")
        channel.basic_nack(delivery_tag=delivery_tag, requeue=True)
    except (PermanentDownloadError, KeyError, TypeError, ValueError, json.JSONDecodeError):
        logger.exception("Permanent failure processing video edit message")
        channel.basic_nack(delivery_tag=delivery_tag, requeue=False)


def run_consumer(rabbitmq_url: str, storage_dir: str | Path) -> None:
    connection = pika.BlockingConnection(pika.URLParameters(rabbitmq_url))
    channel = connection.channel()
    channel.exchange_declare(exchange=VIDEO_EXCHANGE, exchange_type="direct", durable=True)
    channel.exchange_declare(exchange="video.dlx", exchange_type="direct", durable=True)
    channel.queue_declare(
        queue=EDIT_QUEUE,
        durable=True,
        arguments={"x-dead-letter-exchange": "video.dlx", "x-dead-letter-routing-key": EDIT_QUEUE},
    )
    channel.queue_declare(queue=f"{EDIT_QUEUE}.dlq", durable=True)
    channel.queue_bind(queue=EDIT_QUEUE, exchange=VIDEO_EXCHANGE, routing_key=EDIT_QUEUE)
    channel.queue_bind(queue=f"{EDIT_QUEUE}.dlq", exchange="video.dlx", routing_key=EDIT_QUEUE)
    channel.basic_qos(prefetch_count=1)
    channel.basic_consume(
        queue=EDIT_QUEUE,
        on_message_callback=lambda ch, method, properties, body: handle_edit_message(
            ch, method, properties, body, storage_dir
        ),
    )
    logger.info("Consuming %s messages", EDIT_QUEUE)
    channel.start_consuming()


import subprocess
