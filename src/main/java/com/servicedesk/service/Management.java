package com.servicedesk.service;

import com.servicedesk.enums.*;
import com.servicedesk.repository.*;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.AccessDeniedException;

@Service
@Transactional
public class Management {
    private final JdbcTemplate db;
    private final Accounts accounts;
    private final Journal journal;
    private final UserRepository users;
    private final TicketRepository tickets;

    public Management(JdbcTemplate db,Accounts accounts,Journal journal,UserRepository users,TicketRepository tickets) {
        this.db=db;
        this.accounts=accounts;
        this.journal=journal;
        this.users=users;
        this.tickets=tickets;
    }

    private long actor() { return accounts.current().getId(); }
    private boolean admin() { return accounts.current().getRole()==Role.ADMIN; }
    private void audit(String action,Long id) { journal.audit(actor(),action,id,null,true); }
    private int offset(int page) {
        if(page<0 || page>100000) throw new IllegalArgumentException();
        return page*50;
    }

    public enum Kind { CATEGORY, SKILL }
    public record Catalogue(@NotNull Kind kind,@NotBlank @Pattern(regexp="[A-Z][A-Z0-9_]{0,49}") String code,
                            @NotNull Boolean active) {}

    public List<Map<String,Object>> catalogue(Kind kind) {
        return db.queryForList("select code,active from catalogue where kind=? order by code",kind.name());
    }

    public void catalogue(Catalogue input) {
        if(input.kind==Kind.CATEGORY && input.code.equals("OTHER") && !input.active) throw new IllegalStateException();
        db.update("insert into catalogue(kind,code,active) values(?,?,?) on duplicate key update active=?",
                input.kind.name(),input.code,input.active,input.active);
        journal.audit(actor(),"CATALOGUE",null,input.kind+" "+input.code+" "+input.active,true);
    }

    public record Department(Long id,@NotBlank @Size(max=100) String name,@NotBlank @Size(max=32) String code,
                             @Size(max=500) String description,@NotNull Boolean active) {}
    public record Profile(@NotNull @Size(max=500) String skills,@NotNull @Size(max=60) String specialty,
                          @Min(1) @Max(100) int capacity,@NotNull Boolean available,@NotNull @Min(0) @Max(80) Integer experience) {}
    public record Policy(@NotNull TicketPriority priority,@Min(1) @Max(525600) int responseMinutes,
                         @Min(1) @Max(525600) int resolutionMinutes) {}
    public record Account(Long departmentId,@NotNull Boolean active) {}
    public enum Type { LAPTOP, DESKTOP, ROUTER, SWITCH, PRINTER, SERVER, MONITOR, FIREWALL, OTHER }
    public record Asset(Long id,@NotBlank @Size(max=64) String tag,@NotBlank @Size(max=120) String name,
                        @NotNull Type type,@Size(max=100) String manufacturer,@Size(max=100) String model,@Size(max=120) String serialNumber,LocalDate purchased,
                        @PositiveOrZero @Digits(integer=12,fraction=2) BigDecimal cost,LocalDate warranty,@Size(max=150) String location,Long departmentId) {}
    public enum Move { ASSIGN, TRANSFER, RETURN, MAINTENANCE, RETIRE }
    public record Movement(@NotNull Move action,Long ownerId,@Size(max=1000) String note,
                           @PositiveOrZero @Digits(integer=12,fraction=2) BigDecimal cost,Long ticketId,Long engineerId,@PastOrPresent LocalDate maintenanceDate) {}

    public List<Map<String,Object>> departments() {
        return db.queryForList("select * from departments order by name");
    }

    public void department(Department d) {
        if(d.id==null) db.update("insert into departments(name,code,description,active) values(?,?,?,?)",d.name,d.code,d.description,d.active);
        else if(db.update("update departments set name=?,code=?,description=?,active=?,updated_at=current_timestamp where id=?",
                d.name,d.code,d.description,d.active,d.id)==0) throw new NoSuchElementException();
        audit("DEPARTMENT",d.id);
    }

    public List<Map<String,Object>> people(Long department,int page) {
        return db.queryForList("""
                select u.id,u.name,u.role,u.active,u.department_id,p.skills,p.specialty,p.capacity,p.experience,p.available
                from users u left join engineer_profiles p on p.user_id=u.id
                where (? is null or u.department_id=?) order by u.id limit 50 offset ?
                """,department,department,offset(page));
    }

    public void account(long id,Account a) {
        var admins=users.findByRoleOrderById(Role.ADMIN);
        var user=users.lockUser(id).orElseThrow();
        if (!a.active && user.isActive()) {
            if (user.getRole()==Role.ADMIN && admins.stream().filter(com.servicedesk.entity.User::isActive).count()<2
                    || tickets.existsByAssignedToIdAndStatusIn(id,Dispatch.ACTIVE)) throw new IllegalStateException();
            db.update("update sessions set revoked=true where user_id=?",id);
        }
        if(a.departmentId!=null && db.queryForObject("select count(*) from departments where id=? and active=true",
                Integer.class,a.departmentId)==0) throw new IllegalStateException();
        db.update("update users set active=?,department_id=?,updated_at=current_timestamp where id=?",a.active,a.departmentId,id);
        audit(a.active?"ACCOUNT_ENABLED":"ACCOUNT_DISABLED",id);
    }

    public void profile(long id,Profile p) {
        if(users.lockUser(id).orElseThrow().getRole()!=Role.ENGINEER) throw new IllegalStateException();
        var skills=db.queryForList("select code from catalogue where kind='SKILL' and active=true",String.class);
        if(Arrays.stream(p.skills.split(",")).map(String::strip).anyMatch(skill->!skills.contains(skill)))
            throw new IllegalArgumentException();
        if(db.queryForObject("select count(*) from tickets where assigned_to_id=? and status in ('ASSIGNED','IN_PROGRESS','ON_HOLD','REOPENED')",
                Integer.class,id)>p.capacity) throw new IllegalStateException();
        db.update("""
                insert into engineer_profiles(user_id,skills,specialty,capacity,available,experience) values(?,?,?,?,?,?)
                on duplicate key update skills=?,specialty=?,capacity=?,available=?,experience=?
                """,id,p.skills,p.specialty,p.capacity,p.available,p.experience,p.skills,p.specialty,p.capacity,p.available,p.experience);
        audit("PROFILE",id);
    }

    @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void availability(boolean available) {
        if(accounts.current().getRole()!=Role.ENGINEER) throw new AccessDeniedException("Engineer");
        users.lockUser(actor()).orElseThrow();
        db.update("""
                insert into engineer_profiles(user_id,skills,specialty,capacity,available,experience) values(?,'','',5,?,0)
                on duplicate key update available=?
                """,actor(),available,available);
    }

    public List<Map<String,Object>> policies() { return db.queryForList("select * from sla_policies"); }
    public void policy(Policy p) {
        if(p.resolutionMinutes<p.responseMinutes) throw new IllegalArgumentException();
        db.update("update sla_policies set response_minutes=?,resolution_minutes=? where priority=?",
                p.responseMinutes,p.resolutionMinutes,p.priority.name());
        audit("SLA_POLICY",null);
    }

    public List<Map<String,Object>> escalations(int page) {
        return db.queryForList("select * from activity where event_key is not null order by id desc limit 50 offset ?",offset(page));
    }

    public void asset(Asset a) {
        if(a.purchased!=null && a.warranty!=null && a.warranty.isBefore(a.purchased)) throw new IllegalArgumentException();
        if(a.id==null) db.update("""
                insert into assets(tag,name,asset_type,manufacturer,model,serial_number,purchased,cost,warranty,location,department_id,status)
                values(?,?,?,?,?,?,?,?,?,?,?,'AVAILABLE')
                """,a.tag,a.name,a.type.name(),a.manufacturer,a.model,a.serialNumber,a.purchased,a.cost,a.warranty,a.location,a.departmentId);
        else if(db.update("""
                update assets set tag=?,name=?,asset_type=?,manufacturer=?,model=?,serial_number=?,purchased=?,cost=?,
                warranty=?,location=?,department_id=?,updated_at=current_timestamp where id=? and status<>'RETIRED'
                """,a.tag,a.name,a.type.name(),a.manufacturer,a.model,a.serialNumber,a.purchased,a.cost,a.warranty,a.location,a.departmentId,a.id)==0)
            throw new IllegalStateException();
        audit("ASSET",a.id);
    }

    public List<Map<String,Object>> assets(String q,String status,int page) {
        return db.queryForList("""
                select a.*,case when warranty is null then 'UNKNOWN' when warranty<current_date then 'EXPIRED' else 'COVERED' end coverage
                from assets a where (a.tag like ? or a.name like ?) and (?='' or a.status=?)
                and (?=true or owner_id=? or exists(select 1 from tickets t where t.asset_id=a.id and t.assigned_to_id=? and ?=true))
                order by a.id desc limit 50 offset ?
                ""","%"+q+"%","%"+q+"%",status,status,admin(),actor(),actor(),accounts.current().getRole()==Role.ENGINEER,offset(page));
    }

    public void move(long id,Movement m) {
        var states=db.queryForList("select status from assets where id=? for update",String.class,id);
        if(states.isEmpty()) throw new NoSuchElementException();
        String state=states.getFirst();
        if(state.equals("RETIRED")) throw new IllegalStateException();
        if (m.action!=Move.MAINTENANCE && (m.engineerId!=null || m.cost!=null || m.maintenanceDate!=null))
            throw new IllegalArgumentException();
        Long owner=null;
        String next=switch(m.action) {
            case ASSIGN, TRANSFER -> {
                if(!state.equals(m.action==Move.ASSIGN?"AVAILABLE":"ASSIGNED") || m.ownerId==null
                        || !users.lockUser(m.ownerId).orElseThrow().isActive()) throw new IllegalStateException();
                owner=m.ownerId;
                journal.notify(owner,"ASSET_ASSIGNED",id);
                yield "ASSIGNED";
            }
            case RETURN -> {
                if(!Set.of("ASSIGNED","UNDER_MAINTENANCE").contains(state)) throw new IllegalStateException();
                yield "AVAILABLE";
            }
            case MAINTENANCE -> {
                if(m.note==null || m.note.isBlank() || m.engineerId==null || users.findById(m.engineerId).orElseThrow().getRole()!=Role.ENGINEER) throw new IllegalArgumentException();
                yield "UNDER_MAINTENANCE";
            }
            case RETIRE -> {
                if(state.equals("ASSIGNED")) throw new IllegalStateException();
                yield "RETIRED";
            }
        };
        if(m.ticketId!=null && db.queryForObject("select count(*) from tickets where id=? and asset_id=?",Integer.class,m.ticketId,id)!=1)
            throw new IllegalArgumentException();
        db.update("update assets set owner_id=?,status=?,updated_at=current_timestamp where id=?",owner,next,id);
        db.update("insert into asset_history(asset_id,actor,owner_id,action,note,cost,ticket_id,engineer_id,maintenance_date) values(?,?,?,?,?,?,?,?,?)",
                id,actor(),owner,m.action.name(),m.note,m.cost,m.ticketId,m.engineerId,m.action==Move.MAINTENANCE ? Objects.requireNonNullElse(m.maintenanceDate,LocalDate.now(java.time.ZoneOffset.UTC)):null);
        audit("ASSET_"+m.action,id);
    }

    public List<Map<String,Object>> assetHistory(long id) {
        return db.queryForList("select * from asset_history where asset_id=? order by id desc limit 100",id);
    }
    public List<Map<String,Object>> incidents(long id) {
        return db.queryForList("select id,title,status,created_at from tickets where asset_id=? order by id desc limit 100",id);
    }
    public List<Map<String,Object>> auditLog(String action,int page) {
        return db.queryForList("select * from audit_logs where action like ? escape '!' order by id desc limit 50 offset ?",action.replace("!","!!").replace("_","!_").replace("%","!%")+"%",offset(page));
    }
    public List<Map<String,Object>> notifications(int page) {
        return db.queryForList("select * from notifications where recipient=? order by id desc limit 50 offset ?",actor(),offset(page));
    }
    public long unread() {
        return db.queryForObject("select count(*) from notifications where recipient=? and read_at is null",Long.class,actor());
    }
    public void read(Long id) {
        db.update("update notifications set read_at=current_timestamp where recipient=? and read_at is null and (? is null or id=?)",actor(),id,id);
    }
}
