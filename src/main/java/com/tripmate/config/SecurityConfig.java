package com.tripmate.config;

import com.tripmate.member.MemberUserDetailsService;
import com.tripmate.member.MemberPasswordEncoder;
import com.tripmate.member.GoogleLoginFailureHandler;
import com.tripmate.member.GoogleMemberOidcUserService;
import com.tripmate.member.SocialOAuth2UserService;
import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.SessionManagementConfigurer;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizedClientRepository;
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
            PasswordEncoder passwordEncoder,
            GoogleMemberOidcUserService googleUserService,
            SocialOAuth2UserService socialUserService,
            @Qualifier("socialLoginClientRegistrationRepository")
            ObjectProvider<ClientRegistrationRepository> clientRegistrations) {
        DaoAuthenticationProvider memberAuthenticationProvider = new DaoAuthenticationProvider(userDetailsService);
        memberAuthenticationProvider.setPasswordEncoder(passwordEncoder);
        http
                .authenticationProvider(memberAuthenticationProvider)
                .authorizeHttpRequests(auth -> auth
                        // JSP로 넘어가는 내부 이동은 막지 않음 (빠지면 모든 화면이 403)
                        .dispatcherTypeMatchers(DispatcherType.FORWARD, DispatcherType.ERROR).permitAll()
                        // 로그인 없이 볼 수 있는 주소
                        .requestMatchers(HttpMethod.GET, "/", "/signup", "/signup/complete", "/members/check-email", "/login",
                                "/css/**", "/js/**", "/images/**",
                                "/oauth2/authorization/google", "/login/oauth2/code/google",
                                "/oauth2/authorization/kakao", "/login/oauth2/code/kakao",
                                "/oauth2/authorization/naver", "/login/oauth2/code/naver").permitAll()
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
                        .sessionFixation(SessionManagementConfigurer.SessionFixationConfigurer::changeSessionId))
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/login?logout")
                        .invalidateHttpSession(true)
                        .clearAuthentication(true)
                        .deleteCookies("JSESSIONID"));
        ClientRegistrationRepository registrations = clientRegistrations.getIfAvailable();
        if (registrations != null) {
            http.oauth2Login(oauth -> oauth
                    .clientRegistrationRepository(registrations)
                    // Login tokens live only in this session, never in the member tables.
                    .authorizedClientRepository(new HttpSessionOAuth2AuthorizedClientRepository())
                    .loginPage("/login")
                    .userInfoEndpoint(userInfo -> userInfo.oidcUserService(googleUserService).userService(socialUserService))
                    .defaultSuccessUrl("/account", true)
                    .failureHandler(new GoogleLoginFailureHandler()));
        }
        return http.build();
    }
}
