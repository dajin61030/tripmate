<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%@ taglib prefix="fn" uri="jakarta.tags.functions" %>
<%@ taglib prefix="fmt" uri="jakarta.tags.fmt" %>
<%@ taglib prefix="form" uri="http://www.springframework.org/tags/form" %>
<!doctype html>
<html lang="ko">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>여행 일정 · TripMate</title>
    <link rel="stylesheet" href="<c:url value='/css/auth.css' />">
    <link rel="stylesheet" href="<c:url value='/css/trips.css' />">
    <link rel="stylesheet" href="<c:url value='/css/expenses.css' />">
    <script defer src="<c:url value='/js/trips.js' />"></script>
</head>
<body data-conversion-event="<c:out value='${conversionEvent}' />" data-ga4-measurement-id="<c:out value='${ga4MeasurementId}' />" data-ga4-debug="${ga4Debug}">
<%@ include file="trip-header.jspf" %>
<main class="trip-page">
    <h1><c:out value="${trip.title()}" /></h1>
    <p><c:out value="${trip.startDate()}" /> ~ <c:out value="${trip.endDate()}" /></p>
    <nav class="expense-actions" aria-label="여행 기능">
        <a class="trip-button secondary" href="<c:url value='/trips/${trip.tripId()}/expenses' />">경비·정산</a>
        <a class="trip-button secondary" href="<c:url value='/trips/${trip.tripId()}/members' />">동행자 관리</a>
    </nav>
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
    <section class="trip-map-section" aria-labelledby="trip-map-heading">
        <div class="trip-map-heading">
            <div><p class="trip-map-eyebrow">NAVER MAP</p><h2 id="trip-map-heading">오늘의 여행 지도</h2></div>
            <span><c:out value="${day.dayNo()}" />일차</span>
        </div>
        <c:choose>
            <c:when test="${empty naverMapClientId}">
                <p class="trip-map-message" role="status">네이버 지도용 Client ID를 설정하면 이곳에 지도가 표시돼요.</p>
            </c:when>
            <c:otherwise>
                <div id="trip-map" class="trip-map" data-lat="<c:out value='${mapLat}' />" data-lng="<c:out value='${mapLng}' />"
                     role="region" aria-label="여행지 지도" aria-busy="true">
                    <p class="trip-map-message" data-map-status role="status">지도를 불러오고 있어요.</p>
                </div>
                <script defer src="https://oapi.map.naver.com/openapi/v3/maps.js?ncpKeyId=<c:out value='${naverMapClientId}' />" onload="initTripMap()" onerror="mapApiLoadFailed()"></script>
            </c:otherwise>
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
        <p class="trip-list-help"><c:out value="${dayRegion}" /></p>
        <c:if test="${not day.planBApplied()}">
            <c:url var="addStopUrl" value="/trips/${trip.tripId()}/days/${day.dayId()}/stops" />
            <details class="trip-add-stop" ${openStopForm ? 'open' : ''}>
                <summary>일정 추가</summary>
                <form class="trip-form" action="<c:out value='${addStopUrl}' />" method="post">
                    <input type="hidden" name="<c:out value='${_csrf.parameterName}' />" value="<c:out value='${_csrf.token}' />">
                    <c:if test="${not empty stopError}"><p class="trip-error" role="alert"><c:out value="${stopError}" /></p></c:if>
                    <label>장소명 <input name="name" type="text" maxlength="100" required></label>
                    <div class="trip-fields">
                        <label>시작 시간 <input name="startTime" type="time" required></label>
                        <label>종료 시간 <input name="endTime" type="time" required></label>
                    </div>
                    <button class="trip-button" type="submit">일정 저장</button>
                </form>
            </details>
        </c:if>
        <c:if test="${day.planBApplied() and not empty stopError}">
            <p class="trip-error" role="alert"><c:out value="${stopError}" /></p>
        </c:if>
        <c:if test="${empty stops}"><p>이 날짜에 저장된 일정이 없어요.</p></c:if>
        <ol class="trip-cards trip-timeline" data-sortable-list="${!day.planBApplied()}">
            <c:forEach items="${stops}" var="stop">
                <li draggable="${!day.planBApplied()}" data-sort-order="${stop.sortOrder()}"
                    data-map-lat="<c:out value='${stop.place().lat()}' />" data-map-lng="<c:out value='${stop.place().lng()}' />"
                    data-map-title="<c:out value='${stop.place().name()}' />">
                    <c:if test="${!day.planBApplied()}">
                        <div class="trip-stop-controls">
                            <span class="trip-drag-handle" aria-hidden="true">⠿</span>
                            <div class="trip-reorder-buttons">
                                <button type="button" data-move-stop="up" aria-label="<c:out value='${stop.place().name()}' /> 일정 위로 이동">↑</button>
                                <button type="button" data-move-stop="down" aria-label="<c:out value='${stop.place().name()}' /> 일정 아래로 이동">↓</button>
                            </div>
                        </div>
                    </c:if>
                    <p><strong><c:out value="${stop.startTime()}" /> ~ <c:out value="${stop.endTime()}" /></strong></p>
                    <c:choose>
                        <c:when test="${stop.place().located()}">
                            <c:url var="reviewUrl" value="/trips/${trip.tripId()}/days/${day.dayId()}/place-reviews">
                                <c:param name="name" value="${stop.place().name()}" />
                                <c:param name="address" value="${stop.place().address()}" />
                            </c:url>
                            <h3><button type="button" class="trip-place-trigger" data-place-trigger aria-haspopup="dialog"
                                        data-review-url="<c:out value='${reviewUrl}' />">
                                <c:out value="${stop.place().name()}" />
                            </button></h3>
                            <p data-place-address><c:out value="${stop.place().address()}" /></p>
                            <p data-place-facts><c:out value="${stop.place().category()}" /> · <c:out value="${stop.place().indoor() ? '실내' : '실외'}" />
                                · 예상 <c:out value="${stop.estCost()}" />원</p>
                        </c:when>
                        <c:otherwise>
                            <h3><c:out value="${stop.place().name()}" /></h3>
                            <p>직접 추가한 일정</p>
                        </c:otherwise>
                    </c:choose>
                </li>
            </c:forEach>
        </ol>
        <c:if test="${!day.planBApplied() and fn:length(stops) gt 1}">
            <p class="trip-reorder-hint">장소를 끌어 순서를 바꾸거나 위·아래 버튼을 사용하세요. 시간대는 각 순서에 맞춰 유지됩니다.</p>
            <form method="post" action="<c:url value='/trips/${trip.tripId()}/days/${day.dayId()}/reorder' />" data-reorder-form>
                <input type="hidden" name="<c:out value='${_csrf.parameterName}' />" value="<c:out value='${_csrf.token}' />">
            </form>
        </c:if>
        <p class="trip-reorder-status" data-reorder-status role="status" aria-live="polite"></p>
    </section>
    <section class="trip-chart-grid" aria-label="여행 비용과 취향">
        <section class="trip-chart-panel" aria-labelledby="trip-budget-title">
            <h2 id="trip-budget-title">예산 파이 차트</h2>
            <p>전체 일정의 장소별 예상 비용을 카테고리별로 합산했어요.</p>
            <dl class="trip-budget-summary">
                <div><dt>목표 예산</dt><dd>
                    <c:choose>
                        <c:when test="${charts.profile().budget() gt 0}">
                            <fmt:formatNumber value="${charts.profile().budget()}" />원
                        </c:when>
                        <c:otherwise>미설정</c:otherwise>
                    </c:choose>
                </dd></div>
                <div><dt>예상 합계</dt><dd><fmt:formatNumber value="${charts.estimatedTotal()}" />원</dd></div>
                <c:if test="${charts.profile().budget() gt 0}">
                    <c:set var="budgetDifference" value="${charts.profile().budget() - charts.estimatedTotal()}" />
                    <div>
                        <dt>${budgetDifference lt 0 ? '예상 초과' : '예상 잔액'}</dt>
                        <dd><fmt:formatNumber value="${budgetDifference lt 0 ? -budgetDifference : budgetDifference}" />원</dd>
                    </div>
                </c:if>
            </dl>
            <c:choose>
                <c:when test="${charts.estimatedTotal() gt 0}">
                    <div class="trip-budget-pie" data-budget-pie aria-hidden="true" hidden></div>
                    <ul class="trip-chart-legend">
                        <c:forEach items="${charts.categories()}" var="category" varStatus="row">
                            <c:if test="${category.estimatedCost() gt 0}">
                                <li data-budget-value="${category.estimatedCost()}" data-chart-index="${row.index}">
                                    <span class="trip-chart-swatch" aria-hidden="true"></span>
                                    <span><c:out value="${category.category()}" /></span>
                                    <strong><fmt:formatNumber value="${category.estimatedCost()}" />원</strong>
                                </li>
                            </c:if>
                        </c:forEach>
                    </ul>
                </c:when>
                <c:otherwise><p>표시할 예상 비용이 없어요.</p></c:otherwise>
            </c:choose>
        </section>
        <section class="trip-chart-panel" aria-labelledby="trip-preference-title">
            <h2 id="trip-preference-title">여행 취향 레이더 차트</h2>
            <p>추천 일정의 전체 방문 장소 중 유형별 비율이에요.</p>
            <c:if test="${not empty charts.profile().themes()}">
                <p>입력한 여행 분위기 <strong><c:out value="${charts.profile().themes()}" /></strong></p>
            </c:if>
            <c:choose>
                <c:when test="${charts.stopCount() gt 0}">
                    <svg class="trip-preference-radar" data-preference-radar viewBox="0 0 320 260"
                         aria-hidden="true" focusable="false"></svg>
                    <ul class="trip-chart-legend">
                        <c:forEach items="${charts.categories()}" var="category">
                            <li data-preference-count="${category.stopCount()}">
                                <span><c:out value="${category.category()}" /></span>
                                <strong><fmt:formatNumber type="percent" maxFractionDigits="1"
                                                         value="${category.stopCount() / charts.stopCount()}" /></strong>
                            </li>
                        </c:forEach>
                    </ul>
                </c:when>
                <c:otherwise><p>표시할 방문 장소가 없어요.</p></c:otherwise>
            </c:choose>
        </section>
    </section>
</main>
<dialog id="trip-place-dialog" class="trip-place-dialog" aria-labelledby="trip-place-title">
    <form method="dialog" class="trip-place-close">
        <button class="trip-button" type="submit" autofocus>닫기</button>
    </form>
    <h2 id="trip-place-title" data-dialog-title></h2>
    <p data-dialog-address></p>
    <p data-dialog-facts></p>
    <section class="trip-place-reviews" aria-labelledby="trip-place-reviews-title">
        <h3 id="trip-place-reviews-title">네이버 블로그 글</h3>
        <p data-review-status role="status"></p>
        <ul data-review-results></ul>
    </section>
</dialog>
</body>
</html>
