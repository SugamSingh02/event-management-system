package com.eventmanagment.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LoginRateLimiterTest {

    @Test
    void enforcesConfiguredSlidingWindowLimitAndCanResetClient() {
        LoginRateLimiter limiter = new LoginRateLimiter(2);

        assertThat(limiter.allowRequest("client-a")).isTrue();
        assertThat(limiter.allowRequest("client-a")).isTrue();
        assertThat(limiter.allowRequest("client-a")).isFalse();

        limiter.reset("client-a");
        assertThat(limiter.allowRequest("client-a")).isTrue();
    }

    @Test
    void tracksClientsIndependently() {
        LoginRateLimiter limiter = new LoginRateLimiter(1);

        assertThat(limiter.allowRequest("client-a")).isTrue();
        assertThat(limiter.allowRequest("client-b")).isTrue();
        assertThat(limiter.allowRequest("client-a")).isFalse();
    }
}
