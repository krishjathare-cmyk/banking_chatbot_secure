package com.restApi.bankApp.banking;

import com.restApi.bankApp.entities.*;
import com.restApi.bankApp.banking.BankModels.*;
import com.restApi.bankApp.banking.BankDtos.*;
import jakarta.persistence.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;

@Service
public class SessionService {
    @PersistenceContext private EntityManager em;
    private final BCryptPasswordEncoder encoder;
    private final RateLimits limits;
    private final Clock clock;
    private final int minutes;
    private final String dummyHash;
    public SessionService(BCryptPasswordEncoder encoder, RateLimits limits, Clock clock,
        @Value("${app.security.session-minutes:30}") int minutes) {
        this.encoder=encoder; this.limits=limits; this.clock=clock; this.minutes=minutes;
        dummyHash=encoder.encode("a-dummy-password-for-timing-only");
    }

    @Transactional
    public Object register(Register input) {
        String username=input.username().trim().toLowerCase(Locale.ROOT);
        String email=input.email().trim().toLowerCase(Locale.ROOT);
        validatePassword(input.password());
        if (em.createQuery("select count(u) from Auth u where lower(u.username)=:name or lower(u.email)=:email",Long.class)
            .setParameter("name",username).setParameter("email",email).getSingleResult()>0)
            throw new ApiFailure(409,"These registration details are unavailable.");
        Account account=new Account(); account.setAccountHolderName(username); em.persist(account);
        Auth user=new Auth(); user.setUsername(username); user.setEmail(email); user.setRole("USER");
        user.setPassword(encoder.encode(input.password())); user.setAccount(account); em.persist(user); em.flush();
        audit(user.getId(),"ACCOUNT_OPENED",Integer.toString(account.getId()),"Synthetic account opened with USD 5,000 demo funds.");
        notice(username,"Welcome to SecureBank","Your simulated account is ready. All funds and products are fictional.");
        return profile(user);
    }

    @Transactional(noRollbackFor=ApiFailure.class)
    public Object login(Login input) {
        String name=input.username().trim().toLowerCase(Locale.ROOT);
        if (!limits.allow("login:"+name,10)) throw new ApiFailure(429,"Too many sign-in attempts. Try again in a minute.");
        List<Auth> users=em.createQuery("select u from Auth u where lower(u.username)=:name",Auth.class)
            .setParameter("name",name).setMaxResults(1).getResultList();
        Auth user=users.isEmpty()?null:users.get(0);
        boolean valid=encoder.matches(input.password(),user==null?dummyHash:user.getPassword());
        if (user==null || !valid) throw new ApiFailure(401,"Incorrect username or password.");
        // Lock the identity: login/password-change/logout cannot race token issuance.
        em.refresh(user,LockModeType.PESSIMISTIC_WRITE);
        if(!encoder.matches(input.password(),user.getPassword())) throw new ApiFailure(401,"Incorrect username or password.");
        if(encoder.upgradeEncoding(user.getPassword())) user.setPassword(encoder.encode(input.password()));
        em.createQuery("delete from BankSession s where s.expiresAt<:now").setParameter("now",clock.instant()).executeUpdate();
        List<Session> old=em.createQuery("select s from BankSession s where s.userId=:id order by s.createdAt",Session.class)
            .setParameter("id",user.getId()).getResultList();
        while(old.size()>=5) { em.remove(old.remove(0)); }
        byte[] bytes=new byte[32]; new SecureRandom().nextBytes(bytes);
        String token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Session session=new Session(); session.setTokenHash(hash(token)); session.setUserId(user.getId());
        session.setCreatedAt(clock.instant()); session.setExpiresAt(clock.instant().plusSeconds(minutes*60L)); em.persist(session);
        audit(user.getId(),"SIGNED_IN","session","A new expiring session was created.");
        return Map.of("accessToken",token,"tokenType","Bearer","expiresAt",session.getExpiresAt(),"user",profile(user));
    }

    @Transactional(readOnly=true)
    public Optional<BankPrincipal> authenticate(String token) {
        if (token==null || !token.matches("[A-Za-z0-9_-]{43}")) return Optional.empty();
        Session session=em.find(Session.class,hash(token));
        if (session==null || !session.getExpiresAt().isAfter(clock.instant())) return Optional.empty();
        Auth user=em.find(Auth.class,session.getUserId());
        if(user==null) return Optional.empty();
        return Optional.of(new BankPrincipal(user.getId(),user.getUsername(),user.getAccount().getId(),user.getRole()));
    }

    @Transactional(readOnly=true)
    public Object me(BankPrincipal principal) { return profile(em.find(Auth.class,principal.userId())); }

    @Transactional
    public Object logout(BankPrincipal principal, String token) {
        em.find(Auth.class,principal.userId(),LockModeType.PESSIMISTIC_WRITE);
        Session session=em.find(Session.class,hash(token));
        if(session!=null) em.remove(session);
        return Map.of("message","Signed out.");
    }

    @Transactional
    public Object changePassword(BankPrincipal principal, PasswordChange input) {
        Auth user=em.find(Auth.class,principal.userId(),LockModeType.PESSIMISTIC_WRITE);
        validatePassword(input.newPassword());
        if(!encoder.matches(input.currentPassword(),user.getPassword())) throw new ApiFailure(400,"Current password is incorrect.");
        user.setPassword(encoder.encode(input.newPassword()));
        em.createQuery("delete from BankSession s where s.userId=:id").setParameter("id",principal.userId()).executeUpdate();
        audit(principal.userId(),"PASSWORD_CHANGED","identity","All sessions were revoked.");
        return Map.of("message","Password changed. Sign in again.");
    }

    public static String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch(NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    private void validatePassword(String password) {
        if(password==null || password.length()<12 || password.getBytes(StandardCharsets.UTF_8).length>72)
            throw new ApiFailure(400,"Use a password of at least 12 characters and at most 72 UTF-8 bytes.");
    }
    private Object profile(Auth user) {
        return Map.of("id",user.getId(),"username",user.getUsername(),"email",Objects.toString(user.getEmail(),""),
            "role",user.getRole(),"accountId",user.getAccount().getId());
    }
    private void audit(int userId,String action,String target,String detail) {
        Audit audit=new Audit(); audit.setUserId(userId); audit.setAction(action); audit.setTarget(target);
        audit.setDetail(detail); audit.setCreatedAt(clock.instant()); em.persist(audit);
    }
    private void notice(String username,String subject,String content) {
        Notification note=new Notification(); note.setRecipient(username); note.setSubject(subject); note.setContent(content);
        note.setSentAt(LocalDateTime.now(clock)); note.setStatus("SENT"); note.setNotificationType("IN_APP"); em.persist(note);
    }
}
