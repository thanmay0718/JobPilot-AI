import os
from dataclasses import dataclass


@dataclass(frozen=True)
class Settings:
    """Runtime settings for the stateless AI service."""

    service_api_key: str
    max_resume_bytes: int
    parser_version: str = "1.0.0"

    @property
    def service_key_configured(self) -> bool:
        return bool(self.service_api_key and self.service_api_key.strip())

    @classmethod
    def from_env(cls) -> "Settings":
        return cls(
            service_api_key=os.getenv("AI_SERVICE_API_KEY", "").strip(),
            max_resume_bytes=int(os.getenv("AI_SERVICE_MAX_RESUME_BYTES", str(5 * 1024 * 1024))),
        )
