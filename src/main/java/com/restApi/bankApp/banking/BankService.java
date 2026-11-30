package com.restApi.bankApp.banking;

import com.restApi.bankApp.banking.BankModels.*;
import com.restApi.bankApp.banking.BankDtos.*;
import com.restApi.bankApp.entities.*;
import jakarta.persistence.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

@Service @Transactional(readOnly=true)
public class BankService extends BankSupport {
    private final CardService cards;
    public BankService(Clock clock,CardService cards) { super(clock); this.cards=cards; }
    public Object summary(BankPrincipal user) {
        Account account=em.find(Account.class,user.accountId());
        BigDecimal savings=sum("select sum(d.principal) from BankDeposit d where d.userId=:id and d.status='ACTIVE'",user);
        BigDecimal credit=sum("select sum(c.outstanding) from BankCard c where c.userId=:id",user);
        BigDecimal loans=sum("select sum(l.remainingPrincipal) from BankLoan l where l.userId=:id and l.status='ACTIVE'",user);
        LocalDateTime month=LocalDate.now(clock).withDayOfMonth(1).atStartOfDay();
        BigDecimal incoming=em.createQuery("select sum(t.amount) from Transaction t where t.toAccount.id=:id and t.timestamp>=:month",BigDecimal.class)
            .setParameter("id",user.accountId()).setParameter("month",month).getSingleResult();
        BigDecimal outgoing=em.createQuery("select sum(t.amount) from Transaction t where t.fromAccount.id=:id and t.timestamp>=:month",BigDecimal.class)
            .setParameter("id",user.accountId()).setParameter("month",month).getSingleResult();
        return Map.of("account",accountView(account),"savingsBalance",savings,"creditOutstanding",credit,"loanOutstanding",loans,
            "monthlyIncoming",incoming==null?ZERO:incoming,"monthlyOutgoing",outgoing==null?ZERO:outgoing,
            "recentTransactions",transactions(user,5,0),"demoPortfolioReady",em.find(Portfolio.class,user.userId())!=null,"demoEnabled",demoEnabled);
    }
    public Object account(BankPrincipal user,int id) {
        if(user.accountId()!=id) throw new ApiFailure(403,"You may access only your own account.");
        return accountView(em.find(Account.class,id));
    }
    private Object accountView(Account account) {
        return Map.of("id",account.getId(),"accountHolderName",account.getAccountHolderName(),"balance",account.getBalance(),
            "currency","USD","type","EVERYDAY","displayNumber",String.format("SB •••• %04d",account.getId()));
    }
    public List<Object> transactions(BankPrincipal user,int limit,int offset) {
        page(limit,offset);
        return em.createQuery("select t from Transaction t where t.fromAccount.id=:id or t.toAccount.id=:id order by t.timestamp desc,t.id desc",Transaction.class)
            .setParameter("id",user.accountId()).setMaxResults(limit).setFirstResult(offset).getResultList().stream()
            .map(t->transactionView(t,user.accountId())).toList();
    }
    public Object transaction(BankPrincipal user,Long id) {
        Transaction transaction=em.find(Transaction.class,id);
        if(transaction==null) throw new ApiFailure(404,"Transaction not found.");
        if(!involves(transaction,user.accountId())) throw new ApiFailure(403,"You may access only your own transactions.");
        return transactionView(transaction,user.accountId());
    }
    private boolean involves(Transaction t,int id) {
        return (t.getFromAccount()!=null && t.getFromAccount().getId()==id) || (t.getToAccount()!=null && t.getToAccount().getId()==id);
    }
    private Object transactionView(Transaction transaction,int accountId) {
        Map<String,Object> view=new LinkedHashMap<>();
        view.put("id",transaction.getId()); view.put("amount",transaction.getAmount()); view.put("currency","USD");
        view.put("timestamp",transaction.getTimestamp()); view.put("description",transaction.getDescription()); view.put("status",transaction.getStatus());
        view.put("direction",transaction.getFromAccount()!=null && transaction.getFromAccount().getId()==accountId?"OUT":"IN");
        view.put("fromAccountId",transaction.getFromAccount()==null?null:transaction.getFromAccount().getId());
        view.put("toAccountId",transaction.getToAccount()==null?null:transaction.getToAccount().getId());
        return view;
    }
    @Transactional
    public Object transfer(BankPrincipal user,Transfer input) {
        if(input.fromAccountId()!=user.accountId()) throw new ApiFailure(403,"You may transfer only from your own account.");
        if(input.toAccountId()==user.accountId()) throw new ApiFailure(400,"Choose a different destination account.");
        int low=Math.min(user.accountId(),input.toAccountId()), high=Math.max(user.accountId(),input.toAccountId());
        Account first=lockAccount(low);
        Account second=lockAccount(high);
        if(first==null || second==null) throw new ApiFailure(404,"Destination account not found.");
        Account source=first.getId()==user.accountId()?first:second, target=first.getId()==user.accountId()?second:first;
        BigDecimal amount=money(input.amount());
        BigDecimal sent=em.createQuery("select sum(t.amount) from Transaction t where t.fromAccount.id=:id and t.toAccount is not null and t.timestamp>=:day",BigDecimal.class)
            .setParameter("id",user.accountId()).setParameter("day",LocalDate.now(clock).atStartOfDay()).getSingleResult();
        if((sent==null?ZERO:sent).add(amount).compareTo(new BigDecimal("10000"))>0) throw new ApiFailure(409,"The simulated daily transfer limit is USD 10,000.");
        debit(source,amount); credit(target,amount);
        Transaction transaction=ledger(source,target,amount,input.description().trim());
        event(user,"TRANSFER_SENT",transaction.getId().toString(),"Transfer of USD "+amount+" to account "+target.getId()+".");
        notice(target.getAccountHolderName(),"Transfer received","USD "+amount+" was credited to your simulated account.");
        return transactionView(transaction,user.accountId());
    }
    public List<Product> products() { return em.createQuery("select p from BankProduct p order by p.category,p.code",Product.class).getResultList(); }
    public Product product(String code) { return requireProduct(code); }
    @Transactional
    public Object demoPortfolio(BankPrincipal user) {
        requireDemo();
        if(em.find(Portfolio.class,user.userId())!=null) throw new ApiFailure(409,"The sample portfolio was already loaded.");
        List<Card> existing=cards.cards(user);
        for(String type:List.of("DEBIT","CREDIT")) if(existing.stream().noneMatch(c->c.getType().equals(type))) cards.issueCard(user,new CardIssue(type,true));
        Card credit=cards.cards(user).stream().filter(c->c.getType().equals("CREDIT")).findFirst().orElseThrow();
        if(credit.getOutstanding().signum()==0 && cards.cardActivity(user,credit.getId()).isEmpty()) {
            cards.purchase(user,credit.getId(),new Purchase("Demo · Market Street Grocer",new BigDecimal("84.60"),true));
            cards.purchase(user,credit.getId(),new Purchase("Demo · City Transit",new BigDecimal("32.40"),true));
            cards.purchase(user,credit.getId(),new Purchase("Demo · Paper & Coffee",new BigDecimal("18.50"),true));
        }
        Portfolio portfolio=new Portfolio(); portfolio.setUserId(user.userId()); portfolio.setCreatedAt(clock.instant()); em.persist(portfolio);
        event(user,"DEMO_PORTFOLIO_LOADED",Integer.toString(user.userId()),"Synthetic cards loaded with USD 135.50 of fictional card debt.");
        return Map.of("message","Sample cards are ready. USD 135.50 in fictional credit purchases was added; your cash balance is unchanged.");
    }
}

