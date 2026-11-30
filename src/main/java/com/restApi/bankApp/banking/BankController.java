package com.restApi.bankApp.banking;

import com.restApi.bankApp.banking.BankDtos.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api")
public class BankController {
    private final BankService bank;
    private final CardService cards;
    private final LoanService loans;
    private final CustomerService customers;
    private final SessionService sessions;
    private final Mutations mutations;
    public BankController(BankService bank,CardService cards,LoanService loans,CustomerService customers,SessionService sessions,Mutations mutations) {
        this.bank=bank; this.cards=cards; this.loans=loans; this.customers=customers; this.sessions=sessions; this.mutations=mutations;
    }
    @PostMapping("/auth/register") @ResponseStatus(HttpStatus.CREATED)
    @io.swagger.v3.oas.annotations.security.SecurityRequirements
    public Object register(@Valid @RequestBody Register input) { return sessions.register(input); }
    @PostMapping("/auth/login")
    @io.swagger.v3.oas.annotations.security.SecurityRequirements
    public Object login(@Valid @RequestBody Login input) { return sessions.login(input); }
    @GetMapping("/auth/me")
    public Object me(@AuthenticationPrincipal BankPrincipal user) { return sessions.me(user); }
    @PostMapping("/auth/logout")
    public Object logout(@AuthenticationPrincipal BankPrincipal user,HttpServletRequest request) {
        return sessions.logout(user,request.getHeader("Authorization").substring(7));
    }
    @PostMapping("/auth/password")
    public Object password(@AuthenticationPrincipal BankPrincipal user,@Valid @RequestBody PasswordChange input) { return sessions.changePassword(user,input); }
    @GetMapping("/dashboard")
    public Object dashboard(@AuthenticationPrincipal BankPrincipal user) { return bank.summary(user); }
    @GetMapping("/accounts/me")
    public Object account(@AuthenticationPrincipal BankPrincipal user) { return bank.account(user,user.accountId()); }
    @GetMapping("/accounts/{id}")
    public Object accountById(@AuthenticationPrincipal BankPrincipal user,@PathVariable int id) { return bank.account(user,id); }
    @GetMapping("/transactions")
    public Object transactions(@AuthenticationPrincipal BankPrincipal user,@RequestParam(defaultValue="50") int limit,@RequestParam(defaultValue="0") int offset) {
        return bank.transactions(user,limit,offset);
    }
    @GetMapping("/transactions/{id}")
    public Object transaction(@AuthenticationPrincipal BankPrincipal user,@PathVariable Long id) { return bank.transaction(user,id); }
    @PostMapping("/transactions/transfer")
    public Object transfer(@AuthenticationPrincipal BankPrincipal user,@RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestBody Transfer input) {
        return mutations.execute(user,key,"transfer",input,()->bank.transfer(user,input));
    }
    @GetMapping("/cards")
    public Object cards(@AuthenticationPrincipal BankPrincipal user) { return cards.cards(user); }
    @GetMapping("/cards/{id}")
    public Object card(@AuthenticationPrincipal BankPrincipal user,@PathVariable String id) { return cards.card(user,id); }
    @PostMapping("/cards") @ResponseStatus(HttpStatus.CREATED)
    public Object issueCard(@AuthenticationPrincipal BankPrincipal user,@RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestBody CardIssue input) {
        return mutations.execute(user,key,"card-issue",input,()->cards.issueCard(user,input));
    }
    @PatchMapping("/cards/{id}/status")
    public Object cardStatus(@AuthenticationPrincipal BankPrincipal user,@PathVariable String id,@RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestBody CardStatus input) {
        return mutations.execute(user,key,"card-status:"+id,input,()->cards.cardStatus(user,id,input));
    }
    @PatchMapping("/cards/{id}/limit")
    public Object cardLimit(@AuthenticationPrincipal BankPrincipal user,@PathVariable String id,@RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestBody CardLimit input) {
        return mutations.execute(user,key,"card-limit:"+id,input,()->cards.cardLimit(user,id,input));
    }
    @GetMapping("/cards/{id}/activity")
    public Object cardActivity(@AuthenticationPrincipal BankPrincipal user,@PathVariable String id) { return cards.cardActivity(user,id); }
    @PostMapping("/cards/{id}/simulate-purchase")
    public Object purchase(@AuthenticationPrincipal BankPrincipal user,@PathVariable String id,@RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestBody Purchase input) {
        return mutations.execute(user,key,"card-purchase:"+id,input,()->cards.purchase(user,id,input));
    }
    @PostMapping("/cards/{id}/payments")
    public Object cardPayment(@AuthenticationPrincipal BankPrincipal user,@PathVariable String id,@RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestBody MoneyAction input) {
        return mutations.execute(user,key,"card-payment:"+id,input,()->cards.payCard(user,id,input));
    }
    @GetMapping("/products")
    @io.swagger.v3.oas.annotations.security.SecurityRequirements
    public Object products() { return bank.products(); }
    @GetMapping("/products/{code}")
    @io.swagger.v3.oas.annotations.security.SecurityRequirements
    public Object product(@PathVariable String code) { return bank.product(code); }
    @PostMapping("/loans/quote")
    public Object quote(@Valid @RequestBody LoanQuote input) { return loans.loanQuote(input); }
    @GetMapping("/loans")
    public Object loans(@AuthenticationPrincipal BankPrincipal user) { return loans.loans(user); }
    @GetMapping("/loans/{id}")
    public Object loan(@AuthenticationPrincipal BankPrincipal user,@PathVariable String id) { return loans.loan(user,id); }
    @GetMapping("/loans/{id}/schedule")
    public Object loanSchedule(@AuthenticationPrincipal BankPrincipal user,@PathVariable String id) { return loans.loanSchedule(user,id); }
    @PostMapping("/loans") @ResponseStatus(HttpStatus.CREATED)
    public Object applyLoan(@AuthenticationPrincipal BankPrincipal user,@RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestBody LoanRequest input) {
        return mutations.execute(user,key,"loan-apply",input,()->loans.applyLoan(user,input));
    }
    @PostMapping("/loans/{id}/simulate-review")
    public Object reviewLoan(@AuthenticationPrincipal BankPrincipal user,@PathVariable String id,@RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestBody Confirmation input) {
        return mutations.execute(user,key,"loan-review:"+id,input,()->loans.reviewLoan(user,id));
    }
    @PostMapping("/loans/{id}/payments")
    public Object payLoan(@AuthenticationPrincipal BankPrincipal user,@PathVariable String id,@RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestBody Confirmation input) {
        return mutations.execute(user,key,"loan-payment:"+id,input,()->loans.payLoan(user,id));
    }
    @GetMapping("/deposits")
    public Object deposits(@AuthenticationPrincipal BankPrincipal user) { return customers.deposits(user); }
    @GetMapping("/deposits/{id}")
    public Object deposit(@AuthenticationPrincipal BankPrincipal user,@PathVariable String id) { return customers.deposit(user,id); }
    @PostMapping("/deposits") @ResponseStatus(HttpStatus.CREATED)
    public Object openDeposit(@AuthenticationPrincipal BankPrincipal user,@RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestBody DepositOpen input) {
        return mutations.execute(user,key,"deposit-open",input,()->customers.openDeposit(user,input));
    }
    @PostMapping("/deposits/{id}/close")
    public Object closeDeposit(@AuthenticationPrincipal BankPrincipal user,@PathVariable String id,@RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestBody Confirmation input) {
        return mutations.execute(user,key,"deposit-close:"+id,input,()->customers.closeDeposit(user,id));
    }
    @GetMapping("/support/tickets")
    public Object tickets(@AuthenticationPrincipal BankPrincipal user) { return customers.tickets(user); }
    @GetMapping("/support/tickets/{id}")
    public Object ticket(@AuthenticationPrincipal BankPrincipal user,@PathVariable String id) { return customers.ticket(user,id); }
    @PostMapping("/support/tickets") @ResponseStatus(HttpStatus.CREATED)
    public Object openTicket(@AuthenticationPrincipal BankPrincipal user,@RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestBody TicketOpen input) {
        return mutations.execute(user,key,"ticket-open",input,()->customers.openTicket(user,input));
    }
    @PostMapping("/support/tickets/{id}/close")
    public Object closeTicket(@AuthenticationPrincipal BankPrincipal user,@PathVariable String id,@RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestBody Confirmation input) {
        return mutations.execute(user,key,"ticket-close:"+id,input,()->customers.closeTicket(user,id));
    }
    @GetMapping("/audit")
    public Object audit(@AuthenticationPrincipal BankPrincipal user) { return customers.audit(user); }
    @GetMapping("/notifications/me")
    public Object notifications(@AuthenticationPrincipal BankPrincipal user) { return customers.notifications(user); }
    @PutMapping("/notifications/{id}/read")
    public Object notificationRead(@AuthenticationPrincipal BankPrincipal user,@PathVariable long id,@RequestHeader(value="Idempotency-Key",required=false) String key) {
        return mutations.execute(user,key,"notification-read:"+id,id,()->customers.readNotification(user,id));
    }
    @PostMapping("/demo/portfolio")
    public Object demoPortfolio(@AuthenticationPrincipal BankPrincipal user,@RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestBody Confirmation input) {
        return mutations.execute(user,key,"demo-portfolio",input,()->bank.demoPortfolio(user));
    }
}

