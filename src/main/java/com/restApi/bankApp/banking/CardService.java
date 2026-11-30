package com.restApi.bankApp.banking;

import com.restApi.bankApp.banking.BankModels.*;
import com.restApi.bankApp.banking.BankDtos.*;
import com.restApi.bankApp.entities.Account;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;

@Service @Transactional(readOnly=true)
public class CardService extends BankSupport {
    public CardService(Clock clock) { super(clock); }
    public List<Card> cards(BankPrincipal user) {
        return em.createQuery("select c from BankCard c where c.userId=:id order by c.createdAt,c.id",Card.class).setParameter("id",user.userId()).getResultList();
    }
    public Card card(BankPrincipal user,String id) { return owned(Card.class,id,user); }
    public List<CardActivity> cardActivity(BankPrincipal user,String id) {
        owned(Card.class,id,user);
        return em.createQuery("select a from BankCardActivity a where a.cardId=:id order by a.createdAt desc,a.id desc",CardActivity.class)
            .setParameter("id",id).setMaxResults(100).getResultList();
    }
    @Transactional
    public Card issueCard(BankPrincipal user,CardIssue input) {
        long count=em.createQuery("select count(c) from BankCard c where c.userId=:id and c.type=:type",Long.class)
            .setParameter("id",user.userId()).setParameter("type",input.type()).getSingleResult();
        if(count>=1) throw new ApiFailure(409,"One simulated card of each type is available per customer.");
        Card card=new Card(); card.setId(UUID.randomUUID().toString()); card.setUserId(user.userId()); card.setType(input.type());
        card.setStatus("ACTIVE"); card.setLastFour(String.format("%04d",new SecureRandom().nextInt(10000)));
        card.setExpiry(LocalDate.now(clock).plusYears(3).withDayOfMonth(1));
        card.setSpendingLimit(new BigDecimal("1000.00")); card.setCreditLimit(input.type().equals("CREDIT")?new BigDecimal("2500.00"):ZERO);
        card.setOutstanding(ZERO); card.setCreatedAt(clock.instant()); em.persist(card);
        event(user,"CARD_ISSUED",card.getId(),"A simulated "+input.type().toLowerCase(Locale.ROOT)+" card was issued."); return card;
    }
    @Transactional
    public Card cardStatus(BankPrincipal user,String id,CardStatus input) {
        Card card=owned(Card.class,id,user);
        if(card.getStatus().equals(input.status())) throw new ApiFailure(409,"The card already has that status.");
        card.setStatus(input.status());
        event(user,input.status().equals("FROZEN")?"CARD_FROZEN":"CARD_UNFROZEN",id,"Card ending "+card.getLastFour()+" is "+input.status().toLowerCase(Locale.ROOT)+"."); return card;
    }
    @Transactional
    public Card cardLimit(BankPrincipal user,String id,CardLimit input) {
        Card card=owned(Card.class,id,user);
        if(card.getType().equals("CREDIT") && input.spendingLimit().compareTo(card.getCreditLimit())>0) throw new ApiFailure(400,"A daily spending limit cannot exceed the card's credit limit.");
        card.setSpendingLimit(money(input.spendingLimit())); event(user,"CARD_LIMIT_CHANGED",id,"Daily spending limit updated."); return card;
    }
    @Transactional
    public Object purchase(BankPrincipal user,String id,Purchase input) {
        requireDemo(); Card card=owned(Card.class,id,user);
        if(!card.getStatus().equals("ACTIVE")) throw new ApiFailure(409,"Unfreeze the card before simulating a purchase.");
        BigDecimal amount=money(input.amount());
        BigDecimal today=em.createQuery("select sum(a.amount) from BankCardActivity a where a.cardId=:id and a.kind='PURCHASE' and a.createdAt>=:day",BigDecimal.class)
            .setParameter("id",id).setParameter("day",LocalDate.now(clock).atStartOfDay().toInstant(ZoneOffset.UTC)).getSingleResult();
        if((today==null?ZERO:today).add(amount).compareTo(card.getSpendingLimit())>0) throw new ApiFailure(409,"This purchase exceeds the card's daily spending limit.");
        if(card.getType().equals("DEBIT")) {
            Account account=lockedAccount(user); debit(account,amount); ledger(account,null,amount,"Card purchase · "+input.merchant().trim());
        } else {
            if(card.getOutstanding().add(amount).compareTo(card.getCreditLimit())>0) throw new ApiFailure(409,"This purchase exceeds available credit.");
            card.setOutstanding(card.getOutstanding().add(amount));
        }
        CardActivity activity=activity(card,"PURCHASE",input.merchant().trim(),amount);
        event(user,"CARD_PURCHASE_SIMULATED",id,"Synthetic purchase of USD "+amount+"."); return activity;
    }
    @Transactional
    public Object payCard(BankPrincipal user,String id,MoneyAction input) {
        Card card=owned(Card.class,id,user);
        if(!card.getType().equals("CREDIT")) throw new ApiFailure(400,"Only credit cards have a bill.");
        BigDecimal amount=money(input.amount());
        if(amount.compareTo(card.getOutstanding())>0) throw new ApiFailure(400,"Payment exceeds the outstanding card balance.");
        Account account=lockedAccount(user); debit(account,amount); card.setOutstanding(card.getOutstanding().subtract(amount));
        ledger(account,null,amount,"Credit card payment · ending "+card.getLastFour());
        activity(card,"PAYMENT","Account payment",amount); event(user,"CARD_BILL_PAID",id,"Card payment of USD "+amount+"."); return card;
    }
    private CardActivity activity(Card card,String kind,String merchant,BigDecimal amount) {
        CardActivity activity=new CardActivity(); activity.setUserId(card.getUserId()); activity.setCardId(card.getId());
        activity.setKind(kind); activity.setMerchant(merchant); activity.setAmount(amount); activity.setCreatedAt(clock.instant()); em.persist(activity); return activity;
    }
}

