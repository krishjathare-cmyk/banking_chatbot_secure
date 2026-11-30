package com.restApi.bankApp.banking;

import com.restApi.bankApp.banking.BankModels.*;
import com.restApi.bankApp.entities.*;
import jakarta.persistence.*;
import org.springframework.beans.factory.annotation.Value;
import java.math.*;
import java.time.*;
import java.util.*;

public abstract class BankSupport {
    @PersistenceContext protected EntityManager em;
    @Value("${app.demo.enabled:true}") protected boolean demoEnabled;
    protected final Clock clock;
    protected static final BigDecimal ZERO=new BigDecimal("0.00");
    protected BankSupport(Clock clock) { this.clock=clock; }
    protected Account lockAccount(int id) {
        Account account=em.find(Account.class,id,LockModeType.PESSIMISTIC_WRITE);
        if(account!=null) em.refresh(account);
        return account;
    }
    protected Account lockedAccount(BankPrincipal user) { return lockAccount(user.accountId()); }
    protected void debit(Account account,BigDecimal amount) {
        amount=money(amount);
        if(account.getBalance().compareTo(amount)<0) throw new ApiFailure(409,"Insufficient available funds.");
        account.setBalance(account.getBalance().subtract(amount));
    }
    protected void credit(Account account,BigDecimal amount) {
        BigDecimal balance=account.getBalance().add(money(amount));
        if(balance.compareTo(new BigDecimal("999999999999.99"))>0) throw new ApiFailure(409,"Account balance limit exceeded.");
        account.setBalance(balance);
    }
    protected BigDecimal money(BigDecimal amount) {
        if(amount==null || amount.signum()<=0) throw new ApiFailure(400,"Amount must be positive.");
        try { return amount.setScale(2,RoundingMode.UNNECESSARY); }
        catch(ArithmeticException e) { throw new ApiFailure(400,"Use at most two decimal places."); }
    }
    protected Transaction ledger(Account from,Account to,BigDecimal amount,String description) {
        Transaction transaction=new Transaction(); transaction.setFromAccount(from); transaction.setToAccount(to); transaction.setAmount(amount);
        transaction.setDescription(description); transaction.setTimestamp(LocalDateTime.now(clock)); em.persist(transaction); em.flush(); return transaction;
    }
    protected void event(BankPrincipal user,String action,String target,String detail) {
        Audit audit=new Audit(); audit.setUserId(user.userId()); audit.setAction(action); audit.setTarget(target);
        audit.setDetail(detail); audit.setCreatedAt(clock.instant()); em.persist(audit);
        notice(user.username(),action.replace('_',' '),detail);
    }
    protected void notice(String recipient,String subject,String content) {
        Notification note=new Notification(); note.setRecipient(recipient); note.setSubject(subject); note.setContent(content);
        note.setSentAt(LocalDateTime.now(clock)); note.setNotificationType("IN_APP"); note.setStatus("SENT"); em.persist(note);
    }
    protected void requireDemo() { if(!demoEnabled) throw new ApiFailure(403,"Explicit demo operations are disabled."); }
    protected void page(int limit,int offset) {
        if(limit<1 || limit>100 || offset<0 || offset>10000) throw new ApiFailure(400,"Use limit 1-100 and offset 0-10000.");
    }
    protected BigDecimal sum(String query,BankPrincipal user) {
        BigDecimal amount=em.createQuery(query,BigDecimal.class).setParameter("id",user.userId()).getSingleResult(); return amount==null?ZERO:amount;
    }
    protected Product requireProduct(String code) {
        Product product=em.find(Product.class,code); if(product==null) throw new ApiFailure(404,"Product not found."); return product;
    }
    protected <T> T owned(Class<T> type,String id,BankPrincipal user) {
        T item=em.find(type,id);
        if(item==null) throw new ApiFailure(404,"Resource not found.");
        int owner;
        if(item instanceof Card c) owner=c.getUserId();
        else if(item instanceof Loan l) owner=l.getUserId();
        else if(item instanceof Deposit d) owner=d.getUserId();
        else if(item instanceof Ticket t) owner=t.getUserId();
        else throw new IllegalStateException("Unsupported resource.");
        if(owner!=user.userId()) throw new ApiFailure(403,"This resource belongs to another customer.");
        return item;
    }
}

