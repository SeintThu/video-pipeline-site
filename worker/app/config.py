from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    rabbitmq_url: str = "amqp://guest:guest@localhost:5672/"
    redis_url: str = "redis://localhost:6379/0"
    work_dir: str = "./work"
    pipeline_storage_dir: str = "/data/pipeline"
    douyin_cookie_file: str = "./config/douyin-cookies.txt"
    download_timeout_seconds: float = 30.0


settings = Settings()
