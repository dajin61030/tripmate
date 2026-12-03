<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%--@elvariable id="_csrf" type="org.springframework.security.web.csrf.CsrfToken"--%>
<%--@elvariable id="successMessage" type="java.lang.String"--%>
<%--@elvariable id="googleLoginEnabled" type="java.lang.Boolean"--%>
<%--@elvariable id="kakaoLoginEnabled" type="java.lang.Boolean"--%>
<%--@elvariable id="naverLoginEnabled" type="java.lang.Boolean"--%>
<%--@elvariable id="googleLoginError" type="java.lang.String"--%>
<!DOCTYPE html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>로그인 · TripMate</title>
    <c:url var="authCss" value="/css/auth.css" />
    <c:url var="authUiJs" value="/js/auth-ui.js" />
    <script defer src="<c:url value='/js/conversion-tracking.js' />"></script>
    <c:url var="journeyImageUrl" value="/images/tripmate-intro.jpg" />
    <link rel="stylesheet" href="<c:out value='${authCss}' />">
    <script src="<c:out value='${authUiJs}' />" defer></script>
</head>
<body data-conversion-event="<c:out value='${conversionEvent}' />" data-ga4-measurement-id="<c:out value='${ga4MeasurementId}' />" data-ga4-debug="${ga4Debug}">
<c:url var="homeUrl" value="/" />
<c:url var="loginUrl" value="/login" />
<c:url var="signupUrl" value="/signup" />
<a class="skip-link" href="#main">본문으로 바로가기</a>
<header class="site-header">
    <a class="brand" href="<c:out value='${homeUrl}' />" aria-label="Tripmate 홈"><span class="brand-mark" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none"><path d="m16.8 7.2-3 6.6-6.6 3 3-6.6 6.6-3Z" stroke="currentColor" stroke-width="1.6" stroke-linejoin="round"></path><path d="m10.2 10.2 3.6 3.6" stroke="currentColor" stroke-width="1.6"></path><path d="M12 3v2m9 7h-2M12 21v-2M3 12h2" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"></path></svg></span>tripmate</a>
    <nav class="site-nav" aria-label="회원 메뉴"><a class="nav-link" href="<c:out value='${loginUrl}' />" aria-current="page">로그인</a><a class="nav-cta" href="<c:out value='${signupUrl}' />">회원가입</a></nav>
</header>
<main id="main" class="auth-layout login-layout">
    <section class="intro" aria-labelledby="intro-title">
        <p class="eyebrow">WELCOME BACK, TRAVEL MATE</p>
        <h1 id="intro-title">다시 만나 반가워요.<br>다음 여행도 함께해요.</h1>
        <p class="intro-copy">익숙한 친구들과, 새로운 여행의 시작.<br>Tripmate에 로그인해 주세요.</p>
        <figure class="journey-photo">
            <div class="journey-image-crop"><img class="journey-image" src="<c:out value='${journeyImageUrl}' />" alt="해안길을 함께 걷는 두 여행자" width="1499" height="1049"></div>
            <figcaption class="sr-only">OUR NEXT CHAPTER. 좋은 여행은, 함께하는 마음부터.</figcaption>
        </figure>
    </section>
    <section class="auth-card" aria-labelledby="login-title">
        <h2 id="login-title">로그인</h2>
        <p class="card-description">여행을 함께할 준비가 되셨나요?</p>
        <c:if test="${not empty successMessage}">
            <div class="notice notice-success" role="status"><c:out value="${successMessage}" /></div>
        </c:if>
        <c:if test="${param.expired ne null}">
            <div class="notice notice-error" role="alert">로그인 화면이 만료되었어요. 이메일과 비밀번호를 다시 입력해 주세요.</div>
        </c:if>
        <c:if test="${param.error ne null}">
            <div class="notice notice-error" role="alert">로그인할 수 없습니다. 이메일과 비밀번호를 확인한 후 다시 시도해 주세요.</div>
        </c:if>
        <c:if test="${param.logout ne null}">
            <div class="notice notice-success" role="status">안전하게 로그아웃되었습니다.</div>
        </c:if>
        <form action="<c:out value='${loginUrl}' />" method="post" class="auth-form" data-login-form>
            <input type="hidden" name="<c:out value='${_csrf.parameterName}' />" value="<c:out value='${_csrf.token}' />">
            <div class="form-field">
                <label for="email">이메일</label>
                <input id="email" name="email" type="email" autocomplete="username" inputmode="email" maxlength="100" placeholder="이메일을 입력해 주세요" required>
            </div>
            <div class="form-field">
                <label for="password">비밀번호</label>
                <div class="password-control">
                    <input id="password" name="password" type="password" autocomplete="current-password" placeholder="비밀번호를 입력해 주세요" required>
                    <button type="button" class="password-toggle" data-password-target="password" aria-label="비밀번호 표시" aria-pressed="false" hidden><svg viewBox="0 0 24 24" fill="none" aria-hidden="true"><path d="M2.5 12s3.5-6.5 9.5-6.5 9.5 6.5 9.5 6.5-3.5 6.5-9.5 6.5S2.5 12 2.5 12Z" stroke="currentColor" stroke-width="1.6"></path><circle cx="12" cy="12" r="3" stroke="currentColor" stroke-width="1.6"></circle></svg></button>
                </div>
            </div>
            <button class="button button-primary button-full" type="submit">로그인</button>
        </form>
        <c:if test="${googleLoginEnabled or kakaoLoginEnabled or naverLoginEnabled}">
            <c:if test="${not empty googleLoginError}">
                <div class="notice notice-error" role="alert"><c:out value="${googleLoginError}" /></div>
            </c:if>
            <p class="form-divider"><span>소셜 계정으로 로그인</span></p>
            <div class="social-login">
                <c:if test="${googleLoginEnabled}">
                    <c:url var="googleLoginUrl" value="/oauth2/authorization/google" />
                    <div class="social-option">
                        <a class="button button-social button-google button-full" href="<c:out value='${googleLoginUrl}' />" aria-describedby="google-login-hint"><svg class="social-symbol" viewBox="0 0 24 24" aria-hidden="true"><path fill="#4285F4" d="M21.6 12.23c0-.71-.06-1.39-.18-2.05H12v3.87h5.38a4.59 4.59 0 0 1-2 3.01v2.5h3.23c1.89-1.74 2.99-4.3 2.99-7.33Z"></path><path fill="#34A853" d="M12 22c2.7 0 4.96-.9 6.61-2.44l-3.23-2.5c-.9.6-2.05.96-3.38.96-2.6 0-4.81-1.76-5.6-4.12H3.06v2.59A10 10 0 0 0 12 22Z"></path><path fill="#FBBC05" d="M6.4 13.9a6 6 0 0 1 0-3.8V7.51H3.06a10 10 0 0 0 0 8.98L6.4 13.9Z"></path><path fill="#EA4335" d="M12 5.98c1.47 0 2.79.51 3.83 1.51l2.87-2.87A9.62 9.62 0 0 0 12 2a10 10 0 0 0-8.94 5.51L6.4 10.1A5.99 5.99 0 0 1 12 5.98Z"></path></svg>Google로 계속하기</a>
                        <p class="sr-only" id="google-login-hint">처음 이용하면 Google 동의 후 트립메이트 계정이 만들어집니다.</p>
                    </div>
                </c:if>
                <c:if test="${kakaoLoginEnabled}">
                    <c:url var="kakaoLoginUrl" value="/oauth2/authorization/kakao" />
                    <div class="social-option">
                        <a class="button button-social button-kakao button-full" href="<c:out value='${kakaoLoginUrl}' />" aria-describedby="kakao-login-hint"><svg class="social-symbol" viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M12 3C6.48 3 2 6.44 2 10.67c0 2.74 1.88 5.15 4.7 6.51l-1.2 4.12c-.06.2.17.36.34.25l4.95-3.26c.4.04.8.06 1.21.06 5.52 0 10-3.44 10-7.68S17.52 3 12 3Z"></path></svg>카카오로 계속하기</a>
                        <p class="sr-only" id="kakao-login-hint">처음 이용하면 카카오 동의 후 계정이 만들어집니다. 이메일 제공 없이도 이용할 수 있어요.</p>
                    </div>
                </c:if>
                <c:if test="${naverLoginEnabled}">
                    <c:url var="naverLoginUrl" value="/oauth2/authorization/naver" />
                    <div class="social-option">
                        <a class="button button-social button-naver button-full" href="<c:out value='${naverLoginUrl}' />" aria-describedby="naver-login-hint"><svg class="social-symbol" viewBox="0 0 24 24" aria-hidden="true"><path fill="currentColor" d="M4 4h5.5l5 8V4H20v16h-5.5l-5-8v8H4V4Z"></path></svg>네이버로 계속하기</a>
                        <p class="sr-only" id="naver-login-hint">처음 이용하면 네이버 동의 후 계정이 만들어집니다. 이메일 제공 없이도 이용할 수 있어요.</p>
                    </div>
                </c:if>
            </div>
        </c:if>
        <p class="card-footer">아직 계정이 없으신가요? <a href="<c:out value='${signupUrl}' />">회원가입하기</a></p>
    </section>
</main>
<footer class="site-footer"><p><strong>tripmate</strong><span>좋은 여행은, 함께하는 마음부터.</span></p><p>© 2026 Tripmate. All rights reserved.</p></footer>
</body>
</html>
