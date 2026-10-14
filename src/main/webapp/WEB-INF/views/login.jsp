<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<!DOCTYPE html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>로그인 · TripMate</title>
    <c:url var="authCss" value="/css/auth.css" />
    <link rel="stylesheet" href="<c:out value='${authCss}' />">
</head>
<body>
<c:url var="homeUrl" value="/" />
<c:url var="loginUrl" value="/login" />
<c:url var="signupUrl" value="/signup" />
<a class="skip-link" href="#main">본문으로 바로가기</a>
<header class="site-header">
    <a class="brand" href="<c:out value='${homeUrl}' />" aria-label="TripMate 홈"><span class="brand-mark" aria-hidden="true">T</span>TripMate</a>
    <nav aria-label="회원 메뉴"><span class="nav-hint">처음 오셨나요?</span><a href="<c:out value='${signupUrl}' />">회원가입</a></nav>
</header>
<main id="main" class="auth-layout">
    <section class="intro" aria-labelledby="intro-title">
        <p class="eyebrow">GOOD TO SEE YOU AGAIN</p>
        <h1 id="intro-title">반가워요,<br>다시 만난 트립메이트.</h1>
        <p class="intro-copy">여행을 기다리는 설렘,<br>로그인하고 이어가세요.</p>
        <div class="journey-art" aria-hidden="true"><span class="journey-dot start"></span><span class="journey-line"></span><span class="journey-dot end"></span><span class="journey-label">다음 목적지를 향해</span></div>
    </section>
    <section class="auth-card" aria-labelledby="login-title">
        <p class="card-eyebrow">WELCOME BACK</p>
        <h2 id="login-title">로그인</h2>
        <p class="card-description">이메일과 비밀번호를 입력해 주세요.</p>
        <c:if test="${not empty successMessage}">
            <div class="notice notice-success" role="status"><c:out value="${successMessage}" /></div>
        </c:if>
        <c:if test="${param.error ne null}">
            <div class="notice notice-error" role="alert">로그인할 수 없습니다. 이메일과 비밀번호를 확인한 후 다시 시도해 주세요.</div>
        </c:if>
        <c:if test="${param.logout ne null}">
            <div class="notice notice-success" role="status">안전하게 로그아웃되었습니다.</div>
        </c:if>
        <form action="<c:out value='${loginUrl}' />" method="post" class="auth-form">
            <input type="hidden" name="<c:out value='${_csrf.parameterName}' />" value="<c:out value='${_csrf.token}' />">
            <div class="form-field">
                <label for="email">이메일</label>
                <input id="email" name="email" type="email" autocomplete="username" inputmode="email" maxlength="100" required>
            </div>
            <div class="form-field">
                <label for="password">비밀번호</label>
                <input id="password" name="password" type="password" autocomplete="current-password" required>
            </div>
            <button class="button button-primary button-full" type="submit">로그인 <span aria-hidden="true">→</span></button>
        </form>
        <p class="card-footer">아직 계정이 없으신가요? <a href="<c:out value='${signupUrl}' />">회원가입하기</a></p>
    </section>
</main>
<footer class="site-footer">TripMate <span aria-hidden="true">·</span> 개발용 서비스입니다. 테스트용 정보로 이용해 주세요.</footer>
</body>
</html>
