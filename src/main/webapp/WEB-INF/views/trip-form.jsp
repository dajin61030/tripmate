<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="form" uri="http://www.springframework.org/tags/form" %>
<!doctype html>
<html lang="ko">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>맞춤 코스 만들기 · TripMate</title>
    <link rel="stylesheet" href="<c:url value='/css/trips.css' />">
    <script defer src="<c:url value='/js/trips.js' />"></script>
</head>
<body>
<header class="trip-header"><a href="<c:url value='/' />">TripMate</a>
    <nav aria-label="회원 메뉴"><a href="<c:url value='/trips' />">내 여행</a>
        <a href="<c:url value='/account' />">내 계정</a></nav>
</header>
<main class="trip-page">
    <h1>맞춤 코스 만들기</h1>
    <p>여행 조건을 입력하면 확인된 장소로 날짜별 일정을 만들어요.</p>
    <c:if test="${not empty tripError}"><p class="trip-error" role="alert"><c:out value="${tripError}" /></p></c:if>
    <c:url var="createUrl" value="/trips" />
    <form:form action="${createUrl}" method="post" modelAttribute="tripForm" cssClass="trip-form" htmlEscape="true"
               data-loading-form="true">
        <form:errors path="*" element="div" cssClass="trip-error" htmlEscape="true" />
        <label>여행지 <form:input path="destination" placeholder="예: 부산 해운대구" maxlength="50" required="required" /></label>
        <div class="trip-fields">
            <label>시작일 <form:input type="date" path="startDate" required="required" /></label>
            <label>종료일 <form:input type="date" path="endDate" required="required" /></label>
        </div>
        <div class="trip-fields">
            <label>동행 유형 <form:select path="companionType">
                <form:option value="혼자" /><form:option value="친구" /><form:option value="가족" /><form:option value="연인" />
            </form:select></label>
            <label>인원 <form:input type="number" path="companionCount" min="1" max="30" required="required" /></label>
        </div>
        <label>총 예산(원) <form:input type="number" path="budget" min="0" max="2147483647" required="required" /></label>
        <label>선호 테마 <form:input path="themes" maxlength="100" placeholder="예: 카페, 전시, 바다 산책" /></label>
        <button class="trip-button" type="submit">AI 일정 생성</button>
        <p data-loading-status hidden role="status">장소를 확인하고 일정을 만드는 중이에요.</p>
    </form:form>
</main>
</body>
</html>
