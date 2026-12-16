# Backend implementation plan
1. Start from commit 3a2c6f3. Review the 15 original contracts and test in isolation.
2. Apply compatible backend changes to Hibernate mappings, bearer validation, refresh rotation and session ownership.
3. Extend the ticket model and directory. Serialize engineer capacity checks and SLA escalation. Persist activity and notifications with business transactions.
4. Connect inventory, analytics queries and bounded exporter strategies.
5. Verify workflow and security behavior on H2 and an isolated MySQL instance. Publish API documentation, backend CI, deployment instructions and study notes.
The live schema must be reviewed separately before local schema updates. No UI development or paid deployment.
