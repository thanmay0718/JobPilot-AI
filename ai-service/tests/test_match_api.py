import logging

from fastapi.testclient import TestClient

from app.main import app


client = TestClient(app)


def test_match_score_requires_service_key(monkeypatch):
    monkeypatch.setenv("AI_SERVICE_API_KEY", "test-secret-key")
    payload = {"candidate": {"skills": ["Java"]}, "job": {"title": "SDE", "requiredSkills": ["Java"]}}

    resp_missing = client.post("/internal/v1/match/score", json=payload)
    assert resp_missing.status_code == 401

    resp_wrong = client.post(
        "/internal/v1/match/score",
        json=payload,
        headers={"X-Service-Key": "wrong-key"},
    )
    assert resp_wrong.status_code == 403


def test_match_score_endpoint_returns_explanation_and_no_pii_in_logs(monkeypatch, caplog):
    monkeypatch.setenv("AI_SERVICE_API_KEY", "test-secret-key")
    caplog.set_level(logging.INFO, logger="placementpilot.ai_service")

    payload = {
        "candidate": {
            "skills": ["Java", "Spring Boot"],
            "totalExperienceMonths": 12,
            "experienceDurationStatus": "ESTIMATED",
            "resumeConfidence": "HIGH",
            "preferredRoles": ["JAVA_BACKEND_DEVELOPER"],
            "preferredLocations": ["Bengaluru"],
            "remotePreference": "ANY",
            "hasParsedResume": True,
        },
        "job": {
            "title": "Java Backend Developer",
            "roleCategory": "JAVA_BACKEND_DEVELOPER",
            "requiredSkills": ["Java", "Spring Boot", "PostgreSQL"],
            "preferredSkills": ["Docker"],
            "experienceMinYears": 0,
            "experienceMaxYears": 2,
            "workMode": "HYBRID",
            "locations": [{"city": "Bengaluru", "countryCode": "IN", "remote": False}],
        },
    }

    resp = client.post(
        "/internal/v1/match/score",
        json=payload,
        headers={"X-Service-Key": "test-secret-key"},
    )
    assert resp.status_code == 200
    body = resp.json()
    assert body["algorithmVersion"] == "v1.0.0-deterministic"
    assert 0 <= body["matchScore"] <= 100
    assert body["confidenceLevel"] == "HIGH"
    assert "PostgreSQL" in body["skills"]["missingRequired"]
    assert body["summary"]
    assert "Spring Boot" not in caplog.text
    assert "Java Backend Developer" not in caplog.text


def test_match_score_validation_rejects_negative_experience(monkeypatch):
    monkeypatch.setenv("AI_SERVICE_API_KEY", "test-secret-key")
    payload = {
        "candidate": {"skills": ["Java"], "totalExperienceMonths": -5},
        "job": {"title": "SDE"},
    }
    resp = client.post(
        "/internal/v1/match/score",
        json=payload,
        headers={"X-Service-Key": "test-secret-key"},
    )
    assert resp.status_code == 422
