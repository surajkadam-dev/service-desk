package com.servicedesk.analytics;

import com.servicedesk.enums.*;
import com.servicedesk.service.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@Transactional(readOnly=true,timeout=20,isolation=Isolation.REPEATABLE_READ)
public class Analytics {
    public enum Grouping { DAY, WEEK, MONTH }
    public record Filter(LocalDate fromDate,LocalDate toDate,Long departmentId,Long engineerId,TicketStatus status,
                         TicketPriority priority,String category,Management.Type assetType,Grouping grouping) {}

    private final NamedParameterJdbcTemplate db;
    private final Clock clock;
    private final Accounts accounts;
    public Analytics(NamedParameterJdbcTemplate db,Clock clock,Accounts accounts) {
        this.db=db;
        this.clock=clock;
        this.accounts=accounts;
    }

    public Map<String,Object> personal() {
        var user=accounts.current();
        String scope=user.getRole()==Role.ENGINEER?"assigned_to_id":"created_by_id";
        return db.queryForMap("select count(*) total,count(resolved_at) resolved,count(first_response) responded from tickets where "
                +scope+"=:id",Map.of("id",user.getId()));
    }

    public class Query {
        private final Map<String,Object> args=new HashMap<>();
        private final LocalDate from,to;
        private final Grouping group;
        private String source="""
             from tickets t left join assets a on a.id=t.asset_id
             left join departments d on d.id=t.department_id left join users u on u.id=t.assigned_to_id
             where t.created_at>=:start and t.created_at<:endDate
             """;
        private String inventory=" from assets a where 1=1 ";

        public Query(Filter f) {
            to=f.toDate==null?LocalDate.now(clock):f.toDate;
            from=f.fromDate==null?to.minusDays(29):f.fromDate;
            group=f.grouping==null?Grouping.DAY:f.grouping;
            if(from.isAfter(to)||from.plusDays(365).isBefore(to)||from.getYear()<1970||to.getYear()>2100
                    || f.engineerId!=null && f.engineerId<1 || f.departmentId!=null && f.departmentId<1)
                throw new IllegalArgumentException();
            args.put("start",from.atStartOfDay());
            args.put("endDate",to.plusDays(1).atStartOfDay());
            args.put("soon",LocalDate.now(clock).plusDays(30));
            filter("t.department_id","dept",f.departmentId);
            filter("t.assigned_to_id","engineer",f.engineerId);
            filter("t.priority","priority",f.priority);
            filter("t.category","category",f.category);
            filter("t.status","state",f.status);
            filter("a.asset_type","assetType",f.assetType);
            if(f.assetType!=null) inventory+=" and a.asset_type=:assetType";
            if(f.departmentId!=null) inventory+=" and a.department_id=:dept";
        }

        private void filter(String column,String key,Object value) {
            if(value==null) return;
            source+=" and "+column+"=:"+key;
            args.put(key,value instanceof Enum<?> e?e.name():value);
        }

        private List<Map<String,Object>> rows(String sql) {
            return db.queryForList(sql+" limit 1001",args);
        }
        private List<Map<String,Object>> breakdown(String field) {
            return rows("select "+field+" label,count(*) amount "+source+" group by "+field+" order by amount desc");
        }

        private LocalDate period(LocalDate date) {
            return switch(group) {
                case DAY -> date;
                case WEEK -> date.minusDays(date.getDayOfWeek().getValue()-1);
                case MONTH -> date.withDayOfMonth(1);
            };
        }

        private List<Map<String,Object>> trends() {
            var series=new TreeMap<LocalDate,long[]>();
            for(LocalDate day=from;!day.isAfter(to);day=day.plusDays(1)) series.put(period(day),new long[6]);
            String[] times={"t.created_at","t.resolved_at","h.created_at","h.created_at"};
            for(int i=0;i<times.length;i++) {
                int column=i;
                String time=times[i];
                String base=i<2?source:source.replace("where t.created_at"," join activity h on t.id=h.ticket_id where t.created_at")
                        +" and h.action='"+(i==2?"SLA_BREACHED":"TICKET_REOPENED")+"'";
                String sql="select cast("+time+" as date),count(*),sum(timestampdiff(minute,t.created_at,t.resolved_at)) "
                        +base+" and "+time+">=:start and "+time+"<:endDate group by cast("+time+" as date)";
                db.query(sql,args,(org.springframework.jdbc.core.RowCallbackHandler) rs->{
                    var bucket=series.get(period(rs.getDate(1).toLocalDate()));
                    bucket[column]+=rs.getLong(2);
                    if(column==1) bucket[4]+=rs.getLong(3);
                });
            }
            List<Map<String,Object>> result=new ArrayList<>();
            series.forEach((date,v)->result.add(Map.of("label",date.toString(),"created",v[0],"resolved",v[1],
                    "breaches",v[2],"reopened",v[3],"minutes",v[1]==0?0:v[4]/v[1])));
            return result;
        }

        private static final String MISSED="""
                ((t.response_due < coalesce(t.first_response,current_timestamp) or
                t.resolution_due < coalesce(t.resolved_at,current_timestamp)) and t.status<>'CANCELLED')
                """;

        public Map<String,Object> overview() {
            Map<String,Object> data=new LinkedHashMap<>();
            var now=clock.instant();
            args.put("asOf",java.sql.Timestamp.from(now));
            args.put("warningUntil",java.sql.Timestamp.from(now.plus(Timeline.WARNING_WINDOW)));
            var kpi=new LinkedHashMap<>(db.queryForMap("""
                    select count(*) total,count(t.resolved_at) completed,
                    coalesce(avg(timestampdiff(minute,t.created_at,t.first_response)),0) response_minutes,
                    coalesce(avg(timestampdiff(minute,t.created_at,t.resolved_at)),0) resolution_minutes,
                    count(case when t.status in ('OPEN','ASSIGNED','REOPENED','IN_PROGRESS','ON_HOLD')
                        and ((t.first_response is null and t.response_due>:asOf and t.response_due<=:warningUntil)
                          or (t.resolution_due>:asOf and t.resolution_due<=:warningUntil)) then 1 end) at_risk,
                    count(case when t.status not in ('RESOLVED','CANCELLED','CLOSED') then 1 end) backlog,
                    count(case when t.resolved_at is not null and t.response_due is not null then 1 end) measured,
                    count(case when t.resolved_at<=t.resolution_due and t.first_response<=t.response_due then 1 end) compliant,
                    count(case when
                    """+MISSED+" then 1 end) breached "+source,args));
            kpi.putAll(db.queryForMap("""
                    select count(*) assets,count(case when status='UNDER_MAINTENANCE' then 1 end) maintenance,
                    count(case when warranty between current_date and :soon then 1 end) expiring
                    """+inventory,args));
            kpi.put("engineers",db.queryForObject("select count(*) from users where active=true and role='ENGINEER'",args,Long.class));
            long total=((Number)kpi.get("total")).longValue();
            long measured=((Number)kpi.get("measured")).longValue();
            long compliant=((Number)kpi.get("compliant")).longValue();
            kpi.put("resolutionRate",total==0?0:100.0*((Number)kpi.get("completed")).longValue()/total);
            kpi.put("slaCompliance",measured==0?0:100.0*compliant/measured);
            for(var state:TicketStatus.values()) kpi.put(state.name(),0);
            var statuses=breakdown("t.status");
            statuses.forEach(row->kpi.put(row.get("label").toString(),row.get("amount")));
            data.put("sla",List.of(Map.of("label","Met","amount",compliant),Map.of("label","Missed","amount",measured-compliant)));
            data.put("metrics",kpi);
            data.put("status",statuses);
            data.put("priority",breakdown("t.priority"));
            data.put("category",breakdown("t.category"));
            data.put("departments",breakdown("coalesce(d.name,'Unallocated')"));
            data.put("assetStatus",rows("select status label,count(*) amount "+inventory+" group by status"));
            data.put("trends",trends());
            data.put("engineers",performance());
            data.put("incidents",rows("select a.tag label,count(*) amount "+source+" and a.id is not null group by a.tag order by amount desc"));
            return data;
        }

        private List<Map<String,Object>> performance() {
            return rows("""
                    select u.id,u.name label,count(*) assigned,count(t.resolved_at) completed,
                    count(case when t.status in ('ASSIGNED','IN_PROGRESS','ON_HOLD','REOPENED') then 1 end) workload
                    """+source+" and u.id is not null group by u.id,u.name order by workload desc");
        }

        public List<Map<String,Object>> chart(String key) {
            return switch(key) {
                case "status" -> breakdown("t.status");
                case "priority" -> breakdown("t.priority");
                case "category" -> breakdown("t.category");
                case "departments" -> breakdown("coalesce(d.name,'Unallocated')");
                case "incidents" -> rows("select a.tag label,count(*) amount "+source+" and a.id is not null group by a.tag order by amount desc");
                case "assetStatus" -> rows("select status label,count(*) amount "+inventory+" group by status");
                case "performance","workload" -> performance();
                case "sla" -> rows("select case when t.resolved_at<=t.resolution_due and t.first_response<=t.response_due then 'Met' else 'Missed' end label,count(*) amount "
                        +source+" and t.resolved_at is not null and t.response_due is not null group by 1");
                default -> trends().stream().map(row->{
                    Map<String,Object> slice=new LinkedHashMap<>();
                    slice.put("label",row.get("label"));
                    for(String name:key.split(" ")) slice.put(name,row.get(name));
                    return slice;
                }).toList();
            };
        }

        public List<Map<String,Object>> report(String type) {
            return switch(type) {
                case "TICKET_SUMMARY" -> breakdown("t.status");
                case "DETAILED_INCIDENT" -> rows("select t.id,t.title,t.status,t.category,t.priority,t.created_at,t.resolved_at "+source+" order by t.id");
                case "ENGINEER_PERFORMANCE","ENGINEER_WORKLOAD" -> performance();
                case "SLA_COMPLIANCE" -> rows("select t.id,t.response_due,t.first_response,t.resolution_due,t.resolved_at,"+MISSED+" breached "+source);
                case "SLA_ESCALATION" -> rows("select t.id,h.action,h.note,h.created_at "+source.replace("where t.created_at",
                        " join activity h on h.ticket_id=t.id where t.created_at")+" and h.event_key is not null");
                case "ASSET_INVENTORY" -> rows("select a.tag,a.name,a.asset_type,a.status,a.cost,a.warranty "+inventory);
                case "ASSET_MAINTENANCE" -> rows("select a.tag,h.maintenance_date,h.engineer_id,h.cost,h.ticket_id "+
                        inventory.replace(" where"," join asset_history h on h.asset_id=a.id where")+
                        " and h.action='MAINTENANCE' and h.maintenance_date>=:start and h.maintenance_date<:endDate");
                case "DEPARTMENT_PERFORMANCE" -> rows("select d.name,count(*) total,count(t.resolved_at) completed "+source+" group by d.name");
                case "AUDIT_SECURITY" -> rows("select actor,action,outcome,created_at from audit_logs where created_at>=:start and created_at<:endDate");
                case "EXECUTIVE_SUMMARY" -> List.of(db.queryForMap("select count(*) total,count(t.resolved_at) completed,count(case when "+MISSED+" then 1 end) breached "+source,args));
                default -> throw new IllegalArgumentException();
            };
        }
    }

    public List<Map<String,Object>> chart(Filter filter,String key) { return new Query(filter).chart(key); }
    public Map<String,Object> overview(Filter f) { return new Query(f).overview(); }
    public List<Map<String,Object>> report(Filter f,String type) { return new Query(f).report(type); }
}
