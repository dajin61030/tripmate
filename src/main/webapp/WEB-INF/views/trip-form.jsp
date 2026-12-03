<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="form" uri="http://www.springframework.org/tags/form" %>
<!doctype html>
<html lang="ko">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>맞춤 코스 만들기 · TripMate</title>
    <link rel="stylesheet" href="<c:url value='/css/auth.css' />">
    <link rel="stylesheet" href="<c:url value='/css/trips.css' />">
    <script defer src="<c:url value='/js/trips.js' />"></script>
</head>
<body class="trip-create-body" data-ga4-measurement-id="<c:out value='${ga4MeasurementId}' />" data-ga4-debug="${ga4Debug}">
<%@ include file="trip-header.jspf" %>

<main class="trip-create-page">
    <section class="trip-create-heading" aria-labelledby="trip-create-title">
        <p class="eyebrow"><span class="trip-heading-dot" aria-hidden="true"></span>YOUR NEXT JOURNEY</p>
        <h1 id="trip-create-title">어떤 여행을 떠나볼까요?</h1>
        <p class="trip-create-lede">여행의 취향과 조건을 알려주시면, 그에 맞는 코스를 준비할게요.</p>
    </section>

    <div class="trip-create-layout">
        <section class="trip-create-card" aria-labelledby="trip-form-title">
            <div class="trip-card-heading">
                <div>
                    <p class="trip-step-label">TRIP DETAILS <span>01</span></p>
                    <h2 id="trip-form-title">여행 정보를 입력해 주세요</h2>
                </div>
                <span class="trip-required-note"><span aria-hidden="true">*</span> 필수 입력</span>
            </div>

            <c:if test="${not empty tripError}">
                <p class="trip-error trip-error-banner" role="alert"><c:out value="${tripError}" /></p>
            </c:if>
            <c:url var="createUrl" value="/trips" />
            <form:form action="${createUrl}" method="post" modelAttribute="tripForm"
                       cssClass="trip-form trip-create-form" htmlEscape="true" data-loading-form="true">
                <form:errors path="*" element="div" cssClass="trip-error trip-validation-errors" htmlEscape="true" />

                <div class="trip-form-field trip-destination-field">
                    <form:label path="destination" cssClass="trip-field-label">여행지 <span class="trip-required" aria-hidden="true">*</span></form:label>
                    <form:input path="destination" placeholder="예: 부산 해운대구, 경주" maxlength="50" required="required"
                                aria-describedby="destination-hint" autocomplete="address-level2" />
                    <p class="trip-field-hint" id="destination-hint">여행지를 여러 곳 입력하려면 쉼표로 구분해 주세요. 입력 순서대로 날짜를 나누고 각 지역에 최소 하루를 배정해요.</p>
                </div>

                <fieldset class="trip-form-group">
                    <legend>여행 날짜 <span class="trip-required" aria-hidden="true">*</span></legend>
                    <div class="trip-fields trip-date-fields">
                        <div class="trip-form-field">
                            <form:label path="startDate" cssClass="trip-field-label trip-field-label-muted">시작일</form:label>
                            <form:input type="date" path="startDate" required="required" />
                        </div>
                        <div class="trip-form-field">
                            <form:label path="endDate" cssClass="trip-field-label trip-field-label-muted">종료일</form:label>
                            <form:input type="date" path="endDate" required="required" />
                        </div>
                    </div>
                    <p class="trip-field-hint">여행 기간은 최대 7일까지 선택할 수 있어요.</p>
                </fieldset>

                <fieldset class="trip-form-group">
                    <legend>누구와 함께하나요? <span class="trip-required" aria-hidden="true">*</span></legend>
                    <div class="trip-fields trip-companion-fields">
                        <div class="trip-form-field">
                            <form:label path="companionType" cssClass="trip-field-label trip-field-label-muted">동행 유형</form:label>
                            <form:select path="companionType">
                                <form:option value="혼자" /><form:option value="친구" /><form:option value="가족" /><form:option value="연인" />
                            </form:select>
                        </div>
                        <div class="trip-form-field">
                            <form:label path="companionCount" cssClass="trip-field-label trip-field-label-muted">인원</form:label>
                            <div class="trip-number-wrap">
                                <form:input type="number" path="companionCount" min="1" max="30" required="required" />
                                <span aria-hidden="true">명</span>
                            </div>
                        </div>
                    </div>
                </fieldset>

                <div class="trip-form-field">
                    <form:label path="budget" cssClass="trip-field-label">총 예산 <span class="trip-required" aria-hidden="true">*</span></form:label>
                    <div class="trip-number-wrap trip-budget-wrap">
                        <form:input type="number" path="budget" min="0" max="2147483647" required="required"
                                    aria-describedby="budget-hint" placeholder="예: 300000" />
                        <span aria-hidden="true">원</span>
                    </div>
                    <p class="trip-field-hint" id="budget-hint">동행자 전체 예산을 입력해 주세요. 미정이라면 0원을 입력해도 돼요.</p>
                </div>

                <div class="trip-form-field">
                    <form:label path="themes" cssClass="trip-field-label">원하는 여행 분위기 <span class="trip-optional">선택</span></form:label>
                    <form:input path="themes" maxlength="100" placeholder="예: 바다 산책, 로컬 맛집, 조용한 카페"
                                aria-describedby="themes-hint" />
                    <p class="trip-field-hint" id="themes-hint">장소나 분위기를 자유롭게 적어 주세요.</p>
                    <div class="trip-theme-examples" aria-label="선호 테마 예시">
                        <span>바다 산책</span><span>로컬 맛집</span><span>전시·문화</span>
                    </div>
                </div>

                <div class="trip-submit-area">
                    <button class="button button-primary trip-create-submit" type="submit">
                        AI 맞춤 코스 만들기
                        <svg viewBox="0 0 24 24" fill="none" aria-hidden="true"><path d="M5 12h14m-6-6 6 6-6 6" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"></path></svg>
                    </button>
                    <p class="trip-submit-hint" data-loading-status hidden role="status">
                        <span class="trip-spinner" aria-hidden="true"></span> 조건에 맞는 장소를 확인하고 코스를 만드는 중이에요.
                    </p>
                </div>
            </form:form>
        </section>

        <aside class="trip-create-aside" aria-label="코스 생성 안내">
            <div class="trip-aside-orbit trip-orbit-one" aria-hidden="true"></div>
            <div class="trip-aside-orbit trip-orbit-two" aria-hidden="true"></div>
            <div class="trip-aside-content">
                <div class="trip-aside-icon" aria-hidden="true">
                    <svg viewBox="0 0 24 24" fill="none"><path d="M12 3.5 14.3 9l5.7 2.3-5.7 2.3L12 19.5l-2.3-5.9L4 11.3 9.7 9 12 3.5Z" stroke="currentColor" stroke-width="1.5" stroke-linejoin="round"></path><path d="m19 15 .9 2.1L22 18l-2.1.9L19 21l-.9-2.1L16 18l2.1-.9L19 15Z" fill="currentColor"></path></svg>
                </div>
                <p class="trip-aside-kicker">MADE FOR YOUR TRIP</p>
                <h2>취향을 담아<br>하루하루 완성해요</h2>
                <p class="trip-aside-description">입력한 조건에 맞춰 방문할 장소를 찾고, 확인된 장소로 날짜별 일정을 구성해요.</p>
                <ol class="trip-process-list">
                    <li><span>01</span><div><strong>여행 조건 반영</strong><small>여행지, 일정, 동행, 예산</small></div></li>
                    <li><span>02</span><div><strong>선호 장소 탐색</strong><small>취향에 어울리는 장소 확인</small></div></li>
                    <li><span>03</span><div><strong>날짜별 코스 구성</strong><small>시간대에 맞춰 일정 정리</small></div></li>
                </ol>
                <p class="trip-aside-footnote"><span aria-hidden="true">✦</span> 여행 조건은 언제든 새로 설정할 수 있어요.</p>
            </div>
        </aside>
    </div>
</main>
<footer class="site-footer trip-create-footer"><p><strong>tripmate</strong><span>좋은 여행은, 함께하는 마음부터.</span></p><p>© 2026 Tripmate. All rights reserved.</p></footer>
</body>
</html>
