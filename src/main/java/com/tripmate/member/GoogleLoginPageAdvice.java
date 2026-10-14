package com.tripmate.member;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;

@ControllerAdvice(assignableTypes = MemberController.class)
public class GoogleLoginPageAdvice {

    private final boolean googleEnabled;
    private final boolean kakaoEnabled;
    private final boolean naverEnabled;

    public GoogleLoginPageAdvice(@Value("${app.google-login.enabled:false}") boolean googleEnabled,
                                @Value("${app.kakao-login.enabled:false}") boolean kakaoEnabled,
                                @Value("${app.naver-login.enabled:false}") boolean naverEnabled) {
        this.googleEnabled = googleEnabled;
        this.kakaoEnabled = kakaoEnabled;
        this.naverEnabled = naverEnabled;
    }

    @ModelAttribute("googleLoginEnabled")
    public boolean googleLoginEnabled() {
        return googleEnabled;
    }

    @ModelAttribute("kakaoLoginEnabled")
    public boolean kakaoLoginEnabled() {
        return kakaoEnabled;
    }

    @ModelAttribute("naverLoginEnabled")
    public boolean naverLoginEnabled() {
        return naverEnabled;
    }

    @ModelAttribute("googleLoginError")
    public String googleLoginError(@RequestParam(name = "social_error", required = false) String errorCode) {
        if ((!googleEnabled && !kakaoEnabled && !naverEnabled) || errorCode == null) {
            return "";
        }
        return switch (errorCode) {
            case "account_exists" -> "같은 이메일로 가입된 계정이 있습니다. 기존 이메일과 비밀번호로 로그인해 주세요. 계정은 자동으로 연결되지 않습니다.";
            case "email_unavailable" -> "로그인에 필요한 이메일 인증 정보를 확인할 수 없습니다. 다른 계정이나 로그인 방법으로 다시 시도해 주세요.";
            case "unavailable" -> "지금은 소셜 로그인을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요.";
            case "failed" -> "소셜 로그인을 완료하지 못했습니다. 다시 시도해 주세요.";
            default -> "";
        };
    }
}
