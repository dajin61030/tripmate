<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="form" uri="http://www.springframework.org/tags/form" %>
<!doctype html>
<html lang="ko">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>내 여행 · TripMate</title>
    <link rel="stylesheet" href="<c:url value='/css/trips.css' />">
    <script defer src="<c:url value='/js/trips.js' />"></script>
</head>
<body>
<header class="trip-header"><a href="<c:url value='/' />">TripMate</a>
    <nav aria-label="회원 메뉴"><a href="<c:url value='/trips' />">내 여행</a>
        <a href="<c:url value='/account' />">내 계정</a></nav>
</header>
<main class="trip-page">
    <h1>내 여행</h1>
    <a class="trip-button" href="<c:url value='/trips/new' />">새 여행 만들기</a>
    <c:if test="${empty trips}"><p>저장된 여행이 없어요. 새 여행을 만들어 보세요.</p></c:if>
    <ul class="trip-cards">
        <c:forEach items="${trips}" var="trip">
            <c:url var="tripUrl" value="/trips/${trip.tripId()}" />
            <li><a href="<c:out value='${tripUrl}' />"><c:out value="${trip.title()}" /></a>
                <p><c:out value="${trip.startDate()}" /> ~ <c:out value="${trip.endDate()}" /></p></li>
        </c:forEach>
    </ul>
</main>
</body>
</html>
