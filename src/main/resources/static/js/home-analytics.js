(() => {
    const chart = document.querySelector('[data-home-analytics]');
    if (!chart) return;

    const status = chart.querySelector('.home-analytics-status');
    const bars = chart.querySelector('.home-analytics-bars');
    const fullNumber = new Intl.NumberFormat('ko-KR');
    const compactNumber = new Intl.NumberFormat('ko-KR', { notation: 'compact', maximumFractionDigits: 1 });

    const draw = (days) => {
        const maximum = Math.max(1, ...days.map((day) => day.visits ?? 0));
        bars.replaceChildren();
        for (const { date, visits } of days) {
            const item = document.createElement('li');
            const amount = document.createElement('strong');
            amount.textContent = visits === null ? '—' : compactNumber.format(visits);
            const track = document.createElement('span');
            track.className = 'home-analytics-track';
            track.setAttribute('aria-hidden', 'true');
            const bar = document.createElement('span');
            bar.className = 'home-analytics-bar';
            bar.style.setProperty('--bar-height', (100 * (visits ?? 0) / maximum) + '%');
            track.append(bar);
            const label = document.createElement('time');
            label.dateTime = date;
            const [, month, day] = date.split('-');
            label.textContent = Number(month) + '/' + Number(day);
            item.title = visits === null ? date + ' 집계 시작 전' : date + ' 홈 방문 ' + fullNumber.format(visits) + '회';
            item.setAttribute('aria-label', item.title);
            item.append(amount, track, label);
            bars.append(item);
        }
        bars.hidden = false;
        if (days.some((day) => day.visits === null)) {
            status.textContent = '— 표시는 날짜별 집계를 시작하기 전이에요.';
        } else {
            status.hidden = true;
        }
    };

    fetch(chart.dataset.homeAnalytics, { headers: { Accept: 'application/json' }, cache: 'no-store' })
        .then((response) => {
            if (!response.ok) throw new Error();
            return response.json();
        })
        .then((report) => {
            if (report.status !== 'ok' || report.days.length !== 7) throw new Error();
            draw(report.days);
        })
        .catch(() => {
            status.textContent = '홈 방문 데이터를 불러올 수 없어요.';
        });
})();
