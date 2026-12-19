package com.servicedesk.service;

import com.servicedesk.dto.Listing;
import com.servicedesk.dto.registration.*;
import com.servicedesk.entity.EmployeeRegistration;
import com.servicedesk.enums.RegistrationStatus;
import com.servicedesk.exception.InvalidRegistrationException;
import com.servicedesk.repository.EmployeeRegistrationRepository;
import com.servicedesk.repository.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class EmployeeRegistrationService {
    private final EmployeeRegistrationRepository registrations;
    private final UserRepository users;
    private final Accounts accounts;
    private final Journal journal;
    private final RegistrationCodeService codes;
    private final Clock clock;
    private final Duration validity;

    public EmployeeRegistrationService(EmployeeRegistrationRepository registrations, UserRepository users,
            Accounts accounts, Journal journal, RegistrationCodeService codes, Clock clock,
            @Value("${app.registration.code-validity-hours:24}") long hours) {
        if (hours < 1) throw new IllegalArgumentException("Registration validity must be positive");
        this.registrations = registrations;
        this.users = users;
        this.accounts = accounts;
        this.journal = journal;
        this.codes = codes;
        this.clock = clock;
        this.validity = Duration.ofHours(hours);
    }

    @PreAuthorize("hasRole('ADMIN')")
    public RegistrationCodeResponse authorise(AuthoriseEmployeeRequest input) {
        if (registrations.existsByEmployeeIdOrEmail(input.employeeId(), input.email())) {
            throw new IllegalStateException();
        }
        var admin = accounts.current();
        var registration = new EmployeeRegistration(input.employeeId(), input.email(), admin, clock.instant());
        return issue(registration, admin.getId(), "REGISTRATION_AUTHORISED");
    }

    @PreAuthorize("hasRole('ADMIN')")
    public RegistrationCodeResponse regenerate(long id) {
        var registration = registrations.lockById(id).orElseThrow();
        return issue(registration, accounts.current().getId(), "REGISTRATION_REGENERATED");
    }

    private RegistrationCodeResponse issue(EmployeeRegistration registration, Long admin, String action) {
        if (users.existsByEmployeeIdOrEmail(registration.getEmployeeId(), registration.getEmail())) {
            throw new IllegalStateException();
        }
        String code = codes.generate();
        Instant now = clock.instant();
        Instant expires = now.plus(validity);
        registration.issue(codes.hash(code), now, expires);
        registrations.saveAndFlush(registration);
        journal.audit(admin, action, registration.getId(), null, true);
        return new RegistrationCodeResponse(registration.getId(), registration.getEmployeeId(),
                registration.getEmail(), code, RegistrationStatus.PENDING, expires);
    }

    @PreAuthorize("hasRole('ADMIN')")
    public void revoke(long id) {
        var registration = registrations.lockById(id).orElseThrow();
        registration.revoke(clock.instant());
        journal.audit(accounts.current().getId(), "REGISTRATION_REVOKED", id, null, true);
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public Listing<RegistrationSummary> list(Listing.Options options, RegistrationStatus status) {
        Instant now = clock.instant();
        Specification<EmployeeRegistration> filter = (root, query, cb) -> {
            if (status == null) return cb.conjunction();
            var unused = cb.and(root.get("usedAt").isNull(), root.get("revokedAt").isNull());
            return switch (status) {
                case REGISTERED -> root.get("usedAt").isNotNull();
                case REVOKED -> root.get("revokedAt").isNotNull();
                case PENDING -> cb.and(unused, cb.greaterThan(root.get("expiresAt"), now));
                case EXPIRED -> cb.and(unused, cb.lessThanOrEqualTo(root.get("expiresAt"), now));
            };
        };
        var page = options.pageable("id", "createdAt", "expiresAt", "employeeId", "email");
        return Listing.of(registrations.findAll(filter, page).map(row -> row.summary(now)));
    }

    // The caller holds this lock through the user insert and the consumption update.
    @Transactional(propagation = Propagation.MANDATORY)
    public EmployeeRegistration verify(String employeeId, String email, String code) {
        var row = registrations.findByEmployeeId(employeeId).orElseThrow(InvalidRegistrationException::new);
        if (!row.getEmployeeId().equals(employeeId) || !row.getEmail().equals(email)
                || row.status(clock.instant()) != RegistrationStatus.PENDING
                || !row.matchesHash(codes.hash(code))
                || users.existsByEmployeeIdOrEmail(employeeId, email)) {
            throw new InvalidRegistrationException();
        }
        return row;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void complete(EmployeeRegistration registration, Long userId) {
        Instant now = clock.instant();
        if (registration.status(now) != RegistrationStatus.PENDING) throw new InvalidRegistrationException();
        registration.consume(now);
        journal.audit(userId, "REGISTRATION_COMPLETED", registration.getId(), null, true);
    }
}
