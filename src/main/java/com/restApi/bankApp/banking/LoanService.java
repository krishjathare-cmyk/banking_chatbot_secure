package com.restApi.bankApp.banking;

import com.restApi.bankApp.banking.BankModels.*;
import com.restApi.bankApp.banking.BankDtos.*;
import com.restApi.bankApp.entities.Account;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.*;
import java.time.*;
import java.util.*;

@Service @Transactional(readOnly=true)
public class LoanService extends BankSupport {
    public LoanService(Clock clock) { super(clock); }
    public Object loanQuote(LoanQuote request) {
        Product product=loanProduct(request.productCode(),request.amount(),request.months());
        BigDecimal payment=instalment(request.amount(),product.getAnnualRate(),request.months());
        return Map.of("productCode",product.getCode(),"amount",money(request.amount()),"annualRate",product.getAnnualRate(),
            "months",request.months(),"monthlyPayment",payment,"estimatedTotal",payment.multiply(BigDecimal.valueOf(request.months())),
            "policyVersion",product.getPolicyVersion(),"simulation",true);
    }
    public List<Loan> loans(BankPrincipal user) {
        return em.createQuery("select l from BankLoan l where l.userId=:id order by l.createdAt desc",Loan.class).setParameter("id",user.userId()).setMaxResults(100).getResultList();
    }
    public Loan loan(BankPrincipal user,String id) { return owned(Loan.class,id,user); }
    @Transactional
    public Loan applyLoan(BankPrincipal user,LoanRequest request) {
        Product product=loanProduct(request.productCode(),request.amount(),request.months());
        long open=em.createQuery("select count(l) from BankLoan l where l.userId=:id and l.status in ('PENDING_REVIEW','ACTIVE')",Long.class)
            .setParameter("id",user.userId()).getSingleResult();
        if(open>=3) throw new ApiFailure(409,"The simulation supports up to three pending or active loans.");
        Loan loan=new Loan(); loan.setId(UUID.randomUUID().toString()); loan.setUserId(user.userId()); loan.setProductCode(product.getCode());
        loan.setPolicyVersion(product.getPolicyVersion());
        loan.setPrincipal(money(request.amount())); loan.setMonthlyIncome(money(request.monthlyIncome())); loan.setMonths(request.months());
        loan.setAnnualRate(product.getAnnualRate()); loan.setInstalment(instalment(request.amount(),product.getAnnualRate(),request.months()));
        loan.setRemainingPrincipal(ZERO); loan.setPurpose(request.purpose().trim()); loan.setStatus("PENDING_REVIEW");
        loan.setCreatedAt(clock.instant()); em.persist(loan); event(user,"LOAN_APPLIED",loan.getId(),"Loan application submitted for simulated review."); return loan;
    }
    @Transactional
    public Loan reviewLoan(BankPrincipal user,String id) {
        requireDemo(); Loan loan=owned(Loan.class,id,user);
        if(!loan.getStatus().equals("PENDING_REVIEW")) throw new ApiFailure(409,"This application has already been reviewed.");
        BigDecimal obligations=sum("select sum(l.instalment) from BankLoan l where l.userId=:id and l.status='ACTIVE'",user);
        boolean affordable=obligations.add(loan.getInstalment()).compareTo(loan.getMonthlyIncome().multiply(new BigDecimal("0.35")))<=0;
        boolean withinIncome=loan.getPrincipal().compareTo(loan.getMonthlyIncome().multiply(BigDecimal.valueOf(12)))<=0;
        if(!affordable || !withinIncome) {
            loan.setStatus("DECLINED"); loan.setDecisionReason("Demo policy: combined instalments must fit 35% of declared income and principal must fit 12 months of income.");
        } else {
            loan.setStatus("ACTIVE"); loan.setDecisionReason("Approved by fictional policy SIM-2026-01 using declared income. No real credit assessment was performed.");
            loan.setRemainingPrincipal(loan.getPrincipal()); loan.setNextDueDate(LocalDate.now(clock).plusMonths(1));
            Account account=lockedAccount(user); credit(account,loan.getPrincipal()); ledger(null,account,loan.getPrincipal(),"Simulated loan disbursement · "+loan.getProductCode());
        }
        event(user,"LOAN_REVIEWED",id,"Simulated application outcome: "+loan.getStatus()+"."); return loan;
    }
    @Transactional
    public Loan payLoan(BankPrincipal user,String id) {
        Loan loan=owned(Loan.class,id,user);
        if(!loan.getStatus().equals("ACTIVE")) throw new ApiFailure(409,"This loan has no payable instalment.");
        BigDecimal interest=loan.getRemainingPrincipal().multiply(loan.getAnnualRate()).divide(new BigDecimal("1200"),2,RoundingMode.HALF_UP);
        BigDecimal principal=loan.getInstalment().subtract(interest).min(loan.getRemainingPrincipal());
        if(loan.getPaymentsMade()>=loan.getMonths()-1) principal=loan.getRemainingPrincipal();
        BigDecimal amount=principal.add(interest); Account account=lockedAccount(user); debit(account,amount);
        loan.setRemainingPrincipal(loan.getRemainingPrincipal().subtract(principal)); loan.setPaymentsMade(loan.getPaymentsMade()+1);
        if(loan.getRemainingPrincipal().signum()==0) { loan.setStatus("REPAID"); loan.setNextDueDate(null); }
        else loan.setNextDueDate(loan.getNextDueDate().plusMonths(1));
        LoanPayment payment=new LoanPayment(); payment.setLoanId(id); payment.setUserId(user.userId()); payment.setAmount(amount);
        payment.setInterest(interest); payment.setPrincipal(principal); payment.setRemainingPrincipal(loan.getRemainingPrincipal());
        payment.setCreatedAt(clock.instant()); em.persist(payment); ledger(account,null,amount,"Loan instalment · "+loan.getProductCode());
        event(user,"LOAN_INSTALMENT_PAID",id,"Instalment of USD "+amount+" paid, including interest of USD "+interest+"."); return loan;
    }
    public Object loanSchedule(BankPrincipal user,String id) {
        Loan loan=owned(Loan.class,id,user);
        List<Object> schedule=new ArrayList<>(); BigDecimal balance=loan.getPrincipal();
        for(int n=1;n<=loan.getMonths();n++) {
            BigDecimal interest=balance.multiply(loan.getAnnualRate()).divide(new BigDecimal("1200"),2,RoundingMode.HALF_UP);
            BigDecimal principal=n==loan.getMonths()?balance:loan.getInstalment().subtract(interest).min(balance);
            balance=balance.subtract(principal);
            schedule.add(Map.of("number",n,"amount",principal.add(interest),"interest",interest,"principal",principal,"remainingPrincipal",balance));
        }
        List<LoanPayment> paid=em.createQuery("select p from BankLoanPayment p where p.loanId=:id order by p.createdAt,p.id",LoanPayment.class)
            .setParameter("id",id).getResultList();
        return Map.of("schedule",schedule,"payments",paid,"policyVersion",loan.getPolicyVersion());
    }
    private Product loanProduct(String code,BigDecimal amount,int months) {
        Product product=requireProduct(code);
        if(!product.getCategory().equals("LOAN")) throw new ApiFailure(400,"Choose a loan product.");
        if(amount.compareTo(product.getMinimumAmount())<0 || amount.compareTo(product.getMaximumAmount())>0
            || months<product.getMinimumMonths() || months>product.getMaximumMonths()) throw new ApiFailure(400,"Amount or term is outside this product's limits.");
        return product;
    }
    public static BigDecimal instalment(BigDecimal amount,BigDecimal annualRate,int months) {
        if(months<=0 || months>60 || amount.signum()<=0 || annualRate.signum()<0) throw new IllegalArgumentException("Invalid loan inputs.");
        BigDecimal rate=annualRate.divide(new BigDecimal("1200"),MathContext.DECIMAL128);
        if(rate.signum()==0) return amount.divide(BigDecimal.valueOf(months),2,RoundingMode.HALF_UP);
        BigDecimal factor=BigDecimal.ONE.add(rate).pow(months,MathContext.DECIMAL128);
        return amount.multiply(rate).multiply(factor).divide(factor.subtract(BigDecimal.ONE),2,RoundingMode.HALF_UP);
    }
}
