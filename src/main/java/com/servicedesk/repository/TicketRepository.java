package com.servicedesk.repository;

import com.servicedesk.entity.Ticket;
import com.servicedesk.enums.*;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

public interface TicketRepository extends JpaRepository<Ticket, Long> {
    boolean existsByAssignedToIdAndStatusNot(Long id, TicketStatus status);
    long countByStatus(TicketStatus status);

    @Query("""
        select t from Ticket t where (:creator is null or t.createdBy.id = :creator)
        and (:engineer is null or t.assignedTo.id = :engineer)
        and (:status is null or t.status = :status)
        and (:priority is null or t.priority = :priority)
        """)
    Page<Ticket> search(Long creator, Long engineer, TicketStatus status,
                        TicketPriority priority, Pageable pageable);
}
