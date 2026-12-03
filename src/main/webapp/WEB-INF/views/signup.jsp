<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%--@elvariable id="_csrf" type="org.springframework.security.web.csrf.CsrfToken"--%>
<%--@elvariable id="googleLoginEnabled" type="java.lang.Boolean"--%>
<%--@elvariable id="kakaoLoginEnabled" type="java.lang.Boolean"--%>
<%--@elvariable id="naverLoginEnabled" type="java.lang.Boolean"--%>
<%--@elvariable id="googleLoginError" type="java.lang.String"--%>
<!DOCTYPE html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>회원가입 · TripMate</title>
    <c:url var="authCss" value="/css/auth.css" />
    <c:url var="signupJs" value="/js/signup.js" />
    <c:url var="authUiJs" value="/js/auth-ui.js" />
    <link rel="stylesheet" href="<c:out value='${authCss}' />">
    <script src="<c:out value='${signupJs}' />" defer></script>
    <script src="<c:out value='${authUiJs}' />" defer></script>
    <script defer src="<c:url value='/js/conversion-tracking.js' />"></script>
</head>
<body data-ga4-measurement-id="<c:out value='${ga4MeasurementId}' />" data-ga4-debug="${ga4Debug}">
<c:url var="homeUrl" value="/" />
<c:url var="loginUrl" value="/login" />
<c:url var="membersUrl" value="/members" />
<c:url var="sendVerificationUrl" value="/members/email-verification/send" />
<c:url var="verifyEmailUrl" value="/members/email-verification/verify" />
<a class="skip-link" href="#main">본문으로 바로가기</a>
<header class="site-header">
    <a class="brand" href="<c:out value='${homeUrl}' />" aria-label="TripMate 홈"><span class="brand-mark" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none"><path d="m16.8 7.2-3 6.6-6.6 3 3-6.6 6.6-3Z" stroke="currentColor" stroke-width="1.6" stroke-linejoin="round"></path><path d="m10.2 10.2 3.6 3.6M12 3v2m9 7h-2M12 21v-2M3 12h2" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"></path></svg></span>tripmate</a>
    <nav class="site-nav" aria-label="회원 메뉴"><a class="nav-link" href="<c:out value='${loginUrl}' />">로그인</a></nav>
</header>
<main id="main" class="signup-flow">
    <section class="auth-card signup-wizard" aria-labelledby="signup-title">
        <ol class="signup-steps" aria-label="회원가입 진행 단계"><li data-signup-step="1" aria-current="step"><span>1</span>이메일 인증</li><li data-signup-step="2"><span>2</span>정보 입력</li><li data-signup-step="3"><span>3</span>완료</li></ol>
        <h1 id="signup-title" tabindex="-1">이메일을 인증해 주세요</h1>
        <p class="card-description" id="signup-description">인증번호로 내 이메일을 확인할게요.</p>
        <c:if test="${not empty formError}">
            <div class="notice notice-error" role="alert"><c:out value="${formError}" /></div>
        </c:if>
        <c:if test="${not empty validationErrors}">
            <div class="notice notice-error" role="alert">입력 내용을 확인해 주세요. 보안을 위해 비밀번호를 다시 입력해야 합니다.</div>
        </c:if>
        <noscript><div class="notice notice-error">이메일 인증을 위해 브라우저에서 JavaScript를 켜 주세요.</div></noscript>
        <form action="<c:out value='${membersUrl}' />" method="post" class="auth-form" data-signup-wizard
              data-email-verified="<c:out value='${emailVerified eq true and empty validationErrors.email}' />"
              data-verified-email="<c:out value='${verifiedEmail}' />"
              data-verification-expires="<c:out value='${verificationExpiresInSeconds}' />">
            <input id="signup-csrf" type="hidden" name="<c:out value='${_csrf.parameterName}' />" value="<c:out value='${_csrf.token}' />">
            <section id="signup-step-email" class="signup-panel" aria-label="이메일 인증">
            <div class="form-field">
                <label for="email">이메일</label>
                <div class="input-action">
                    <input id="email" name="email" type="email" placeholder="이메일을 입력해 주세요" value="<c:out value='${signupRequest.email}' />" autocomplete="email" inputmode="email" maxlength="100" required aria-describedby="email-hint email-error email-status" <c:if test="${not empty validationErrors.email}">aria-invalid="true"</c:if>>
                    <button id="send-email-code" class="button button-primary button-full" type="button" data-send-url="<c:out value='${sendVerificationUrl}' />" hidden>인증번호 받기</button>
                </div>
                <p class="field-hint" id="email-hint">입력한 주소로 6자리 인증번호를 보내 드려요.</p>
                <p class="field-error" id="email-error"><c:out value="${validationErrors.email}" /></p>
                <p class="field-status" id="email-status" role="status" aria-live="polite" aria-atomic="true"></p>
                <p class="field-hint" id="resend-countdown" aria-live="off" hidden></p>
            </div>
            <div id="email-verification" class="form-field verification-field" hidden>
                <label for="email-verification-code">이메일 인증번호</label>
                <div class="input-action">
                    <input id="email-verification-code" type="text" placeholder="인증번호 6자리" inputmode="numeric" autocomplete="one-time-code" pattern="[0-9]{6}" minlength="6" maxlength="6" aria-describedby="verification-hint verification-countdown verification-status" disabled>
                    <button id="verify-email-code" class="button button-primary button-full" type="button" data-verify-url="<c:out value='${verifyEmailUrl}' />" disabled>인증하고 다음으로</button>
                </div>
                <p class="field-hint" id="verification-hint">메일이 보이지 않으면 스팸함을 확인해 주세요.</p>
                <p class="verification-countdown" id="verification-countdown" aria-live="off"></p>
                <p class="field-status" id="verification-status" role="status" aria-live="polite" aria-atomic="true"></p>
            </div>
            </section>
            <fieldset id="signup-step-details" class="signup-panel" hidden disabled>
                <legend class="sr-only">가입 정보 입력</legend>
                <div class="verified-email-summary">
                    <div><span class="verified-label"><svg viewBox="0 0 20 20" fill="none" aria-hidden="true"><circle cx="10" cy="10" r="8" stroke="currentColor" stroke-width="1.5"></circle><path d="m6 10 3 3 5-6" stroke="currentColor" stroke-width="1.5" stroke-linecap="round"></path></svg>인증된 이메일</span><strong id="verified-email-display"></strong></div>
                    <button id="change-email" class="text-button" type="button">변경</button>
                </div>
            <div class="form-field">
                <label for="nickname">닉네임</label>
                <input id="nickname" name="nickname" type="text" placeholder="여행에서 사용할 이름" value="<c:out value='${signupRequest.nickname}' />" autocomplete="nickname" maxlength="20" required aria-describedby="nickname-hint nickname-error" <c:if test="${not empty validationErrors.nickname}">aria-invalid="true"</c:if>>
                <p class="field-hint" id="nickname-hint">20자 이내로 입력해 주세요.</p>
                <p class="field-error" id="nickname-error"><c:out value="${validationErrors.nickname}" /></p>
            </div>
            <div class="form-field">
                <label for="password">비밀번호</label>
                <div class="password-control">
                    <input id="password" name="password" type="password" placeholder="비밀번호를 입력해 주세요" autocomplete="new-password" minlength="8" maxlength="72" required aria-describedby="password-hint password-error" <c:if test="${not empty validationErrors.password}">aria-invalid="true"</c:if>>
                    <button type="button" class="password-toggle" data-password-target="password" aria-label="비밀번호 표시" aria-pressed="false" hidden><svg viewBox="0 0 24 24" fill="none" aria-hidden="true"><path d="M2.5 12s3.5-6.5 9.5-6.5 9.5 6.5 9.5 6.5-3.5 6.5-9.5 6.5S2.5 12 2.5 12Z" stroke="currentColor" stroke-width="1.6"></path><circle cx="12" cy="12" r="3" stroke="currentColor" stroke-width="1.6"></circle></svg></button>
                </div>
                <p class="field-hint" id="password-hint">8자 이상 · 영문, 숫자, 특수문자 포함</p>
                <p class="field-error" id="password-error"><c:out value="${validationErrors.password}" /></p>
            </div>
            <div class="form-field">
                <label for="passwordConfirm">비밀번호 확인</label>
                <div class="password-control">
                    <input id="passwordConfirm" name="passwordConfirm" type="password" placeholder="비밀번호를 한 번 더 입력해 주세요" autocomplete="new-password" minlength="8" maxlength="72" required aria-describedby="passwordConfirm-error" <c:if test="${not empty validationErrors.passwordConfirm}">aria-invalid="true"</c:if>>
                    <button type="button" class="password-toggle" data-password-target="passwordConfirm" aria-label="비밀번호 표시" aria-pressed="false" hidden><svg viewBox="0 0 24 24" fill="none" aria-hidden="true"><path d="M2.5 12s3.5-6.5 9.5-6.5 9.5 6.5 9.5 6.5-3.5 6.5-9.5 6.5S2.5 12 2.5 12Z" stroke="currentColor" stroke-width="1.6"></path><circle cx="12" cy="12" r="3" stroke="currentColor" stroke-width="1.6"></circle></svg></button>
                </div>
                <p class="field-error" id="passwordConfirm-error"><c:out value="${validationErrors.passwordConfirm}" /></p>
            </div>
            <div class="signup-submit">
                <button id="signup-submit" class="button button-primary button-full" type="submit" aria-describedby="signup-verification-hint" disabled>가입 완료하기</button>
                <p class="field-hint" id="signup-verification-hint">이메일 인증을 완료하면 가입할 수 있어요.</p>
            </div>
            </fieldset>
        </form>
        <c:if test="${googleLoginEnabled or kakaoLoginEnabled or naverLoginEnabled}">
            <div id="signup-extra-options" class="signup-social-options" role="group" aria-label="소셜 계정으로 가입하기">
            <c:if test="${not empty googleLoginError}">
                <div class="notice notice-error" role="alert"><c:out value="${googleLoginError}" /></div>
            </c:if>
            <p class="form-divider"><span>소셜 계정으로 가입하기</span></p>
            <div class="social-login">
                <c:if test="${googleLoginEnabled}">
                    <c:url var="googleLoginUrl" value="/oauth2/authorization/google" />
                    <div class="social-option">
                        <a class="button button-social button-google button-full" href="<c:out value='${googleLoginUrl}' />" aria-describedby="google-signup-hint"><svg class="social-symbol" viewBox="0 0 24 24" aria-hidden="true"><path fill="#4285F4" d="M21.6 12.23c0-.71-.06-1.39-.18-2.05H12v3.87h5.38a4.59 4.59 0 0 1-2 3.01v2.5h3.23c1.89-1.74 2.99-4.3 2.99-7.33Z"></path><path fill="#34A853" d="M12 22c2.7 0 4.96-.9 6.61-2.44l-3.23-2.5c-.9.6-2.05.96-3.38.96-2.6 0-4.81-1.76-5.6-4.12H3.06v2.59A10 10 0 0 0 12 22Z"></path><path fill="#FBBC05" d="M6.4 13.9a6 6 0 0 1 0-3.8V7.51H3.06a10 10 0 0 0 0 8.98L6.4 13.9Z"></path><path fill="#EA4335" d="M12 5.98c1.47 0 2.79.51 3.83 1.51l2.87-2.87A9.62 9.62 0 0 0 12 2a10 10 0 0 0-8.94 5.51L6.4 10.1A5.99 5.99 0 0 1 12 5.98Z"></path></svg>Google로 계속하기</a>
                        <p class="sr-only" id="google-signup-hint">처음 이용하면 Google 동의 후 트립메이트 계정이 만들어집니다. 같은 이메일로 이미 가입했다면 이메일로 로그인해 주세요.</p>
                    </div>
                </c:if>
                <c:if test="${kakaoLoginEnabled}">
                    <c:url var="kakaoLoginUrl" value="/oauth2/authorization/kakao" />
                    <div class="social-option">
                        <a class="button button-social button-kakao button-full" href="<c:out value='${kakaoLoginUrl}' />" aria-describedby="kakao-signup-hint"><svg class="social-symbol" viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M12 3C6.48 3 2 6.44 2 10.67c0 2.74 1.88 5.15 4.7 6.51l-1.2 4.12c-.06.2.17.36.34.25l4.95-3.26c.4.04.8.06 1.21.06 5.52 0 10-3.44 10-7.68S17.52 3 12 3Z"></path></svg>카카오로 계속하기</a>
                        <p class="sr-only" id="kakao-signup-hint">처음 이용하면 카카오 동의 후 계정이 만들어집니다. 이메일 제공 없이도 가입할 수 있어요.</p>
                    </div>
                </c:if>
                <c:if test="${naverLoginEnabled}">
                    <c:url var="naverLoginUrl" value="/oauth2/authorization/naver" />
                    <div class="social-option">
                        <a class="button button-social button-naver button-full" href="<c:out value='${naverLoginUrl}' />" aria-describedby="naver-signup-hint"><svg class="social-symbol" viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M4 4h5.5l5 8V4H20v16h-5.5l-5-8v8H4V4Z"></path></svg>네이버로 계속하기</a>
                        <p class="sr-only" id="naver-signup-hint">처음 이용하면 네이버 동의 후 계정이 만들어집니다. 이메일 제공 없이도 가입할 수 있어요.</p>
                    </div>
                </c:if>
            </div>
            </div>
        </c:if>
        <p class="card-footer">이미 가입하셨나요? <a href="<c:out value='${loginUrl}' />">로그인하기</a></p>
    </section>
</main>
<footer class="site-footer"><p><strong>tripmate</strong><span>좋은 여행은, 함께하는 마음부터.</span></p><p>© 2026 Tripmate. All rights reserved.</p></footer>
</body>
</html>
