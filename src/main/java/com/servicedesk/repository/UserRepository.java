package com.servicedesk.repository;

import com.servicedesk.entity.User;
import com.servicedesk.enums.Role;
import jakarta.persistence.LockModeType;
import java.util.*;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);
    boolean existsByEmail(String email);


    boolean existsByEmployeeIdOrEmail(String employeeId, String email);
    Page<User> findByRole(Role role, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> lockUser(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<User> findByRoleOrderById(Role role);
}
