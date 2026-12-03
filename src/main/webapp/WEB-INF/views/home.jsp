<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fmt" uri="jakarta.tags.fmt" %>
<!DOCTYPE html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>Tripmate · 함께 떠나는 여행의 시작</title>
    <c:url var="authCss" value="/css/auth.css" />
    <c:url var="homeImageUrl" value="/images/tripmate-coastal-mountains.jpg" />
    <link rel="stylesheet" href="<c:out value='${authCss}' />">
    <script defer src="<c:url value='/js/conversion-tracking.js' />"></script>
    <script defer src="<c:url value='/js/home-analytics.js' />"></script>
</head>
<body data-ga4-measurement-id="<c:out value='${ga4MeasurementId}' />" data-ga4-debug="${ga4Debug}">
<c:url var="homeUrl" value="/" />
<c:url var="loginUrl" value="/login" />
<c:url var="signupUrl" value="/signup" />
<c:url var="accountUrl" value="/account" />
<c:url var="tripsUrl" value="/trips" />
<c:url var="newTripUrl" value="/trips/new" />
<a class="skip-link" href="#main">본문으로 바로가기</a>
<header class="site-header">
    <a class="brand" href="<c:out value='${homeUrl}' />" aria-label="Tripmate 홈"><span class="brand-mark" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none"><path d="m16.8 7.2-3 6.6-6.6 3 3-6.6 6.6-3Z" stroke="currentColor" stroke-width="1.6" stroke-linejoin="round"></path><path d="m10.2 10.2 3.6 3.6" stroke="currentColor" stroke-width="1.6"></path><path d="M12 3v2m9 7h-2M12 21v-2M3 12h2" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"></path></svg></span>tripmate</a>
    <nav class="site-nav" aria-label="회원 메뉴">
        <c:choose>
            <c:when test="${pageContext.request.userPrincipal ne null}">
                <a class="nav-link" href="<c:out value='${tripsUrl}' />">내 여행</a>
                <a class="nav-cta" href="<c:out value='${accountUrl}' />">내 계정</a>
            </c:when>
            <c:otherwise>
                <a class="nav-link" href="<c:out value='${loginUrl}' />">로그인</a>
                <a class="nav-cta" href="<c:out value='${signupUrl}' />">회원가입</a>
            </c:otherwise>
        </c:choose>
    </nav>
</header>
<main id="main" class="home-layout">
    <section class="home-hero" aria-labelledby="home-title">
        <div class="home-intro">
            <p class="eyebrow">TRAVEL STARTS WITH US</p>
            <h1 id="home-title">함께 떠나는 여행,<br>준비부터 즐겁게.</h1>
            <p class="intro-copy">친구들과 떠날 여행의 첫걸음, Tripmate.<br>간편하게 가입하고 함께할 여행을 시작해 보세요.</p>
            <div class="home-actions">
                <c:choose>
                    <c:when test="${pageContext.request.userPrincipal ne null}">
                        <a class="button button-primary" href="<c:out value='${newTripUrl}' />">AI 맞춤 코스 만들기</a>
                        <a class="button button-secondary" href="<c:out value='${accountUrl}' />">내 계정</a>
                    </c:when>
                    <c:otherwise>
                        <a class="button button-primary" href="<c:out value='${signupUrl}' />">회원가입하고 시작하기</a>
                        <a class="button button-secondary" href="<c:out value='${loginUrl}' />">로그인</a>
                    </c:otherwise>
                </c:choose>
            </div>
            <c:choose>
                <c:when test="${pageContext.request.userPrincipal ne null}">
                    <p class="home-hint">로그인한 계정 정보를 확인할 수 있어요.</p>
                </c:when>
                <c:otherwise>
                    <p class="home-hint">나에게 맞는 방법으로 가볍게 시작하세요.</p>
                </c:otherwise>
            </c:choose>
        </div>
        <figure class="journey-photo home-photo">
            <div class="journey-image-crop">
                <img class="journey-image" src="<c:out value='${homeImageUrl}' />" alt="푸른 바다와 숲이 우거진 산이 만나는 해안 풍경" width="1536" height="1024" fetchpriority="high">
            </div>
            <figcaption class="sr-only">좋은 여행은, 함께하는 마음부터.</figcaption>
        </figure>
    </section>
    <section class="home-steps" aria-labelledby="steps-title">
        <h2 id="steps-title">시작은 간단하게</h2>
        <p class="section-description">복잡한 준비 전에, 나를 소개하는 첫 단계.</p>
        <div class="feature-grid">
            <article class="feature-card">
                <span class="feature-icon" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none"><rect x="3" y="5" width="18" height="14" rx="3" stroke="currentColor" stroke-width="1.6"></rect><path d="m4 7 8 6 8-6" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"></path></svg></span>
                <h3>이메일로 나를 확인해요</h3>
                <p>인증번호를 확인하고 안전하게 가입해요.</p>
            </article>
            <article class="feature-card">
                <span class="feature-icon" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none"><circle cx="12" cy="8" r="3.5" stroke="currentColor" stroke-width="1.6"></circle><path d="M5 20v-1.5a7 7 0 0 1 14 0V20" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"></path></svg></span>
                <h3>닉네임으로 인사해요</h3>
                <p>여행에서 사용할 내 이름을 정해요.</p>
            </article>
            <article class="feature-card">
                <span class="feature-icon" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none"><circle cx="12" cy="12" r="9" stroke="currentColor" stroke-width="1.6"></circle><path d="m16.3 7.7-2.7 5.9-5.9 2.7 2.7-5.9 5.9-2.7Z" stroke="currentColor" stroke-width="1.6" stroke-linejoin="round"></path><path d="m10.4 10.4 3.2 3.2" stroke="currentColor" stroke-width="1.6"></path></svg></span>
                <h3>우리의 여행을 시작해요</h3>
                <p>Tripmate와 함께 첫걸음을 내디뎌요.</p>
            </article>
        </div>
        <p class="home-visit-count">
            <c:choose>
                <c:when test="${homeVisitCount ne null}">누적 홈 방문 <strong><fmt:formatNumber value="${homeVisitCount}" /></strong>회</c:when>
                <c:otherwise>홈 방문 수를 불러올 수 없어요.</c:otherwise>
            </c:choose>
        </p>
        <c:url var="homeAnalyticsUrl" value="/analytics/home-visitors" />
        <figure class="home-analytics" data-home-analytics="<c:out value='${homeAnalyticsUrl}' />">
            <figcaption>일별 홈 방문 <span>최근 7일 · 오늘 포함</span></figcaption>
            <p class="home-analytics-status" role="status">방문 데이터를 불러오는 중이에요.</p>
            <ol class="home-analytics-bars" aria-label="날짜별 홈 방문 수" hidden></ol>
        </figure>
    </section>
</main>
<footer class="site-footer"><p><strong>tripmate</strong><span>좋은 여행은, 함께하는 마음부터.</span></p><p>© 2026 Tripmate. All rights reserved.</p></footer>
</body>
</html>
