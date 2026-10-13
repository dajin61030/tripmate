package com.tripmate.config;

import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    // 비밀번호 암호화 도구 (회원가입에서 사용)
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .authorizeHttpRequests(auth -> auth
                        // JSP로 넘어가는 내부 이동은 막지 않음 (빠지면 모든 화면이 403)
                        .dispatcherTypeMatchers(DispatcherType.FORWARD, DispatcherType.ERROR).permitAll()
                        // 로그인 없이 볼 수 있는 주소
                        .requestMatchers("/", "/signup", "/members", "/members/check-email", "/login",
                                "/css/**", "/js/**", "/images/**").permitAll()
                        // 나머지는 로그인해야 볼 수 있음
                        .anyRequest().authenticated())
                .formLogin(Customizer.withDefaults())   // 지금은 기본 로그인 화면 (나중에 login.jsp로 교체)
                .logout(logout -> logout.logoutSuccessUrl("/"));
        return http.build();
    }
}