package com.restApi.bankApp;

import com.fasterxml.jackson.databind.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.*;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

@SpringBootTest @AutoConfigureMockMvc @ActiveProfiles("test")
class BankAppApplicationTests {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired MutableClock clock;
    private static final String PASSWORD="Demo!StrongPass2026";
    record Customer(String token,int accountId,String username) {}

    @TestConfiguration static class Time {
        @Bean @Primary MutableClock testClock() { return new MutableClock(); }
    }
    static class MutableClock extends Clock {
        private Instant now=Instant.parse("2026-11-29T12:00:00Z");
        void reset() { now=Instant.parse("2026-11-29T12:00:00Z"); }
        void advance(Duration duration) { now=now.plus(duration); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
    @BeforeEach void resetClock() { clock.reset(); }
    private Customer customer() throws Exception {
        String name="demo_"+UUID.randomUUID().toString().substring(0,12).replace("-","");
        MvcResult register=call("POST","/api/auth/register",null,Map.of("username",name,"email",name+"@example.test","password",PASSWORD),null);
        assertThat(register.getResponse().getStatus()).isEqualTo(201);
        JsonNode login=body(call("POST","/api/auth/login",null,Map.of("username",name,"password",PASSWORD),null));
        return new Customer(login.path("accessToken").asText(),login.path("user").path("accountId").asInt(),name);
    }
    private MvcResult call(String method,String path,Customer customer,Object data,String key) throws Exception {
        var request=org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request(org.springframework.http.HttpMethod.valueOf(method),path)
            .contentType("application/json");
        if(customer!=null) request.header("Authorization","Bearer "+customer.token());
        if(key!=null) request.header("Idempotency-Key",key);
        if(data!=null) request.content(json.writeValueAsString(data));
        return mvc.perform(request).andReturn();
    }
    private JsonNode body(MvcResult result) throws Exception { return json.readTree(result.getResponse().getContentAsString()); }
    private JsonNode ok(String method,String path,Customer user,Object data) throws Exception {
        MvcResult result=call(method,path,user,data,UUID.randomUUID().toString());
        assertThat(result.getResponse().getStatus()).withFailMessage(result.getResponse().getContentAsString()).isBetween(200,201);
        return body(result);
    }
    private BigDecimal balance(Customer user) throws Exception { return body(call("GET","/api/accounts/me",user,null,null)).path("balance").decimalValue(); }
    private Map<String,Object> transfer(Customer from,Customer to,String amount) {
        return Map.of("fromAccountId",from.accountId(),"toAccountId",to.accountId(),"amount",new BigDecimal(amount),"description","Demo transfer","confirmed",true);
    }

    @Test void publicCatalogAndHealthAreAvailableButCustomerDataIsProtected() throws Exception {
        assertThat(call("GET","/api/health",null,null,null).getResponse().getStatus()).isEqualTo(200);
        assertThat(body(call("GET","/api/products",null,null,null))).hasSize(6);
        assertThat(call("GET","/api/cards",null,null,null).getResponse().getStatus()).isEqualTo(401);
        assertThat(call("GET","/api/dashboard",null,null,null).getResponse().getStatus()).isEqualTo(401);
    }
    @Test void registrationCannotForgeRoleAccountIdBalanceOrExposePassword() throws Exception {
        String name="role_"+UUID.randomUUID().toString().substring(0,8);
        JsonNode profile=body(call("POST","/api/auth/register",null,Map.of("username",name,"email",name+"@example.test","password",PASSWORD,
            "role","ADMIN","id",99,"account",Map.of("id",1,"balance",999999)),null));
        assertThat(profile.path("role").asText()).isEqualTo("USER");
        assertThat(profile.has("password")).isFalse();
        assertThat(jdbc.queryForObject("select balance from account where id=?",BigDecimal.class,profile.path("accountId").asInt())).isEqualByComparingTo("5000.00");
        assertThat(call("POST","/api/auth/register",null,Map.of("username","short","email","wrong","password","123"),null).getResponse().getStatus()).isEqualTo(400);
    }
    @Test void sessionsAreRandomHashedRevocableAndBasicCredentialsAreRejected() throws Exception {
        Customer user=customer();
        assertThat(user.token()).hasSize(43);
        assertThat(jdbc.queryForObject("select count(*) from bank_sessions where token_hash=?",Integer.class,user.token())).isZero();
        assertThat(ok("GET","/api/auth/me",user,null).path("username").asText()).isEqualTo(user.username());
        assertThat(mvc.perform(get("/api/auth/me").header("Authorization","Basic "+Base64.getEncoder().encodeToString((user.username()+":"+PASSWORD).getBytes())))
            .andReturn().getResponse().getStatus()).isEqualTo(401);
        ok("POST","/api/auth/logout",user,Map.of());
        assertThat(call("GET","/api/auth/me",user,null,null).getResponse().getStatus()).isEqualTo(401);
    }
    @Test void expiredSessionsCannotReadOrWrite() throws Exception {
        Customer user=customer(); clock.advance(Duration.ofMinutes(31));
        assertThat(call("GET","/api/dashboard",user,null,null).getResponse().getStatus()).isEqualTo(401);
        assertThat(call("POST","/api/cards",user,Map.of("type","DEBIT","confirmed",true),UUID.randomUUID().toString()).getResponse().getStatus()).isEqualTo(401);
    }
    @Test void passwordChangeRevokesEverySession() throws Exception {
        Customer user=customer();
        JsonNode second=body(call("POST","/api/auth/login",null,Map.of("username",user.username(),"password",PASSWORD),null));
        Customer otherSession=new Customer(second.path("accessToken").asText(),user.accountId(),user.username());
        ok("POST","/api/auth/password",user,Map.of("currentPassword",PASSWORD,"newPassword","Changed!Password2026"));
        assertThat(call("GET","/api/auth/me",user,null,null).getResponse().getStatus()).isEqualTo(401);
        assertThat(call("GET","/api/auth/me",otherSession,null,null).getResponse().getStatus()).isEqualTo(401);
        assertThat(call("POST","/api/auth/login",null,Map.of("username",user.username(),"password",PASSWORD),null).getResponse().getStatus()).isEqualTo(401);
    }
    @Test void transfersUseExactMoneyAndReplayWithoutDuplicateEffects() throws Exception {
        Customer from=customer(),to=customer(); String key=UUID.randomUUID().toString(); Object request=transfer(from,to,"0.10");
        MvcResult first=call("POST","/api/transactions/transfer",from,request,key);
        assertThat(first.getResponse().getStatus()).isEqualTo(200);
        assertThat(body(call("POST","/api/transactions/transfer",from,request,key))).isEqualTo(body(first));
        assertThat(balance(from)).isEqualByComparingTo("4999.90"); assertThat(balance(to)).isEqualByComparingTo("5000.10");
        assertThat(call("POST","/api/transactions/transfer",from,transfer(from,to,"0.20"),key).getResponse().getStatus()).isEqualTo(409);
        JsonNode transaction=body(first);
        assertThat(transaction.has("fromAccount")).isFalse(); assertThat(transaction.has("toAccount")).isFalse();
    }
    @Test void invalidTransfersCannotMintMoneyOrSpendOthersFunds() throws Exception {
        Customer from=customer(),to=customer();
        assertThat(call("POST","/api/transactions/transfer",from,transfer(from,to,"-1"),UUID.randomUUID().toString()).getResponse().getStatus()).isEqualTo(400);
        assertThat(call("POST","/api/transactions/transfer",from,transfer(from,to,"0.001"),UUID.randomUUID().toString()).getResponse().getStatus()).isEqualTo(400);
        assertThat(call("POST","/api/transactions/transfer",from,transfer(from,to,"6000"),UUID.randomUUID().toString()).getResponse().getStatus()).isEqualTo(409);
        assertThat(call("POST","/api/transactions/transfer",to,transfer(from,to,"1"),UUID.randomUUID().toString()).getResponse().getStatus()).isEqualTo(403);
        assertThat(call("POST","/api/transactions/transfer",from,transfer(from,to,"1"),null).getResponse().getStatus()).isEqualTo(400);
        assertThat(call("POST","/api/transactions/transfer",from,Map.of("fromAccountId",from.accountId(),"toAccountId",to.accountId(),"amount",1,"description","Test"),UUID.randomUUID().toString()).getResponse().getStatus()).isEqualTo(400);
        assertThat(call("POST","/api/accounts/"+from.accountId()+"/deposit",from,Map.of("amount",1000000),null).getResponse().getStatus()).isBetween(400,499);
        assertThat(balance(from)).isEqualByComparingTo("5000.00");
    }
    @Test void ownershipProtectsAccountsCardsLoansSavingsSupportAndNotifications() throws Exception {
        Customer owner=customer(),intruder=customer();
        JsonNode card=ok("POST","/api/cards",owner,Map.of("type","DEBIT","confirmed",true));
        JsonNode loan=ok("POST","/api/loans",owner,loanInput("500","4000"));
        JsonNode deposit=ok("POST","/api/deposits",owner,Map.of("productCode","TERM_6","amount",250,"confirmed",true));
        JsonNode ticket=ok("POST","/api/support/tickets",owner,Map.of("category","GENERAL","subject","Demo question","message","Please help with my demo account."));
        for(String path:List.of("/api/accounts/"+owner.accountId(),"/api/cards/"+card.path("id").asText(),
            "/api/loans/"+loan.path("id").asText(),"/api/deposits/"+deposit.path("id").asText(),"/api/support/tickets/"+ticket.path("id").asText())) {
            assertThat(call("GET",path,intruder,null,null).getResponse().getStatus()).as(path).isEqualTo(403);
        }
        long notification=ok("GET","/api/notifications/me",owner,null).get(0).path("id").asLong();
        assertThat(call("PUT","/api/notifications/"+notification+"/read",intruder,null,UUID.randomUUID().toString()).getResponse().getStatus()).isEqualTo(403);
        assertThat(ok("GET","/api/cards",intruder,null)).isEmpty();
    }
    @Test void frozenCardsLimitsAndCreditRepaymentsAreEnforced() throws Exception {
        Customer user=customer();
        String card=ok("POST","/api/cards",user,Map.of("type","CREDIT","confirmed",true)).path("id").asText();
        ok("PATCH","/api/cards/"+card+"/status",user,Map.of("status","FROZEN","confirmed",true));
        assertThat(call("POST","/api/cards/"+card+"/simulate-purchase",user,Map.of("merchant","Demo cafe","amount",20,"confirmed",true),UUID.randomUUID().toString()).getResponse().getStatus()).isEqualTo(409);
        ok("PATCH","/api/cards/"+card+"/status",user,Map.of("status","ACTIVE","confirmed",true));
        ok("PATCH","/api/cards/"+card+"/limit",user,Map.of("spendingLimit",50,"confirmed",true));
        ok("POST","/api/cards/"+card+"/simulate-purchase",user,Map.of("merchant","Demo cafe","amount",40,"confirmed",true));
        assertThat(call("POST","/api/cards/"+card+"/simulate-purchase",user,Map.of("merchant","Demo cafe","amount",20,"confirmed",true),UUID.randomUUID().toString()).getResponse().getStatus()).isEqualTo(409);
        ok("POST","/api/cards/"+card+"/payments",user,Map.of("amount",25,"confirmed",true));
        assertThat(ok("GET","/api/cards/"+card,user,null).path("outstanding").decimalValue()).isEqualByComparingTo("15");
        assertThat(balance(user)).isEqualByComparingTo("4975");
        assertThat(call("POST","/api/cards/"+card+"/payments",user,Map.of("amount",20,"confirmed",true),UUID.randomUUID().toString()).getResponse().getStatus()).isEqualTo(400);
    }
    @Test void debitPurchasesReduceCashAndCreateVisibleLedgerEntries() throws Exception {
        Customer user=customer(); String id=ok("POST","/api/cards",user,Map.of("type","DEBIT","confirmed",true)).path("id").asText();
        ok("POST","/api/cards/"+id+"/simulate-purchase",user,Map.of("merchant","Demo store","amount",12.34,"confirmed",true));
        assertThat(balance(user)).isEqualByComparingTo("4987.66");
        JsonNode history=ok("GET","/api/transactions",user,null);
        assertThat(history.get(0).path("direction").asText()).isEqualTo("OUT");
        assertThat(history.get(0).path("amount").decimalValue()).isEqualByComparingTo("12.34");
    }
    private Object loanInput(String amount,String income) {
        return Map.of("productCode","PERSONAL_FLEX","amount",new BigDecimal(amount),"months",12,"monthlyIncome",new BigDecimal(income),"purpose","Demo home expenses","confirmed",true);
    }
    @Test void loanReviewDisbursesOnlyOnceAndRepaymentScheduleBalances() throws Exception {
        Customer user=customer(); String id=ok("POST","/api/loans",user,loanInput("1200","4000")).path("id").asText();
        assertThat(balance(user)).isEqualByComparingTo("5000");
        assertThat(ok("POST","/api/loans/"+id+"/simulate-review",user,Map.of("confirmed",true)).path("status").asText()).isEqualTo("ACTIVE");
        assertThat(balance(user)).isEqualByComparingTo("6200");
        assertThat(call("POST","/api/loans/"+id+"/simulate-review",user,Map.of("confirmed",true),UUID.randomUUID().toString()).getResponse().getStatus()).isEqualTo(409);
        JsonNode schedule=ok("GET","/api/loans/"+id+"/schedule",user,null).path("schedule");
        BigDecimal principal=BigDecimal.ZERO;
        for(JsonNode row:schedule) principal=principal.add(row.path("principal").decimalValue());
        assertThat(principal).isEqualByComparingTo("1200");
        for(int n=0;n<12;n++) ok("POST","/api/loans/"+id+"/payments",user,Map.of("confirmed",true));
        JsonNode loan=ok("GET","/api/loans/"+id,user,null);
        assertThat(loan.path("status").asText()).isEqualTo("REPAID");
        assertThat(loan.path("remainingPrincipal").decimalValue()).isEqualByComparingTo("0");
        assertThat(balance(user)).isLessThan(new BigDecimal("5000"));
    }
    @Test void unaffordableLoansAreDeclinedWithoutDisbursement() throws Exception {
        Customer user=customer(); String id=ok("POST","/api/loans",user,loanInput("10000","200")).path("id").asText();
        assertThat(ok("POST","/api/loans/"+id+"/simulate-review",user,Map.of("confirmed",true)).path("status").asText()).isEqualTo("DECLINED");
        assertThat(balance(user)).isEqualByComparingTo("5000");
    }
    @Test void savingsEarlyClosurePreservesCashAndCannotBeRepeated() throws Exception {
        Customer user=customer(); String id=ok("POST","/api/deposits",user,Map.of("productCode","TERM_6","amount",1000,"confirmed",true)).path("id").asText();
        assertThat(balance(user)).isEqualByComparingTo("4000");
        assertThat(ok("POST","/api/deposits/"+id+"/close",user,Map.of("confirmed",true)).path("settlementAmount").decimalValue()).isEqualByComparingTo("1000");
        assertThat(balance(user)).isEqualByComparingTo("5000");
        assertThat(call("POST","/api/deposits/"+id+"/close",user,Map.of("confirmed",true),UUID.randomUUID().toString()).getResponse().getStatus()).isEqualTo(409);
    }
    @Test void matureSavingsPaysExactlyTheFictionalInterest() throws Exception {
        Customer user=customer(); String id=ok("POST","/api/deposits",user,Map.of("productCode","TERM_6","amount",1000,"confirmed",true)).path("id").asText();
        jdbc.update("update bank_deposits set maturity_date=? where id=?",java.sql.Date.valueOf("2026-11-29"),id);
        assertThat(ok("POST","/api/deposits/"+id+"/close",user,Map.of("confirmed",true)).path("settlementAmount").decimalValue()).isEqualByComparingTo("1020.50");
        assertThat(balance(user)).isEqualByComparingTo("5020.50");
    }
    @Test void demoPortfolioIsExplicitAuditedAndCreatedOnlyOnce() throws Exception {
        Customer user=customer(); String key=UUID.randomUUID().toString();
        assertThat(call("POST","/api/demo/portfolio",user,Map.of("confirmed",true),key).getResponse().getStatus()).isEqualTo(200);
        assertThat(call("POST","/api/demo/portfolio",user,Map.of("confirmed",true),key).getResponse().getStatus()).isEqualTo(200);
        assertThat(ok("GET","/api/cards",user,null)).hasSize(2);
        assertThat(ok("GET","/api/dashboard",user,null).path("creditOutstanding").decimalValue()).isEqualByComparingTo("135.50");
        assertThat(balance(user)).isEqualByComparingTo("5000");
        assertThat(call("POST","/api/demo/portfolio",user,Map.of("confirmed",true),UUID.randomUUID().toString()).getResponse().getStatus()).isEqualTo(409);
        assertThat(ok("GET","/api/audit",user,null).toString()).contains("DEMO_PORTFOLIO_LOADED").doesNotContain(PASSWORD,user.token());
    }
    @Test void concurrentTransfersCannotOverspendOrLoseCredits() throws Exception {
        Customer from=customer(),to=customer();
        ExecutorService pool=Executors.newFixedThreadPool(2);
        try {
            var first=pool.submit(()->call("POST","/api/transactions/transfer",from,transfer(from,to,"3000"),UUID.randomUUID().toString()).getResponse().getStatus());
            var second=pool.submit(()->call("POST","/api/transactions/transfer",from,transfer(from,to,"3000"),UUID.randomUUID().toString()).getResponse().getStatus());
            assertThat(List.of(first.get(15,TimeUnit.SECONDS),second.get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder(200,409);
            assertThat(balance(from)).isEqualByComparingTo("2000"); assertThat(balance(to)).isEqualByComparingTo("8000");
        } finally { pool.shutdownNow(); }
    }
    @Test void concurrentRetriesWithOneKeyExecuteOnce() throws Exception {
        Customer from=customer(),to=customer(); String key=UUID.randomUUID().toString();
        ExecutorService pool=Executors.newFixedThreadPool(2);
        try {
            var first=pool.submit(()->call("POST","/api/transactions/transfer",from,transfer(from,to,"100"),key));
            var second=pool.submit(()->call("POST","/api/transactions/transfer",from,transfer(from,to,"100"),key));
            assertThat(body(first.get(15,TimeUnit.SECONDS))).isEqualTo(body(second.get(15,TimeUnit.SECONDS)));
            assertThat(balance(from)).isEqualByComparingTo("4900"); assertThat(balance(to)).isEqualByComparingTo("5100");
        } finally { pool.shutdownNow(); }
    }
    @Test void oppositeTransfersUseOneAccountLockOrder() throws Exception {
        Customer a=customer(),b=customer();
        ExecutorService pool=Executors.newFixedThreadPool(2);
        try {
            var first=pool.submit(()->call("POST","/api/transactions/transfer",a,transfer(a,b,"250"),UUID.randomUUID().toString()));
            var second=pool.submit(()->call("POST","/api/transactions/transfer",b,transfer(b,a,"250"),UUID.randomUUID().toString()));
            assertThat(first.get(15,TimeUnit.SECONDS).getResponse().getStatus()).isEqualTo(200);
            assertThat(second.get(15,TimeUnit.SECONDS).getResponse().getStatus()).isEqualTo(200);
            assertThat(balance(a)).isEqualByComparingTo("5000"); assertThat(balance(b)).isEqualByComparingTo("5000");
        } finally { pool.shutdownNow(); }
    }
    @Test void corsAcceptsConfiguredOriginAndRejectsOthers() throws Exception {
        assertThat(mvc.perform(options("/api/cards").header("Origin","https://bank-demo.pages.dev").header("Access-Control-Request-Method","POST")
            .header("Access-Control-Request-Headers","authorization,content-type,idempotency-key")).andReturn().getResponse().getStatus()).isEqualTo(200);
        assertThat(mvc.perform(options("/api/cards").header("Origin","https://untrusted.example").header("Access-Control-Request-Method","POST"))
            .andReturn().getResponse().getStatus()).isEqualTo(403);
    }
    @Test void apiDocumentationDescribesTheNewDomains() throws Exception {
        MvcResult response=call("GET","/api/openapi",null,null,null);
        assertThat(response.getResponse().getStatus()).isEqualTo(200);
        JsonNode paths=body(response).path("paths");
        for(String path:List.of("/api/cards","/api/loans","/api/deposits","/api/support/tickets","/api/auth/me")) assertThat(paths.has(path)).as(path).isTrue();
        assertThat(paths.path("/api/auth/login").path("post").path("security").isArray()).isTrue();
        assertThat(paths.path("/api/auth/login").path("post").path("security")).isEmpty();
    }
    @Test void oversizedAndMalformedRequestsAreRejectedWithoutLeakingInternals() throws Exception {
        MvcResult large=mvc.perform(post("/api/auth/login").contentType("application/json").content("x".repeat(17000))).andReturn();
        assertThat(large.getResponse().getStatus()).isEqualTo(413);
        MvcResult malformed=mvc.perform(post("/api/auth/login").contentType("application/json").content("{broken")).andReturn();
        assertThat(malformed.getResponse().getStatus()).isEqualTo(400);
        assertThat(malformed.getResponse().getContentAsString()).doesNotContain("Exception","jdbc:","stackTrace");
    }
    @Test void nonAsciiPasswordsCannotBypassTheBcryptByteLimit() throws Exception {
        MvcResult response=call("POST","/api/auth/register",null,Map.of("username","unicode_demo","email","unicode@example.test","password","🔐".repeat(20)),null);
        assertThat(response.getResponse().getStatus()).isEqualTo(400);
    }
}
