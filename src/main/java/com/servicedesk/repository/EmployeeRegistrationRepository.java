package com.servicedesk.repository;

import com.servicedesk.entity.EmployeeRegistration;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;

public interface EmployeeRegistrationRepository extends JpaRepository<EmployeeRegistration, Long>,
        JpaSpecificationExecutor<EmployeeRegistration> {
    boolean existsByEmployeeIdOrEmail(String employeeId, String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<EmployeeRegistration> findByEmployeeId(String employeeId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from EmployeeRegistration r where r.id = :id")
    Optional<EmployeeRegistration> lockById(Long id);
}
