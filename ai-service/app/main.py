import logging
import time
from fastapi import Depends, FastAPI, File, Form, UploadFile
from fastapi.responses import JSONResponse

from app.config import Settings
from app.schemas.matching import MatchScoreRequest, MatchScoreResponse
from app.schemas.resume_parse import ParseErrorResponse, ParsedResumeResponse
from app.security import get_settings, verify_service_key
from app.services.matching_engine import score_match
from app.services.resume_parser import parse_resume_text
from app.services.text_extractor import ResumeExtractionError, extract_resume_text

logger = logging.getLogger("placementpilot.ai_service")

app = FastAPI(title="PlacementPilot AI Service", version="1.0.0")


@app.get("/health")
def health(settings: Settings = Depends(get_settings)) -> dict[str, object]:
    return {
        "status": "ok",
        "serviceKeyConfigured": settings.service_key_configured,
    }


@app.get(
    "/internal/v1/health/auth",
    dependencies=[Depends(verify_service_key)],
)
def health_auth() -> dict[str, object]:
    """Safe authenticated check used by backend/launcher to verify shared X-Service-Key."""
    return {
        "status": "ok",
        "authenticated": True,
    }


@app.post(
    "/internal/v1/resume/parse",
    response_model=ParsedResumeResponse,
    dependencies=[Depends(verify_service_key)],
)
async def parse_resume(
    file: UploadFile = File(...),
    content_type: str | None = Form(default=None),
    settings: Settings = Depends(get_settings),
):
    started = time.monotonic()
    data = await file.read(settings.max_resume_bytes + 1)
    await file.close()

    declared_type = content_type or file.content_type
    try:
        extracted = extract_resume_text(data, declared_type, settings.max_resume_bytes)
        parsed = parse_resume_text(extracted.text, extracted.detected_format, settings.parser_version)
        elapsed_ms = int((time.monotonic() - started) * 1000)
        logger.info(
            "Resume parsed format=%s confidence=%s durationMs=%d",
            parsed.detectedFormat.value,
            parsed.overallConfidence.value,
            elapsed_ms,
        )
        return parsed
    except ResumeExtractionError as exc:
        elapsed_ms = int((time.monotonic() - started) * 1000)
        logger.warning(
            "Resume parse rejected errorCode=%s format=%s durationMs=%d",
            exc.error_code,
            exc.detected_format.value,
            elapsed_ms,
        )
        return JSONResponse(
            status_code=422,
            content=ParseErrorResponse(
                errorCode=exc.error_code,
                message=exc.message,
                detectedFormat=exc.detected_format,
            ).model_dump(),
        )


@app.post(
    "/internal/v1/match/score",
    response_model=MatchScoreResponse,
    dependencies=[Depends(verify_service_key)],
)
def compute_match_score(request: MatchScoreRequest):
    started = time.monotonic()
    result = score_match(request)
    elapsed_ms = int((time.monotonic() - started) * 1000)
    logger.info(
        "Match scored version=%s score=%.2f completeness=%.0f confidence=%s durationMs=%d",
        result.algorithmVersion,
        result.matchScore,
        result.dataCompletenessScore,
        result.confidenceLevel.value,
        elapsed_ms,
    )
    return result
