package com.restApi.bankApp.banking;

import java.security.Principal;

public record BankPrincipal(int userId, String username, int accountId, String role) implements Principal {
    @Override public String getName() { return username; }
}
