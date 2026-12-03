(() => {
    const form = document.querySelector('#receipt-ocr-form');
    if (!form) return;
    const status = document.querySelector('#ocr-status');
    const fileName = document.querySelector('#receipt-file-name');
    const fileInputs = ['receipt-image', 'receipt-file', 'receipt-camera']
        .map((id) => document.getElementById(id));
    const submit = form.querySelector('button[type="submit"]');
    let selectedFile = null;

    form.querySelectorAll('[data-receipt-picker]').forEach((button) => {
        button.addEventListener('click', () => {
            document.getElementById(button.dataset.receiptPicker).click();
        });
    });

    fileInputs.forEach((input) => {
        input.addEventListener('change', () => {
            if (!input.files || !input.files[0]) return;
            selectedFile = input.files[0];
            fileName.textContent = selectedFile.name;
            status.textContent = '';
            fileInputs.filter((other) => other !== input).forEach((other) => { other.value = ''; });
        });
    });

    form.addEventListener('submit', async (event) => {
        event.preventDefault();
        if (!selectedFile) { status.textContent = '영수증 이미지를 선택해 주세요.'; return; }
        if (submit.disabled) return;
        if (selectedFile.size > 8 * 1024 * 1024) {
            status.textContent = '8MB 이하 영수증 이미지를 선택해 주세요.';
            return;
        }
        submit.disabled = true;
        status.textContent = '영수증을 읽고 있어요…';
        try {
            const data = new FormData(form);
            data.append('receipt', selectedFile, selectedFile.name);
            const response = await fetch(form.action, { method: 'POST', body: data, credentials: 'same-origin' });
            if (response.redirected || response.status === 401 || response.status === 403) {
                throw new Error('로그인 상태를 확인한 뒤 다시 시도해 주세요.');
            }
            if (response.status === 413) throw new Error('8MB 이하 영수증 이미지를 선택해 주세요.');
            const result = await response.json().catch(() => null);
            if (!response.ok || !result) throw new Error(result?.message || '영수증을 읽지 못했어요.');
            if (result.spentDate) document.querySelector('#spentDate').value = result.spentDate;
            if (result.amount) document.querySelector('#amount').value = result.amount;
            if (result.storeName) document.querySelector('#storeName').value = result.storeName;
            status.textContent = result.message || '인식한 값을 확인해 주세요.';
        } catch (error) {
            status.textContent = error.message || '영수증을 읽지 못했어요.';
        } finally {
            submit.disabled = false;
        }
    });
})();

(() => {
    const form = document.querySelector('.expense-form');
    if (!form) return;
    const amountField = form.querySelector('#amount');
    const customFields = form.querySelector('#custom-share-fields');
    const status = form.querySelector('#share-status');
    const radios = [...form.querySelectorAll('input[name="splitMode"]')];
    const participantFields = [...form.querySelectorAll('input[name="participantIds"]')];
    const shareInputs = [...form.querySelectorAll('[data-share-input]')];
    const shareValues = [...form.querySelectorAll('[data-share-value]')];
    const isCustom = () => form.querySelector('input[name="splitMode"]:checked')?.value === 'custom';
    const valueFor = (memberId) => shareValues.find((input) => input.dataset.shareValue === memberId);
    const inputFor = (memberId) => shareInputs.find((input) => input.dataset.shareInput === memberId);
    const setShare = (memberId, amount) => {
        const input = inputFor(memberId);
        const hidden = valueFor(memberId);
        if (input) input.value = String(amount);
        if (hidden) hidden.value = String(amount);
    };
    const updateEnabled = () => {
        customFields.hidden = !isCustom();
        participantFields.forEach((checkbox) => {
            const input = inputFor(checkbox.value);
            if (input) input.disabled = !isCustom() || !checkbox.checked;
        });
    };
    radios.forEach((radio) => radio.addEventListener('change', () => {
        updateEnabled();
        if (!isCustom()) return;
        const checked = participantFields.filter((field) => field.checked);
        const total = Number.parseInt(amountField.value, 10);
        if (!checked.length || !Number.isInteger(total) || total <= 0) {
            status.textContent = '먼저 경비 총액과 나눌 사람을 입력해 주세요.';
            return;
        }
        const quotient = Math.floor(total / checked.length);
        const remainder = total % checked.length;
        checked.forEach((field, index) => setShare(field.value, quotient + (index < remainder ? 1 : 0)));
        participantFields.filter((field) => !field.checked).forEach((field) => setShare(field.value, 0));
        status.textContent = '균등 금액을 먼저 채웠어요. 각자 부담액에 맞게 수정해 주세요.';
    }));
    participantFields.forEach((checkbox) => checkbox.addEventListener('change', () => {
        if (!checkbox.checked) setShare(checkbox.value, 0);
        updateEnabled();
        if (isCustom()) status.textContent = '선택한 사람의 부담액 합계를 경비 총액과 맞춰 주세요.';
    }));
    shareInputs.forEach((input) => input.addEventListener('input', () => {
        const hidden = valueFor(input.dataset.shareInput);
        if (hidden) hidden.value = input.value || '0';
        status.textContent = '';
    }));
    updateEnabled();

    form.addEventListener('submit', (event) => {
        if (!isCustom()) return;
        const selectedIds = participantFields.filter((field) => field.checked).map((field) => field.value);
        const shareTotal = selectedIds.reduce((total, memberId) => total + Number.parseInt(inputFor(memberId)?.value || '0', 10), 0);
        const expenseTotal = Number.parseInt(amountField.value, 10);
        if (!selectedIds.length || selectedIds.some((memberId) => !Number.isInteger(Number.parseInt(inputFor(memberId)?.value, 10)) || Number.parseInt(inputFor(memberId)?.value, 10) <= 0)
                || shareTotal !== expenseTotal) {
            event.preventDefault();
            status.textContent = '선택한 사람들의 부담액 합계를 경비 총액과 같게 입력해 주세요.';
        }
    });
})();

(() => {
    const textarea = document.getElementById('payment-sms-text');
    const button = document.getElementById('parse-payment-sms');
    const status = document.getElementById('payment-sms-status');
    const amountField = document.getElementById('amount');
    const dateField = document.getElementById('spentDate');
    const storeField = document.getElementById('storeName');
    if (!textarea || !button || !status || !amountField || !dateField || !storeField) return;

    const amountPattern = /(?<![\d,.])(\d{1,3}(?:,\d{3})+|\d+)(?![\d,.])(?:[ \t]*원)?/g;
    const paymentLabel = /(?:승인|결제|사용|이용)\s*금액\s*[:：]?\s*$/;
    const otherLabel = /(?:잔액|한도|누적|포인트|캐시백|청구예정|할인|취소|환불)(?:\s*(?:승인|결제|사용|이용))?(?:\s*금액)?\s*[:：]?\s*$/;

    const extractAmount = (text) => {
        const candidates = [];
        for (const line of text.split('\n')) {
            for (const match of line.matchAll(amountPattern)) {
                const before = line.slice(0, match.index);
                const after = line.slice(match.index + match[0].length);
                const labeled = paymentLabel.test(before);
                if ((!labeled && !match[0].endsWith('원')) || otherLabel.test(before)
                        || /^\s*(?:취소|환불)/.test(after)) continue;
                const amount = Number(match[1].replaceAll(',', ''));
                if (!Number.isSafeInteger(amount) || amount <= 0) continue;
                candidates.push({ amount, score: labeled ? 2 : 1, merchantText: after });
            }
        }
        if (!candidates.length) return null;
        const bestScore = Math.max(...candidates.map((candidate) => candidate.score));
        const best = candidates.filter((candidate) => candidate.score === bestScore);
        return best.length === 1 ? best[0] : { ambiguous: true };
    };

    const extractDate = (text) => {
        const fullDate = text.match(/(?<!\d)(20\d{2}|\d{2})\s*[년./-]\s*(\d{1,2})\s*[월./-]\s*(\d{1,2})\s*일?(?!\d)/);
        if (fullDate) {
            const year = Number(fullDate[1]) + (fullDate[1].length === 2 ? 2000 : 0);
            return makeDate(year, Number(fullDate[2]), Number(fullDate[3]));
        }
        const shortDate = text.match(/(?<![\d/.-])(\d{1,2})\s*(?:[월./-])\s*(\d{1,2})(?:\s*일)?(?![\d/.-])/);
        if (!shortDate) return null;
        const year = new Date().getFullYear();
        return makeDate(year, Number(shortDate[1]), Number(shortDate[2]));
    };

    const extractStore = (text, merchantText) => {
        const labeled = text.match(/(?:가맹점명?|상호|매장|사용처)[ \t]*[:：][ \t]*([^\r\n|]+)/);
        const candidate = (labeled?.[1] || merchantText).trim().replace(/^(?:일시불|[0-9]{1,2}개월)\s+/, '')
            .split(/(?:\s|^)(?:잔액|누적|한도|포인트|청구예정)(?:\s|[:：]|\d|$)|[|]/, 1)[0].trim();
        return candidate && !/^(?:[-\d(/:]|승인|결제|사용|이용|할부|일시불|해외|국내)/.test(candidate)
            ? candidate.slice(0, 100) : null;
    };

    const makeDate = (year, month, day) => {
        const date = new Date(year, month - 1, day);
        const today = new Date();
        today.setHours(23, 59, 59, 999);
        if (date.getFullYear() !== year || date.getMonth() !== month - 1 || date.getDate() !== day || date > today) return null;
        return `${year}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
    };

    button.addEventListener('click', () => {
        const text = textarea.value.normalize('NFKC').replace(/\r\n?/g, '\n').trim();
        if (!text) { status.textContent = '결제 문자를 붙여넣어 주세요.'; return; }
        if (/승인\s*취소|결제\s*취소|사용\s*취소|취소\s*완료|환불/.test(text)) {
            status.textContent = '취소 또는 환불 문자예요. 경비로 자동 입력하지 않았어요.';
            return;
        }
        const result = extractAmount(text);
        if (!result || result.ambiguous) {
            status.textContent = result?.ambiguous
                ? '금액 후보가 여러 개예요. 문자 내용을 확인하고 금액을 직접 입력해 주세요.'
                : '금액을 찾지 못했어요. 금액을 직접 입력해 주세요.';
            return;
        }
        if (result.amount > 100000000) {
            status.textContent = '경비 입력 한도를 넘는 금액이에요. 금액을 확인해 주세요.';
            return;
        }
        amountField.value = String(result.amount);
        const date = extractDate(text);
        if (date) dateField.value = date;
        const store = extractStore(text, result.merchantText);
        if (store) storeField.value = store;
        const filled = [`금액 ${result.amount.toLocaleString('ko-KR')}원을 입력했어요.`];
        if (date) filled.push('날짜도 채웠어요.');
        if (store) filled.push('가게명도 채웠어요.');
        status.textContent = `${filled.join(' ')} 저장 전에 입력값을 확인해 주세요.`;
        amountField.focus();
    });
})();
