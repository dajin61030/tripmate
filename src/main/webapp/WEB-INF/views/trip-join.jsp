<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<!doctype html><html lang="ko"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>초대 코드 입력 · TripMate</title><link rel="stylesheet" href="<c:url value='/css/auth.css' />"><link rel="stylesheet" href="<c:url value='/css/trips.css' />"><link rel="stylesheet" href="<c:url value='/css/expenses.css' />"></head>
<body data-ga4-measurement-id="<c:out value='${ga4MeasurementId}' />" data-ga4-debug="${ga4Debug}"><%@ include file="trip-header.jspf" %><main class="trip-page expense-page">
    <a class="expense-back" href="<c:url value='/trips' />">← 내 여행</a>
    <h1>초대 코드 입력</h1>
    <section class="expense-card"><h2>코드로 여행 참여 요청하기</h2>
        <p class="expense-help">방장에게 받은 8자리 코드를 입력해 주세요. 방장이 승인하면 여행에 참여할 수 있어요.</p>
        <c:if test="${not empty notice}"><p class="expense-notice" role="status"><c:out value="${notice}" /></p></c:if>
        <c:if test="${not empty error}"><p class="expense-error" role="alert"><c:out value="${error}" /></p></c:if>
        <form class="join-code-form" action="<c:url value='/trips/join' />" method="post">
            <input type="hidden" name="<c:out value='${_csrf.parameterName}' />" value="<c:out value='${_csrf.token}' />">
            <label for="invite-code">초대 코드</label><input id="invite-code" name="code" type="text" minlength="8" maxlength="12" autocomplete="off" autocapitalize="characters" placeholder="예: A2BC3DEF" required>
            <button class="trip-button" type="submit">참여 요청 보내기</button>
        </form>
    </section>
</main></body></html>
