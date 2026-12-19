package com.servicedesk.service;

import com.servicedesk.security.RequestContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.context.*;
import org.springframework.transaction.event.*;

@Service
public class Journal {
    private final JdbcTemplate db;
    private final ApplicationEventPublisher events;
    public Journal(JdbcTemplate db, ApplicationEventPublisher events) {
        this.db = db;
        this.events = events;
    }

    public void audit(Long actor, String action, Long resource, String detail, boolean success) {
        db.update("insert into audit_logs(actor,action,resource_id,detail,outcome,correlation,resource_type) values(?,?,?,?,?,?,?)",
                actor,action,resource,detail,success ? "SUCCESS" : "FAILURE",RequestContext.id(),type(action));
    }

    private String type(String action) {
        if (action.startsWith("REGISTRATION_")) return "EMPLOYEE_REGISTRATION";
        if(action.startsWith("CATALOGUE")) return "CATALOGUE";
        if(action.startsWith("REPORT")) return "REPORT";
        if(action.startsWith("ASSET")) return "ASSET";
        if(action.startsWith("SLA")) return "POLICY";
        if(action.startsWith("DEPARTMENT")) return "DEPARTMENT";
        if(action.matches("TICKET.*|EDIT|INTERNAL_NOTE|COMMENT_ADDED")) return "TICKET";
        return "USER";
    }

    public record Notice(long recipient, String action, long resource) {}

    public void notify(Long user, String action, long id) {
        if (user != null) events.publishEvent(new Notice(user,action,id));
    }

    @TransactionalEventListener(phase=TransactionPhase.BEFORE_COMMIT)
    public void persist(Notice event) {
        db.update("insert into notifications(recipient,action,resource_id,message) values(?,?,?,?)",
                event.recipient(),event.action(),event.resource(),event.action().replace('_',' ')+" · #"+event.resource());
    }
}
