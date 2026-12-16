# Verification boundaries and remaining work

## Before upgrading a real database

No development credentials or existing records were accessed. Hibernate update cannot safely infer renames, historical backfills or rollback. Rehearse on a restored copy. Production uses schema validation. See [the runbook](DATABASE_DESIGN.md).

## Security and operations

* There is no email password recovery flow, MFA or authenticated WebSocket transport. Password changes require the current secret. Notifications are persistent HTTP inbox records.
* Rate limits are per process and remote address. There is no distributed account lockout. Only trust forwarded headers at a managed proxy. Duplicate registration can reveal account existence.
* Role changes apply to live sessions. Revoke sessions before granting high privileges where token theft is suspected. Use HTTPS and strict cookie settings. A refresh collision forces sign-in again. Add a retention policy for consumed tokens, audit rows and expired sessions.
* Application routing blocks arbitrary updates. Audit records are append-oriented through the API, without database tamper-proof storage. Broad exception categories can mask unrelated programming defects.
* Uploads and chunked requests are unsupported. Configure a gateway limit as well. Swagger must remain off when external access is inappropriate. The API documentation is intended for trusted local use.
* A security assessment, sustained load test, genuine production upgrade rehearsal and disaster recovery exercise remain outstanding.

## Domain and reporting

* Skills are validated comma-separated codes. Deactivating a skill prevents new profile selections but does not rewrite historical profile data. Category is the routing skill. Other administrator-defined weights and calendars would require further configuration.
* Reopening requires an eligible original engineer. There is no supervisor override for a resolved ticket whose assignee has left. Profile and catalogue changes use last-write behavior. Only the ticket workflow uses explicit optimistic versions.
* SLA calculations run continuously, including holds. Analytics use a creation cohort and latest resolution. They are not full event-sourced lifecycle accounting. The monitor locks a due batch in one transaction. For high volumes consider bounded partitions and a job coordinator.
* Reports are synchronous. The SQL timeout and row bound do not impose an absolute JVM rendering deadline. SXSSF spills rows to disk and final bytes are held in memory. PDF text uses a basic Latin font and substitutes unsupported characters. XLSX provides a tabular analysis sheet, without embedded Excel charts. Report history records server-side generation, not successful saving on the client.
* Directory and catalogue lookups, session lists and recommendations are intended for modest installations. Asset histories return the latest 100 rows. Aggregate group results are bounded at 1001. Add cursors or background exports for larger organizations.

## What was exercised

The test suite includes H2, an isolated native MySQL run, registered MVC operations, file parsing, concurrent refresh and concurrent assignment. The optional demo seed is tested with H2. Some branches such as every inventory transition, automatic assignment under contention, custom-origin browser preflight, successful password-change login with the new password and real-time production scheduling have not been exercised end to end. MockMvc renders OpenAPI JSON. A browser Swagger session, Postman runner, Docker image startup, remote GitHub Actions and cloud deployment were not executed. Docker CLI was present but the Docker Desktop Linux engine pipe was unavailable. No Testcontainers claim is made.
