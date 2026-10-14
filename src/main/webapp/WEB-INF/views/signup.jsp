<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<!DOCTYPE html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>회원가입 · TripMate</title>
    <c:url var="authCss" value="/css/auth.css" />
    <c:url var="signupJs" value="/js/signup.js" />
    <link rel="stylesheet" href="<c:out value='${authCss}' />">
    <script src="<c:out value='${signupJs}' />" defer></script>
</head>
<body>
<c:url var="homeUrl" value="/" />
<c:url var="loginUrl" value="/login" />
<c:url var="membersUrl" value="/members" />
<c:url var="sendVerificationUrl" value="/members/email-verification/send" />
<c:url var="verifyEmailUrl" value="/members/email-verification/verify" />
<a class="skip-link" href="#main">본문으로 바로가기</a>
<header class="site-header">
    <a class="brand" href="<c:out value='${homeUrl}' />" aria-label="TripMate 홈"><span class="brand-mark" aria-hidden="true">T</span>TripMate</a>
    <nav aria-label="회원 메뉴"><span class="nav-hint">이미 계정이 있나요?</span><a href="<c:out value='${loginUrl}' />">로그인</a></nav>
</header>
<main id="main" class="auth-layout">
    <section class="intro" aria-labelledby="intro-title">
        <p class="eyebrow">YOUR NEXT JOURNEY</p>
        <h1 id="intro-title">다음 여행의 시작,<br>트립메이트와 함께.</h1>
        <p class="intro-copy">내 이메일을 인증하고<br>안전하게 나만의 계정을 만들어 보세요.</p>
        <div class="journey-art" aria-hidden="true"><span class="journey-dot start"></span><span class="journey-line"></span><span class="journey-dot end"></span><span class="journey-label">설레는 첫걸음</span></div>
    </section>
    <section class="auth-card" aria-labelledby="signup-title">
        <p class="card-eyebrow">WELCOME TO TRIPMATE</p>
        <h2 id="signup-title">회원가입</h2>
        <p class="card-description">이메일 인증을 완료한 뒤 가입 정보를 입력해 주세요.</p>
        <c:if test="${not empty formError}">
            <div class="notice notice-error" role="alert"><c:out value="${formError}" /></div>
        </c:if>
        <c:if test="${not empty validationErrors}">
            <div class="notice notice-error" role="alert">입력 내용을 확인해 주세요. 보안을 위해 비밀번호를 다시 입력해야 합니다.</div>
        </c:if>
        <c:if test="${googleLoginEnabled or kakaoLoginEnabled or naverLoginEnabled}">
            <c:if test="${not empty googleLoginError}">
                <div class="notice notice-error" role="alert"><c:out value="${googleLoginError}" /></div>
            </c:if>
            <div class="social-login">
                <c:if test="${googleLoginEnabled}">
                    <c:url var="googleLoginUrl" value="/oauth2/authorization/google" />
                    <div class="social-option">
                        <a class="button button-social button-full" href="<c:out value='${googleLoginUrl}' />" aria-describedby="google-signup-hint">Google로 계속하기</a>
                        <p class="field-hint" id="google-signup-hint">처음 이용하면 Google 동의 후 트립메이트 계정이 만들어집니다. 같은 이메일로 이미 가입했다면 이메일로 로그인해 주세요.</p>
                    </div>
                </c:if>
                <c:if test="${kakaoLoginEnabled}">
                    <c:url var="kakaoLoginUrl" value="/oauth2/authorization/kakao" />
                    <div class="social-option">
                        <a class="button button-social button-full" href="<c:out value='${kakaoLoginUrl}' />" aria-describedby="kakao-signup-hint">카카오로 계속하기</a>
                        <p class="field-hint" id="kakao-signup-hint">처음 이용하면 카카오 동의 후 계정이 만들어집니다. 이메일 제공 없이도 가입할 수 있어요.</p>
                    </div>
                </c:if>
                <c:if test="${naverLoginEnabled}">
                    <c:url var="naverLoginUrl" value="/oauth2/authorization/naver" />
                    <div class="social-option">
                        <a class="button button-social button-full" href="<c:out value='${naverLoginUrl}' />" aria-describedby="naver-signup-hint">네이버로 계속하기</a>
                        <p class="field-hint" id="naver-signup-hint">처음 이용하면 네이버 동의 후 계정이 만들어집니다. 이메일 제공 없이도 가입할 수 있어요.</p>
                    </div>
                </c:if>
            </div>
            <p class="form-divider"><span>또는 이메일로 회원가입</span></p>
        </c:if>
        <noscript><div class="notice notice-error">이메일 인증을 위해 브라우저에서 JavaScript를 켜 주세요.</div></noscript>
        <form action="<c:out value='${membersUrl}' />" method="post" class="auth-form"
              data-email-verified="<c:out value='${emailVerified eq true}' />"
              data-verified-email="<c:out value='${verifiedEmail}' />"
              data-verification-expires="<c:out value='${verificationExpiresInSeconds}' />">
            <input id="signup-csrf" type="hidden" name="<c:out value='${_csrf.parameterName}' />" value="<c:out value='${_csrf.token}' />">
            <div class="form-field">
                <label for="email">이메일</label>
                <div class="input-action">
                    <input id="email" name="email" type="email" value="<c:out value='${signupRequest.email}' />" autocomplete="email" inputmode="email" maxlength="100" required aria-describedby="email-hint email-error email-status" <c:if test="${not empty validationErrors.email}">aria-invalid="true"</c:if>>
                    <button id="send-email-code" class="button button-secondary" type="button" data-send-url="<c:out value='${sendVerificationUrl}' />" hidden>인증번호 받기</button>
                </div>
                <p class="field-hint" id="email-hint">이메일로 6자리 인증번호를 보내 드립니다. 가입된 이메일은 사용할 수 없습니다.</p>
                <p class="field-error" id="email-error"><c:out value="${validationErrors.email}" /></p>
                <p class="field-status" id="email-status" role="status" aria-live="polite" aria-atomic="true"></p>
                <p class="field-hint" id="resend-countdown" aria-live="off" hidden></p>
            </div>
            <div id="email-verification" class="form-field verification-field" hidden>
                <label for="email-verification-code">이메일 인증번호</label>
                <div class="input-action">
                    <input id="email-verification-code" type="text" inputmode="numeric" autocomplete="one-time-code" pattern="[0-9]{6}" minlength="6" maxlength="6" aria-describedby="verification-hint verification-countdown verification-status" disabled>
                    <button id="verify-email-code" class="button button-secondary" type="button" data-verify-url="<c:out value='${verifyEmailUrl}' />" disabled>인증 확인</button>
                </div>
                <p class="field-hint" id="verification-hint">메일이 보이지 않으면 스팸함을 확인해 주세요. 인증번호는 발송 후 5분 동안 유효합니다.</p>
                <p class="verification-countdown" id="verification-countdown" aria-live="off"></p>
                <p class="field-status" id="verification-status" role="status" aria-live="polite" aria-atomic="true"></p>
            </div>
            <div class="form-field">
                <label for="nickname">닉네임</label>
                <input id="nickname" name="nickname" type="text" value="<c:out value='${signupRequest.nickname}' />" autocomplete="nickname" maxlength="20" required aria-describedby="nickname-hint nickname-error" <c:if test="${not empty validationErrors.nickname}">aria-invalid="true"</c:if>>
                <p class="field-hint" id="nickname-hint">20자 이내로 입력해 주세요.</p>
                <p class="field-error" id="nickname-error"><c:out value="${validationErrors.nickname}" /></p>
            </div>
            <div class="form-field">
                <label for="password">비밀번호</label>
                <input id="password" name="password" type="password" autocomplete="new-password" minlength="8" maxlength="72" required aria-describedby="password-hint password-error" <c:if test="${not empty validationErrors.password}">aria-invalid="true"</c:if>>
                <p class="field-hint" id="password-hint">8자 이상, 영문·숫자·특수문자(!, @, # 등)를 모두 포함해 주세요.</p>
                <p class="field-error" id="password-error"><c:out value="${validationErrors.password}" /></p>
            </div>
            <div class="form-field">
                <label for="passwordConfirm">비밀번호 확인</label>
                <input id="passwordConfirm" name="passwordConfirm" type="password" autocomplete="new-password" minlength="8" maxlength="72" required aria-describedby="passwordConfirm-error" <c:if test="${not empty validationErrors.passwordConfirm}">aria-invalid="true"</c:if>>
                <p class="field-error" id="passwordConfirm-error"><c:out value="${validationErrors.passwordConfirm}" /></p>
            </div>
            <div class="signup-submit">
                <button id="signup-submit" class="button button-primary button-full" type="submit" aria-describedby="signup-verification-hint" disabled>계정 만들기 <span aria-hidden="true">→</span></button>
                <p class="field-hint" id="signup-verification-hint">이메일 인증을 완료하면 가입할 수 있어요.</p>
            </div>
        </form>
        <p class="card-footer">이미 가입하셨나요? <a href="<c:out value='${loginUrl}' />">로그인하기</a></p>
    </section>
</main>
<footer class="site-footer">TripMate <span aria-hidden="true">·</span> 개발용 서비스입니다. 테스트용 정보로 이용해 주세요.</footer>
</body>
</html>
