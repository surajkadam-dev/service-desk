# Ten-minute placement demonstration

## Preparation

Use a fresh isolated schema, optional demo profile, bootstrap and local documentation settings from the README. Disable bootstrap after startup. Import both docs/postman JSON files. Choose Local Desk. Set adminEmail, adminPassword and fresh employeeEmail, employeePassword, engineerEmail and engineerPassword locally. Use strong JSON-safe passwords. Leave secrets out of exports. Set fromDate and toDate around your demonstration date.

## Rehearsed path

1. Show the JPA mappings, local schema update and production validation settings. Explain how INC numbers use the generated key.
2. Run only the first collection folder in order. It registers two users, signs in as admin, promotes one engineer, submits an employee ticket, assigns it, starts work, resolves it and checks forbidden and anonymous requests. Repeat with fresh addresses. Hold alternate branches for a second ticket.
3. Before the second ticket, create a department and list it to capture departmentId. Associate the employee using the account request. Set the engineer profile to VPN and NETWORKING. Register a laptop, list assets as admin to capture assetId, then assign it to employeeId.
4. Use employeeToken to submit a HIGH ticket with category VPN and that assetId. Show the administrator ranking. Compare workload and matching skills. Assign engineerId manually. As the engineer start, HOLD with a reason, RESUME and add an internal note. Read history with employeeToken and confirm the note is absent.
5. Resolve the incident. As creator REOPEN with a reason, then start and resolve again as the engineer. CLOSE as employee. Show the version, SLA clocks, notifications and activity records.
6. Use a separate OPEN incident to demonstrate escalation. Set a policy to one minute response and five minutes resolution before creation. Wait for a monitor pass, then check escalation history and the admin inbox. Restore the policy afterward. Repeated scans should not create duplicate events of the same severity.
7. In Analytics set a 30-day range, compare trends grouped by DAY and WEEK and verify the dashboard totals against the same cohort. Check asset incidents and workload. In Reports preview TICKET_SUMMARY with identical filters. Send and Download PDF, XLSX and CSV. Inspect the PDF, spreadsheet tabs, CSV header and report history.
8. Demonstrate session invalidation last. Sign in as employee immediately before refresh because Postman uses one cookie jar. Send refresh with X-Desk, then list sessions, revoke one and verify its access token returns 401. Log in again for further calls.

The module folders are reference requests with different prerequisites. Avoid running them as one batch. The automated suite checks native HTTP behavior via MockMvc. The Postman runner is a separate manual demonstration.
