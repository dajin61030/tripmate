package com.tripmate.member;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GoogleLoginPageAdviceTest {

    @Test
    void disabledGoogleLoginExposesNeitherButtonFlagNorSocialErrors() {
        GoogleLoginPageAdvice advice = new GoogleLoginPageAdvice(false, false, false);

        assertFalse(advice.googleLoginEnabled());
        assertFalse(advice.kakaoLoginEnabled());
        assertFalse(advice.naverLoginEnabled());
        assertEquals("", advice.googleLoginError("account_exists"));
        assertEquals("", advice.googleLoginError("failed"));
    }

    @Test
    void existingEmailHasFixedEmailLoginGuidance() {
        GoogleLoginPageAdvice advice = new GoogleLoginPageAdvice(true, false, false);

        assertTrue(advice.googleLoginEnabled());
        assertEquals("같은 이메일로 가입된 계정이 있습니다. 기존 이메일과 비밀번호로 로그인해 주세요. 계정은 자동으로 연결되지 않습니다.",
                advice.googleLoginError("account_exists"));
    }

    @Test
    void supportedFailureCodesHaveFixedMessages() {
        GoogleLoginPageAdvice advice = new GoogleLoginPageAdvice(true, false, false);

        assertEquals("로그인에 필요한 이메일 인증 정보를 확인할 수 없습니다. 다른 계정이나 로그인 방법으로 다시 시도해 주세요.",
                advice.googleLoginError("email_unavailable"));
        assertEquals("지금은 소셜 로그인을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요.",
                advice.googleLoginError("unavailable"));
        assertEquals("소셜 로그인을 완료하지 못했습니다. 다시 시도해 주세요.", advice.googleLoginError("failed"));
    }

    @Test
    void arbitraryFailureQueryValuesAreNeverReflected() {
        GoogleLoginPageAdvice advice = new GoogleLoginPageAdvice(true, false, false);

        for (String value : new String[]{"", "FAILED", "failed ", "<script>alert(1)</script>",
                "access_token=private-value", "provider-diagnostic-secret"}) {
            assertEquals("", advice.googleLoginError(value));
        }
        assertEquals("", advice.googleLoginError(null));
    }

    @Test
    void providerFlagsAreIndependentAndAnyEnabledProviderCanShowErrors() {
        for (int enabled = 0; enabled < 8; enabled++) {
            boolean google = (enabled & 1) != 0;
            boolean kakao = (enabled & 2) != 0;
            boolean naver = (enabled & 4) != 0;
            GoogleLoginPageAdvice advice = new GoogleLoginPageAdvice(google, kakao, naver);

            assertEquals(google, advice.googleLoginEnabled());
            assertEquals(kakao, advice.kakaoLoginEnabled());
            assertEquals(naver, advice.naverLoginEnabled());
            assertEquals(enabled == 0 ? "" : "소셜 로그인을 완료하지 못했습니다. 다시 시도해 주세요.",
                    advice.googleLoginError("failed"));
            assertEquals("", advice.googleLoginError("<script>provider-secret</script>"));
        }
    }

}
