package com.restApi.bankApp;

import com.restApi.bankApp.dataAccess.AuthRepository;
import com.restApi.bankApp.entities.Auth;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@AutoConfigureMockMvc
class BankAppApplicationTests {
    private static final String PASSWORD = "DemoSmokeTest2026!";

    @Autowired private TestRestTemplate http;
    @Autowired private AuthRepository authRepository;
    @Autowired private BCryptPasswordEncoder passwordEncoder;
    @Autowired private MockMvc mockMvc;

    @Test
    void applicationStartsAndHealthIsPublic() {
        ResponseEntity<Map> response = http.getForEntity("/api/health", Map.class);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("UP", response.getBody().get("status"));
    }

    @Test
    void protectedRoutesRequireAuthentication() {
        assertEquals(HttpStatus.UNAUTHORIZED, http.getForEntity("/api/accounts/1", String.class).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, http.getForEntity("/api/notifications", String.class).getStatusCode());
    }

    @Test
    void registrationOwnsIdentityAndDoesNotExposePasswordHashes() {
        String username = uniqueName();
        Map<String, Object> body = Map.of("id", 999999, "username", username, "email", username + "@example.test",
            "password", PASSWORD, "role", "ADMIN", "account", Map.of("id", 999999, "balance", 999999));
        ResponseEntity<Map> response = http.postForEntity("/api/auth/register", body, Map.class);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        Map user = response.getBody();
        assertEquals("USER", user.get("role"));
        assertNotEquals(999999, ((Number) user.get("id")).intValue());
        assertFalse(user.containsKey("password"));
        Map account = (Map) user.get("account");
        assertEquals(username, account.get("accountHolderName"));
        assertEquals(5000.0, ((Number) account.get("balance")).doubleValue());
        Auth stored = authRepository.findByUsername(username).orElseThrow();
        assertTrue(passwordEncoder.matches(PASSWORD, stored.getPassword()));
        ResponseEntity<Map> login = http.postForEntity("/api/auth/login",
            Map.of("username", username, "password", PASSWORD), Map.class);
        assertEquals(HttpStatus.OK, login.getStatusCode());
        assertFalse(login.getBody().containsKey("password"));
    }

    @Test
    void customersCanOnlyReadTheirOwnAccountsAndNotifications() {
        String alice = uniqueName();
        String bob = uniqueName();
        Map aliceRecord = register(alice);
        Map bobRecord = register(bob);
        int aliceAccount = ((Number) ((Map) aliceRecord.get("account")).get("id")).intValue();
        int bobAccount = ((Number) ((Map) bobRecord.get("account")).get("id")).intValue();
        TestRestTemplate signedIn = http.withBasicAuth(alice, PASSWORD);
        assertEquals(HttpStatus.OK, signedIn.getForEntity("/api/accounts/" + aliceAccount, String.class).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, signedIn.getForEntity("/api/accounts/" + bobAccount, String.class).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, signedIn.getForEntity("/api/transactions/account/" + bobAccount, String.class).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, signedIn.getForEntity("/api/auth/user/" + bob, String.class).getStatusCode());
        assertEquals(HttpStatus.OK, signedIn.getForEntity("/api/auth/user/" + alice, String.class).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, signedIn.getForEntity("/api/auth/users", String.class).getStatusCode());
        assertEquals(HttpStatus.OK, signedIn.getForEntity("/api/notifications/recipient/" + alice, String.class).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, signedIn.getForEntity("/api/notifications/recipient/" + bob, String.class).getStatusCode());
    }

    @Test
    void anAdminUsernameDoesNotGrantAnAdminRole() {
        register("ADMIN");
        TestRestTemplate signedIn = http.withBasicAuth("ADMIN", PASSWORD);
        assertEquals(HttpStatus.FORBIDDEN, signedIn.getForEntity("/api/notifications", String.class).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, signedIn.exchange("/api/accounts/update-all-balances", HttpMethod.PUT,
            new HttpEntity<>(Map.of()), String.class).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, signedIn.postForEntity("/api/notifications/send",
            Map.of("recipient", "another-user", "subject", "Test", "content", "Test"), String.class).getStatusCode());
    }

    @Test
    void aTrustedAdminRoleCanReadTheAdminEndpoints() {
        String username = uniqueName();
        register(username);
        Auth administrator = authRepository.findByUsername(username).orElseThrow();
        administrator.setRole("ADMIN");
        authRepository.save(administrator);
        TestRestTemplate signedIn = http.withBasicAuth(username, PASSWORD);
        ResponseEntity<String> users = signedIn.getForEntity("/api/auth/users", String.class);
        assertEquals(HttpStatus.OK, users.getStatusCode());
        assertFalse(users.getBody().contains("\"password\""));
        assertEquals(HttpStatus.OK, signedIn.getForEntity("/api/notifications", String.class).getStatusCode());
    }

    @Test
    void adminProfileUpdatesPreserveTheAccountAndExistingPassword() {
        String customer = uniqueName();
        Map customerRecord = register(customer);
        int customerId = ((Number) customerRecord.get("id")).intValue();
        int accountId = ((Number) ((Map) customerRecord.get("account")).get("id")).intValue();
        String administratorName = uniqueName();
        register(administratorName);
        Auth administrator = authRepository.findByUsername(administratorName).orElseThrow();
        administrator.setRole("ADMIN");
        authRepository.save(administrator);
        String email = customer + "_updated@example.test";
        ResponseEntity<Map> response = http.withBasicAuth(administratorName, PASSWORD).exchange(
            "/api/auth/" + customerId, HttpMethod.PUT, new HttpEntity<>(Map.of("email", email)), Map.class);
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(email, response.getBody().get("email"));
        Auth stored = authRepository.findByUsername(customer).orElseThrow();
        assertEquals(accountId, stored.getAccount().getId());
        assertEquals("USER", stored.getRole());
        assertTrue(passwordEncoder.matches(PASSWORD, stored.getPassword()));
    }

    @Test
    void corsAllowsTheConfiguredFrontendAndRejectsOtherOrigins() throws Exception {
        // Send all browser preflight headers without HttpURLConnection filtering them.
        mockMvc.perform(options("/api/accounts/1")
                .header("Origin", "https://bank-demo.pages.dev")
                .header("Access-Control-Request-Method", "GET")
                .header("Access-Control-Request-Headers", "Authorization"))
            .andExpect(status().isOk())
            .andExpect(header().string("Access-Control-Allow-Origin", "https://bank-demo.pages.dev"));
        mockMvc.perform(options("/api/accounts/1")
                .header("Origin", "https://untrusted.example.test")
                .header("Access-Control-Request-Method", "GET"))
            .andExpect(status().isForbidden())
            .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    private Map register(String username) {
        ResponseEntity<Map> response = http.postForEntity("/api/auth/register",
            Map.of("username", username, "password", PASSWORD, "email", username + "@example.test"), Map.class);
        assertEquals(HttpStatus.OK, response.getStatusCode(), () -> String.valueOf(response.getBody()));
        return response.getBody();
    }

    private String uniqueName() {
        return "smoke_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
