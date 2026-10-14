<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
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
    <a class="brand" href="<c:out value='${homeUrl}' />" aria-label="TripMate 홈"><span class="brand-mark" aria-hidden="true">T</span>TripMate</a>
    <nav aria-label="회원 메뉴"><a href="<c:out value='${accountUrl}' />" aria-current="page">내 계정</a></nav>
</header>
<main id="main" class="account-layout">
    <section class="auth-card account-card" aria-labelledby="account-title">
        <p class="card-eyebrow">MY TRIPMATE</p>
        <h1 id="account-title">반가워요,<br><span class="profile-name"><c:out value="${profileNickname}" /></span>님.</h1>
        <p class="card-description">트립메이트에 로그인했습니다.</p>
        <dl class="profile-details">
            <div><dt>닉네임</dt><dd><c:out value="${profileNickname}" /></dd></div>
            <div><dt>이메일</dt><dd><c:choose><c:when test="${not empty profileEmail}"><c:out value="${profileEmail}" /></c:when><c:otherwise>등록된 이메일 없음<c:if test="${not empty profileProviderName}"> (<c:out value="${profileProviderName}" /> 계정 로그인)</c:if></c:otherwise></c:choose></dd></div>
        </dl>
        <form action="<c:out value='${logoutUrl}' />" method="post">
            <input type="hidden" name="<c:out value='${_csrf.parameterName}' />" value="<c:out value='${_csrf.token}' />">
            <button class="button button-secondary button-full" type="submit">로그아웃</button>
        </form>
        <p class="card-footer"><a href="<c:out value='${homeUrl}' />">홈으로 돌아가기</a></p>
    </section>
</main>
<footer class="site-footer">TripMate <span aria-hidden="true">·</span> 개발용 서비스입니다. 테스트용 정보로 이용해 주세요.</footer>
</body>
</html>
