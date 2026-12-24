import io
import zipfile
from dataclasses import dataclass

from docx import Document
from pypdf import PdfReader

from app.schemas.resume_parse import DetectedFormat

PDF_MAGIC = b"%PDF-"
DOC_MAGIC = b"\xd0\xcf\x11\xe0\xa1\xb1\x1a\xe1"
DOCX_ZIP_MAGIC = b"PK\x03\x04"

ALLOWED_CONTENT_TYPES = {
    "application/pdf": DetectedFormat.PDF,
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document": DetectedFormat.DOCX,
    "application/msword": DetectedFormat.DOC,
}


class ResumeExtractionError(Exception):
    """Base error for deterministic, sanitized extraction failures."""

    def __init__(self, error_code: str, message: str, detected_format: DetectedFormat = DetectedFormat.UNKNOWN):
        super().__init__(message)
        self.error_code = error_code
        self.message = message
        self.detected_format = detected_format


@dataclass(frozen=True)
class ExtractedResumeText:
    detected_format: DetectedFormat
    text: str


def detect_format(data: bytes, content_type: str | None) -> DetectedFormat:
    """Detect format using magic bytes first, then cross-check declared content type."""
    if data.startswith(PDF_MAGIC):
        if content_type and content_type.lower() not in ("application/pdf", "application/octet-stream"):
            raise ResumeExtractionError("CONTENT_TYPE_MISMATCH", "File bytes do not match declared content type.")
        return DetectedFormat.PDF

    if data.startswith(DOC_MAGIC):
        return DetectedFormat.DOC

    if data.startswith(DOCX_ZIP_MAGIC):
        try:
            with zipfile.ZipFile(io.BytesIO(data)) as zf:
                names = set(zf.namelist())
                if "[Content_Types].xml" in names and "word/document.xml" in names:
                    if content_type and content_type.lower() not in (
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        "application/octet-stream",
                    ):
                        raise ResumeExtractionError(
                            "CONTENT_TYPE_MISMATCH", "File bytes do not match declared content type."
                        )
                    return DetectedFormat.DOCX
        except zipfile.BadZipFile as exc:
            raise ResumeExtractionError(
                "MALFORMED_DOCUMENT", "Uploaded DOCX container is corrupted.", DetectedFormat.DOCX
            ) from exc

    return DetectedFormat.UNKNOWN


def extract_resume_text(data: bytes, content_type: str | None, max_bytes: int) -> ExtractedResumeText:
    """Validate size/format and extract plain text in memory without touching disk."""
    if not data:
        raise ResumeExtractionError("EMPTY_DOCUMENT", "Resume file must not be empty.")
    if len(data) > max_bytes:
        raise ResumeExtractionError(
            "FILE_TOO_LARGE", f"Resume file exceeds maximum allowed size of {max_bytes} bytes."
        )

    fmt = detect_format(data, content_type)
    if fmt == DetectedFormat.DOC:
        raise ResumeExtractionError(
            "UNSUPPORTED_FORMAT_FOR_PARSING",
            "Legacy binary .doc format is accepted for storage but cannot be parsed; upload PDF or DOCX.",
            DetectedFormat.DOC,
        )
    if fmt == DetectedFormat.UNKNOWN:
        raise ResumeExtractionError(
            "UNSUPPORTED_FORMAT",
            "Unsupported or unrecognized resume format. Allowed for parsing: PDF, DOCX.",
            DetectedFormat.UNKNOWN,
        )

    if fmt == DetectedFormat.PDF:
        text = _extract_pdf_text(data)
    else:
        text = _extract_docx_text(data)

    if not text.strip():
        raise ResumeExtractionError(
            "EMPTY_EXTRACTED_TEXT",
            "No extractable text found in document (it may be scanned or image-only).",
            fmt,
        )

    return ExtractedResumeText(detected_format=fmt, text=text)


def _extract_pdf_text(data: bytes) -> str:
    try:
        reader = PdfReader(io.BytesIO(data))
        if reader.is_encrypted:
            raise ResumeExtractionError(
                "ENCRYPTED_DOCUMENT", "Encrypted PDF resumes cannot be parsed.", DetectedFormat.PDF
            )
        pages = [page.extract_text() or "" for page in reader.pages]
        return "\n".join(pages)
    except ResumeExtractionError:
        raise
    except Exception as exc:
        raise ResumeExtractionError(
            "MALFORMED_DOCUMENT", "Unable to parse PDF structure.", DetectedFormat.PDF
        ) from exc


def _extract_docx_text(data: bytes) -> str:
    try:
        doc = Document(io.BytesIO(data))
        parts: list[str] = [p.text for p in doc.paragraphs if p.text and p.text.strip()]
        for table in doc.tables:
            for row in table.rows:
                cells = [c.text.strip() for c in row.cells if c.text and c.text.strip()]
                if cells:
                    parts.append(" | ".join(cells))
        return "\n".join(parts)
    except Exception as exc:
        raise ResumeExtractionError(
            "MALFORMED_DOCUMENT", "Unable to parse DOCX structure.", DetectedFormat.DOCX
        ) from exc
