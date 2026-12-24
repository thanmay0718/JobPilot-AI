import hmac
from fastapi import Depends, Header, HTTPException, status

from app.config import Settings


def get_settings() -> Settings:
    return Settings.from_env()


def verify_service_key(
    x_service_key: str | None = Header(default=None, alias="X-Service-Key"),
    settings: Settings = Depends(get_settings),
) -> None:
    """Enforce internal service-to-service authentication using constant-time comparison."""
    expected = settings.service_api_key
    if not expected:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail={"errorCode": "SERVICE_KEY_NOT_CONFIGURED", "message": "Internal service key is not configured."},
        )
    if not x_service_key:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail={"errorCode": "MISSING_SERVICE_KEY", "message": "Missing X-Service-Key header."},
        )
    if not hmac.compare_digest(x_service_key, expected):
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail={"errorCode": "INVALID_SERVICE_KEY", "message": "Invalid X-Service-Key header."},
        )
