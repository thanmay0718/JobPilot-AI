# Resume Parsing Troubleshooting — JobPilot AI

## Quick Diagnostic Checklist
1. **Verify FastAPI AI service is running on port `8000`:**
   ```powershell
   Invoke-WebRequest http://localhost:8000/health -UseBasicParsing
   ```
   Expected: `{"status":"ok"}`.
2. **Verify Spring Boot backend is running on port `8080`:**
   ```powershell
   Invoke-WebRequest http://localhost:8080/api/v1/health -UseBasicParsing
   ```
   Expected: `{"status":"UP",...}`.
3. **Check supported formats:** PDF and DOCX are supported for automatic parsing. Legacy `.doc` files can be stored but return `UNSUPPORTED_FORMAT_FOR_PARSING`.
4. **Recovering from `FAILED` status:** The uploaded resume is preserved. Click **Retry parsing** directly on the dashboard recovery card (or `/onboarding/resume`) once FastAPI is reachable, or upload a text-based PDF/DOCX if the original was scanned/image-only or password protected.
5. **Note on privacy:** Never share raw resumes, tokens, or `backend/.env` values in logs or reports.
