from enum import StrEnum


class JobStatus(StrEnum):
    PENDING = "PENDING"
    DOWNLOADING = "DOWNLOADING"
    EDITING = "EDITING"
    UPLOADING = "UPLOADING"
    FAILED = "FAILED"


TRANSITIONS = {
    JobStatus.PENDING: {JobStatus.DOWNLOADING, JobStatus.FAILED},
    JobStatus.DOWNLOADING: {JobStatus.EDITING, JobStatus.FAILED},
    JobStatus.EDITING: {JobStatus.UPLOADING, JobStatus.FAILED},
    JobStatus.UPLOADING: {JobStatus.FAILED},
    JobStatus.FAILED: set(),
}


def transition_status(status: JobStatus | str, target: JobStatus) -> JobStatus:
    current = JobStatus(status)
    if target not in TRANSITIONS[current]:
        raise ValueError(f"Invalid job status transition: {current} -> {target}")
    return target
