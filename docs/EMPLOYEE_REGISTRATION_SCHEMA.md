# Employee registration schema

The public registration contract changes when the backend is deployed. Coordinate the frontend rollout. Existing accounts still sign in with email and password. Registration requires an administrator-issued employee ID, matching email and code.

## Development

Keep the existing Hibernate update setting. Before startup, back up the database and check whether the new table or column already exists. After startup verify the column types, unique indexes and foreign key with SHOW CREATE TABLE. In particular, check the unique index on the new column of the existing users table. The application does not backfill IDs or change ticket references.

## Production

The production profile uses schema validation. Apply the missing additions before starting the updated backend. Review the following MySQL example against the deployed schema and test it on a copy first. It assumes a signed BIGINT users.id and an installation without these additions. MySQL DDL can commit independently. Do not rerun statements for objects that already exist.

```sql
ALTER TABLE users
  ADD COLUMN employee_id VARCHAR(64) NULL,
  ADD CONSTRAINT uq_users_employee_id UNIQUE (employee_id);

CREATE TABLE employee_registrations (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  employee_id VARCHAR(64) NOT NULL,
  email VARCHAR(255) NOT NULL,
  code_hash VARCHAR(64) NULL,
  expires_at DATETIME(6) NOT NULL,
  used_at DATETIME(6) NULL,
  revoked_at DATETIME(6) NULL,
  created_by BIGINT NOT NULL,
  created_at DATETIME(6) NOT NULL,
  updated_at DATETIME(6) NOT NULL,
  CONSTRAINT uq_registration_employee UNIQUE (employee_id),
  CONSTRAINT uq_registration_email UNIQUE (email),
  CONSTRAINT fk_registration_admin FOREIGN KEY (created_by) REFERENCES users(id)
) ENGINE=InnoDB;
```

Use the same email collation as users.email. The unique employee ID index also supports the locking lookup. Keep JDBC timestamps in UTC. The code hash is cleared on use or revocation. Status is derived from timestamps. Configure the validity period with REGISTRATION_CODE_VALIDITY_HOURS, a positive integer defaulting to 24.

## Existing employees

Multiple legacy and bootstrap accounts may retain a null employee ID. Never create another account to attach an ID. A future administrator-only reconciliation process should verify the existing account and official records, lock the user, check both tables for conflicts and record the assignment in the existing audit log. No public or general account-edit endpoint can change this field.

Reissue replaces the hash and expiry on the same pending or expired record. Registered and revoked rows retain their unique identifiers. Reactivating a revoked authorisation is outside this implementation.
