<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<!doctype html>
<html lang="ko">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>내 여행 · Tripmate</title>
    <link rel="stylesheet" href="<c:url value='/css/auth.css' />">
    <link rel="stylesheet" href="<c:url value='/css/trips.css' />">
</head>
<body class="trip-library">
<c:url var="homeUrl" value="/" />
<a class="skip-link" href="#main">본문으로 바로가기</a>
<header class="site-header">
    <a class="brand" href="<c:out value='${homeUrl}' />" aria-label="Tripmate 홈"><span class="brand-mark" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none"><path d="m16.8 7.2-3 6.6-6.6 3 3-6.6 6.6-3Z" stroke="currentColor" stroke-width="1.6" stroke-linejoin="round"></path><path d="m10.2 10.2 3.6 3.6" stroke="currentColor" stroke-width="1.6"></path><path d="M12 3v2m9 7h-2M12 21v-2M3 12h2" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"></path></svg></span>tripmate</a>
    <nav class="site-nav" aria-label="회원 메뉴">
        <a class="nav-link nav-account" href="<c:url value='/trips' />" aria-current="page">내 여행</a>
        <a class="nav-link" href="<c:url value='/account' />">내 계정</a>
    </nav>
</header>
<main id="main" class="trip-library-main">
    <div class="trip-library-heading">
        <div>
            <h1>내 여행</h1>
            <p>저장한 여행을 열어 날짜별 일정을 확인하세요.</p>
        </div>
        <div class="trip-library-actions">
            <a class="button button-secondary" href="<c:url value='/trips/join' />">초대 코드 입력</a>
            <a class="button button-primary" href="<c:url value='/trips/new' />">+ 새 여행 만들기</a>
        </div>
    </div>
    <c:choose>
        <c:when test="${empty trips}">
            <section class="trip-library-empty">
                <h2>아직 저장된 여행이 없어요</h2>
                <p>새 여행을 만들면 여기에 나타나요.</p>
            </section>
        </c:when>
        <c:otherwise>
            <ul class="trip-library-grid">
                <c:forEach items="${trips}" var="trip">
                    <c:url var="tripUrl" value="/trips/${trip.tripId()}" />
                    <li>
                        <a class="trip-library-card" href="<c:out value='${tripUrl}' />">
                            <div>
                                <h2><c:out value="${trip.title()}" /></h2>
                                <p><c:out value="${trip.startDate()}" /><c:if test="${trip.startDate() ne trip.endDate()}"> ~ <c:out value="${trip.endDate()}" /></c:if></p>
                            </div>
                            <span class="trip-library-arrow" aria-hidden="true">→</span>
                        </a>
                    </li>
                </c:forEach>
            </ul>
        </c:otherwise>
    </c:choose>
</main>
</body>
</html>
