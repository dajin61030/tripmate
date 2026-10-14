package com.tripmate.member;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class EmailVerificationConfiguration {
    @Bean
    public Clock emailVerificationClock() {
        return Clock.systemUTC();
    }
}
