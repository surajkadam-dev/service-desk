package com.servicedesk.repository;

import com.servicedesk.entity.Ticket;
import com.servicedesk.enums.*;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.*;
import jakarta.persistence.criteria.Predicate;
import java.util.*;

public interface TicketRepository extends JpaRepository<Ticket, Long>, JpaSpecificationExecutor<Ticket> {
    boolean existsByAssignedToIdAndStatusIn(Long id, Collection<TicketStatus> statuses);
    long countByStatus(TicketStatus status);

    default Page<Ticket> search(Long creator, Long engineer, TicketStatus status,
                                TicketPriority priority,String q,Pageable pageable) {
        Specification<Ticket> criteria=(root,query,builder)->{
            List<Predicate> filters=new ArrayList<>();
            if(creator!=null) filters.add(builder.equal(root.get("createdBy").get("id"),creator));
            if(engineer!=null) filters.add(builder.equal(root.get("assignedTo").get("id"),engineer));
            if(status!=null) filters.add(builder.equal(root.get("status"),status));
            if(priority!=null) filters.add(builder.equal(root.get("priority"),priority));
            if(q!=null && !q.isBlank()) {
                if(q.length()>150) throw new IllegalArgumentException();
                String needle=q.strip().toLowerCase(Locale.ROOT);
                if(needle.matches("inc-[0-9]{1,18}")) filters.add(builder.equal(root.get("id"),Long.parseLong(needle.substring(4))));
                else filters.add(builder.like(builder.lower(root.get("title")),
                        "%"+needle.replace("!","!!").replace("%","!%").replace("_","!_")+"%",'!'));
            }
            return builder.and(filters.toArray(Predicate[]::new));
        };
        return findAll(criteria,pageable);
    }
}
