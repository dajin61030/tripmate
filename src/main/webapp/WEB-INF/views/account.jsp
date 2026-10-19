<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%--@elvariable id="_csrf" type="org.springframework.security.web.csrf.CsrfToken"--%>
<!DOCTYPE html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>내 계정 · TripMate</title>
    <c:url var="authCss" value="/css/auth.css" />
    <link rel="stylesheet" href="<c:out value='${authCss}' />">
</head>
<body>
<c:url var="homeUrl" value="/" />
<c:url var="accountUrl" value="/account" />
<c:url var="logoutUrl" value="/logout" />
<a class="skip-link" href="#main">본문으로 바로가기</a>
<header class="site-header">
    <a class="brand" href="<c:out value='${homeUrl}' />" aria-label="Tripmate 홈"><span class="brand-mark" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none"><path d="m16.8 7.2-3 6.6-6.6 3 3-6.6 6.6-3Z" stroke="currentColor" stroke-width="1.6" stroke-linejoin="round"></path><path d="m10.2 10.2 3.6 3.6" stroke="currentColor" stroke-width="1.6"></path><path d="M12 3v2m9 7h-2M12 21v-2M3 12h2" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"></path></svg></span>tripmate</a>
    <nav class="site-nav" aria-label="회원 메뉴"><span class="header-greeting"><c:out value="${profileNickname}" />님</span><a class="nav-link nav-account" href="<c:out value='${accountUrl}' />" aria-current="page">내 계정</a></nav>
</header>
<main id="main" class="account-layout">
    <div class="account-heading">
        <p class="eyebrow">MY TRIPMATE</p>
        <h1 id="account-title">내 계정</h1>
        <p class="card-description">함께한 여행의 시작, 내 정보를 확인해요.</p>
    </div>
    <section class="auth-card account-card" aria-labelledby="account-title">
        <div class="profile-summary">
            <span class="profile-avatar" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none"><circle cx="12" cy="8" r="3.5" stroke="currentColor" stroke-width="1.6"></circle><path d="M5 20v-1.5a7 7 0 0 1 14 0V20" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"></path></svg></span>
            <div class="profile-greeting"><h2 class="profile-name"><c:out value="${profileNickname}" />님</h2><p>오늘도 반가워요.</p></div>
        </div>
        <dl class="profile-details">
            <div><dt>닉네임</dt><dd><c:out value="${profileNickname}" /></dd></div>
            <div><dt>이메일</dt><dd><c:choose><c:when test="${not empty profileEmail}"><c:out value="${profileEmail}" /></c:when><c:otherwise>등록된 이메일 없음<c:if test="${not empty profileProviderName}"> (<c:out value="${profileProviderName}" /> 계정 로그인)</c:if></c:otherwise></c:choose></dd></div>
            <div><dt>가입 방식</dt><dd><c:choose><c:when test="${not empty profileProviderName}"><c:out value="${profileProviderName}" /> 계정</c:when><c:otherwise>이메일</c:otherwise></c:choose></dd></div>
        </dl>
        <form action="<c:out value='${logoutUrl}' />" method="post" class="account-actions">
            <input type="hidden" name="<c:out value='${_csrf.parameterName}' />" value="<c:out value='${_csrf.token}' />">
            <button class="button button-secondary button-full" type="submit">로그아웃</button>
        </form>
    </section>
    <p class="account-return"><a href="<c:out value='${homeUrl}' />"><span aria-hidden="true">←</span> 메인으로 돌아가기</a></p>
</main>
<footer class="site-footer"><p><strong>tripmate</strong><span>좋은 여행은, 함께하는 마음부터.</span></p><p>© 2026 Tripmate. All rights reserved.</p></footer>
</body>
</html>
