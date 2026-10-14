package com.tripmate.config;

import com.tripmate.member.MemberUserDetailsService;
import com.tripmate.member.MemberPasswordEncoder;
import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    // 비밀번호 암호화 도구 (회원가입에서 사용)
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new MemberPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(
            HttpSecurity http, MemberUserDetailsService userDetailsService,
            PasswordEncoder passwordEncoder) throws Exception {
        DaoAuthenticationProvider memberAuthenticationProvider = new DaoAuthenticationProvider(userDetailsService);
        memberAuthenticationProvider.setPasswordEncoder(passwordEncoder);
        http
                .authenticationProvider(memberAuthenticationProvider)
                .authorizeHttpRequests(auth -> auth
                        // JSP로 넘어가는 내부 이동은 막지 않음 (빠지면 모든 화면이 403)
                        .dispatcherTypeMatchers(DispatcherType.FORWARD, DispatcherType.ERROR).permitAll()
                        // 로그인 없이 볼 수 있는 주소
                        .requestMatchers(HttpMethod.GET, "/", "/signup", "/members/check-email", "/login",
                                "/css/**", "/js/**", "/images/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/members", "/members/email-verification/send",
                                "/members/email-verification/verify").permitAll()
                        // 나머지는 로그인해야 볼 수 있음
                        .anyRequest().authenticated())
                .formLogin(form -> form
                        .loginPage("/login")
                        .loginProcessingUrl("/login")
                        .usernameParameter("email")
                        .passwordParameter("password")
                        .defaultSuccessUrl("/account", true)
                        .failureUrl("/login?error")
                        .permitAll())
                .sessionManagement(session -> session
                        .sessionFixation(fixation -> fixation.changeSessionId()))
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/login?logout")
                        .invalidateHttpSession(true)
                        .clearAuthentication(true)
                        .deleteCookies("JSESSIONID"));
        return http.build();
    }
}
