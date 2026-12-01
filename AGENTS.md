# AGENTS.md

## Project Overview
Multi-service video pipeline:
- Spring Boot backend for job state machine, RabbitMQ/Redis orchestration, and TikTok publishing
- Python worker for Douyin downloading and FFmpeg video processing

## Rules & Conventions
- Do not commit secrets, tokens, or `.env` files.
- Keep `JobStatus` transitions explicit and atomic.
- Prefer deterministic FFmpeg operations over brittle GUI automation.
- Run build/unit tests after making code changes and report any unverified items.