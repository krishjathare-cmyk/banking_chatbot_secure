package com.restApi.bankApp.banking;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;
import java.time.*;

public final class BankModels {
    private BankModels() {}

    @Entity(name="BankSession") @Table(name="bank_sessions", indexes=@Index(columnList="expiresAt"))
    @Getter @Setter
    public static class Session {
        @Id @Column(length=64) private String tokenHash;
        private int userId;
        @Column(nullable=false) private Instant expiresAt;
        @Column(nullable=false) private Instant createdAt;
    }

    @Entity(name="BankReceipt") @Table(name="bank_receipts",
        uniqueConstraints=@UniqueConstraint(columnNames={"userId","requestKey"}))
    @Getter @Setter
    public static class Receipt {
        @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
        private int userId;
        @Column(nullable=false, length=80) private String requestKey;
        @Column(nullable=false, length=64) private String fingerprint;
        @Column(nullable=false, length=16000) private String response;
        private Instant createdAt;
    }

    @Entity(name="BankCard") @Table(name="bank_cards", indexes=@Index(columnList="userId"))
    @Getter @Setter
    public static class Card {
        @Id @Column(length=36) private String id;
        private int userId;
        @Column(nullable=false) private String type;
        @Column(nullable=false) private String status;
        @Column(nullable=false, length=4) private String lastFour;
        private LocalDate expiry;
        @Column(precision=19, scale=2) private BigDecimal spendingLimit;
        @Column(precision=19, scale=2) private BigDecimal creditLimit;
        @Column(precision=19, scale=2) private BigDecimal outstanding;
        private Instant createdAt;
    }

    @Entity(name="BankCardActivity") @Table(name="bank_card_activity", indexes=@Index(columnList="cardId"))
    @Getter @Setter
    public static class CardActivity {
        @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
        private String cardId;
        private int userId;
        private String merchant;
        private String kind;
        @Column(precision=19, scale=2) private BigDecimal amount;
        private Instant createdAt;
    }

    @Entity(name="BankProduct") @Table(name="bank_products")
    @Getter @Setter
    public static class Product {
        @Id private String code;
        private String category;
        private String name;
        @Column(length=2000) private String description;
        @Column(precision=9, scale=4) private BigDecimal annualRate;
        @Column(precision=19, scale=2) private BigDecimal minimumAmount;
        @Column(precision=19, scale=2) private BigDecimal maximumAmount;
        private int minimumMonths;
        private int maximumMonths;
        @Column(length=3000) private String terms;
        private String policyVersion;
        private LocalDate effectiveDate;
    }

    @Entity(name="BankLoan") @Table(name="bank_loans", indexes=@Index(columnList="userId"))
    @Getter @Setter
    public static class Loan {
        @Id @Column(length=36) private String id;
        private int userId;
        private String productCode;
        private String policyVersion;
        @Column(precision=19, scale=2) private BigDecimal principal;
        @Column(precision=19, scale=2) private BigDecimal monthlyIncome;
        @Column(precision=19, scale=2) private BigDecimal instalment;
        @Column(precision=19, scale=2) private BigDecimal remainingPrincipal;
        @Column(precision=9, scale=4) private BigDecimal annualRate;
        private int months;
        private int paymentsMade;
        @Column(length=250) private String purpose;
        private String status;
        @Column(length=300) private String decisionReason;
        private Instant createdAt;
        private LocalDate nextDueDate;
    }

    @Entity(name="BankLoanPayment") @Table(name="bank_loan_payments", indexes=@Index(columnList="loanId"))
    @Getter @Setter
    public static class LoanPayment {
        @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
        private String loanId;
        private int userId;
        @Column(precision=19, scale=2) private BigDecimal amount;
        @Column(precision=19, scale=2) private BigDecimal interest;
        @Column(precision=19, scale=2) private BigDecimal principal;
        @Column(precision=19, scale=2) private BigDecimal remainingPrincipal;
        private Instant createdAt;
    }

    @Entity(name="BankDeposit") @Table(name="bank_deposits", indexes=@Index(columnList="userId"))
    @Getter @Setter
    public static class Deposit {
        @Id @Column(length=36) private String id;
        private int userId;
        private String productCode;
        private String policyVersion;
        @Column(precision=19, scale=2) private BigDecimal principal;
        @Column(precision=9, scale=4) private BigDecimal annualRate;
        @Column(precision=19, scale=2) private BigDecimal projectedInterest;
        private LocalDate openedOn;
        private LocalDate maturityDate;
        private LocalDate closedOn;
        private String status;
        @Column(precision=19, scale=2) private BigDecimal settlementAmount;
    }

    @Entity(name="BankTicket") @Table(name="bank_tickets", indexes=@Index(columnList="userId"))
    @Getter @Setter
    public static class Ticket {
        @Id @Column(length=36) private String id;
        private int userId;
        private String category;
        @Column(length=120) private String subject;
        @Column(length=2000) private String message;
        private String status;
        private Instant createdAt;
        private Instant updatedAt;
    }

    @Entity(name="BankAudit") @Table(name="bank_audit", indexes=@Index(columnList="userId,createdAt"))
    @Getter @Setter
    public static class Audit {
        @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
        private int userId;
        private String action;
        private String target;
        @Column(length=300) private String detail;
        private Instant createdAt;
    }

    @Entity(name="BankPortfolio") @Table(name="bank_demo_portfolios")
    @Getter @Setter
    public static class Portfolio {
        @Id private int userId;
        private Instant createdAt;
    }
}
