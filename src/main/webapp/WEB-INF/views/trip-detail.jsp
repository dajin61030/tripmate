<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="form" uri="http://www.springframework.org/tags/form" %>
<!doctype html>
<html lang="ko">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>여행 일정 · TripMate</title>
    <link rel="stylesheet" href="<c:url value='/css/trips.css' />">
    <script defer src="<c:url value='/js/trips.js' />"></script>
</head>
<body>
<header class="trip-header"><a href="<c:url value='/' />">TripMate</a>
    <nav aria-label="회원 메뉴"><a href="<c:url value='/trips' />">내 여행</a>
        <a href="<c:url value='/account' />">내 계정</a></nav>
</header>
<main class="trip-page">
    <h1><c:out value="${trip.title()}" /></h1>
    <p><c:out value="${trip.startDate()}" /> ~ <c:out value="${trip.endDate()}" /></p>
    <nav class="trip-days" aria-label="여행 날짜">
        <c:forEach items="${days}" var="option">
            <c:url var="dayUrl" value="/trips/${trip.tripId()}"><c:param name="dayId" value="${option.dayId()}" /></c:url>
            <a href="<c:out value='${dayUrl}' />" aria-current="${option.dayId() == day.dayId() ? 'page' : 'false'}">
                <c:out value="${option.dayNo()}" />일차</a>
        </c:forEach>
    </nav>
    <c:if test="${not empty tripError}"><p class="trip-error" role="alert"><c:out value="${tripError}" /></p></c:if>
    <c:if test="${not empty tripNotice}"><p class="trip-banner" role="status"><c:out value="${tripNotice}" /></p></c:if>
    <c:set var="planB" value="/trips/${trip.tripId()}/days/${day.dayId()}/plan-b" />
    <section class="trip-banner">
        <h2><c:out value="${day.tripDate()}" /> 날씨</h2>
        <p><c:out value="${weather.description()}" />
            <c:if test="${weather.probability() ne null}"> · 최대 강수확률 <c:out value="${weather.probability()}" />%</c:if></p>
        <small>날씨 데이터 <a href="https://open-meteo.com/">Open-Meteo</a></small>
        <c:choose>
            <c:when test="${day.planBApplied()}">
                <form method="post" action="<c:url value='${planB}/restore' />"><input type="hidden" name="<c:out value='${_csrf.parameterName}' />" value="<c:out value='${_csrf.token}' />">
                    <button class="trip-button" type="submit">원래 일정으로 되돌리기</button>
                </form>
            </c:when>
            <c:when test="${empty preview and weather.offerPlanB() and hasOutdoorStops}">
                <form method="post" action="<c:url value='${planB}/preview' />" data-loading-form><input type="hidden" name="<c:out value='${_csrf.parameterName}' />" value="<c:out value='${_csrf.token}' />">
                    <button class="trip-button" type="submit">플랜 B 미리보기</button>
                    <p data-loading-status hidden role="status">실내 대안을 찾고 있어요.</p>
                </form>
            </c:when>
        </c:choose>
    </section>
    <c:if test="${not empty preview}">
        <section class="trip-preview">
            <h2>플랜 B 변경 미리보기</h2>
            <ul class="trip-cards">
                <c:forEach items="${preview.changes()}" var="change">
                    <li>
                        <strong><c:out value="${change.original().startTime()}" /> ~
                            <c:out value="${change.original().endTime()}" /></strong>
                        <div class="trip-fields">
                            <p>원본<br><c:out value="${change.original().place().name()}" /> · <c:out value="${change.original().estCost()}" />원</p>
                            <p>플랜 B<br><c:out value="${change.replacement().place().name()}" /> · <c:out value="${change.replacement().estCost()}" />원<br>
                                <small><c:out value="${change.replacement().place().address()}" /></small></p>
                        </div>
                    </li>
                </c:forEach>
            </ul>
            <form method="post" action="<c:url value='${planB}/apply' />"><input type="hidden" name="<c:out value='${_csrf.parameterName}' />" value="<c:out value='${_csrf.token}' />">
                <input type="hidden" name="previewToken" value="<c:out value='${preview.token()}' />">
                <button class="trip-button" type="submit">이 날짜에 적용</button>
                <c:url var="cancelUrl" value="/trips/${trip.tripId()}"><c:param name="dayId" value="${day.dayId()}" /></c:url>
                <a href="<c:out value='${cancelUrl}' />">취소</a>
            </form>
        </section>
    </c:if>
    <section>
        <h2><c:out value="${day.dayNo()}" />일차 <c:out value="${day.planBApplied() ? '플랜 B' : '원본 일정'}" /></h2>
        <c:if test="${empty stops}"><p>이 날짜에 저장된 일정이 없어요.</p></c:if>
        <ol class="trip-cards trip-timeline">
            <c:forEach items="${stops}" var="stop">
                <li>
                    <p><strong><c:out value="${stop.startTime()}" /> ~ <c:out value="${stop.endTime()}" /></strong></p>
                    <h3><c:out value="${stop.place().name()}" /></h3>
                    <p><c:out value="${stop.place().address()}" /></p>
                    <p><c:out value="${stop.place().category()}" /> · <c:out value="${stop.place().indoor() ? '실내' : '실외'}" />
                        · 예상 <c:out value="${stop.estCost()}" />원</p>
                </li>
            </c:forEach>
        </ol>
    </section>
</main>
</body>
</html>
