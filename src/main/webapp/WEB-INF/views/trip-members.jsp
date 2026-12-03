<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fn" uri="jakarta.tags.functions" %>
<!doctype html>
<html lang="ko">
<head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
    <title>동행자 관리 · TripMate</title>
    <link rel="stylesheet" href="<c:url value='/css/auth.css' />"><link rel="stylesheet" href="<c:url value='/css/trips.css' />"><link rel="stylesheet" href="<c:url value='/css/expenses.css' />">
</head>
<body data-conversion-event="<c:out value='${conversionEvent}' />" data-ga4-measurement-id="<c:out value='${ga4MeasurementId}' />" data-ga4-debug="${ga4Debug}"><%@ include file="trip-header.jspf" %>
<main class="trip-page expense-page">
    <a class="expense-back" href="<c:url value='/trips/${trip.tripId}' />">← <c:out value="${trip.title}" /></a>
    <h1>동행자 관리</h1>
    <c:if test="${not empty notice}"><p class="expense-notice" role="status"><c:out value="${notice}" /></p></c:if>
    <c:if test="${not empty error}"><p class="expense-error" role="alert"><c:out value="${error}" /></p></c:if>
    <section class="expense-card"><h2>함께 여행하는 사람</h2>
        <ul class="balance-list"><c:forEach items="${members}" var="member"><li><c:out value="${member.nickname}" /></li></c:forEach></ul>
        <c:if test="${owner}"><p class="expense-help">초대 코드는 7일 뒤 만료돼요. 코드를 받은 사람은 로그인 후 참여 요청을 보내고, 방장이 승인해야 합류할 수 있어요.</p>
        <c:choose>
            <c:when test="${not empty inviteCode}">
                <div class="invite-result">
                    <strong>초대 코드</strong>
                    <output class="invite-code"><c:out value="${inviteCode}" /></output>
                    <p class="expense-help">만료 <c:out value="${inviteExpiry}" /></p>
                    <form action="<c:url value='/trips/${trip.tripId}/members/invites/delete' />" method="post">
                        <input type="hidden" name="<c:out value='${_csrf.parameterName}' />" value="<c:out value='${_csrf.token}' />">
                        <button class="small-button danger" type="submit">코드와 참여 요청 삭제</button>
                    </form>
                </div>
            </c:when>
            <c:otherwise>
                <form action="<c:url value='/trips/${trip.tripId}/members/invites' />" method="post">
                    <input type="hidden" name="<c:out value='${_csrf.parameterName}' />" value="<c:out value='${_csrf.token}' />">
                    <button class="trip-button" type="submit">초대 코드 만들기</button>
                </form>
            </c:otherwise>
        </c:choose>
        </c:if>
    </section>
    <c:if test="${owner}">
    <section class="expense-card"><h2>참여 요청 <c:if test="${not empty joinRequests}">(${fn:length(joinRequests)})</c:if></h2>
        <c:if test="${empty joinRequests}"><p class="expense-help">대기 중인 참여 요청이 없어요.</p></c:if>
        <ul class="join-request-list"><c:forEach items="${joinRequests}" var="joinRequest"><li>
            <div><strong><c:out value="${joinRequest.nickname}" /></strong><span>여행 참여를 요청했어요.</span></div>
            <div class="join-request-actions">
                <form action="<c:url value='/trips/${trip.tripId}/members/requests/${joinRequest.inviteToken}/${joinRequest.memberId}/approve' />" method="post"><input type="hidden" name="<c:out value='${_csrf.parameterName}' />" value="<c:out value='${_csrf.token}' />"><button class="small-button" type="submit">수락</button></form>
                <form action="<c:url value='/trips/${trip.tripId}/members/requests/${joinRequest.inviteToken}/${joinRequest.memberId}/reject' />" method="post"><input type="hidden" name="<c:out value='${_csrf.parameterName}' />" value="<c:out value='${_csrf.token}' />"><button class="small-button danger" type="submit">거절</button></form>
            </div>
        </li></c:forEach></ul>
    </section>
    </c:if>
</main></body></html>
