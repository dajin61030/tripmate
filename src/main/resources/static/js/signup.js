(() => {
    'use strict';

    const passwordValidationMessage = (password) => {
        if (!password || password.trim().length === 0) {
            return '비밀번호를 입력해 주세요.';
        }
        if (Array.from(password).length < 8) {
            return '비밀번호는 8자 이상으로 입력해 주세요.';
        }
        if (!/[A-Za-z]/.test(password) || !/[0-9]/.test(password) || !/[!-/:-@\[-`{-~]/.test(password)) {
            return '비밀번호에 영문, 숫자, 특수문자(!, @, # 등)를 각각 1개 이상 포함해 주세요.';
        }
        if (new TextEncoder().encode(password).length > 72) {
            return '비밀번호는 UTF-8 72바이트 이하로 입력해 주세요. 한글과 이모지는 여러 바이트를 사용합니다.';
        }
        return '';
    };

    const passwordInput = document.getElementById('password');
    const confirmationInput = document.getElementById('passwordConfirm');
    const passwordError = document.getElementById('password-error');
    const confirmationError = document.getElementById('passwordConfirm-error');
    if (passwordInput && confirmationInput && passwordError && confirmationError && passwordInput.form) {
        const form = passwordInput.form;
        const showFieldError = (input, errorElement, message) => {
            errorElement.textContent = message;
            if (message) input.setAttribute('aria-invalid', 'true');
            else input.removeAttribute('aria-invalid');
        };
        const validatePasswords = (showPasswordError, showConfirmationError) => {
            const passwordMessage = passwordValidationMessage(passwordInput.value);
            const confirmationMessage = !confirmationInput.value
                ? '비밀번호 확인을 입력해 주세요.'
                : (confirmationInput.value === passwordInput.value ? '' : '비밀번호가 일치하지 않습니다.');
            passwordInput.setCustomValidity(passwordMessage);
            confirmationInput.setCustomValidity(confirmationMessage);
            if (showPasswordError) showFieldError(passwordInput, passwordError, passwordMessage);
            if (showConfirmationError) showFieldError(confirmationInput, confirmationError, confirmationMessage);
        };

        passwordInput.addEventListener('input', () => validatePasswords(true, confirmationInput.value.length > 0));
        confirmationInput.addEventListener('input', () => validatePasswords(false, true));
        form.addEventListener('submit', (event) => {
            validatePasswords(true, true);
            if (!form.reportValidity()) event.preventDefault();
        });
        // Recheck autofilled values on submit before asking the browser to display validity errors.
        form.noValidate = true;
        validatePasswords(false, false);
    }

    const emailInput = document.getElementById('email');
    const sendButton = document.getElementById('send-email-code');
    const verifyButton = document.getElementById('verify-email-code');
    const emailStatus = document.getElementById('email-status');
    const verificationField = document.getElementById('email-verification');
    const codeInput = document.getElementById('email-verification-code');
    const verificationStatus = document.getElementById('verification-status');
    const countdown = document.getElementById('verification-countdown');
    const resendCountdown = document.getElementById('resend-countdown');
    const submitButton = document.getElementById('signup-submit');
    const signupHint = document.getElementById('signup-verification-hint');
    const csrfInput = document.getElementById('signup-csrf');
    if (!emailInput || !sendButton || !verifyButton || !emailStatus || !verificationField
        || !codeInput || !verificationStatus || !countdown || !resendCountdown
        || !submitButton || !signupHint || !csrfInput || !emailInput.form) return;

    const form = emailInput.form;
    const normalizeEmail = (email) => email.trim().toLowerCase();
    const secondsRemaining = (deadline) => Math.max(0, Math.ceil((deadline - Date.now()) / 1000));
    const responseSeconds = (value) => Number.isInteger(value) && value >= 0 && value <= 86400 ? value : 0;
    const showStatus = (element, message, kind) => {
        element.textContent = message;
        element.dataset.kind = kind;
    };

    let requestVersion = 0;
    let activeRequest;
    let busy = '';
    let verifiedEmail = '';
    let challengeEmail = '';
    let codeLocked = false;
    let expiresAt = 0;
    let resendAt = 0;

    const isVerified = () => verifiedEmail !== ''
        && verifiedEmail === normalizeEmail(emailInput.value) && secondsRemaining(expiresAt) > 0;

    const refreshControls = () => {
        const cooldown = secondsRemaining(resendAt);
        const remaining = secondsRemaining(expiresAt);
        const verified = isVerified();
        const canVerify = !verificationField.hidden && challengeEmail === normalizeEmail(emailInput.value)
            && remaining > 0 && !verified && !codeLocked;
        sendButton.disabled = Boolean(busy) || cooldown > 0;
        sendButton.textContent = busy === 'send' ? '발송 중…'
            : (challengeEmail || verifiedEmail ? '인증번호 재발송' : '인증번호 받기');
        sendButton.setAttribute('aria-busy', String(busy === 'send'));
        verifyButton.disabled = Boolean(busy) || !canVerify;
        verifyButton.textContent = busy === 'verify' ? '확인 중…' : (verified ? '인증 완료' : '인증 확인');
        verifyButton.setAttribute('aria-busy', String(busy === 'verify'));
        codeInput.disabled = Boolean(busy) || !canVerify;
        submitButton.disabled = Boolean(busy) || !verified;
        signupHint.textContent = verified ? '이메일 인증이 완료되었어요. 남은 시간 안에 가입을 완료해 주세요.'
            : '이메일 인증을 완료하면 가입할 수 있어요.';
        resendCountdown.hidden = cooldown === 0;
        resendCountdown.textContent = cooldown > 0 ? `${cooldown}초 후 인증번호를 다시 받을 수 있어요.` : '';
        countdown.textContent = remaining > 0 && !verificationField.hidden
            ? `${verified ? '가입 완료까지' : '인증번호 유효 시간'} ${Math.floor(remaining / 60)}:${String(remaining % 60).padStart(2, '0')}` : '';
    };

    const clearVerification = () => {
        verifiedEmail = '';
        challengeEmail = '';
        codeLocked = false;
        expiresAt = 0;
        codeInput.value = '';
        codeInput.removeAttribute('aria-invalid');
        verificationField.hidden = true;
        showStatus(verificationStatus, '', '');
    };

    const expireIfNeeded = () => {
        if (expiresAt > 0 && secondsRemaining(expiresAt) === 0) {
            verifiedEmail = '';
            expiresAt = 0;
            showStatus(verificationStatus, '인증 시간이 만료되었습니다. 인증번호를 다시 받아 주세요.', 'error');
        }
        refreshControls();
    };

    const emailChanged = () => {
        requestVersion += 1;
        activeRequest?.abort();
        busy = '';
        clearVerification();
        showStatus(emailStatus, '', '');
        refreshControls();
    };
    emailInput.addEventListener('input', emailChanged);
    emailInput.addEventListener('change', () => {
        // Some browsers autofill without an input event.
        if ((challengeEmail && challengeEmail !== normalizeEmail(emailInput.value))
            || (verifiedEmail && verifiedEmail !== normalizeEmail(emailInput.value))) emailChanged();
    });

    const requestVerification = async (operation) => {
        if (busy || !emailInput.reportValidity()) return;
        expireIfNeeded();
        if (operation === 'send' && secondsRemaining(resendAt) > 0) return;
        if (operation === 'verify') {
            if (codeLocked || challengeEmail !== normalizeEmail(emailInput.value) || secondsRemaining(expiresAt) === 0) return;
            if (!/^[0-9]{6}$/.test(codeInput.value)) {
                showStatus(verificationStatus, '메일에 있는 숫자 6자리 인증번호를 입력해 주세요.', 'error');
                codeInput.setAttribute('aria-invalid', 'true');
                codeInput.focus();
                return;
            }
        }

        const submittedEmail = emailInput.value;
        const submittedCode = codeInput.value;
        const button = operation === 'send' ? sendButton : verifyButton;
        const status = operation === 'send' ? emailStatus : verificationStatus;
        const url = new URL(operation === 'send' ? button.dataset.sendUrl : button.dataset.verifyUrl, window.location.href);
        if (url.origin !== window.location.origin || !csrfInput.name || !csrfInput.value) {
            showStatus(status, '인증 페이지가 만료되었습니다. 새로고침한 뒤 다시 시도해 주세요.', 'error');
            return;
        }
        activeRequest?.abort();
        activeRequest = new AbortController();
        const version = ++requestVersion;
        const body = new URLSearchParams({ email: normalizeEmail(submittedEmail) });
        body.set(csrfInput.name, csrfInput.value);
        if (operation === 'verify') body.set('code', submittedCode);
        else {
            // A newly issued code replaces any earlier verification on the server.
            clearVerification();
        }
        busy = operation;
        refreshControls();
        showStatus(status, operation === 'send' ? '인증 메일을 보내고 있습니다.' : '인증번호를 확인하고 있습니다.', '');

        try {
            const response = await fetch(url, {
                method: 'POST',
                credentials: 'same-origin',
                headers: { 'Accept': 'application/json', 'Content-Type': 'application/x-www-form-urlencoded;charset=UTF-8' },
                cache: 'no-store',
                body: body.toString(),
                signal: activeRequest.signal
            });
            if (version !== requestVersion || emailInput.value !== submittedEmail) return;
            if (response.status === 403) {
                showStatus(status, '인증 페이지가 만료되었습니다. 새로고침한 뒤 다시 시도해 주세요.', 'error');
                return;
            }
            const result = await response.json();
            if (version !== requestVersion || emailInput.value !== submittedEmail) return;
            if (typeof result.message !== 'string' || typeof result.verified !== 'boolean') {
                throw new Error('Unexpected verification response');
            }
            const retryAfter = responseSeconds(result.retryAfterSeconds);
            if (retryAfter > 0) resendAt = Math.max(resendAt, Date.now() + retryAfter * 1000);

            if (response.ok) {
                const expiresIn = responseSeconds(result.expiresInSeconds);
                if (expiresIn === 0 || (operation === 'verify' && !result.verified)) {
                    clearVerification();
                    showStatus(emailStatus, '인증 시간이 만료되었습니다. 인증번호를 다시 받아 주세요.', 'error');
                    return;
                }
                challengeEmail = normalizeEmail(submittedEmail);
                expiresAt = Date.now() + expiresIn * 1000;
                verificationField.hidden = false;
                verifiedEmail = result.verified ? challengeEmail : '';
                codeInput.removeAttribute('aria-invalid');
                if (operation === 'send') {
                    codeInput.value = '';
                    showStatus(verificationStatus, '', '');
                }
                showStatus(status, result.message, 'success');
            } else {
                showStatus(status, result.message, 'error');
                if (operation === 'verify') codeInput.setAttribute('aria-invalid', 'true');
                if (operation === 'verify' && response.status === 429) codeLocked = true;
            }
        } catch (error) {
            if (error.name !== 'AbortError' && version === requestVersion && emailInput.value === submittedEmail) {
                showStatus(status, '인증 요청을 처리할 수 없습니다. 연결 상태를 확인하고 다시 시도해 주세요.', 'error');
            }
        } finally {
            if (version === requestVersion) {
                busy = '';
                refreshControls();
                if (operation === 'send' && !verificationField.hidden && !isVerified()) codeInput.focus();
            }
        }
    };

    sendButton.hidden = false;
    sendButton.addEventListener('click', () => requestVerification('send'));
    verifyButton.addEventListener('click', () => requestVerification('verify'));
    codeInput.addEventListener('input', () => {
        codeInput.removeAttribute('aria-invalid');
        showStatus(verificationStatus, '', '');
    });
    codeInput.addEventListener('keydown', (event) => {
        if (event.key === 'Enter') {
            event.preventDefault();
            requestVerification('verify');
        }
    });
    form.addEventListener('submit', (event) => {
        expireIfNeeded();
        if (busy || !isVerified()) {
            event.preventDefault();
            showStatus(emailStatus, '먼저 이메일 인증을 완료해 주세요.', 'error');
            emailInput.focus();
        }
    });

    const restoredExpires = responseSeconds(Number(form.dataset.verificationExpires));
    if (form.dataset.emailVerified === 'true' && normalizeEmail(form.dataset.verifiedEmail || '') === normalizeEmail(emailInput.value)
        && normalizeEmail(emailInput.value) !== '' && restoredExpires > 0) {
        verifiedEmail = normalizeEmail(emailInput.value);
        challengeEmail = verifiedEmail;
        expiresAt = Date.now() + restoredExpires * 1000;
        verificationField.hidden = false;
        showStatus(verificationStatus, '이메일 인증이 완료되었습니다. 가입 정보를 확인해 주세요.', 'success');
    }
    refreshControls();
    window.setInterval(expireIfNeeded, 1000);
    window.addEventListener('pageshow', expireIfNeeded);
})();
