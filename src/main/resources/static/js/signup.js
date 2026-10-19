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
    let validatePasswords = () => {};
    if (passwordInput && confirmationInput && passwordError && confirmationError && passwordInput.form) {
        const form = passwordInput.form;
        const showFieldError = (input, errorElement, message) => {
            errorElement.textContent = message;
            if (message) input.setAttribute('aria-invalid', 'true');
            else input.removeAttribute('aria-invalid');
        };
        validatePasswords = (showPasswordError, showConfirmationError) => {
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
        if (!form.hasAttribute('data-signup-wizard')) {
            form.addEventListener('submit', (event) => {
                validatePasswords(true, true);
                if (!form.reportValidity()) event.preventDefault();
            });
        }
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
    const emailStep = document.getElementById('signup-step-email');
    const detailsStep = document.getElementById('signup-step-details');
    const wizard = form.hasAttribute('data-signup-wizard') && emailStep && detailsStep;
    const title = document.getElementById('signup-title');
    const description = document.getElementById('signup-description');
    const verifiedEmailDisplay = document.getElementById('verified-email-display');
    const changeEmailButton = document.getElementById('change-email');
    const extraOptions = document.getElementById('signup-extra-options');
    const steps = document.querySelectorAll('[data-signup-step]');
    const submitLabel = submitButton.textContent;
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
    let currentStep = 0;

    const isVerified = () => verifiedEmail !== ''
        && verifiedEmail === normalizeEmail(emailInput.value) && secondsRemaining(expiresAt) > 0;

    const updateStep = (verified, focusTransition) => {
        if (!wizard) return;
        const nextStep = verified ? 2 : 1;
        const changed = currentStep !== nextStep;
        currentStep = nextStep;
        emailStep.hidden = verified;
        // The verified email must still be included in the final form POST.
        emailInput.readOnly = verified;
        detailsStep.hidden = !verified;
        detailsStep.disabled = !verified;
        if (extraOptions) extraOptions.hidden = verified;
        if (verifiedEmailDisplay) verifiedEmailDisplay.textContent = verified ? verifiedEmail : '';
        if (title) title.textContent = verified ? '가입 정보를 입력해 주세요' : '이메일을 인증해 주세요';
        if (description) description.textContent = verified
            ? '닉네임과 비밀번호를 정하면 가입이 완료돼요.'
            : '인증번호로 내 이메일을 확인할게요.';
        steps.forEach((step) => {
            const number = Number(step.dataset.signupStep);
            if (number === nextStep) step.setAttribute('aria-current', 'step');
            else step.removeAttribute('aria-current');
            step.classList.toggle('is-complete', number < nextStep);
        });
        if (changed && focusTransition) {
            if (title) title.focus();
            else (verified ? document.getElementById('nickname') : emailInput)?.focus();
        }
    };

    const refreshControls = (focusTransition = false) => {
        const cooldown = secondsRemaining(resendAt);
        const remaining = secondsRemaining(expiresAt);
        const verified = isVerified();
        updateStep(verified, focusTransition);
        const canVerify = !verificationField.hidden && challengeEmail === normalizeEmail(emailInput.value)
            && remaining > 0 && !verified && !codeLocked;
        sendButton.disabled = Boolean(busy) || cooldown > 0 || (wizard && verified);
        sendButton.textContent = busy === 'send' ? '발송 중…'
            : (challengeEmail || verifiedEmail ? '인증번호 재발송' : '인증번호 받기');
        sendButton.setAttribute('aria-busy', String(busy === 'send'));
        verifyButton.disabled = Boolean(busy) || !canVerify;
        verifyButton.textContent = busy === 'verify' ? '확인 중…' : (verified ? '인증 완료' : '인증하고 다음으로');
        verifyButton.setAttribute('aria-busy', String(busy === 'verify'));
        codeInput.disabled = Boolean(busy) || !canVerify;
        submitButton.disabled = Boolean(busy) || !verified;
        submitButton.textContent = busy === 'submit' ? '가입 중…' : submitLabel;
        submitButton.setAttribute('aria-busy', String(busy === 'submit'));
        if (changeEmailButton) changeEmailButton.disabled = Boolean(busy);
        const remainingLabel = `${Math.floor(remaining / 60)}:${String(remaining % 60).padStart(2, '0')}`;
        signupHint.textContent = verified ? `인증 완료 · ${remainingLabel} 안에 가입을 마쳐 주세요.`
            : '이메일 인증을 완료하면 가입할 수 있어요.';
        resendCountdown.hidden = cooldown === 0;
        resendCountdown.textContent = cooldown > 0 ? `${cooldown}초 후 인증번호를 다시 받을 수 있어요.` : '';
        countdown.textContent = remaining > 0 && !verificationField.hidden
            ? `${verified ? '가입 완료까지' : '인증번호 유효 시간'} ${remainingLabel}` : '';
    };

    const clearPasswords = () => {
        [passwordInput, confirmationInput].forEach((input) => {
            if (!input) return;
            input.value = '';
            input.type = 'password';
            input.removeAttribute('aria-invalid');
        });
        [passwordError, confirmationError].forEach((element) => {
            if (element) element.textContent = '';
        });
        document.querySelectorAll('[data-password-target]').forEach((button) => {
            if (button.dataset.passwordTarget !== 'password' && button.dataset.passwordTarget !== 'passwordConfirm') return;
            button.setAttribute('aria-pressed', 'false');
            button.setAttribute('aria-label', '비밀번호 표시');
        });
        validatePasswords(false, false);
    };

    const clearVerification = () => {
        if (wizard && (verifiedEmail || currentStep === 2)) clearPasswords();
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
        // The browser is submitting these values; do not disable or clear them mid-navigation.
        if (busy === 'submit') return;
        if (expiresAt > 0 && secondsRemaining(expiresAt) === 0) {
            const wasDetailsStep = wizard && currentStep === 2;
            clearVerification();
            showStatus(emailStatus, '인증 시간이 만료되었습니다. 인증번호를 다시 받아 주세요.', 'error');
            refreshControls(wasDetailsStep);
            return;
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
    changeEmailButton?.addEventListener('click', () => {
        if (busy) return;
        emailChanged();
        emailInput.focus();
    });

    const requestVerification = async (operation) => {
        if (busy || !emailInput.reportValidity()) return;
        expireIfNeeded();
        if (wizard && isVerified()) return;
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
            if (result === null || typeof result !== 'object' || Array.isArray(result)
                || typeof result.message !== 'string' || typeof result.verified !== 'boolean') {
                showStatus(status, '인증 요청을 처리할 수 없습니다. 연결 상태를 확인하고 다시 시도해 주세요.', 'error');
                return;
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
                refreshControls(true);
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
        if (event.defaultPrevented) return;
        if (busy) {
            event.preventDefault();
            return;
        }
        if (verifiedEmail && verifiedEmail !== normalizeEmail(emailInput.value)) emailChanged();
        expireIfNeeded();
        if (!isVerified()) {
            event.preventDefault();
            if (wizard) {
                requestVerification(!verificationField.hidden && !codeLocked ? 'verify' : 'send');
            } else {
                showStatus(emailStatus, '먼저 이메일 인증을 완료해 주세요.', 'error');
                emailInput.focus();
            }
            return;
        }
        validatePasswords(true, true);
        if (!form.reportValidity()) {
            event.preventDefault();
            return;
        }
        // Disable only buttons: disabling the fieldset would omit its values from the POST.
        busy = 'submit';
        submitButton.disabled = true;
        submitButton.textContent = '가입 중…';
        submitButton.setAttribute('aria-busy', 'true');
        if (changeEmailButton) changeEmailButton.disabled = true;
    });
    emailInput.addEventListener('keydown', (event) => {
        if (wizard && event.key === 'Enter') {
            event.preventDefault();
            requestVerification(!verificationField.hidden && !codeLocked ? 'verify' : 'send');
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
    window.addEventListener('pageshow', (event) => {
        const returnedFromSubmission = event.persisted && busy === 'submit';
        requestVersion += 1;
        activeRequest?.abort();
        busy = '';
        if (returnedFromSubmission) {
            // A successful POST consumes the server's proof. Back must not revive it or passwords.
            clearVerification();
            showStatus(emailStatus, '보안을 위해 이메일을 다시 인증해 주세요. 가입을 마쳤다면 로그인해 주세요.', '');
            refreshControls(true);
            return;
        }
        if (verifiedEmail && verifiedEmail !== normalizeEmail(emailInput.value)) emailChanged();
        expireIfNeeded();
    });
})();
