package com.restApi.bankApp;

import com.restApi.bankApp.banking.*;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class SecurityAndArithmeticTests {
    @Test void rateBucketsAreIsolatedAndBoundAttempts() {
        RateLimits limits=new RateLimits(true);
        for(int n=0;n<10;n++) assertThat(limits.allow("login:alice",10)).isTrue();
        assertThat(limits.allow("login:alice",10)).isFalse();
        assertThat(limits.allow("login:bob",10)).isTrue();
    }
    @Test void instalmentsHandleZeroInterestExactly() {
        assertThat(LoanService.instalment(new BigDecimal("1000"),BigDecimal.ZERO,10)).isEqualByComparingTo("100.00");
        assertThatThrownBy(()->LoanService.instalment(new BigDecimal("1000"),BigDecimal.ONE,0)).isInstanceOf(IllegalArgumentException.class);
    }
}

