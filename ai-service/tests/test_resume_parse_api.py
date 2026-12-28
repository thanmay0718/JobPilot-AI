import io
import logging
from pathlib import Path
from docx import Document
from fastapi.testclient import TestClient

from app.main import app


def build_synthetic_docx(lines: list[str]) -> bytes:
    doc = Document()
    for line in lines:
        doc.add_paragraph(line)
    buf = io.BytesIO()
    doc.save(buf)
    return buf.getvalue()


def build_synthetic_pdf(lines: list[str]) -> bytes:
    escaped = []
    for idx, line in enumerate(lines):
        safe = line.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)")
        if idx == 0:
            escaped.append(f"({safe}) Tj")
        else:
            escaped.append(f"0 -14 Td ({safe}) Tj")
    stream_body = "BT /F1 11 Tf 50 750 Td " + " ".join(escaped) + " ET"
    stream_bytes = stream_body.encode("latin-1", errors="ignore")

    objs = [
        b"1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n",
        b"2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj\n",
        b"3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >> endobj\n",
        f"4 0 obj << /Length {len(stream_bytes)} >> stream\n".encode("ascii") + stream_bytes + b"\nendstream endobj\n",
        b"5 0 obj << /Type /Font /Subtype /Type1 /BaseFont /Helvetica >> endobj\n",
    ]
    out = bytearray(b"%PDF-1.4\n")
    offsets = [0]
    for o in objs:
        offsets.append(len(out))
        out.extend(o)
    xref_pos = len(out)
    out.extend(f"xref\n0 {len(objs) + 1}\n0000000000 65535 f \n".encode("ascii"))
    for off in offsets[1:]:
        out.extend(f"{off:010d} 00000 n \n".encode("ascii"))
    out.extend(f"trailer << /Size {len(objs) + 1} /Root 1 0 R >>\nstartxref\n{xref_pos}\n%%EOF\n".encode("ascii"))
    return bytes(out)


def test_health_endpoint(monkeypatch):
    client = TestClient(app)
    monkeypatch.delenv("AI_SERVICE_API_KEY", raising=False)
    res = client.get("/health")
    assert res.status_code == 200
    assert res.json() == {"status": "ok", "serviceKeyConfigured": False}

    monkeypatch.setenv("AI_SERVICE_API_KEY", "test-secret-key")
    res_auth_cfg = client.get("/health")
    assert res_auth_cfg.status_code == 200
    assert res_auth_cfg.json() == {"status": "ok", "serviceKeyConfigured": True}

    auth_fail = client.get("/internal/v1/health/auth", headers={"X-Service-Key": "wrong"})
    assert auth_fail.status_code == 403
    auth_missing = client.get("/internal/v1/health/auth")
    assert auth_missing.status_code == 401
    auth_ok = client.get("/internal/v1/health/auth", headers={"X-Service-Key": "test-secret-key"})
    assert auth_ok.status_code == 200
    assert auth_ok.json() == {"status": "ok", "authenticated": True}


def test_service_key_authentication(monkeypatch):
    monkeypatch.setenv("AI_SERVICE_API_KEY", "test-secret-key")
    client = TestClient(app)
    docx_bytes = build_synthetic_docx(["Skills", "Python, SQL"])

    no_key = client.post("/internal/v1/resume/parse", files={"file": ("r.docx", docx_bytes, "application/vnd.openxmlformats-officedocument.wordprocessingml.document")})
    assert no_key.status_code == 401

    bad_key = client.post(
        "/internal/v1/resume/parse",
        headers={"X-Service-Key": "wrong-key"},
        files={"file": ("r.docx", docx_bytes, "application/vnd.openxmlformats-officedocument.wordprocessingml.document")},
    )
    assert bad_key.status_code == 403


def test_parse_valid_docx_and_no_pii_in_logs(monkeypatch, caplog, tmp_path):
    monkeypatch.setenv("AI_SERVICE_API_KEY", "test-secret-key")
    monkeypatch.setenv("TMP", str(tmp_path))
    monkeypatch.setenv("TEMP", str(tmp_path))

    client = TestClient(app)
    secret_name = "SyntheticCandidateXyz"
    secret_email = "synthetic.private.999@example.test"
    docx_bytes = build_synthetic_docx([
        secret_name,
        secret_email,
        "Skills",
        "Java, Spring Boot, PostgreSQL",
        "Education",
        "ABC Institute of Technology",
        "B.Tech in Computer Science",
        "Aug 2021 - May 2025",
        "Experience",
        "Software Engineer Intern at DemoCorp",
        "May 2024 - Jul 2024",
        "- Built backend endpoints.",
    ])

    with caplog.at_level(logging.INFO):
        res = client.post(
            "/internal/v1/resume/parse",
            headers={"X-Service-Key": "test-secret-key"},
            files={"file": ("resume.docx", docx_bytes, "application/vnd.openxmlformats-officedocument.wordprocessingml.document")},
            data={"content_type": "application/vnd.openxmlformats-officedocument.wordprocessingml.document"},
        )

    assert res.status_code == 200
    body = res.json()
    assert body["detectedFormat"] == "DOCX"
    assert body["parsedData"]["totalExperienceMonths"] == 3
    assert any(s["name"] == "Java" for s in body["parsedData"]["skills"])

    # Verify zero PII/raw text leaked into logs and zero leftover temp files
    assert secret_name not in caplog.text
    assert secret_email not in caplog.text
    assert list(Path(tmp_path).iterdir()) == []


def test_parse_valid_pdf(monkeypatch):
    monkeypatch.setenv("AI_SERVICE_API_KEY", "test-secret-key")
    client = TestClient(app)
    pdf_bytes = build_synthetic_pdf([
        "Skills",
        "Python, FastAPI, Docker",
        "Projects",
        "ResumeParser | Python, FastAPI",
        "- Extracts structured fields.",
    ])

    res = client.post(
        "/internal/v1/resume/parse",
        headers={"X-Service-Key": "test-secret-key"},
        files={"file": ("resume.pdf", pdf_bytes, "application/pdf")},
        data={"content_type": "application/pdf"},
    )
    assert res.status_code == 200
    body = res.json()
    assert body["detectedFormat"] == "PDF"
    assert any(s["name"] == "FastAPI" for s in body["parsedData"]["skills"])


def test_legacy_doc_empty_oversized_and_malformed(monkeypatch):
    monkeypatch.setenv("AI_SERVICE_API_KEY", "test-secret-key")
    monkeypatch.setenv("AI_SERVICE_MAX_RESUME_BYTES", "1024")
    client = TestClient(app)
    headers = {"X-Service-Key": "test-secret-key"}

    doc_magic = b"\xd0\xcf\x11\xe0\xa1\xb1\x1a\xe1" + b"\x00" * 64
    res_doc = client.post(
        "/internal/v1/resume/parse",
        headers=headers,
        files={"file": ("legacy.doc", doc_magic, "application/msword")},
    )
    assert res_doc.status_code == 422
    assert res_doc.json()["errorCode"] == "UNSUPPORTED_FORMAT_FOR_PARSING"

    res_empty = client.post(
        "/internal/v1/resume/parse",
        headers=headers,
        files={"file": ("empty.pdf", b"", "application/pdf")},
    )
    assert res_empty.status_code == 422
    assert res_empty.json()["errorCode"] == "EMPTY_DOCUMENT"

    res_big = client.post(
        "/internal/v1/resume/parse",
        headers=headers,
        files={"file": ("big.pdf", b"%PDF-1.4\n" + b"0" * 2048, "application/pdf")},
    )
    assert res_big.status_code == 422
    assert res_big.json()["errorCode"] == "FILE_TOO_LARGE"

    res_bad_pdf = client.post(
        "/internal/v1/resume/parse",
        headers=headers,
        files={"file": ("bad.pdf", b"%PDF-1.4\nnot-valid-pdf-objects", "application/pdf")},
    )
    assert res_bad_pdf.status_code == 422
    assert res_bad_pdf.json()["errorCode"] == "MALFORMED_DOCUMENT"
