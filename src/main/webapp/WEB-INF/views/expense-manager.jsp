<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<!doctype html>
<html lang="ko">
<head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>여행 경비 · TripMate</title>
    <link rel="stylesheet" href="<c:url value='/css/auth.css' />">
    <link rel="stylesheet" href="<c:url value='/css/trips.css' />">
    <link rel="stylesheet" href="<c:url value='/css/expenses.css' />">
    <script defer src="<c:url value='/js/expenses.js' />"></script>
</head>
<body data-conversion-event="<c:out value='${conversionEvent}' />" data-ga4-measurement-id="<c:out value='${ga4MeasurementId}' />" data-ga4-debug="${ga4Debug}">
<c:set var="tripListPage" value="${false}" />
<%@ include file="trip-header.jspf" %>
<main class="trip-page expense-page">
    <a class="expense-back" href="<c:url value='/trips/${tripId}' />">← <c:out value="${expensePage.tripTitle}" /></a>
    <h1>여행 경비와 정산</h1>
    <nav class="expense-actions" aria-label="여행 관리">
        <a class="trip-button" href="<c:url value='/trips/${tripId}/members' />">동행자 관리</a>
    </nav>
    <c:if test="${not empty notice}"><p class="expense-notice" role="status"><c:out value="${notice}" /></p></c:if>
    <c:if test="${not empty error}"><p class="expense-error" role="alert"><c:out value="${error}" /></p></c:if>

    <section class="expense-summary" aria-label="여행 경비 요약">
        <div><span>총 지출</span><strong><c:out value="${expensePage.total}" />원</strong></div>
        <c:forEach items="${expensePage.categoryTotals}" var="entry">
            <c:if test="${entry.value gt 0}"><div><span><c:out value="${entry.key}" /></span><strong><c:out value="${entry.value}" />원</strong></div></c:if>
        </c:forEach>
    </section>

    <section class="expense-card">
        <h2>경비 추가</h2>
        <p class="expense-help">영수증을 읽으면 날짜·가게·금액을 입력란에 채워요. 인식한 값은 저장 전에 확인해 주세요.</p>
        <p class="expense-help">결제자는 로그인한 회원으로 기록돼요.</p>
        <p class="expense-help">사진은 글자 인식을 위해 Google Cloud Vision으로 전송되고, TripMate 서버에는 파일로 저장되지 않아요.</p>
        <details class="receipt-sms-import">
            <summary>결제 문자로 입력</summary>
            <div class="receipt-sms-fields">
                <p>카드사 문자를 붙여넣으면 금액을 찾아 입력해요. 날짜와 가게명은 형식이 분명할 때만 채웁니다. 문자는 이 브라우저에서만 읽고 서버로 보내지 않아요.</p>
                <label class="sr-only" for="payment-sms-text">결제 문자 내용</label>
                <textarea id="payment-sms-text" rows="4" maxlength="4000" placeholder="카드 결제 문자를 붙여넣어 주세요"></textarea>
                <button id="parse-payment-sms" class="trip-button secondary" type="button">문자에서 가져오기</button>
                <p id="payment-sms-status" role="status" aria-live="polite"></p>
            </div>
        </details>
        <form id="receipt-ocr-form" class="receipt-ocr" action="<c:url value='/trips/${tripId}/expenses/ocr' />" method="post" enctype="multipart/form-data">
            <input type="hidden" name="<c:out value='${_csrf.parameterName}' />" value="<c:out value='${_csrf.token}' />">
            <span class="receipt-label">영수증 사진 (JPG, PNG, WEBP / 8MB 이하)</span>
            <div class="receipt-pickers" aria-label="영수증 사진 가져오기">
                <input id="receipt-image" type="file" accept="image/jpeg,image/png,image/webp" hidden>
                <input id="receipt-file" type="file" accept=".jpg,.jpeg,.png,.webp,image/jpeg,image/png,image/webp" hidden>
                <input id="receipt-camera" type="file" accept="image/*" capture="environment" hidden>
                <button class="trip-button secondary" type="button" data-receipt-picker="receipt-image">사진 선택</button>
                <button class="trip-button secondary" type="button" data-receipt-picker="receipt-file">파일 선택</button>
                <button class="trip-button secondary receipt-camera-button" type="button" data-receipt-picker="receipt-camera">사진 촬영</button>
                <span id="receipt-file-name" class="receipt-file-name">선택된 사진 없음</span>
            </div>
            <button class="trip-button secondary" type="submit">영수증 읽기</button>
            <p id="ocr-status" role="status" aria-live="polite"></p>
        </form>
        <form class="expense-form" action="<c:url value='/trips/${tripId}/expenses' />" method="post">
            <input type="hidden" name="<c:out value='${_csrf.parameterName}' />" value="<c:out value='${_csrf.token}' />">
            <label>날짜<input id="spentDate" type="date" name="spentDate" value="<c:out value='${today}' />" required></label>
            <label>분류<select name="category" required><c:forEach items="${categories}" var="category"><option value="<c:out value='${category}' />"><c:out value="${category}" /></option></c:forEach></select></label>
            <label>금액 (원)<input id="amount" type="number" name="amount" min="1" max="100000000" step="1" required></label>
            <label>가게/사용처<input id="storeName" type="text" name="storeName" maxlength="100"></label>
            <label class="wide">메모<input type="text" name="memo" maxlength="255"></label>
            <fieldset class="wide split-modes"><legend>나누는 방식</legend>
                <label><input type="radio" name="splitMode" value="equal" checked><span>선택한 사람끼리 똑같이 나누기</span></label>
                <label><input type="radio" name="splitMode" value="custom"><span>사람별 금액 직접 입력</span></label>
            </fieldset>
            <fieldset class="wide participants"><legend>함께 나눌 사람</legend>
                <c:forEach items="${expensePage.members}" var="member">
                    <label><input type="checkbox" name="participantIds" value="<c:out value='${member.memberId}' />" checked><c:out value="${member.nickname}" /></label>
                </c:forEach>
            </fieldset>
            <section id="custom-share-fields" class="wide custom-share-fields" hidden>
                <h3>사람별 부담 금액</h3>
                <p class="expense-help">선택한 사람의 부담액을 입력해 주세요. 합계가 경비 총액과 같아야 저장할 수 있어요.</p>
                <div class="share-amount-list">
                    <c:forEach items="${expensePage.members}" var="member">
                        <label class="share-amount-row" data-share-row="<c:out value='${member.memberId}' />">
                            <span><c:out value="${member.nickname}" /></span>
                            <input type="hidden" name="shareMemberIds" value="<c:out value='${member.memberId}' />">
                            <input type="hidden" name="shareAmounts" value="0" data-share-value="<c:out value='${member.memberId}' />">
                            <input type="number" min="0" max="100000000" step="1" value="0" data-share-input="<c:out value='${member.memberId}' />" aria-label="<c:out value='${member.nickname}' /> 부담 금액 (원)" disabled>
                            <span>원</span>
                        </label>
                    </c:forEach>
                </div>
                <p id="share-status" class="share-status" role="status" aria-live="polite"></p>
            </section>
            <button class="trip-button" type="submit">경비 저장</button>
        </form>
    </section>

    <section class="expense-card">
        <h2>누가 얼마를 내야 하나요?</h2>
        <ul class="balance-list">
            <c:forEach items="${expensePage.balances}" var="balance">
                <li><span><c:out value="${balance.nickname}" /></span>
                    <c:choose><c:when test="${balance.amount gt 0}"><strong class="credit">받을 금액 <c:out value="${balance.amount}" />원</strong></c:when>
                    <c:when test="${balance.amount lt 0}"><strong class="debt">낼 금액 <c:out value="${-balance.amount}" />원</strong></c:when>
                    <c:otherwise><strong>정산 완료</strong></c:otherwise></c:choose></li>
            </c:forEach>
        </ul>
        <c:if test="${not empty expensePage.suggestions}">
            <h3>추천 정산</h3>
            <ul class="settlement-list"><c:forEach items="${expensePage.suggestions}" var="payment">
                <li><span><c:out value="${payment.fromNickname}" /> → <c:out value="${payment.toNickname}" /> <strong><c:out value="${payment.amount}" />원</strong></span>
                    <div class="payment-links">
                        <c:if test="${not empty payment.toKakaopayLink}"><a href="<c:out value='${payment.toKakaopayLink}' />" target="_blank" rel="noopener noreferrer">카카오페이 송금</a></c:if>
                        <c:if test="${not empty payment.toSettlementAccount}"><span>계좌: <c:out value="${payment.toSettlementAccount}" /></span></c:if>
                        <form action="<c:url value='/trips/${tripId}/expenses/settlements/complete' />" method="post">
                            <input type="hidden" name="<c:out value='${_csrf.parameterName}' />" value="<c:out value='${_csrf.token}' />">
                            <input type="hidden" name="fromMemberId" value="<c:out value='${payment.fromMemberId}' />">
                            <input type="hidden" name="toMemberId" value="<c:out value='${payment.toMemberId}' />">
                            <input type="hidden" name="amount" value="<c:out value='${payment.amount}' />">
                            <button type="submit" class="small-button">완료 기록</button>
                        </form>
                    </div>
                </li>
            </c:forEach></ul>
        </c:if>
        <c:if test="${empty expensePage.suggestions}"><p>정산할 금액이 없어요.</p></c:if>
        <c:if test="${not empty expensePage.completed}"><h3>완료한 정산</h3><ul class="completed-list">
            <c:forEach items="${expensePage.completed}" var="payment"><li><c:out value="${payment.fromNickname}" /> → <c:out value="${payment.toNickname}" /> · <c:out value="${payment.amount}" />원</li></c:forEach>
        </ul></c:if>
        <p class="expense-help">완료 기록은 동행자들이 실제 송금을 마친 뒤 눌러 주세요.</p>
    </section>

    <section class="expense-card">
        <h2>지출 내역</h2>
        <c:if test="${empty expensePage.expenses}"><p>아직 등록된 경비가 없어요.</p></c:if>
        <ul class="expense-list"><c:forEach items="${expensePage.expenses}" var="expense">
            <li><div><strong><c:out value="${expense.storeName ne null ? expense.storeName : expense.category}" /></strong>
                <span><c:out value="${expense.spentDate}" /> · <c:out value="${expense.category}" /> · <c:out value="${expense.payerName}" /> 결제</span>
                <span>부담: <c:forEach items="${expensePage.sharesByExpenseId[expense.expenseId]}" var="share" varStatus="shareStatus"><c:if test="${!shareStatus.first}"> · </c:if><c:out value="${share.nickname}" /> <c:out value="${share.shareAmount}" />원</c:forEach></span>
                <c:if test="${not empty expense.memo}"><span><c:out value="${expense.memo}" /></span></c:if></div>
                <strong><c:out value="${expense.amount}" />원</strong>
                <c:set var="expenseDeletePath">/trips/${tripId}/expenses/${expense.expenseId}/delete</c:set>
                <c:url var="expenseDeleteUrl" value="${expenseDeletePath}" />
                <form action="<c:out value='${expenseDeleteUrl}' />" method="post">
                    <input type="hidden" name="<c:out value='${_csrf.parameterName}' />" value="<c:out value='${_csrf.token}' />">
                    <button class="small-button danger" type="submit">삭제</button>
                </form>
            </li>
        </c:forEach></ul>
    </section>
</main>
</body>
</html>
