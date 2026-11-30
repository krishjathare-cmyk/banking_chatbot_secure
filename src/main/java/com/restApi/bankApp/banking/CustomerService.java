package com.restApi.bankApp.banking;

import com.restApi.bankApp.banking.BankModels.*;
import com.restApi.bankApp.banking.BankDtos.*;
import com.restApi.bankApp.entities.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.*;
import java.time.*;
import java.util.*;

@Service @Transactional(readOnly=true)
public class CustomerService extends BankSupport {
    public CustomerService(Clock clock) { super(clock); }
    public List<Deposit> deposits(BankPrincipal user) {
        return em.createQuery("select d from BankDeposit d where d.userId=:id order by d.openedOn desc,d.id",Deposit.class).setParameter("id",user.userId()).setMaxResults(100).getResultList();
    }
    public Deposit deposit(BankPrincipal user,String id) { return owned(Deposit.class,id,user); }
    @Transactional
    public Deposit openDeposit(BankPrincipal user,DepositOpen input) {
        Product product=requireProduct(input.productCode());
        if(!product.getCategory().equals("SAVINGS")) throw new ApiFailure(400,"Choose a savings product.");
        if(input.amount().compareTo(product.getMinimumAmount())<0 || input.amount().compareTo(product.getMaximumAmount())>0) throw new ApiFailure(400,"Amount is outside this savings product's limits.");
        long count=em.createQuery("select count(d) from BankDeposit d where d.userId=:id and d.status='ACTIVE'",Long.class).setParameter("id",user.userId()).getSingleResult();
        if(count>=10) throw new ApiFailure(409,"Up to ten active deposits are available in this simulation.");
        Account account=lockedAccount(user); BigDecimal principal=money(input.amount()); debit(account,principal);
        Deposit deposit=new Deposit(); deposit.setId(UUID.randomUUID().toString()); deposit.setUserId(user.userId()); deposit.setProductCode(product.getCode());
        deposit.setPolicyVersion(product.getPolicyVersion());
        deposit.setPrincipal(principal); deposit.setAnnualRate(product.getAnnualRate()); deposit.setOpenedOn(LocalDate.now(clock));
        deposit.setMaturityDate(deposit.getOpenedOn().plusMonths(product.getMinimumMonths()));
        deposit.setProjectedInterest(principal.multiply(product.getAnnualRate()).multiply(BigDecimal.valueOf(product.getMinimumMonths()))
            .divide(new BigDecimal("1200"),2,RoundingMode.HALF_UP)); deposit.setStatus("ACTIVE"); em.persist(deposit);
        ledger(account,null,principal,"Savings deposit opened · "+product.getName()); event(user,"SAVINGS_OPENED",deposit.getId(),"USD "+principal+" moved into a simulated term deposit."); return deposit;
    }
    @Transactional
    public Deposit closeDeposit(BankPrincipal user,String id) {
        Deposit deposit=owned(Deposit.class,id,user);
        if(!deposit.getStatus().equals("ACTIVE")) throw new ApiFailure(409,"This savings deposit is already closed.");
        boolean matured=!LocalDate.now(clock).isBefore(deposit.getMaturityDate());
        BigDecimal settlement=deposit.getPrincipal().add(matured?deposit.getProjectedInterest():ZERO);
        Account account=lockedAccount(user); credit(account,settlement); deposit.setStatus("CLOSED");
        deposit.setClosedOn(LocalDate.now(clock)); deposit.setSettlementAmount(settlement);
        ledger(null,account,settlement,"Savings settlement · "+deposit.getProductCode());
        event(user,"SAVINGS_CLOSED",id,matured?"Matured deposit settled with simulated interest.":"Early closure: principal returned; projected interest forfeited."); return deposit;
    }
    public List<Ticket> tickets(BankPrincipal user) {
        return em.createQuery("select t from BankTicket t where t.userId=:id order by t.createdAt desc",Ticket.class).setParameter("id",user.userId()).setMaxResults(100).getResultList();
    }
    public Ticket ticket(BankPrincipal user,String id) { return owned(Ticket.class,id,user); }
    @Transactional
    public Ticket openTicket(BankPrincipal user,TicketOpen input) {
        long open=em.createQuery("select count(t) from BankTicket t where t.userId=:id and t.status='OPEN'",Long.class).setParameter("id",user.userId()).getSingleResult();
        if(open>=20) throw new ApiFailure(409,"Close an existing support request before opening another.");
        Ticket ticket=new Ticket(); ticket.setId(UUID.randomUUID().toString()); ticket.setUserId(user.userId()); ticket.setCategory(input.category());
        ticket.setSubject(input.subject().trim()); ticket.setMessage(input.message().trim()); ticket.setStatus("OPEN");
        ticket.setCreatedAt(clock.instant()); ticket.setUpdatedAt(clock.instant()); em.persist(ticket);
        event(user,"SUPPORT_OPENED",ticket.getId(),"A "+input.category().toLowerCase(Locale.ROOT)+" support request was opened."); return ticket;
    }
    @Transactional
    public Ticket closeTicket(BankPrincipal user,String id) {
        Ticket ticket=owned(Ticket.class,id,user);
        if(!ticket.getStatus().equals("OPEN")) throw new ApiFailure(409,"This support request is already closed.");
        ticket.setStatus("CLOSED"); ticket.setUpdatedAt(clock.instant()); event(user,"SUPPORT_CLOSED",id,"Support request closed by customer."); return ticket;
    }
    public List<Audit> audit(BankPrincipal user) {
        return em.createQuery("select a from BankAudit a where a.userId=:id order by a.createdAt desc,a.id desc",Audit.class).setParameter("id",user.userId()).setMaxResults(100).getResultList();
    }
    public List<Notification> notifications(BankPrincipal user) {
        return em.createQuery("select n from Notification n where n.recipient=:name order by n.sentAt desc,n.id desc",Notification.class)
            .setParameter("name",user.username()).setMaxResults(100).getResultList();
    }
    @Transactional
    public Object readNotification(BankPrincipal user,long id) {
        Notification note=em.find(Notification.class,id);
        if(note==null) throw new ApiFailure(404,"Notification not found.");
        if(!note.getRecipient().equals(user.username())) throw new ApiFailure(403,"This notification belongs to another customer.");
        note.setRead(true); return Map.of("message","Notification marked as read.");
    }
}
