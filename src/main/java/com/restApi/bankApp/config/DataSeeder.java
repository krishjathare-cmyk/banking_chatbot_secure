package com.restApi.bankApp.config;

import com.restApi.bankApp.banking.BankModels.Product;
import jakarta.persistence.*;
import org.springframework.boot.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.LocalDate;

@Component
public class DataSeeder implements ApplicationRunner {
    @PersistenceContext private EntityManager em;
    @Override @Transactional
    public void run(ApplicationArguments args) {
        product("PERSONAL_FLEX","LOAN","Personal Flex","A fictional unsecured personal loan for planned expenses.","8.90","500","25000",6,60,
            "Fixed-rate simulation. Combined instalments must fit 35% of declared monthly income and principal must fit 12 months of income. Early instalments are allowed. No real credit assessment.");
        product("HOME_IMPROVE","LOAN","Home Improvement","A fictional loan for improving a simulated home.","7.50","1000","50000",12,60,
            "Fixed-rate simulation using the same affordability rules as Personal Flex. No collateral or real-world disbursement. Final instalment adjusts for rounding.");
        product("TERM_6","SAVINGS","Six-month Reserve","Set money aside for a six-month simulated term.","4.10","250","25000",6,6,
            "Simple interest: principal times annual rate times months divided by 1200. Early closure returns principal only. Closure at maturity credits principal and projected interest. No automatic renewal.");
        product("TERM_12","SAVINGS","Twelve-month Reserve","A longer-term simulated savings deposit.","4.50","500","25000",12,12,
            "Simple interest paid on closure at or after maturity. Early closure forfeits interest. All terms and rates are fictional; no automatic renewal.");
        product("EVERYDAY_DEBIT","CARD","Everyday Debit","A synthetic debit card linked to your cash account.","0","0","5000",0,0,
            "Only four simulated digits are stored. Daily spending limit defaults to USD 1,000 and is capped at USD 5,000. Purchases debit available funds. Frozen cards cannot make purchases.");
        product("EVERYDAY_CREDIT","CARD","Everyday Credit","Explore a fictional credit card with a USD 2,500 limit.","0","0","2500",0,0,
            "No interest, fees, billing cycle or minimum-payment penalties are simulated. Purchases increase debt; account payments reduce it. Frozen cards can receive repayments.");
    }
    private void product(String code,String category,String name,String description,String rate,String min,String max,int minMonths,int maxMonths,String terms) {
        if(em.find(Product.class,code)!=null) return;
        Product product=new Product(); product.setCode(code); product.setCategory(category); product.setName(name);
        product.setDescription(description); product.setAnnualRate(new BigDecimal(rate)); product.setMinimumAmount(new BigDecimal(min));
        product.setMaximumAmount(new BigDecimal(max)); product.setMinimumMonths(minMonths); product.setMaximumMonths(maxMonths);
        product.setTerms(terms); product.setPolicyVersion("SIM-2026-01"); product.setEffectiveDate(LocalDate.of(2026,11,29)); em.persist(product);
    }
}
