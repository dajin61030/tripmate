package com.tripmate.member;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Another library/Boot registration repository cannot bypass the application's disabled flags. */
@SpringBootTest(properties = {
        "spring.config.import=", "app.google-login.enabled=false", "app.kakao-login.enabled=false", "app.naver-login.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:tripmate-social-disabled;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.hikari.jdbc-url=jdbc:h2:mem:tripmate-social-disabled;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.sql.init.mode=never"
})
@AutoConfigureMockMvc
@Import(DisabledSocialLoginIntegrationTest.UnrelatedRegistrations.class)
class DisabledSocialLoginIntegrationTest {
    @Autowired MockMvc mvc;
    @MockitoBean EmailVerificationSender emailSender;

    @Test
    void unrelatedRepositoryDoesNotEnableLoginOrCallbackEndpoints() throws Exception {
        for (String provider : new String[]{"google", "kakao", "naver"}) {
            mvc.perform(get("/oauth2/authorization/" + provider)).andExpect(status().isNotFound()).andExpect(unauthenticated());
            mvc.perform(get("/login/oauth2/code/" + provider).param("code", "untrusted").param("state", "untrusted"))
                    .andExpect(status().isNotFound()).andExpect(unauthenticated());
        }
        mvc.perform(get("/login")).andExpect(status().isOk())
                .andExpect(model().attribute("googleLoginEnabled", false))
                .andExpect(model().attribute("kakaoLoginEnabled", false))
                .andExpect(model().attribute("naverLoginEnabled", false));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class UnrelatedRegistrations {
        @Bean ClientRegistrationRepository unrelatedClientRegistrationRepository() {
            return new InMemoryClientRegistrationRepository(CommonOAuth2Provider.GOOGLE.getBuilder("google")
                    .clientId("fixture.apps.googleusercontent.com").clientSecret("synthetic-unused-secret").build());
        }
    }
}
