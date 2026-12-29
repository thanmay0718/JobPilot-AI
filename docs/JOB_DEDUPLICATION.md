# Verifying job identity during discovery

Read alongside [the existing policy](JOB_DEDUPLICATION_POLICY.md).

1. A known source and external ID resolve to the prior canonical job. A new observation advances the last-seen time while retaining application history.
2. A canonical URL match can link an additional observation. Greenhouse's gh_jid identifies the actual requisition on a shared careers page. Preserve it while removing gh_src and UTM tracking parameters.
3. A title, company, employment type and overlapping location can help with cross-source matching. Two distinct IDs with distinct URLs on the same board must remain separate. Potential duplicates are review candidates.
4. Restricted collection rejects updates to an existing canonical job with missing or out-of-scope source links. Review those records separately. Do not delete or merge them during the pilot.

## Replaying a collection

Capture the read-only coverage report before and after each pass. Compare per-source observation counts, distinct canonical IDs, repeated external IDs and assignment fingerprints. For identical feeds, assignments should stay stable. Changed fingerprints need investigation because new postings and removals can also change the set. Compare the actual source, external ID and canonical ID triples for disputed rows.

A refreshed observation is counted in records_updated even when the provider content was unchanged. The restricted processing log splits unchanged title/description observations without material canonical changes from other refreshes. This count does not compare every provider field. Duplicate flags do not prove duplicate database rows.

An unchanged feed should produce zero new jobs on replay. An altered description should refresh the existing job when allowed by source authority. Investigate unexpected expiration, relinking, partial runs and duplicate alerts before enabling matching.
