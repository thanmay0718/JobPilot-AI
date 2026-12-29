-- PostgreSQL, V24. One consistent snapshot, no user IDs, URLs, or credentials in output.
BEGIN TRANSACTION ISOLATION LEVEL REPEATABLE READ READ ONLY;
SET LOCAL statement_timeout = '30s';
SET LOCAL TIME ZONE 'UTC';
SELECT now() AS snapshot_utc, current_setting('transaction_read_only') AS read_only,
       (SELECT version FROM flyway_schema_history WHERE success AND version IS NOT NULL
        ORDER BY installed_rank DESC LIMIT 1) AS migration;

WITH registry AS (
    SELECT c.*, c.is_active AND c.verification_status='VERIFIED' AS visible,
           EXISTS (SELECT FROM jobs j WHERE j.company_id=c.id AND j.status='ACTIVE') AS openings,
           EXISTS (SELECT FROM company_sources cs JOIN job_sources s ON s.company_source_id=cs.id
                   WHERE cs.company_id=c.id AND cs.is_active AND s.is_active) AS linked_source
    FROM companies c
)
SELECT count(*) AS registered, count(*) FILTER (WHERE is_active) AS active,
       count(*) FILTER (WHERE visible) AS candidate_visible,
       round(count(*) FILTER (WHERE visible)*100.0/500,2) AS percent_of_500,
       count(*) FILTER (WHERE verification_status='PENDING_VERIFICATION') AS pending,
       count(*) FILTER (WHERE verification_status='REJECTED') AS rejected,
       count(*) FILTER (WHERE visible AND careers_verification_status='VERIFIED'
                         AND nullif(trim(careers_url),'') IS NOT NULL) AS verified_careers_records,
       count(*) FILTER (WHERE visible AND NOT linked_source) AS visible_without_active_source_link,
       count(*) FILTER (WHERE visible AND openings) AS visible_with_active_jobs,
       count(*) FILTER (WHERE visible AND NOT openings) AS visible_without_active_jobs
FROM registry;

-- Recorded success is historical. An enabled source does not establish a working adapter.
WITH runs AS (
    SELECT job_source_id, max(started_at) AS attempted,
           max(finished_at) FILTER (WHERE status='COMPLETED') AS completed,
           max(finished_at) FILTER (WHERE records_collected>0 AND status IN ('COMPLETED','PARTIAL')) AS yielded,
           max(finished_at) FILTER (WHERE status='FAILED') AS failed
    FROM job_collection_runs GROUP BY job_source_id
)
SELECT coalesce(s.ats_platform,'ALL') AS platform, count(*) AS sources,
       count(*) FILTER (WHERE s.is_active) AS enabled,
       count(*) FILTER (WHERE attempted IS NOT NULL OR s.last_attempted_at IS NOT NULL) AS attempted,
       count(*) FILTER (WHERE completed IS NOT NULL OR s.last_success_at IS NOT NULL) AS recorded_success,
       count(*) FILTER (WHERE yielded IS NOT NULL) AS ever_collected_records,
       count(*) FILTER (WHERE yielded >= now()-interval '7 days') AS collected_in_7d,
       count(*) FILTER (WHERE failed >= now()-interval '7 days') AS failed_in_7d,
       max(yielded) AS last_nonempty_run_utc
FROM job_sources s LEFT JOIN runs r ON r.job_source_id=s.id
GROUP BY ROLLUP(s.ats_platform);

SELECT count(*) AS canonical_jobs,
       count(*) FILTER (WHERE status='ACTIVE') AS active,
       count(*) FILTER (WHERE status='EXPIRED') AS expired,
       count(*) FILTER (WHERE status='CLOSED') AS closed,
       count(*) FILTER (WHERE status='ACTIVE' AND application_deadline<now()) AS active_past_deadline,
       count(*) FILTER (WHERE first_seen_at BETWEEN now()-interval '24 hours' AND now()) AS discovered_24h,
       count(*) FILTER (WHERE first_seen_at BETWEEN now()-interval '7 days' AND now()) AS discovered_7d,
       count(*) FILTER (WHERE first_seen_at BETWEEN now()-interval '30 days' AND now()) AS discovered_30d,
       max(first_seen_at) AS latest_discovery_utc FROM jobs;

SELECT work_mode,employment_type,count(*) AS visible_active_jobs,
       count(*) FILTER (WHERE experience_min_years=0) AS explicit_zero_minimum,
       count(*) FILTER (WHERE experience_min_years IS NULL) AS unknown_minimum
FROM jobs j JOIN companies c ON c.id=j.company_id
WHERE j.status='ACTIVE' AND c.is_active AND c.verification_status='VERIFIED'
GROUP BY work_mode,employment_type ORDER BY 1,2;

SELECT count(*) AS current_matches,
       count(*) FILTER (WHERE m.qualification_status='QUALIFIED') AS qualified,
       max(m.generated_at) AS latest_match_utc
FROM job_matches m JOIN jobs j ON j.id=m.job_id JOIN companies c ON c.id=j.company_id
WHERE m.is_latest AND NOT m.is_stale AND j.status='ACTIVE'
  AND c.is_active AND c.verification_status='VERIFIED';

-- Count only linked evidence for the SAME source-backed job, candidate and match.
-- Historical links can disappear on deletion. No personal or provider identifiers are printed.
WITH trace AS (
    SELECT m.id, j.first_seen_at, e.job_match_id IS NOT NULL AS explained,
           n.id AS alert, l.notification_id AS email,
           CASE WHEN l.delivery_status='SENT' AND nullif(trim(l.provider_message_id),'') IS NOT NULL
                THEN l.sent_at END AS accepted
    FROM jobs j
    JOIN job_matches m ON m.job_id=j.id
    LEFT JOIN match_explanations e ON e.job_match_id=m.id
    LEFT JOIN notifications n ON n.job_match_id=m.id AND n.user_id=m.user_id
      AND n.job_id=j.id AND n.notification_type='JOB_MATCH_ALERT'
    LEFT JOIN notification_delivery_logs l ON l.notification_id=n.id AND l.channel='EMAIL'
    WHERE m.qualification_status='QUALIFIED' AND EXISTS (
        SELECT FROM job_source_records r JOIN job_collection_runs run
          ON run.id=r.collection_run_id AND run.job_source_id=r.job_source_id
        WHERE r.job_id=j.id AND run.status IN ('COMPLETED','PARTIAL')
    )
)
SELECT count(DISTINCT id) AS source_backed_qualified_matches,
       count(DISTINCT id) FILTER (WHERE explained) AS with_explanation,
       count(DISTINCT alert) AS linked_alerts, count(email) AS linked_emails,
       count(accepted) FILTER (WHERE explained) AS explained_with_provider_acceptance,
       percentile_cont(0.5) WITHIN GROUP (ORDER BY accepted-first_seen_at)
          FILTER (WHERE explained AND accepted>=first_seen_at) AS median_discovery_to_acceptance
FROM trace;

-- Job alerts only. SENT is provider acceptance, never proof of inbox receipt.
SELECT coalesce(l.delivery_status,'NO_EMAIL_ROW') AS email_state, count(*) AS rows,
       max(l.sent_at) AS last_sent_utc
FROM notifications n LEFT JOIN notification_delivery_logs l
ON l.notification_id=n.id AND l.channel='EMAIL'
WHERE n.notification_type='JOB_MATCH_ALERT' GROUP BY 1 ORDER BY 1;

WITH pairs AS (
    SELECT n.user_id,n.job_id,count(DISTINCT n.id) AS alerts,
           count(l.notification_id) AS email_rows,
           count(*) FILTER (WHERE l.delivery_status='SENT') AS sent
    FROM notifications n LEFT JOIN notification_delivery_logs l
      ON l.notification_id=n.id AND l.channel='EMAIL'
    WHERE n.notification_type='JOB_MATCH_ALERT' AND n.job_id IS NOT NULL
    GROUP BY n.user_id,n.job_id
)
SELECT count(*) FILTER (WHERE alerts>1) AS duplicate_alert_pairs,
       count(*) FILTER (WHERE email_rows>1) AS multiple_email_rows_pairs,
       count(*) FILTER (WHERE sent>1) AS repeated_sent_pairs FROM pairs;
-- The two most recent scheduled attempts for each approved source. Preserve
-- sources with no history and compare start times to the pre-run snapshot.
WITH pilot(code) AS (VALUES ('GREENHOUSE_GROWW'), ('GREENHOUSE_GLEANWORK'),
    ('ASHBY_AIPRISE'), ('ASHBY_COMMURE'), ('ASHBY_HEADOUT'), ('ASHBY_SARVAM'))
SELECT p.code, s.is_active, s.last_http_status AS latest_source_http_only,
       r.id AS run_id, r.status, r.started_at, r.finished_at,
       extract(epoch FROM r.finished_at-r.started_at) AS elapsed_seconds,
       r.records_collected AS adapter_payloads, r.records_created,
       r.records_updated AS refreshed_including_unchanged, r.records_failed,
       r.duplicates_flagged, r.records_marked_inactive, r.error_category
FROM pilot p LEFT JOIN job_sources s ON s.source_code=p.code
LEFT JOIN LATERAL (
    SELECT * FROM job_collection_runs
    WHERE job_source_id=s.id AND trigger_type='SCHEDULED'
    ORDER BY started_at DESC, id DESC LIMIT 2
) r ON true ORDER BY p.code, r.started_at DESC;

-- Stable source-to-canonical assignment fingerprint. A changed feed can
-- legitimately change the fingerprint, so also inspect row and ID counts.
SELECT s.source_code, count(*) AS observations, count(DISTINCT r.job_id) AS canonical_ids,
       count(*)-count(DISTINCT r.external_job_id) AS repeated_external_ids,
       md5(string_agg(json_build_array(r.external_job_id,r.job_id)::text, ','
                      ORDER BY r.external_job_id,r.job_id)) AS assignment_fingerprint
FROM job_source_records r JOIN job_sources s ON s.id=r.job_source_id
GROUP BY s.source_code ORDER BY s.source_code;

-- Experience evidence alone does not establish eligibility. Never infer it
-- from the role classifier's default category or a missing experience value.
WITH visible AS (
    SELECT j.* FROM jobs j JOIN companies c ON c.id=j.company_id
    WHERE j.status='ACTIVE' AND c.is_active AND c.verification_status='VERIFIED'
      AND (j.application_deadline IS NULL OR j.application_deadline>=now())
      AND EXISTS (SELECT 1 FROM job_source_records r JOIN job_sources s ON s.id=r.job_source_id
                  WHERE r.job_id=j.id AND s.source_code IN ('GREENHOUSE_GROWW','GREENHOUSE_GLEANWORK',
                      'ASHBY_AIPRISE','ASHBY_COMMURE','ASHBY_HEADOUT','ASHBY_SARVAM'))
)
SELECT 'experience' AS breakdown, CASE WHEN experience_min_years=0 THEN 'zero minimum'
    WHEN experience_min_years>0 THEN 'positive minimum' ELSE 'unknown' END AS label, count(*) AS jobs
FROM visible GROUP BY 2
UNION ALL SELECT 'employment', employment_type, count(*) FROM visible GROUP BY 2
UNION ALL SELECT 'work mode', work_mode, count(*) FROM visible GROUP BY 2
UNION ALL SELECT 'city', coalesce(l.city,'unspecified'), count(DISTINCT v.id)
    FROM visible v LEFT JOIN job_locations l ON l.job_id=v.id GROUP BY 2
UNION ALL SELECT 'required skill', sk.normalized_name, count(DISTINCT v.id)
    FROM visible v JOIN job_skills js ON js.job_id=v.id JOIN skills sk ON sk.id=js.skill_id
    WHERE js.requirement_type='REQUIRED' GROUP BY 2
ORDER BY 1,3 DESC,2;
ROLLBACK;
