package com.servicedesk.service;

import com.servicedesk.security.Tokens;
import com.servicedesk.dto.auth.Login;
import java.security.*;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(noRollbackFor=BadCredentialsException.class)
public class Sessions {
    private final JdbcTemplate db;
    private final Tokens tokens;
    private final Accounts accounts;
    private final Journal journal;
    private final Clock clock;
    private final PasswordEncoder encoder;
    private final SecureRandom random = new SecureRandom();

    public Sessions(JdbcTemplate db, Tokens tokens, Accounts accounts, Journal journal, Clock clock, PasswordEncoder encoder) {
        this.db=db;
        this.tokens=tokens;
        this.accounts=accounts;
        this.journal=journal;
        this.clock=clock;
        this.encoder=encoder;
    }

    public record Grant(Login.Token token,String refresh) {
        public String toString() { return "Grant[redacted]"; }
    }

    private String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    private Grant issue(long user,String sid) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        db.update("insert into refresh_tokens(digest,session_id) values(?,?)",digest(secret),sid);
        return new Grant(tokens.issue(user,sid),secret);
    }

    public Grant login(Login input) {
        // Lock the matching account before password verification so a concurrent password
        // change cannot leave a newly created session based on the old password.
        db.queryForList("select id from users where email=? for update",Long.class,input.email().strip().toLowerCase(Locale.ROOT));
        long id;
        try {
            id=accounts.authenticate(input);
        } catch (AuthenticationException ex) {
            journal.audit(null,"LOGIN",null,null,false);
            throw new BadCredentialsException("Invalid");
        }
        if (!Boolean.TRUE.equals(db.queryForObject("select active from users where id=? for update",Boolean.class,id))) {
            journal.audit(id,"LOGIN",id,null,false);
            throw new BadCredentialsException("Inactive");
        }
        String sid=UUID.randomUUID().toString();
        Instant now=clock.instant();
        db.update("insert into sessions(id,user_id,created_at,expires_at) values(?,?,?,?)",
                sid,id,Timestamp.from(now),Timestamp.from(now.plus(Duration.ofDays(7))));
        journal.audit(id,"LOGIN",id,null,true);
        return issue(id,sid);
    }

    public Grant rotate(String raw) {
        String hash=digest(raw);
        var entries=db.query("select session_id,consumed from refresh_tokens where digest=? for update",
                (rs,i)->new Entry(rs.getString(1),rs.getBoolean(2)),hash);
        if (entries.isEmpty()) throw new BadCredentialsException("Invalid");
        Entry entry=entries.getFirst();
        var ids=db.queryForList("select user_id from sessions where id=? and revoked=false and expires_at>? for update",
                Long.class,entry.sid(),Timestamp.from(clock.instant()));
        if (ids.isEmpty()) throw new BadCredentialsException("Invalid");
        Long id=ids.getFirst();
        if (entry.used()) {
            revoke(id,entry.sid());
            journal.audit(id,"TOKEN_REUSE",id,null,false);
            journal.notify(id,"SECURITY_ALERT",id);
            throw new BadCredentialsException("Reuse");
        }
        db.update("update refresh_tokens set consumed=true where digest=?",hash);
        return issue(id,entry.sid());
    }

    private record Entry(String sid,boolean used) {}

    public List<Map<String,Object>> list(long id) {
        return db.queryForList("select id,created_at,expires_at from sessions where user_id=? and revoked=false and expires_at>current_timestamp",id);
    }

    public void logout(long id,String sid,boolean all) {
        revoke(id,all?null:sid);
        if(!all) journal.audit(id,"LOGOUT",id,null,true);
    }

    public void revoke(long id,String sid) {
        if (sid==null) db.update("update sessions set revoked=true where user_id=?",id);
        else db.update("update sessions set revoked=true where user_id=? and id=?",id,sid);
        journal.audit(id,sid==null?"LOGOUT_ALL":"REVOKE_SESSION",id,null,true);
    }

    public void password(String oldPassword,String next) {
        Long id=accounts.current().getId();
        String hash=db.queryForObject("select password_hash from users where id=? for update",String.class,id);
        if (next.getBytes(StandardCharsets.UTF_8).length>72 || oldPassword.getBytes(StandardCharsets.UTF_8).length>72)
            throw new IllegalArgumentException();
        if (!encoder.matches(oldPassword,hash)) throw new BadCredentialsException("Invalid");
        db.update("update users set password_hash=?,updated_at=current_timestamp where id=?",encoder.encode(next),id);
        revoke(id,null);
        journal.audit(id,"PASSWORD_CHANGE",id,null,true);
    }
}
