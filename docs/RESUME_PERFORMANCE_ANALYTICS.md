# Resume Performance Analytics — JobPilot AI

## Data Attribution Rules
- Performance metrics use **historical application attribution** (`applications.resume_id` and `applications.snapshot_resume_name`) and historical `applications.snapshot_match_score`.
- Applications submitted before resume attribution existed are grouped under **`Not recorded`** and are **never** attributed to today's primary resume.
- Deleted resume versions remain visible whenever referenced by historical application snapshots, clearly badged **`Deleted`**.
- Resumes with `1–4` submitted applications display a sample-size warning explaining that more history is needed for reliable comparison.
- Side-by-side comparison supports selecting 2–3 versions without declaring any resume universally superior from correlation alone.
