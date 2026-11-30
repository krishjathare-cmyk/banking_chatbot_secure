package com.restApi.bankApp.banking;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public final class BankDtos {
    private BankDtos() {}
    public record Register(
        @NotBlank @Pattern(regexp="[a-zA-Z0-9][a-zA-Z0-9_.-]{2,39}") String username,
        @NotBlank @Email @Size(max=254) String email,
        @NotNull @Size(min=12,max=72) String password) {}
    public record Login(@NotBlank @Size(max=40) String username, @NotBlank @Size(max=200) String password) {}
    public record PasswordChange(@NotBlank @Size(max=200) String currentPassword,
        @NotNull @Size(min=12,max=72) String newPassword) {}
    public record Transfer(@Min(1) int fromAccountId, @Min(1) int toAccountId,
        @NotNull @DecimalMin("0.01") @DecimalMax("10000.00") @Digits(integer=5,fraction=2) BigDecimal amount,
        @NotBlank @Size(max=140) String description, @AssertTrue boolean confirmed) {}
    public record CardIssue(@Pattern(regexp="DEBIT|CREDIT") @NotNull String type, @AssertTrue boolean confirmed) {}
    public record CardStatus(@Pattern(regexp="ACTIVE|FROZEN") @NotNull String status, @AssertTrue boolean confirmed) {}
    public record CardLimit(@NotNull @DecimalMin("10.00") @DecimalMax("5000.00")
        @Digits(integer=4,fraction=2) BigDecimal spendingLimit, @AssertTrue boolean confirmed) {}
    public record Purchase(@NotBlank @Size(max=80) String merchant,
        @NotNull @DecimalMin("0.01") @DecimalMax("5000.00") @Digits(integer=4,fraction=2) BigDecimal amount,
        @AssertTrue boolean confirmed) {}
    public record MoneyAction(@NotNull @DecimalMin("0.01") @DecimalMax("10000.00")
        @Digits(integer=5,fraction=2) BigDecimal amount, @AssertTrue boolean confirmed) {}
    public record Confirmation(@AssertTrue boolean confirmed) {}
    public record LoanRequest(@NotBlank @Size(max=40) String productCode,
        @NotNull @DecimalMin("500.00") @DecimalMax("50000.00") @Digits(integer=5,fraction=2) BigDecimal amount,
        @Min(6) @Max(60) int months,
        @NotNull @DecimalMin("100.00") @DecimalMax("100000.00") @Digits(integer=6,fraction=2) BigDecimal monthlyIncome,
        @NotBlank @Size(max=250) String purpose, @AssertTrue boolean confirmed) {}
    public record LoanQuote(@NotBlank @Size(max=40) String productCode,
        @NotNull @DecimalMin("500.00") @DecimalMax("50000.00") @Digits(integer=5,fraction=2) BigDecimal amount,
        @Min(6) @Max(60) int months) {}
    public record DepositOpen(@NotBlank @Size(max=40) String productCode,
        @NotNull @DecimalMin("250.00") @DecimalMax("25000.00") @Digits(integer=5,fraction=2) BigDecimal amount,
        @AssertTrue boolean confirmed) {}
    public record TicketOpen(@NotNull @Pattern(regexp="CARD|TRANSFER|LOAN|SAVINGS|GENERAL") String category,
        @NotBlank @Size(max=120) String subject, @NotBlank @Size(max=2000) String message) {}
}
