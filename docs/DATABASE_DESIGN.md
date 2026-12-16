# Database design and upgrade runbook

The 13 application tables are defined in [JPA entity mappings](../src/main/java/com/servicedesk/entity). Spring Data JPA manages the original user and ticket repositories. Transactional JDBC operations continue to share the same MySQL datasource.

```mermaid
erDiagram
    departments ||--o{ users : membership
    departments ||--o{ assets : inventory
    departments ||--o{ tickets : snapshot
    users ||--o| engineer_profiles : capacity
    users ||--o{ sessions : owns
    sessions ||--o{ refresh_tokens : rotates
    users ||--o{ tickets : creates
    users o|--o{ tickets : assigned
    users o|--o{ assets : holds
    assets o|--o{ tickets : concerns
    assets ||--o{ asset_history : movements
    tickets o|--o{ asset_history : repair
    users ||--o{ asset_history : actor
    tickets ||--o{ activity : timeline
    users o|--o{ activity : author
    users ||--o{ notifications : recipient
    users o|..o{ audit_logs : logical_actor
    sla_policies ||..o{ tickets : priority
    catalogue ||..o{ tickets : category_code
```

Dashed links are logical associations. A department reference can be absent. The following inventory explains how to read the DDL.

|Table|Purpose and constraints|
|---|---|
|users|Identity PK, unique normalized email, BCrypt hash, role, active, optional department and original local timestamps.|
|departments|Identity PK, unique name and code, description, active and timestamps. Disable in place.|
|engineer_profiles|User PK/FK, comma-delimited skills, specialty, years of experience, availability and capacity. Workload is derived.|
|catalogue|Composite PK of kind and uppercase code. Deactivation preserves historical labels. Skill membership is application-validated.|
|sessions|UUID string PK, user FK, creation and absolute expiry, revoked flag. Owner, revoked and expiry index supports active lists.|
|refresh_tokens|SHA-256 digest PK, family FK and consumed marker. Keep used digests for replay detection.|
|tickets|Identity PK, generated display number at mapping time, title, description, status, priority, category, creator, assignee, department, asset, version, resolution, reasons and timestamps. Queue, period and deadline indexes support dispatch and monitoring.|
|sla_policies|Priority PK with response and resolution minutes. Changes apply to future calculations.|
|activity|Ticket and optional actor FKs, note, visibility, timestamp, action and nullable unique escalation key. Timeline index on ticket and ID.|
|assets|Unique tag and optional unique serial, name, type, manufacturer, model, dates, decimal(14,2) purchase cost, location, status, optional department and owner.|
|asset_history|Asset, actor, optional owner, ticket and responsible engineer FKs. Maintenance rows include note, cost and date.|
|notifications|Recipient FK, action, resource ID, message and timestamps. Inbox index on recipient and read timestamp.|
|audit_logs|Actor and resource identifiers, type, action, outcome, bounded detail, correlation UUID and time. Action/time index. REPORT_ actions implement generation history.|

## Local schema lifecycle

The default application configuration sets `spring.jpa.hibernate.ddl-auto=update`. Hibernate reads JDBC metadata during EntityManagerFactory creation. It can add missing tables, columns, constraints and indexes. The target MySQL database must already exist. DDL errors should fail startup. Hibernate's unique-constraint strategy is RECREATE_QUIETLY to avoid its default drop-and-recreate behavior. This strategy can suppress constraint creation failures. Check the indexes below after an upgrade, especially if there are pre-existing duplicates.

### Mapping inventory

|Mapping|Database table|Key points|
|---|---|---|
|User, Ticket|users, tickets|Generated identities, role and ticket enums stored as strings, nullable department and asset associations, versioned ticket writes.|
|Department, EngineerProfile|departments, engineer_profiles|Unique department names and codes, one profile per user through MapsId.|
|DeskSession, RefreshToken|sessions, refresh_tokens|Session UUID string and digest primary keys with user and family foreign keys.|
|Asset, AssetHistory|assets, asset_history|Unique tags and optional unique serials, dates, DECIMAL(14,2), employee, department, ticket and engineer references.|
|SlaPolicy, CatalogueEntry|sla_policies, catalogue|Priority key and a composite (kind, code) key.|
|TicketActivity|activity|Ticket and optional actor associations. Unique nullable event_key permits comments and deduplicates escalations.|
|Notification, AuditLog|notifications, audit_logs|Recipient FK. Audit actor and resource IDs are nullable for failed logins and global operations.|

The additional entities are immutable Hibernate mappings for tables written through existing transactional JDBC services. This makes DDL explicit while preserving existing SQL locking and reporting. SQL inserts use named columns. Nothing depends on Hibernate's physical column order. Default expressions for timestamps, active accounts and departments, unconsumed refresh tokens, unrevoked sessions, OTHER and GENERAL also support direct JDBC inserts.

### What replaced the former SQL scripts

* The original users and tickets definitions live in JPA. Keep pre-existing IDs, password hashes, relationships and optimistic versions. No history table is required. Any existing flyway_schema_history table is left untouched and ignored.
* The operations revision added directory, authentication, assets, ticket timing, workflow, timeline and inbox structures. Hibernate now describes these. The seven named indexes are ticket_queue(assigned_to_id,status), ticket_period(created_at,priority), deadlines(status,resolution_due), timeline(ticket_id,id), inbox(recipient,read_at), audit_filter(action,created_at) and session_owner(user_id,revoked,expires_at).
* The catalogue revision added catalogue, audit resource type, engineer and date on maintenance rows, and three separate reason fields. These columns are mapped directly. Historical events are not inferred from a single old reason string.
* ReferenceData runs before optional bootstrap and demonstration runners. It supplies missing LOW 240/2880, MEDIUM 120/1440, HIGH 30/240 and CRITICAL 15/120 minute targets. For each of HARDWARE, SOFTWARE, NETWORKING, SECURITY, VPN, EMAIL, PRINTER, ACCESS_MANAGEMENT and OTHER it supplies a CATEGORY and a SKILL. Primary-key conflicts preserve existing settings, disabled codes and custom records. No users or business records are seeded by this initializer. Invalid targets or a missing active OTHER category fail startup.
* When Hibernate adds previously absent columns, active defaults to true, category to OTHER and resource_type to GENERAL. Existing inactive users stay inactive. Department, asset and historical resolution deadlines remain unknown where unavailable. Do not fabricate elapsed times. Review partially upgraded schemas with existing nullable columns separately.

### Safe transition for first-version databases

Stop other writers. Make a verified backup and test on a restored copy before pointing the application at valuable data. Confirm the JDBC URL and inspect row counts, orphan references, lengths and enum definitions. The following checks are read-only.

```sql
SELECT DATABASE(), @@version, @@session.time_zone;
SHOW TABLES;
SHOW CREATE TABLE users;
SHOW CREATE TABLE tickets;
SELECT role, COUNT(*) FROM users GROUP BY role;
SELECT status, COUNT(*) FROM tickets GROUP BY status;
SELECT COUNT(*) FROM tickets t LEFT JOIN users u ON t.created_by_id=u.id WHERE u.id IS NULL;
SELECT table_name,index_name,non_unique,GROUP_CONCAT(column_name ORDER BY seq_in_index)
FROM information_schema.statistics WHERE table_schema=DATABASE()
GROUP BY table_name,index_name,non_unique;
SELECT table_name,column_name,referenced_table_name FROM information_schema.key_column_usage
WHERE table_schema=DATABASE() AND referenced_table_name IS NOT NULL;
```

For local MySQL update, SchemaCompatibility checks native tickets.status metadata before Hibernate schema work. The first version may have restricted values to OPEN, ASSIGNED, IN_PROGRESS and RESOLVED. A recognized non-null enum without a default, comment, special attributes or invalid enum entries can be widened to VARCHAR(30) in place. Text values remain unchanged. A fully compatible eight-state enum needs no special conversion. Unexpected restricted enums stop startup for review. No table is dropped or truncated. This operation can lock the table and MySQL can commit DDL independently of application transactions.

After local startup, rerun the read-only checks. Verify original users, versions, status counts and assignments. Confirm disabled accounts and changed policy values remain intact after restart. Do not restart blindly after an error. Save diagnostics and inspect the schema before deciding whether to restore the backup.

### Production

Activate SPRING_PROFILES_ACTIVE=prod and use a runtime account without DDL privileges. Production uses validate and rejects a conflicting Hibernate DDL mode. It performs no automatic enum conversion and inserts no reference defaults. Provision tables, reviewed alterations and reference rows separately under operator control. One approach is to generate a clean schema in an isolated development database, inspect SHOW CREATE TABLE and the reference rows and apply approved differences to a staging copy first. Disable demo and admin bootstrap for routine operation. Validate does not prove completeness of indexes, foreign keys or historical business data.

Automatic update has no ordered change history, rollback plan or reliable inference of column renames, conversions and business backfills. Changes to length, precision, uniqueness, existing nullable data or foreign keys need review. Never use create, create-drop or drop for a database containing records. No replacement migration framework is installed.
