import os
from dataclasses import dataclass


@dataclass(frozen=True)
class Settings:
    """Runtime settings for the stateless AI service."""

    service_api_key: str
    max_resume_bytes: int
    parser_version: str = "1.0.0"

    @classmethod
    def from_env(cls) -> "Settings":
        return cls(
            service_api_key=os.getenv("AI_SERVICE_API_KEY", ""),
            max_resume_bytes=int(os.getenv("AI_SERVICE_MAX_RESUME_BYTES", str(5 * 1024 * 1024))),
        )
