<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib prefix="c" uri="jakarta.tags.core" %>
<%--@elvariable id="_csrf" type="org.springframework.security.web.csrf.CsrfToken"--%>
<!DOCTYPE html>
<html lang="ko">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>내 계정 · TripMate</title>
    <c:url var="authCss" value="/css/auth.css" />
    <link rel="stylesheet" href="<c:out value='${authCss}' />">
    <link rel="stylesheet" href="<c:url value='/css/expenses.css' />">
    <script defer src="<c:url value='/js/conversion-tracking.js' />"></script>
</head>
<body data-conversion-event="<c:out value='${conversionEvent}' />" data-ga4-measurement-id="<c:out value='${ga4MeasurementId}' />" data-ga4-debug="${ga4Debug}">
<c:url var="homeUrl" value="/" />
<c:url var="accountUrl" value="/account" />
<c:url var="logoutUrl" value="/logout" />
<c:url var="tripsUrl" value="/trips" />
<c:url var="newTripUrl" value="/trips/new" />
<a class="skip-link" href="#main">본문으로 바로가기</a>
<header class="site-header">
    <a class="brand" href="<c:out value='${homeUrl}' />" aria-label="Tripmate 홈"><span class="brand-mark" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none"><path d="m16.8 7.2-3 6.6-6.6 3 3-6.6 6.6-3Z" stroke="currentColor" stroke-width="1.6" stroke-linejoin="round"></path><path d="m10.2 10.2 3.6 3.6" stroke="currentColor" stroke-width="1.6"></path><path d="M12 3v2m9 7h-2M12 21v-2M3 12h2" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"></path></svg></span>tripmate</a>
    <nav class="site-nav" aria-label="회원 메뉴"><span class="header-greeting"><c:out value="${profileNickname}" />님</span><a class="nav-link" href="<c:out value='${tripsUrl}' />">내 여행</a><a class="nav-link nav-account" href="<c:out value='${accountUrl}' />" aria-current="page">내 계정</a></nav>
</header>
<main id="main" class="account-layout">
    <div class="account-heading">
        <p class="eyebrow">MY TRIPMATE</p>
        <h1 id="account-title">내 계정</h1>
        <p class="card-description">함께한 여행의 시작, 내 정보를 확인해요.</p>
    </div>
    <section class="auth-card account-card" aria-labelledby="account-title">
        <div class="profile-summary">
            <span class="profile-avatar" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none"><circle cx="12" cy="8" r="3.5" stroke="currentColor" stroke-width="1.6"></circle><path d="M5 20v-1.5a7 7 0 0 1 14 0V20" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"></path></svg></span>
            <div class="profile-greeting"><h2 class="profile-name"><c:out value="${profileNickname}" />님</h2><p>오늘도 반가워요.</p></div>
        </div>
        <dl class="profile-details">
            <div><dt>닉네임</dt><dd><c:out value="${profileNickname}" /></dd></div>
            <div><dt>이메일</dt><dd><c:choose><c:when test="${not empty profileEmail}"><c:out value="${profileEmail}" /></c:when><c:otherwise>등록된 이메일 없음<c:if test="${not empty profileProviderName}"> (<c:out value="${profileProviderName}" /> 계정 로그인)</c:if></c:otherwise></c:choose></dd></div>
            <div class="profile-settlement">
                <dt>정산 정보</dt>
                <dd>
                    <div class="payment-summary" id="payment-summary">
                        <c:choose>
                            <c:when test="${not empty kakaopayLink or not empty settlementBank}">
                                <c:if test="${not empty kakaopayLink}"><p><span>카카오페이</span><a href="<c:out value='${kakaopayLink}' />" target="_blank" rel="noopener noreferrer">송금 링크 열기</a></p></c:if>
                                <c:if test="${not empty settlementBank}">
                                    <p><span>정산 계좌</span><strong><c:out value="${settlementBank}" /> · <c:out value="${settlementAccountNumber}" /></strong></p>
                                    <p><span>예금주</span><strong><c:out value="${settlementAccountHolder}" /></strong></p>
                                </c:if>
                            </c:when>
                            <c:otherwise><p class="payment-summary-empty">저장된 정산 정보가 없어요.</p></c:otherwise>
                        </c:choose>
                    </div>
                    <p class="payment-summary-hint">저장한 정보는 여행 정산 화면에서 동행자에게 표시돼요.</p>
                    <c:if test="${not empty paymentLinksNotice}"><p class="payment-message payment-message-success" role="status"><c:out value="${paymentLinksNotice}" /></p></c:if>
                    <c:if test="${not empty paymentLinksError}"><p class="payment-message payment-message-error" role="alert"><c:out value="${paymentLinksError}" /></p></c:if>
                    <button id="toggle-payment-settings" class="button button-secondary payment-toggle" type="button" aria-controls="payment-settings-form" aria-expanded="${not empty paymentLinksError}">
                        <c:choose><c:when test="${not empty paymentLinksError}">닫기</c:when><c:when test="${not empty kakaopayLink or not empty settlementBank}">정산 정보 수정</c:when><c:otherwise>정산 정보 입력</c:otherwise></c:choose>
                    </button>
                    <form id="payment-settings-form" class="payment-settings-panel" action="<c:url value='/account/payment-links' />" method="post" <c:if test="${empty paymentLinksError}">hidden</c:if>>
                        <input type="hidden" name="<c:out value='${_csrf.parameterName}' />" value="<c:out value='${_csrf.token}' />">
                        <div class="payment-field payment-field-wide">
                            <label for="kakaopayLink">카카오페이 송금 링크</label>
                            <input id="kakaopayLink" name="kakaopayLink" type="url" maxlength="255" value="<c:out value='${kakaopayLink}' />" placeholder="https://...">
                        </div>
                        <div class="payment-field">
                            <label for="settlementBank">은행명</label>
                            <input id="settlementBank" name="settlementBank" type="text" maxlength="60" value="<c:out value='${settlementBank}' />" placeholder="예: 토스뱅크" autocomplete="off">
                        </div>
                        <div id="settlementAccountNumberField" class="payment-field" hidden>
                            <label for="settlementAccountNumber">계좌번호</label>
                            <input id="settlementAccountNumber" name="settlementAccountNumber" type="text" maxlength="60" value="<c:out value='${settlementAccountNumber}' />" placeholder="계좌번호를 입력해 주세요" inputmode="numeric" autocomplete="off">
                        </div>
                        <div id="settlementAccountHolderField" class="payment-field" hidden>
                            <label for="settlementAccountHolder">예금주</label>
                            <input id="settlementAccountHolder" name="settlementAccountHolder" type="text" maxlength="80" value="<c:out value='${settlementAccountHolder}' />" placeholder="예금주 이름을 입력해 주세요" autocomplete="name">
                        </div>
                        <button class="button button-primary payment-save" type="submit">정산 정보 저장</button>
                    </form>
                </dd>
            </div>
            <div><dt>가입 방식</dt><dd><c:choose><c:when test="${not empty profileProviderName}"><c:out value="${profileProviderName}" /> 계정</c:when><c:otherwise>이메일</c:otherwise></c:choose></dd></div>
        </dl>
        <script>
            (() => {
                const toggle = document.getElementById('toggle-payment-settings');
                const form = document.getElementById('payment-settings-form');
                const bank = document.getElementById('settlementBank');
                const account = document.getElementById('settlementAccountNumber');
                const holder = document.getElementById('settlementAccountHolder');
                const accountField = document.getElementById('settlementAccountNumberField');
                const holderField = document.getElementById('settlementAccountHolderField');
                if (!toggle || !form || !bank || !account || !holder) return;
                const savedSummary = document.getElementById('payment-summary');
                const closedLabel = savedSummary.querySelector('.payment-summary-empty') ? '정산 정보 입력' : '정산 정보 수정';
                const updateFields = () => {
                    accountField.hidden = !bank.value.trim();
                    holderField.hidden = !bank.value.trim() || !account.value.trim();
                    account.required = !!bank.value.trim();
                    holder.required = !!account.value.trim();
                };
                toggle.addEventListener('click', () => {
                    form.hidden = !form.hidden;
                    const open = !form.hidden;
                    toggle.setAttribute('aria-expanded', String(open));
                    toggle.textContent = open ? '닫기' : closedLabel;
                    if (open) bank.focus();
                });
                bank.addEventListener('input', updateFields);
                account.addEventListener('input', updateFields);
                updateFields();
            })();
        </script>
        <div class="account-actions">
            <a class="button button-primary button-full" href="<c:out value='${newTripUrl}' />">AI 맞춤 코스 만들기</a>
        </div>
        <form action="<c:out value='${logoutUrl}' />" method="post" class="account-actions">
            <input type="hidden" name="<c:out value='${_csrf.parameterName}' />" value="<c:out value='${_csrf.token}' />">
            <button class="button button-secondary button-full" type="submit">로그아웃</button>
        </form>
    </section>
    <p class="account-return"><a href="<c:out value='${homeUrl}' />"><span aria-hidden="true">←</span> 메인으로 돌아가기</a></p>
</main>
<footer class="site-footer"><p><strong>tripmate</strong><span>좋은 여행은, 함께하는 마음부터.</span></p><p>© 2026 Tripmate. All rights reserved.</p></footer>
</body>
</html>
