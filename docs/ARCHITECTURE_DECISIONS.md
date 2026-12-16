# Decisions

1. Keep the first-version modular monolith and Java 21. Ticket mutations and event persistence share a local database transaction. Losing independent deployment is acceptable at this scale.
2. Keep managed entities for users and ticket state. Use JDBC for explicit locks, directory records and aggregate projections. This avoids hydrating full graphs, but map-shaped read contracts need examples and integration tests.
3. Use Spring Resource Server with immediately checked session state. Every protected call pays database lookup cost. A refresh replay sacrifices the family for safety. React clients must coordinate refresh.
4. Use Specification for ticket filters. Bind values and whitelist sort keys. Report SQL uses fixed fragments selected by enum. A 1001st row rejects the export instead of silently truncating it.
5. Keep activity and administrative audit distinct. Notifications are transaction-aware database writes. Polling works without a broker. No WebSocket endpoint is registered.
6. Reuse asset history for maintenance, activity for comments and SLA events, and audit logs for report history. This reduces table count at the cost of some nullable columns.
7. Use the category code as the primary routing skill. A configurable score is easy to explain in an interview. Experience and performance are proxies, so the operator can override the top result within eligibility.
8. Use UTC continuous SLA clocks and keep the original user timestamp type. A service calendar and per-cycle resolution history would require explicit changes to the model.
