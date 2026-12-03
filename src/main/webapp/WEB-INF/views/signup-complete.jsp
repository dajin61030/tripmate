<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<!DOCTYPE html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>가입 완료 · Tripmate</title>
    <c:url var="authCss" value="/css/auth.css" />
    <link rel="stylesheet" href="<c:out value='${authCss}' />">
</head>
<body>
<c:url var="homeUrl" value="/" />
<c:url var="loginUrl" value="/login" />
<a class="skip-link" href="#main">본문으로 바로가기</a>
<header class="site-header">
    <a class="brand" href="<c:out value='${homeUrl}' />" aria-label="Tripmate 홈">
        <span class="brand-mark" aria-hidden="true">
            <svg viewBox="0 0 24 24" fill="none">
                <path d="m16.8 7.2-3 6.6-6.6 3 3-6.6 6.6-3Z" stroke="currentColor" stroke-width="1.6" stroke-linejoin="round"></path>
                <path d="m10.2 10.2 3.6 3.6" stroke="currentColor" stroke-width="1.6"></path>
                <path d="M12 3v2m9 7h-2M12 21v-2M3 12h2" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"></path>
            </svg>
        </span>tripmate
    </a>
</header>
<main id="main" class="auth-layout">
    <section class="auth-card signup-complete" aria-labelledby="complete-title">
        <span class="brand-mark" aria-hidden="true">
            <svg viewBox="0 0 24 24" fill="none">
                <circle cx="12" cy="12" r="9" stroke="currentColor" stroke-width="1.6"></circle>
                <path d="m7.5 12.2 3 3 6-6.4" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"></path>
            </svg>
        </span>
        <p class="eyebrow">WELCOME TO TRIPMATE</p>
        <h1 id="complete-title">회원가입 완료</h1>
        <p class="card-description"><c:out value="${successMessage}" default="회원가입이 완료되었습니다. 로그인해 주세요." /></p>
        <a class="button button-primary button-full" href="<c:out value='${loginUrl}' />">로그인하기</a>
    </section>
</main>
<footer class="site-footer"><p><strong>tripmate</strong><span>좋은 여행은, 함께하는 마음부터.</span></p><p>© 2026 Tripmate. All rights reserved.</p></footer>
</body>
</html>
